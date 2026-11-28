#!/usr/bin/env python3
"""
Builds/updates nemuri_master_crosswalk.db matching Room v42 CrosswalkEntities schema:
- dim_master_crosswalk
- dim_master_crosswalk_fts (FTS4 content table)
"""
import argparse
import datetime as dt
import hashlib
import json
import os
import re
import sqlite3
import time
import httpx
import zstandard as zstd

NOISE_BRACKETS_RE = re.compile(
    r"(\[(?:official|colored|full\s*color|uncensored|decensored|promo|oneshot|webtoon|raw|eng|jp|kr|cn)[^\]]*\]"
    r"|\((?:official|colored|full\s*color|uncensored|decensored|promo|oneshot|webtoon|raw|season\s*\d+|part\s*\d+)[^\)]*\))",
    re.IGNORECASE,
)
NON_ALNUM_RE = re.compile(r"[^a-z0-9\u3040-\u30ff\u3400-\u4dbf\u4e00-\u9fff\uac00-\ud7af]+")


def to_clean_slug(raw: str) -> str:
    if not raw:
        return ""
    cleaned = NOISE_BRACKETS_RE.sub(" ", raw).lower().strip()
    return NON_ALNUM_RE.sub("", cleaned)


def init_db(conn: sqlite3.Connection) -> None:
    conn.executescript(
        """
        PRAGMA journal_mode = OFF;
        PRAGMA synchronous = OFF;
        PRAGMA page_size = 4096;

        CREATE TABLE IF NOT EXISTS dim_master_crosswalk (
            master_work_id TEXT NOT NULL PRIMARY KEY,
            anilist_id INTEGER,
            mal_id INTEGER,
            mangaupdates_id TEXT,
            kitsu_id TEXT,
            mangadex_uuid TEXT,
            title_canonical TEXT NOT NULL,
            title_english TEXT,
            title_romaji TEXT,
            title_native TEXT,
            normalized_aliases_fts TEXT NOT NULL,
            updated_at INTEGER NOT NULL
        );

        CREATE INDEX IF NOT EXISTS index_dim_master_crosswalk_anilist_id ON dim_master_crosswalk(anilist_id);
        CREATE INDEX IF NOT EXISTS index_dim_master_crosswalk_mal_id ON dim_master_crosswalk(mal_id);
        CREATE INDEX IF NOT EXISTS index_dim_master_crosswalk_mangadex_uuid ON dim_master_crosswalk(mangadex_uuid);

        CREATE VIRTUAL TABLE IF NOT EXISTS dim_master_crosswalk_fts USING fts4(
            content=`dim_master_crosswalk`,
            title_canonical,
            normalized_aliases_fts
        );
        """
    )


def upsert_record(
    conn: sqlite3.Connection,
    master_id: str,
    al_id: int | None,
    mal_id: int | None,
    mu_id: str | None,
    kt_id: str | None,
    md_uuid: str | None,
    t_canon: str,
    t_en: str | None,
    t_ro: str | None,
    t_na: str | None,
    raw_aliases: list[str],
) -> None:
    slugs = []
    seen = set()
    for candidate in [t_canon, t_en, t_ro, t_na, *raw_aliases]:
        if not candidate:
            continue
        slug = to_clean_slug(candidate)
        if len(slug) >= 2 and slug not in seen:
            seen.add(slug)
            slugs.append(slug)

    alias_str = " ".join(slugs)
    now_ms = int(time.time() * 1000)

    conn.execute(
        """
        INSERT INTO dim_master_crosswalk (
            master_work_id, anilist_id, mal_id, mangaupdates_id, kitsu_id, mangadex_uuid,
            title_canonical, title_english, title_romaji, title_native, normalized_aliases_fts, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(master_work_id) DO UPDATE SET
            anilist_id = COALESCE(excluded.anilist_id, dim_master_crosswalk.anilist_id),
            mal_id = COALESCE(excluded.mal_id, dim_master_crosswalk.mal_id),
            mangaupdates_id = COALESCE(excluded.mangaupdates_id, dim_master_crosswalk.mangaupdates_id),
            kitsu_id = COALESCE(excluded.kitsu_id, dim_master_crosswalk.kitsu_id),
            mangadex_uuid = COALESCE(excluded.mangadex_uuid, dim_master_crosswalk.mangadex_uuid),
            title_canonical = excluded.title_canonical,
            title_english = COALESCE(excluded.title_english, dim_master_crosswalk.title_english),
            title_romaji = COALESCE(excluded.title_romaji, dim_master_crosswalk.title_romaji),
            title_native = COALESCE(excluded.title_native, dim_master_crosswalk.title_native),
            normalized_aliases_fts = excluded.normalized_aliases_fts,
            updated_at = excluded.updated_at;
        """,
        (master_id, al_id, mal_id, mu_id, kt_id, md_uuid, t_canon, t_en, t_ro, t_na, alias_str, now_ms),
    )


ANILIST_QUERY = """
query ($page: Int, $perPage: Int) {
  Page(page: $page, perPage: $perPage) {
    pageInfo { hasNextPage }
    media(type: MANGA, sort: UPDATED_AT_DESC) {
      id
      idMal
      title { romaji english native }
      synonyms
    }
  }
}
"""


