#!/usr/bin/env python3
"""
Builds and enriches Nemuri's standalone SQLite Master Crosswalk snapshot (`crosswalk_snapshot.db`
and `crosswalk_snapshot.db.gz`) with exact Room v42 column-for-column parity:
  - dim_master_crosswalk
  - dim_master_crosswalk_fts (FTS4)

Harvest stages:
  Stage 1: MangaDex API v5 Rosetta Bridge (100/page)
  Stage 2: AniList GraphQL Bulk Paginator (50/page, type: MANGA)
  Stage 3: MangaUpdates / Baka-Updates API v1 Enricher (api.mangaupdates.com/v1)
"""

from __future__ import annotations

import argparse
import gzip
import json
import os
import random
import re
import shutil
import sqlite3
import sys
import time
import unicodedata
from pathlib import Path
from typing import Any

try:
    import requests
except ImportError:
    requests = None  # Allows --smoke-test-only with Python stdlib

# --- Schema DDL matching Room v42 (Migration41To42.kt / 42.json) ---

DIM_MASTER_COLUMNS: tuple[str, ...] = (
    "master_work_id",
    "anilist_id",
    "mal_id",
    "mangaupdates_id",
    "kitsu_id",
    "mangadex_uuid",
    "title_canonical",
    "title_slug",
    "title_english",
    "title_romaji",
    "title_native",
    "normalized_aliases_fts",
    "updated_at",
)

SCHEMA_DDL = """
PRAGMA page_size = 4096;

CREATE TABLE IF NOT EXISTS `dim_master_crosswalk` (
    `master_work_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    `anilist_id` INTEGER,
    `mal_id` INTEGER,
    `mangaupdates_id` TEXT,
    `kitsu_id` INTEGER,
    `mangadex_uuid` TEXT,
    `title_canonical` TEXT NOT NULL,
    `title_slug` TEXT NOT NULL,
    `title_english` TEXT,
    `title_romaji` TEXT,
    `title_native` TEXT,
    `normalized_aliases_fts` TEXT NOT NULL,
    `updated_at` INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_title_slug`
    ON `dim_master_crosswalk` (`title_slug`);
CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_anilist_id`
    ON `dim_master_crosswalk` (`anilist_id`);
CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_mal_id`
    ON `dim_master_crosswalk` (`mal_id`);
CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_kitsu_id`
    ON `dim_master_crosswalk` (`kitsu_id`);
CREATE INDEX IF NOT EXISTS `index_dim_master_crosswalk_mangadex_uuid`
    ON `dim_master_crosswalk` (`mangadex_uuid`);

CREATE VIRTUAL TABLE IF NOT EXISTS `dim_master_crosswalk_fts`
    USING FTS4(`master_work_id` INTEGER NOT NULL, `normalized_aliases_fts` TEXT NOT NULL);
"""

# --- TitleNormalizer parity (TitleNormalizer.kt) ---

BRACKETED_TAG_RE = re.compile(
    r"(\[[^\]\r\n]*\]|\([^\)\r\n]*\)|\{[^}\r\n]*\}|【[^】\r\n]*】|（[^）\r\n]*）)"
)
EDITION_QUALIFIER_RE = re.compile(
    r"\b(official|colored|full\s*color|uncensored|digital|remastered|webtoon|raw|hd)\b",
    re.IGNORECASE,
)

ANILIST_QUERY = """
query ($page: Int, $perPage: Int) {
  Page(page: $page, perPage: $perPage) {
    pageInfo { hasNextPage }
    media(type: MANGA, sort: POPULARITY_DESC) {
      id
      idMal
      title { romaji english native }
      synonyms
      format
      status
      chapters
      volumes
    }
  }
}
"""


def _is_unicode_letter_or_digit(ch: str) -> bool:
    cat = unicodedata.category(ch)
    return cat.startswith("L") or cat == "Nd"


def _strip_non_alnum(text: str) -> str:
    return "".join(ch for ch in text if _is_unicode_letter_or_digit(ch))


def _split_alnum_tokens(text: str) -> list[str]:
    tokens: list[str] = []
    cur: list[str] = []
    for ch in text:
        if _is_unicode_letter_or_digit(ch):
            cur.append(ch)
        elif cur:
            tokens.append("".join(cur))
            cur.clear()
    if cur:
        tokens.append("".join(cur))
    return tokens


