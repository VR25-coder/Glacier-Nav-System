# Build GLACIER NAV V0.5.8 in your existing GitHub repository

1. Extract this archive. Upload the `connect`, `shared`, `tests` folders and root `build.gradle`, `settings.gradle`, **`gradle.properties`**, `README.md`, `GITHUB_BUILD.md` into the ROOT of `VR25-coder/Glacier-Nav-System`. Replace corresponding files. `gradle.properties` enables AndroidX for MapLibre. The previous `dash` folder is not used; `settings.gradle` includes only `connect`.
2. Update the existing `.github/workflows/build-apks.yml` using the workflow included in the archive or the separately supplied YAML. GitHub web upload may omit `.github` because it is hidden. Do not add a competing workflow.
3. Commit to `main`. Open Actions > Build GLACIER APKs > Run workflow if a complete build was not triggered after the last upload.
4. The workflow uses Java 17, Gradle 8.9, AGP 8.7.3 and Android SDK 35, runs core unit checks, assembles `:connect:assembleDebug` and verifies the APK's debug signature. When successful, download the `GLACIER-APKs` artifact and extract the single `GLACIER_NAV.apk`.
5. Install the same APK on the Samsung and Redmi. Prefer installing over the existing APK with the same signing certificate. Uninstalling or clearing app data destroys your saved 10 × 10 km map; if a previous GitHub debug APK uses a different signing key, a normal update is not possible and you may need to download that map again after uninstall/reinstall. Keep a consistent signing key for future public updates.
6. Create release tag `v0.5.8` and mark it a pre-release only after verifying the APK on both phones. Do not represent untested functions as stable.

Android compilation has not run in the current environment. If the workflow fails, open the failed step's logs (especially `Compile unified APK`) and copy the first specific error. Core Java tests are not a substitute for actual APK compilation and physical device tests.

## Optional embedded Google Maps picker
1. In Google Cloud Console (https://console.cloud.google.com/), enable billing and Maps SDK for Android, then create an API key. Restrict the key to Maps SDK for Android and to Android app package `com.glacier.nav.unified` with the signing certificate SHA-1 (from the workflow Collect and verify APK log or `apksigner verify --print-certs`). Do not use an unrestricted key.
2. Configure a stable signing key as described by the existing workflow (`GLACIER_DEBUG_KEYSTORE`), otherwise new debug builds can have different certificate fingerprints. You may first build without the Maps key to get the fingerprint; do not rely on a transient fingerprint for later builds.
3. Repository Settings → Secrets and variables → Actions → New repository secret. Name: `GLACIER_MAPS_API_KEY`. Value: your restricted key. For local builds set the environment variable with the same name. Do not commit the key. A mobile Maps key is embedded in the APK, so restrictions are essential; GitHub secrets alone do not make it unextractable.
4. Run the build again. The picker uses the Maps SDK on the primary phone only and requires working Google Play services and internet. Without a key the original picker and the external Google Maps search / coordinate paste still work. Check Google Maps Platform terms and billing before release.

## Share & Ride test procedure
After a successful build, test an explicit Maps pin share and an actual shortened Google Maps share link. With the same signing certificate, verify the previous offline area survives the update. Start the dashboard, share a destination, verify route and corridor progress, wait for completion, then disable mobile internet while parked. Check cached roads remain visible and use Resume saved journey after stopping/restarting sharing. Test a rejected link, missing GPS, incomplete corridor and off-route behavior. Do not road-test until the stationary checks pass.

For 0.5.8, test saved-map preview without a GPS fix, then check the automatic transition to live navigation outdoors. The preview requires a valid saved cache on Admin and nearby roads enabled. The original cache filename and format are unchanged.
