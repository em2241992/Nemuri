# Nemuri Master Crosswalk Builder

Standalone Python snapshot builder producing Room `v42`-compatible SQLite (`crosswalk_snapshot.db` & `crosswalk_snapshot.db.gz`) snapshots populated across three metadata bridges:

1. **MangaDex API v5** (`100/page`) — UUIDs + linked AniList (`al`), MyAnimeList (`mal`), MangaUpdates (`mu` numeric & base-36 legacy slugs), Kitsu (`kt`), primary titles, and multi-language `altTitles`.
2. **AniList GraphQL** (`50/page`, `type: MANGA`) — Canonical Romaji / English / Native titles, MAL links, and synonyms.
3. **MangaUpdates / Baka-Updates API v1** (`api.mangaupdates.com/v1`) — Enriches `associated` scanlation aliases for both linked series IDs and unlinked high-priority titles.

## Local Usage

```bash
pip install -r requirements.txt
python build_crosswalk.py \
  --max-mangadex-pages 100 \
  --max-anilist-pages 200 \
  --max-mu-enrich 500 \
  --db-out crosswalk_snapshot.db
```

Offline schema & FTS4 parity check:

```bash
python build_crosswalk.py --smoke-test-only --db-out /tmp/smoke_crosswalk.db
```

## Outputs

- `crosswalk_snapshot.db` — Single-file (`PRAGMA journal_mode=DELETE; VACUUM;`) Room v42 SQLite DB with `dim_master_crosswalk` and `dim_master_crosswalk_fts`.
- `crosswalk_snapshot.db.gz` — Level-9 gzip compressed snapshot ready for Nemuri `Enhance Hub -> Care -> Sync GitHub Snapshot`.