def normalize_title_slug(raw: str) -> str:
    """Mirrors Kotlin TitleNormalizer.toCleanSlug character-for-character."""
    if not raw or not raw.strip():
        return ""
    nfkc = unicodedata.normalize("NFKC", raw)
    stripped = BRACKETED_TAG_RE.sub(" ", nfkc)
    stripped = EDITION_QUALIFIER_RE.sub(" ", stripped)
    slug = _strip_non_alnum(stripped).lower()
    if slug:
        return slug
    return _strip_non_alnum(nfkc).lower()


def build_searchable_aliases(titles: list[str], existing_fts: str = "") -> str:
    """Mirrors TitleNormalizer.toSearchableAliases and preserves previously indexed tokens."""
    seen: dict[str, None] = {}
    if existing_fts:
        for tok in existing_fts.split():
            if tok:
                seen[tok] = None
    for title in titles:
        trimmed = (title or "").strip()
        if not trimmed:
            continue
        nfkc_lower = unicodedata.normalize("NFKC", trimmed).lower()
        for tok in _split_alnum_tokens(nfkc_lower):
            if tok:
                seen[tok] = None
        slug = normalize_title_slug(trimmed)
        if slug:
            seen[slug] = None
    return " ".join(seen.keys())


def parse_positive_int(raw: Any) -> int | None:
    if raw is None or isinstance(raw, bool):
        return None
    if isinstance(raw, int):
        return raw if raw > 0 else None
    text = str(raw).strip()
    if text.isdigit():
        val = int(text)
        return val if val > 0 else None
    return None


def parse_mangaupdates_id(raw: Any) -> str | None:
    """
    Normalizes MangaDex links.mu values supporting both numeric strings and legacy/new
    base-36 alphanumeric slugs via int(slug, 36) conversion.
    """
    if raw is None:
        return None
    text = str(raw).strip()
    if not text:
        return None
    if "/" in text:
        match = re.search(r"/series/([0-9a-zA-Z]+)", text)
        if match:
            text = match.group(1)
        else:
            text = text.rstrip("/").rsplit("/", 1)[-1]
    if text.isdigit():
        return str(int(text))
    if re.fullmatch(r"[0-9a-zA-Z]+", text):
        try:
            decoded = int(text.lower(), 36)
            return str(decoded) if decoded > 0 else text
        except ValueError:
            return text
    return text


def request_with_backoff(
    session: Any,
    method: str,
    url: str,
    *,
    max_attempts: int = 5,
    base_delay: float = 1.5,
    **kwargs: Any,
) -> Any:
    last_exc: Exception | None = None
    for attempt in range(max_attempts):
        try:
            resp = session.request(method, url, timeout=30, **kwargs)
            if resp.status_code == 429 or 500 <= resp.status_code < 600:
                retry_after = resp.headers.get("Retry-After")
                if retry_after and retry_after.strip().isdigit():
                    wait_s = max(float(retry_after), base_delay)
                else:
                    wait_s = min(60.0, base_delay * (2 ** attempt)) + random.uniform(0.1, 0.7)
                time.sleep(wait_s)
                continue
            return resp
        except Exception as exc:  # noqa: BLE001
            last_exc = exc
            wait_s = min(60.0, base_delay * (2 ** attempt)) + random.uniform(0.1, 0.5)
            time.sleep(wait_s)
    if last_exc:
        raise last_exc
    return None


def init_db(conn: sqlite3.Connection) -> None:
    conn.executescript(SCHEMA_DDL)
    conn.commit()


def find_existing_master_row(
    conn: sqlite3.Connection,
    *,
    anilist_id: int | None,
    mal_id: int | None,
    mu_id: str | None,
    kitsu_id: int | None,
    md_uuid: str | None,
    title_slug: str,
) -> sqlite3.Row | None:
    checks: list[tuple[str, Any]] = []
    if anilist_id is not None:
        checks.append(("anilist_id = ?", anilist_id))
    if mal_id is not None:
        checks.append(("mal_id = ?", mal_id))
    if kitsu_id is not None:
        checks.append(("kitsu_id = ?", kitsu_id))
    if md_uuid:
        checks.append(("mangadex_uuid = ?", md_uuid))
    if mu_id:
        checks.append(("mangaupdates_id = ?", mu_id))
    if title_slug:
        checks.append(("title_slug = ?", title_slug))

    for clause, param in checks:
        row = conn.execute(
            f"SELECT * FROM dim_master_crosswalk WHERE {clause} LIMIT 1",
            (param,),
        ).fetchone()
        if row is not None:
            return row
    return None


