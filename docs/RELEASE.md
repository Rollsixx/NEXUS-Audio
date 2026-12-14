# Owner release guide

## Verify first

Run the Android APK workflow and confirm both build and integration jobs passed on the exact commit intended for release. Download debug APK for testing and unsigned release packages for inspection. The CI emulator smoke test signs a temporary copy of the optimized APK with its disposable debug certificate solely to launch it; that copy is not distributed.

Perform physical-device acceptance using a locally signed optimized APK before approving production. Verify playback (foreground/background/lock screen/Bluetooth), permissions, queue, lyrics, metadata, DSP/EQ/FIR/USB if available, Studio, analytics, migration/restore/reset, 30-minute stability and performance counters, TalkBack and large text. Preserve original-audio safety copies externally before uninstalling.

## Create and protect your key

Generate your own durable release key once, in a secure directory outside the repository, with the JDK keytool. Use interactive password prompts rather than putting passwords in command history:

```sh
keytool -genkeypair -v -keystore nexus-release.jks -alias nexus -keyalg RSA -keysize 3072 -validity 10000
```

Keep encrypted backups of the key and passwords separately. Do not send these to chat or commit them. For self-distributed APKs, future updates require the same signing certificate. For Play distribution, follow Play App Signing requirements; different signing certificates can prevent cross-channel updates.

Set these environment variables locally (use your own secure shell/credential handling):
- NEXUS_KEYSTORE_PATH (absolute path)
- NEXUS_KEYSTORE_PASSWORD
- NEXUS_KEY_ALIAS
- NEXUS_KEY_PASSWORD

Build with `gradle --no-daemon assembleRelease bundleRelease`. Outputs: app/build/outputs/apk/release/app-release.apk and app/build/outputs/bundle/release/app-release.aab. Without all credentials, the build intentionally produces unsigned release packages. Never publish the debug APK as production.

## GitHub distribution

In repository Settings > Environments create a production environment; restrict deployments to main, require reviewer approval if your plan supports it. Set environment secrets NEXUS_KEYSTORE_BASE64 (base64 of the key file, not encryption), NEXUS_KEYSTORE_PASSWORD, NEXUS_KEY_ALIAS, NEXUS_KEY_PASSWORD. Keep the original key independently backed up. Do not paste secret values into issue comments or workflow inputs.

After the exact-commit Android APK run succeeds and physical acceptance is complete, manually run the Production release workflow from main, supplying the successful CI run ID and confirming device acceptance. It verifies the run's commit and conclusion, builds signed optimized APK/AAB, checks the APK signature and network permission, creates SHA256SUMS.txt, retains mapping.txt, and creates a **draft** GitHub release. Review signatures, checksums, release notes and artifacts before publishing it yourself. Do not run it with a disposable debug key.

For Google Play, upload the signed AAB through your own Play Console and satisfy applicable store requirements. No Play publication is implied.

Signing-key change from prior debug APK requires uninstall/reinstall; export supported backup data plus original-audio safety copies separately first. Do not delete the music itself. Cross-device URI remapping is not implemented.