def fetch_anilist_pages(conn: sqlite3.Connection, max_pages: int) -> int:
    headers = {"Content-Type": "application/json", "Accept": "application/json"}
    token = os.environ.get("ANILIST_TOKEN", "").strip()
    if token:
        headers["Authorization"] = f"Bearer {token}"

    count = 0
    with httpx.Client(timeout=30.0, headers=headers) as client:
        for page in range(1, max_pages + 1):
            resp = client.post(
                "https://graphql.anilist.co",
                json={"query": ANILIST_QUERY, "variables": {"page": page, "perPage": 50}},
            )
            if resp.status_code == 429:
                time.sleep(15)
                continue
            resp.raise_for_status()
            data = resp.json().get("data", {}).get("Page", {})
            media_list = data.get("media") or []
            if not media_list:
                break

            with conn:
                for m in media_list:
                    al_id = m.get("id")
                    if not al_id:
                        continue
                    mal_id = m.get("idMal")
                    t = m.get("title") or {}
                    t_en = t.get("english")
                    t_ro = t.get("romaji")
                    t_na = t.get("native")
                    t_canon = t_en or t_ro or t_na or f"AL_{al_id}"
                    synonyms = m.get("synonyms") or []
                    upsert_record(
                        conn,
                        master_id=f"AL_{al_id}",
                        al_id=al_id,
                        mal_id=mal_id,
                        mu_id=None,
                        kt_id=None,
                        md_uuid=None,
                        t_canon=t_canon,
                        t_en=t_en,
                        t_ro=t_ro,
                        t_na=t_na,
                        raw_aliases=synonyms,
                    )
                    count += 1

            if not data.get("pageInfo", {}).get("hasNextPage"):
                break
            time.sleep(0.75)
    return count


def fetch_mangadex_delta(conn: sqlite3.Connection, days_back: int, max_batches: int) -> int:
    since = (dt.datetime.now(dt.timezone.utc) - dt.timedelta(days=days_back)).strftime("%Y-%m-%dT%H:%M:%S")
    count = 0
    with httpx.Client(timeout=30.0, headers={"User-Agent": "NemuriCrosswalkBuilder/1.0"}) as client:
        for batch_idx in range(max_batches):
            offset = batch_idx * 100
            resp = client.get(
                "https://api.mangadex.org/manga",
                params={"limit": 100, "offset": offset, "updatedAtSince": since, "order[updatedAt]": "desc"},
            )
            if resp.status_code != 200:
                break
            items = resp.json().get("data") or []
            if not items:
                break

            with conn:
                for item in items:
                    md_uuid = item.get("id")
                    attrs = item.get("attributes") or {}
                    titles = attrs.get("title") or {}
                    links = attrs.get("links") or {}
                    alt_list = attrs.get("altTitles") or []

                    al_raw = links.get("al")
                    al_id = int(al_raw) if al_raw and str(al_raw).isdigit() else None
                    mal_raw = links.get("mal")
                    mal_id = int(mal_raw) if mal_raw and str(mal_raw).isdigit() else None
                    mu_id = str(links.get("mu")) if links.get("mu") else None
                    kt_id = str(links.get("kt")) if links.get("kt") else None

                    t_en = titles.get("en")
                    t_ro = titles.get("ja-ro")
                    t_na = titles.get("ja") or titles.get("ko") or titles.get("zh")
                    all_alts = []
                    for alt_obj in alt_list:
                        for lang_code, val in alt_obj.items():
                            if val:
                                all_alts.append(val)
                                if not t_en and lang_code == "en":
                                    t_en = val
                                elif not t_ro and lang_code == "ja-ro":
                                    t_ro = val

                    t_canon = t_en or t_ro or next(iter(titles.values()), md_uuid)
                    master_id = f"AL_{al_id}" if al_id else f"MD_{md_uuid}"

                    upsert_record(
                        conn,
                        master_id=master_id,
                        al_id=al_id,
                        mal_id=mal_id,
                        mu_id=mu_id,
                        kt_id=kt_id,
                        md_uuid=md_uuid,
                        t_canon=t_canon,
                        t_en=t_en,
                        t_ro=t_ro,
                        t_na=t_na,
                        raw_aliases=all_alts,
                    )
                    count += 1
            if len(items) < 100:
                break
            time.sleep(0.35)
    return count


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--db", required=True)
    parser.add_argument("--out-zst", required=True)
    parser.add_argument("--out-meta", required=True)
    parser.add_argument("--mode", choices=["delta", "seed"], default="delta")
    args = parser.parse_args()

    conn = sqlite3.connect(args.db)
    init_db(conn)

    al_pages = 120 if args.mode == "seed" else 20
    md_days = 180 if args.mode == "seed" else 14
    md_batches = 60 if args.mode == "seed" else 15

    al_added = fetch_anilist_pages(conn, max_pages=al_pages)
    md_added = fetch_mangadex_delta(conn, days_back=md_days, max_batches=md_batches)

    # Rebuild FTS4 index & vacuum for minimal file size
    conn.execute("INSERT INTO dim_master_crosswalk_fts(dim_master_crosswalk_fts) VALUES('rebuild');")
    conn.commit()
    conn.execute("VACUUM;")
    total_rows = conn.execute("SELECT COUNT(*) FROM dim_master_crosswalk;").fetchone()[0]
    conn.close()

    cctx = zstd.ZstdCompressor(level=19)
    with open(args.db, "rb") as src, open(args.out_zst, "wb") as dst:
        cctx.copy_stream(src, dst)

    sha256 = hashlib.sha256(open(args.out_zst, "rb").read()).hexdigest()
    meta = {
        "version": dt.datetime.now(dt.timezone.utc).strftime("%Y.%m.%d"),
        "totalCanonicalWorks": total_rows,
        "anilistProcessed": al_added,
        "mangadexProcessed": md_added,
        "sha256": sha256,
        "sizeBytes": os.path.getsize(args.out_zst),
    }
    with open(args.out_meta, "w", encoding="utf-8") as f:
        json.dump(meta, f, indent=2)
    print(f"Built crosswalk DB: {total_rows} canonical works ({meta['sizeBytes'] / 1024:.1f} KB zst)")


if __name__ == "__main__":
    main()