def upsert_crosswalk_record(
    conn: sqlite3.Connection,
    *,
    anilist_id: int | None,
    mal_id: int | None,
    mu_id: str | None,
    kitsu_id: int | None,
    md_uuid: str | None,
    title_canonical: str,
    title_english: str | None,
    title_romaji: str | None,
    title_native: str | None,
    aliases: list[str],
) -> int:
    clean_canon = (title_canonical or "").strip() or (title_english or "").strip() or (title_romaji or "").strip() or (title_native or "").strip()
    if not clean_canon:
        return 0
    slug = normalize_title_slug(clean_canon)
    if not slug:
        for alt in [title_english, title_romaji, title_native, *aliases]:
            if alt:
                slug = normalize_title_slug(alt)
                if slug:
                    break
    if not slug:
        return 0

    existing = find_existing_master_row(
        conn,
        anilist_id=anilist_id,
        mal_id=mal_id,
        mu_id=mu_id,
        kitsu_id=kitsu_id,
        md_uuid=md_uuid,
        title_slug=slug,
    )
    now_ms = int(time.time() * 1000)

    title_pool = [
        clean_canon,
        title_english or "",
        title_romaji or "",
        title_native or "",
        *aliases,
    ]
    if existing is not None:
        merged_aliases = build_searchable_aliases(
            title_pool
            + [
                existing["title_canonical"] or "",
                existing["title_english"] or "",
                existing["title_romaji"] or "",
                existing["title_native"] or "",
            ],
            existing_fts=existing["normalized_aliases_fts"] or "",
        )
        merged_al = existing["anilist_id"] or anilist_id
        merged_mal = existing["mal_id"] or mal_id
        merged_mu = existing["mangaupdates_id"] or mu_id
        merged_kt = existing["kitsu_id"] or kitsu_id
        merged_md = existing["mangadex_uuid"] or md_uuid
        merged_en = existing["title_english"] or title_english
        merged_ro = existing["title_romaji"] or title_romaji
        merged_na = existing["title_native"] or title_native
        merged_canon = existing["title_canonical"] or clean_canon

        conn.execute(
            """
            UPDATE dim_master_crosswalk
            SET anilist_id = ?,
                mal_id = ?,
                mangaupdates_id = ?,
                kitsu_id = ?,
                mangadex_uuid = ?,
                title_canonical = ?,
                title_slug = COALESCE(NULLIF(title_slug, ''), ?),
                title_english = ?,
                title_romaji = ?,
                title_native = ?,
                normalized_aliases_fts = ?,
                updated_at = ?
            WHERE master_work_id = ?
            """,
            (
                merged_al,
                merged_mal,
                merged_mu,
                merged_kt,
                merged_md,
                merged_canon,
                slug,
                merged_en,
                merged_ro,
                merged_na,
                merged_aliases,
                now_ms,
                existing["master_work_id"],
            ),
        )
        return int(existing["master_work_id"])

    fts_str = build_searchable_aliases(title_pool)
    cur = conn.execute(
        """
        INSERT INTO dim_master_crosswalk (
            anilist_id, mal_id, mangaupdates_id, kitsu_id, mangadex_uuid,
            title_canonical, title_slug, title_english, title_romaji, title_native,
            normalized_aliases_fts, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        (
            anilist_id,
            mal_id,
            mu_id,
            kitsu_id,
            md_uuid,
            clean_canon,
            slug,
            title_english,
            title_romaji,
            title_native,
            fts_str,
            now_ms,
        ),
    )
    return int(cur.lastrowid or 0)


def load_checkpoint(path: Path) -> dict[str, Any]:
    if path.is_file():
        try:
            return json.loads(path.read_text(encoding="utf-8"))
        except Exception:
            pass
    return {"mangadex_page": 0, "anilist_page": 1, "mu_done": 0}


def save_checkpoint(path: Path, state: dict[str, Any]) -> None:
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(state, indent=2), encoding="utf-8")
    tmp.replace(path)


# --- Stage 1: MangaDex API v5 Rosetta Bridge ---

def harvest_mangadex(
    conn: sqlite3.Connection,
    session: Any,
    max_pages: int,
    checkpoint: dict[str, Any],
    checkpoint_path: Path,
) -> int:
    start_page = int(checkpoint.get("mangadex_page", 0))
    if start_page >= max_pages:
        return 0

    headers = {"User-Agent": "NemuriCrosswalkBuilder/2.0", "Accept": "application/json"}
    imported = 0

    for page_idx in range(start_page, max_pages):
        offset = page_idx * 100
        # MangaDex caps offset + limit <= 10,000 cleanly per window
        if offset >= 10_000:
            break
        resp = request_with_backoff(
            session,
            "GET",
            "https://api.mangadex.org/manga",
            headers=headers,
            params=[
                ("limit", 100),
                ("offset", offset),
                ("includes[]", "cover_art"),
                ("order[followedCount]", "desc"),
            ],
        )
        if resp is None or not resp.ok:
            break
        items = (resp.json() or {}).get("data") or []
        if not items:
            break

        with conn:
            for item in items:
                md_uuid = (item.get("id") or "").strip().lower() or None
                attrs = item.get("attributes") or {}
                titles = attrs.get("title") or {}
                links = attrs.get("links") or {}
                alt_list = attrs.get("altTitles") or []

                al_id = parse_positive_int(links.get("al"))
                mal_id = parse_positive_int(links.get("mal"))
                mu_id = parse_mangaupdates_id(links.get("mu"))
                kt_id = parse_positive_int(links.get("kt"))

                t_en = (titles.get("en") or "").strip() or None
                t_ro = (titles.get("ja-ro") or "").strip() or None
                t_na = (
                    (titles.get("ja") or titles.get("ko") or titles.get("zh") or "").strip() or None
                )
                all_alts: list[str] = []
                for val in titles.values():
                    if val and str(val).strip():
                        all_alts.append(str(val).strip())
                for alt_obj in alt_list:
                    if not isinstance(alt_obj, dict):
                        continue
                    for lang_code, val in alt_obj.items():
                        clean_val = (val or "").strip() if isinstance(val, str) else ""
                        if not clean_val:
                            continue
                        all_alts.append(clean_val)
                        if t_en is None and lang_code == "en":
                            t_en = clean_val
                        elif t_ro is None and lang_code == "ja-ro":
                            t_ro = clean_val
                        elif t_na is None and lang_code in ("ja", "ko", "zh"):
                            t_na = clean_val

                t_canon = t_en or t_ro or (all_alts[0] if all_alts else (md_uuid or ""))
                upsert_crosswalk_record(
                    conn,
                    anilist_id=al_id,
                    mal_id=mal_id,
                    mu_id=mu_id,
                    kitsu_id=kt_id,
                    md_uuid=md_uuid,
                    title_canonical=t_canon,
                    title_english=t_en,
                    title_romaji=t_ro,
                    title_native=t_na,
                    aliases=all_alts,
                )
                imported += 1

        checkpoint["mangadex_page"] = page_idx + 1
        save_checkpoint(checkpoint_path, checkpoint)
        if len(items) < 100:
            break
        time.sleep(0.35)

    return imported


# --- Stage 2: AniList GraphQL Bulk Paginator ---

def harvest_anilist(
    conn: sqlite3.Connection,
    session: Any,
    max_pages: int,
    checkpoint: dict[str, Any],
    checkpoint_path: Path,
) -> int:
    start_page = max(1, int(checkpoint.get("anilist_page", 1)))
    if start_page > max_pages:
        return 0

    headers = {"Content-Type": "application/json", "Accept": "application/json"}
    token = os.environ.get("ANILIST_TOKEN", "").strip()
    if token:
        headers["Authorization"] = f"Bearer {token}"

    imported = 0
    for page in range(start_page, max_pages + 1):
        resp = request_with_backoff(
            session,
            "POST",
            "https://graphql.anilist.co",
            headers=headers,
            json={"query": ANILIST_QUERY, "variables": {"page": page, "perPage": 50}},
        )
        if resp is None or not resp.ok:
            break
        payload = resp.json() or {}
        page_obj = (payload.get("data") or {}).get("Page") or {}
        media_list = page_obj.get("media") or []
        if not media_list:
            break

        with conn:
            for media in media_list:
                al_id = parse_positive_int(media.get("id"))
                if al_id is None:
                    continue
                mal_id = parse_positive_int(media.get("idMal"))
                t = media.get("title") or {}
                t_en = (t.get("english") or "").strip() or None
                t_ro = (t.get("romaji") or "").strip() or None
                t_na = (t.get("native") or "").strip() or None
                t_canon = t_en or t_ro or t_na or f"AL_{al_id}"
                synonyms = [s.strip() for s in (media.get("synonyms") or []) if isinstance(s, str) and s.strip()]

                upsert_crosswalk_record(
                    conn,
                    anilist_id=al_id,
                    mal_id=mal_id,
                    mu_id=None,
                    kitsu_id=None,
                    md_uuid=None,
                    title_canonical=t_canon,
                    title_english=t_en,
                    title_romaji=t_ro,
                    title_native=t_na,
                    aliases=synonyms,
                )
                imported += 1

        checkpoint["anilist_page"] = page + 1
        save_checkpoint(checkpoint_path, checkpoint)
        has_next = bool((page_obj.get("pageInfo") or {}).get("hasNextPage"))
        if not has_next:
            break
        time.sleep(0.75)

    return imported


# --- Stage 3: MangaUpdates / Baka-Updates API v1 Enricher ---

def enrich_mangaupdates(
    conn: sqlite3.Connection,
    session: Any,
    max_enrich: int,
    checkpoint: dict[str, Any],
    checkpoint_path: Path,
) -> int:
    if max_enrich <= 0:
        return 0
    done_so_far = int(checkpoint.get("mu_done", 0))
    remaining = max(0, max_enrich - done_so_far)
    if remaining <= 0:
        return 0

    headers = {
        "User-Agent": "NemuriCrosswalkBuilder/2.0",
        "Accept": "application/json",
        "Content-Type": "application/json",
    }
    enriched = 0

    # Phase 3A: Direct /v1/series/{id} fetch for linked MU rows needing associated aliases
    linked_rows = conn.execute(
        """
        SELECT * FROM dim_master_crosswalk
        WHERE mangaupdates_id IS NOT NULL AND mangaupdates_id != ''
        ORDER BY updated_at ASC
        LIMIT ?
        """,
        (remaining,),
    ).fetchall()

    for row in linked_rows:
        mu_id = parse_mangaupdates_id(row["mangaupdates_id"])
        if not mu_id or not mu_id.isdigit():
            continue
        resp = request_with_backoff(
            session,
            "GET",
            f"https://api.mangaupdates.com/v1/series/{mu_id}",
            headers=headers,
        )
        if resp is None:
            continue
        if resp.status_code == 404:
            continue
        if not resp.ok:
            break
        data = resp.json() or {}
        assoc = [
            (item.get("title") or "").strip()
            for item in (data.get("associated") or [])
            if isinstance(item, dict) and (item.get("title") or "").strip()
        ]
        primary_title = (data.get("title") or "").strip()
        if primary_title:
            assoc.insert(0, primary_title)
        if assoc:
            new_fts = build_searchable_aliases(assoc, existing_fts=row["normalized_aliases_fts"] or "")
            with conn:
                conn.execute(
                    """
                    UPDATE dim_master_crosswalk
                    SET mangaupdates_id = ?,
                        normalized_aliases_fts = ?,
                        updated_at = ?
                    WHERE master_work_id = ?
                    """,
                    (mu_id, new_fts, int(time.time() * 1000), row["master_work_id"]),
                )
            enriched += 1
        checkpoint["mu_done"] = int(checkpoint.get("mu_done", 0)) + 1
        save_checkpoint(checkpoint_path, checkpoint)
        time.sleep(0.4)

    # Phase 3B: High-priority unlinked rows via POST /v1/series/search
    leftover = max(0, max_enrich - int(checkpoint.get("mu_done", 0)))
    if leftover > 0:
        unlinked_rows = conn.execute(
            """
            SELECT * FROM dim_master_crosswalk
            WHERE (mangaupdates_id IS NULL OR mangaupdates_id = '')
              AND anilist_id IS NOT NULL
            ORDER BY master_work_id ASC
            LIMIT ?
            """,
            (leftover,),
        ).fetchall()

        for row in unlinked_rows:
            query_title = row["title_english"] or row["title_canonical"] or row["title_romaji"]
            if not query_title:
                continue
            resp = request_with_backoff(
                session,
                "POST",
                "https://api.mangaupdates.com/v1/series/search",
                headers=headers,
                json={"search": query_title, "perpage": 5},
            )
            if resp is None or not resp.ok:
                break
            results = (resp.json() or {}).get("results") or []
            target_slug = row["title_slug"]
            matched_series: dict[str, Any] | None = None
            for res_item in results:
                record = res_item.get("record") or {}
                hit_title = (res_item.get("hit_title") or record.get("title") or "").strip()
                if normalize_title_slug(hit_title) == target_slug:
                    matched_series = record
                    break
            if matched_series:
                mu_num = parse_mangaupdates_id(matched_series.get("series_id"))
                assoc = [
                    (item.get("title") or "").strip()
                    for item in (matched_series.get("associated") or [])
                    if isinstance(item, dict) and (item.get("title") or "").strip()
                ]
                main_t = (matched_series.get("title") or "").strip()
                if main_t:
                    assoc.append(main_t)
                new_fts = build_searchable_aliases(assoc, existing_fts=row["normalized_aliases_fts"] or "")
                with conn:
                    conn.execute(
                        """
                        UPDATE dim_master_crosswalk
                        SET mangaupdates_id = COALESCE(mangaupdates_id, ?),
                            normalized_aliases_fts = ?,
                            updated_at = ?
                        WHERE master_work_id = ?
                        """,
                        (mu_num, new_fts, int(time.time() * 1000), row["master_work_id"]),
                    )
                enriched += 1
            checkpoint["mu_done"] = int(checkpoint.get("mu_done", 0)) + 1
            save_checkpoint(checkpoint_path, checkpoint)
            time.sleep(0.4)

    return enriched


def rebuild_fts_and_vacuum(db_path: Path) -> None:
    conn = sqlite3.connect(str(db_path))
    try:
        conn.execute("DELETE FROM dim_master_crosswalk_fts;")
        conn.execute(
            """
            INSERT INTO dim_master_crosswalk_fts(master_work_id, normalized_aliases_fts)
            SELECT master_work_id, normalized_aliases_fts
            FROM dim_master_crosswalk
            WHERE normalized_aliases_fts != '';
            """
        )
        conn.execute("INSERT INTO dim_master_crosswalk_fts(dim_master_crosswalk_fts) VALUES('rebuild');")
        conn.commit()
        conn.execute("PRAGMA journal_mode = DELETE;")
        conn.execute("VACUUM;")
        conn.commit()
    finally:
        conn.close()


def compress_gzip(src_db: Path, dst_gz: Path) -> None:
    tmp_gz = dst_gz.with_suffix(".gz.tmp")
    with src_db.open("rb") as f_in, gzip.open(tmp_gz, "wb", compresslevel=9) as f_out:
        shutil.copyfileobj(f_in, f_out, length=65536)
    tmp_gz.replace(dst_gz)


def verify_snapshot_smoke(db_path: Path, gz_path: Path, require_nonempty: bool) -> int:
    conn = sqlite3.connect(str(db_path))
    try:
        cols = [r[1] for r in conn.execute("PRAGMA table_info(dim_master_crosswalk);").fetchall()]
        if tuple(cols) != DIM_MASTER_COLUMNS:
            raise AssertionError(f"Schema column mismatch: {cols} != {list(DIM_MASTER_COLUMNS)}")
        tables = {
            r[0]
            for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table';").fetchall()
        }
        if "dim_master_crosswalk" not in tables or "dim_master_crosswalk_fts" not in tables:
            raise AssertionError(f"Missing expected crosswalk tables: {tables}")
        row_count = int(conn.execute("SELECT COUNT(*) FROM dim_master_crosswalk;").fetchone()[0])
        if require_nonempty and row_count <= 0:
            raise AssertionError("Crosswalk snapshot row count is 0")
        fts_hits = conn.execute(
            "SELECT master_work_id FROM dim_master_crosswalk_fts WHERE dim_master_crosswalk_fts MATCH 'a*' LIMIT 1;"
        ).fetchall()
        _ = fts_hits
    finally:
        conn.close()

    with gz_path.open("rb") as f:
        magic = f.read(2)
        if magic != b"\x1f\x8b":
            raise AssertionError(f"Invalid gzip header in {gz_path}: {magic!r}")
    return row_count


def run_offline_smoke_test(db_path: Path, gz_path: Path) -> None:
    conn = sqlite3.connect(str(db_path))
    conn.row_factory = sqlite3.Row
    try:
        init_db(conn)
        with conn:
            upsert_crosswalk_record(
                conn,
                anilist_id=105398,
                mal_id=121496,
                mu_id=parse_mangaupdates_id("s3518546848"),
                kitsu_id=41720,
                md_uuid="32d76d19-8a05-4db0-9fc2-e0b0648fe9d0",
                title_canonical="[Official] Solo Leveling (Colored)",
                title_english="Solo Leveling",
                title_romaji="Ore dake Level Up na Ken",
                title_native="나 혼자만 레벨업",
                aliases=["Na Honjaman Lebel-eob", "I Alone Level-Up"],
            )
    finally:
        conn.close()

    rebuild_fts_and_vacuum(db_path)
    compress_gzip(db_path, gz_path)
    count = verify_snapshot_smoke(db_path, gz_path, require_nonempty=True)

    # Verify normalized slug parity + FTS4 match
    assert normalize_title_slug("[Official] Solo Leveling (Colored)") == "sololeveling"
    assert parse_mangaupdates_id("12345") == "12345"
    assert parse_mangaupdates_id("2v") == str(int("2v", 36))
    conn = sqlite3.connect(str(db_path))
    try:
        slug_val = conn.execute("SELECT title_slug FROM dim_master_crosswalk LIMIT 1;").fetchone()[0]
        assert slug_val == "sololeveling", slug_val
        fts_hits = conn.execute(
            "SELECT master_work_id FROM dim_master_crosswalk_fts WHERE dim_master_crosswalk_fts MATCH 'sololeveling*';"
        ).fetchall()
        assert len(fts_hits) == 1
    finally:
        conn.close()
    print(f"Offline smoke test PASSED (rows={count}, db={db_path}, gz={gz_path})")


def main() -> None:
    parser = argparse.ArgumentParser(description="Build Nemuri 3-Source Master Crosswalk SQLite Snapshot")
    parser.add_argument("--max-mangadex-pages", type=int, default=100, help="MangaDex pages of 100 (default 100 = 10k)")
    parser.add_argument("--max-anilist-pages", type=int, default=200, help="AniList pages of 50 (default 200 = 10k)")
    parser.add_argument("--max-mu-enrich", type=int, default=500, help="MangaUpdates series enrichment budget")
    parser.add_argument("--db-out", default="crosswalk_snapshot.db", help="Output SQLite .db path")
    parser.add_argument("--gz-out", default="", help="Output gzip .db.gz path (defaults to <db-out>.gz)")
    parser.add_argument("--checkpoint-file", default="", help="Optional JSON checkpoint file path")
    parser.add_argument("--smoke-test-only", action="store_true", help="Run offline schema/FTS4/gzip smoke test only")
    args = parser.parse_args()

    db_path = Path(args.db_out).resolve()
    db_path.parent.mkdir(parents=True, exist_ok=True)
    gz_path = Path(args.gz_out).resolve() if args.gz_out else Path(f"{db_path}.gz")
    checkpoint_path = Path(args.checkpoint_file).resolve() if args.checkpoint_file else Path(f"{db_path}.checkpoint.json")

    if args.smoke_test_only:
        run_offline_smoke_test(db_path, gz_path)
        return

    if requests is None:
        print("ERROR: 'requests' is required. Install with: pip install -r requirements.txt", file=sys.stderr)
        sys.exit(1)

    conn = sqlite3.connect(str(db_path))
    conn.row_factory = sqlite3.Row
    checkpoint = load_checkpoint(checkpoint_path)
    try:
        init_db(conn)
        with requests.Session() as session:
            md_count = harvest_mangadex(conn, session, args.max_mangadex_pages, checkpoint, checkpoint_path)
            al_count = harvest_anilist(conn, session, args.max_anilist_pages, checkpoint, checkpoint_path)
            mu_count = enrich_mangaupdates(conn, session, args.max_mu_enrich, checkpoint, checkpoint_path)
    finally:
        conn.close()

    rebuild_fts_and_vacuum(db_path)
    compress_gzip(db_path, gz_path)
    total_rows = verify_snapshot_smoke(db_path, gz_path, require_nonempty=True)
    if checkpoint_path.is_file():
        checkpoint_path.unlink()

    print(
        f"Crosswalk build complete: total_rows={total_rows} "
        f"(md={md_count}, al={al_count}, mu={mu_count}), "
        f"db_bytes={db_path.stat().st_size}, gz_bytes={gz_path.stat().st_size}"
    )


if __name__ == "__main__":
    main()
