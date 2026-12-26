# Nemuri On-Device Release QA Checklist

Run this smoke-test pass on a **minified `githubRelease` APK** before tagging a production release.

---

## 1. Automated Pre-Flight (In-App)
- [ ] Open **Enhance → Care → Pre-Release QA Self-Check** and tap **Run QA Check**.
- [ ] Confirm **0 FAIL** items and review any **WARN** items (debug keystore is expected until release secrets are set).
- [ ] Tap **Copy** and archive the QA report if filing issues.

## 2. Database Upgrade & Safety Checks
- [ ] Upgrade over an existing populated library (`DB v44 → v45`) with zero crash and intact history/bookmarks.
- [ ] Confirm **Database Health & Compact** shows DB size, WAL size, reclaimable size, and **Free storage vs. Required**.
- [ ] If testing low storage (below required threshold): confirm button is **disabled** and red explanation banner is visible.
- [ ] Tap **Check Integrity & Compact DB**: confirm the warning dialog explains **app lock** and **permanent corruption risk** if closed mid-run.
- [ ] Confirm compaction displays the full-screen blocking lock overlay (`MainActivity`, `ReaderActivity`, `CloudFlareActivity`, `NemuriBrowserActivity`), ignores back/touch/volume keys, keeps the screen awake, and clears cleanly when finished.
- [ ] Confirm **Settings → Backup & Restore → Pre-Compact Safety Vault** lists the `.bk.zip` snapshot with working **Restore**, **Export**, and confirmed **Delete**.

## 3. Search, Aliases & Daily Reading
- [ ] **Cross-language smart search**: search Japanese/romaji/English variants (e.g. including `(Webcomic)` editions) and confirm matches appear.
- [ ] **Add-to-library alias capture**: add a title and confirm alternate titles save to the details **Alternative Titles** sheet.
- [ ] **Source Browse**: confirm primary results render without waiting on alias lookup.
- [ ] **History swipe-undo**: swipe to remove an entry, tap **Undo**, and confirm it stays restored.
- [ ] **Cover 2x Restore**: open a cover lightbox and confirm the button clearly toggles `2x Restore: ON (w×h)` ↔ `2x Restore: OFF (w×h)`.
- [ ] **Shaders & Bedtime Warm**: confirm Bedtime Warm starts off unless enabled, and toggling GPU Shaders off actually disables shaders and persists.

## 4. R8 / Native Runtime Sanity (`githubRelease`)
- [ ] Open a JXL page or cover (verifies `JxlDecoder` JNI keep rules).
- [ ] Open **Enhance → Upscaler** / **AI** and confirm ONNX/LiteRT/Gemini Nano/OCR status probes don't crash.
- [ ] Open an extension source & a Cloudflare browser check (`CloudFlareActivity` / `NemuriBrowserActivity`).
- [ ] Trigger a full `.bk.zip` export and selective restore.
- [ ] Verify no new crash report appears in **Care → Last Crash Diagnostic**.

## 5. Release Gate
- [ ] Persistent release keystore configured (`KEYSTORE_BASE64`, passwords, alias) — no `Android Debug` warning in QA Self-Check.
- [ ] `CI Verify & Room Schema Export` green (unit tests + `:app:assembleFdroidRelease`).
- [ ] `Build Nemuri APKs (arm64-v8a)` green and verified with `apksigner verify --print-certs`.
- [ ] PR merged cleanly to `main` and tagged `v1.0.0`.
