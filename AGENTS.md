# Multi-AI Collaboration & Release Guidelines

This repository is maintained collaboratively by multiple AI coding agents and the repository owner. All contributors (human or AI) must follow these conventions to keep builds, versioning, and test APKs consistent.

## 1. Version Single Source of Truth

- `app/build.gradle.kts` (`versionCode` and `versionName`) is the single source of truth for the app version.
- Current development target: **`1.3.6`** (`versionCode = 22`).
- Bump `versionCode` (+1) and `versionName` (e.g., `1.3.6` -> `1.3.7`) when starting a new milestone or merging a feature/release PR into `main`.

## 2. APK Naming Convention (Automated by Gradle)

`app/build.gradle.kts` automatically names generated APKs:

- **Feature / Test Builds (default)**:
  `DiscSwitch-v<versionName>-<branch>-<shortSha>[-dirty].apk`
  Example: `DiscSwitch-v1.3.6-feat-sync-send-a1b2c3d.apk`
  This prevents test APKs built by different AIs or branches from overwriting each other.
- **Clean Milestone / Release Builds**:
  Pass `-PreleaseCleanName=true` to produce `DiscSwitch-v<versionName>.apk` (e.g., `DiscSwitch-v1.3.6.apk`).

## 3. Git Branch & PR Workflow

- Do **not** force-push or overwrite another contributor's work on `main`.
- Develop new features or fixes on dedicated branches (`feat/<short-name>` or `fix/<short-name>`), verify with unit tests and APK build, then open a PR to `main`.

## 4. Build & Test Verification

Before sharing a test APK or opening a PR, run:

```bash
gradle testDebugUnitTest assembleDebug --no-daemon
```

Generated debug APKs are located in `app/build/outputs/apk/debug/`.

## 5. GitHub Actions CI & Unified Signing

- `.github/workflows/build-apk.yml` automatically runs unit tests, builds the APK, and uploads it as the `DiscSwitch-APK` workflow artifact on every push/PR and manual `workflow_dispatch`.
- When `ANDROID_KEYSTORE_BASE64` (plus optional `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) is configured in GitHub Repository Secrets, CI signs every APK with the same keystore so builds from any AI/branch can update the app on-device without uninstalling.

