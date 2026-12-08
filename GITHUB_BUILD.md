# Build GLACIER NAV V0.4.0 in your existing GitHub repository

1. Extract this archive. Upload the `connect`, `shared`, `tests` folders and root `build.gradle`, `settings.gradle`, **`gradle.properties`**, `README.md`, `GITHUB_BUILD.md` into the ROOT of `VR25-coder/Glacier-Nav-System`. Replace corresponding files. `gradle.properties` enables AndroidX for MapLibre. The previous `dash` folder is not used; `settings.gradle` includes only `connect`.
2. Update the existing `.github/workflows/build-apks.yml` using the workflow included in the archive or the separately supplied YAML. GitHub web upload may omit `.github` because it is hidden. Do not add a competing workflow.
3. Commit to `main`. Open Actions > Build GLACIER APKs > Run workflow if a complete build was not triggered after the last upload.
4. The workflow uses Java 17, Gradle 8.9, AGP 8.7.3 and Android SDK 35, runs core unit checks, assembles `:connect:assembleDebug` and verifies the APK's debug signature. When successful, download the `GLACIER-APKs` artifact and extract the single `GLACIER_NAV.apk`.
5. Install the same APK on the Samsung and Redmi. If a previous GitHub debug APK has a different signing key, back up any required settings and uninstall it before installing this version. Keep a consistent signing key for future public updates.
6. Create release tag `v0.4.0` and mark it a pre-release only after verifying the APK on both phones. Do not represent untested functions as stable.

Android compilation has not run in the current environment. If the workflow fails, open the failed step's logs (especially `Compile unified APK`) and copy the first specific error. Core Java tests are not a substitute for actual APK compilation and physical device tests.
