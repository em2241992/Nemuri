# Nemuri Release Readiness & Cutover Guide

This document outlines the current CI/build setup and remaining steps required to graduate Nemuri from beta builds to signed production releases (`org.nemuri.app`).

---

## 1. Current Build & CI Configuration
- **APK Build Workflow**: `.github/workflows/build-apks.yml` builds `:app:assembleGithubRelease` and `:app:assembleGithubDebug` (defaulting to `arm64-v8a` ABI split; pass `-PallAbis` for universal/multi-ABI builds).
- **CI Verification Workflow**: `.github/workflows/ci-verify.yml` runs KSP Room schema export check, all unit tests (`:engine` github/fdroid + `:app` github), and full `:app:assembleFdroidRelease` with R8 minification & CMake caching.
- **Package IDs**:
  - `debug`: `org.nemuri.app.debug`
  - `preview`: `org.nemuri.app.preview`
  - `release`: `org.nemuri.app`
- **Versioning**: Tagged builds (`refs/tags/v*`) use the tag version; untagged CI builds use `0.2.${GITHUB_RUN_NUMBER}-beta` and `versionCode = GITHUB_RUN_NUMBER`.
- **Signing**: Falls back to `app/debug.keystore` until `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` secrets are configured.

---

## 2. R8 / ProGuard Minification Readiness (`release` & `preview`)
`app/build.gradle` enables `minifyEnabled = true` and `shrinkResources = true` for `release` and `preview`. `:engine` ships consumer ProGuard rules, and `app/proguard-rules.pro` keeps:
1. JNI native methods & `JxlDecoder`
2. Gemini Nano / ML Kit GenAI & OCR (`com.google.mlkit.**`, `com.google.android.aicore.**`)
3. LiteRT-LM (`com.google.ai.edge.**`)
4. ONNX Runtime Android (`ai.onnxruntime.**`)
5. Qualcomm QNN / TFLite delegates (`com.qualcomm.**`, `org.tensorflow.lite.**`)
6. QuickJS (`app.cash.quickjs.**`)
7. Crash handler, diagnostics, crosswalk, and `@kotlinx.serialization.Serializable` models

Automated contract checks live in `app/src/test/kotlin/org/nemuri/app/ReleaseQaContractTest.kt` and `app/src/test/kotlin/org/nemuri/app/BackupRulesContractTest.kt`.

---

## 3. Release Signing Keystore Setup
Before publishing a v1.0 release, configure these GitHub Repository Secrets so the signing certificate remains permanent across updates:

1. Generate a release keystore locally (keep an offline backup in a password manager):
   ```bash
   keytool -genkeypair -v -keystore nemuri-release.jks -alias nemuri \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Base64-encode it:
   - Linux/macOS: `base64 -w 0 nemuri-release.jks`
   - PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("nemuri-release.jks"))`
3. Add GitHub Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
4. Verify the signed APK with `apksigner verify --print-certs <apk>` and confirm **Enhance Hub → Care → Pre-Release QA Self-Check** reports a release key (not `Android Debug`).

---

## 4. Backup & Safety Vault Rules
- `app/src/main/res/xml/backup_rules.xml` and `data_extraction_rules.xml` exclude bulky/transient directories (`db_safety_backups`, `ai_models`, `upscale_models`, `cover_vault`, `logs`, `manga`, `backups`, `exts`, `where_was_i_cache.json`, `download_queue.json`) so Android Auto Backup stays lean.
- Pre-compact safety snapshots saved under `filesDir/db_safety_backups/nemuri-precompact-*.bk.zip` are managed in **Settings → Backup & Restore → Pre-Compact Safety Vault** (Restore, Export, Delete).

---

## 5. On-Device QA Sign-Off
Run the checklist in [RELEASE_QA_CHECKLIST.md](RELEASE_QA_CHECKLIST.md) on a minified `githubRelease` APK before merging to `main` and tagging `v1.0.0`.
