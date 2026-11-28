# Verification — 2026-11-28

Baseline: 89b59836c66f173756a4ae258cf379a957649820. Branch: codex/stability-foundation. This report concerns a debug test build, not a supported-device release.

## Executed successfully

- Full Gradle command: `gradlew.bat :Bcore:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :diagnostic:assembleDebug :auth-fixture:assembleDebug --stacktrace --console=plain --no-watch-fs --max-workers=1`. Final run: BUILD SUCCESSFUL, 207 tasks, 52 seconds (11 executed, 196 up-to-date). An earlier full pass built the artifacts from source, including both native ABIs.
- Five Gradle/JUnit tests passed: three proxy injection/exception tests and two crash-policy/default-reporting tests.
- Five standalone JVM suites passed: startup gate, process registry/attachment, diagnostics/API boundaries, WebView/PendingIntent identity (17 checks), and incoming intent dispatch (7 cases).
- Host ARM64, ARMv7, universal, instrumentation, normal/failing diagnostic, and external callback fixture APKs produced: seven APKs total.
- All seven APK signatures and zipalign checks passed. The host uses debug v1/v2 signing; no production signing or release publication occurred.
- Every packaged native library passed 16 KB ELF LOAD alignment and offset-congruence inspection. The ARM64 host contains libblackbox.so with three LOAD segments aligned to 16384 bytes, independently checked with NDK llvm-readelf. Native ZIP entries are compressed, so ZIP mmap alignment is not applicable; extraction remains required. This is packaging evidence only.
- Host manifest inspected: AetherBox label, application ID top.niunaijun.blackbox, version 4.0.0/400, compileSdk35, targetSdk28, minSdk21, ARM64 ABI. Normal diagnostic: dev.aetherbox.diagnostic, guest targetSdk35, minSdk28.
- Local synthetic HTTP fixture GET /start → 302 /page → 200 tested; no browser/WebView runtime was exercised.
- Python scripts compile, modified XML parses, CI YAML parses, and git diff whitespace check passes.

## Build environment and baseline

Windows, Temurin JDK21.0.13.1+2, wrapper8.14.5 (checksum pinned), AGP8.13.2, Kotlin2.3.10, SDK35/build-tools35.0.0, NDK29.0.13846066. The workspace used a short W: mapping for ndk-build.

The unchanged baseline build failed because the SDK was missing. The initial installed JDK25 was replaced for these builds by a workspace-local JDK21. The first changed build hit a Windows Gradle cache-directory rename AccessDeniedException. Disabling filesystem watching, restarting the task's daemon, and using one worker allowed the next build to proceed. A regression test then exposed a null-superclass interface-discovery defect; that defect was fixed and all final tests pass.

Existing nonfatal build warnings include duplicated manifest permissions, source deprecations/unchecked operations, annotation-processor Java8 support metadata with Java21 source, and Gradle APIs deprecated for Gradle9. They are not runtime-compatibility results.

## Not executed

No Android device/emulator was attached (`adb devices -l` returned no devices). Therefore none of the 20 cold-launch / 20 resume targets, physical-device failure/relaunch, two-user/process WebView storage, or external callback acceptance tests has been executed. The instrumentation APK is built, not runtime-passed.

Samsung SM-S918W actual Android/API, One UI, ABI, page size, provider/version remain to be collected. Android14/15/16+, real 4KB/16KB behavior, Mobile Legends/Moonton login, and Facebook authentication remain unverified. No real guest versions/outcomes are claimed. The GitHub Actions workflow was added and parsed locally; it has not run remotely.

Use [DEVICE_TESTING.md](DEVICE_TESTING.md) and the [diagnostic instructions](../diagnostic/README.md). The [stability report](STABILITY_FOUNDATION.md) explains source fixes, residual risks, and the next milestone. Delivered JSON reports contain APK SHA256 hashes, native segment details, and JUnit results. The source patch and archive identify the exact delivered revision separately.
