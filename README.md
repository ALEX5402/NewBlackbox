# AetherBox

AetherBox is a rootless Android application virtualization engine derived from NewBlackbox/BlackBox. This stability foundation focuses on guest startup, process bookkeeping, WebView storage, supported external callbacks, and diagnostics. A successful build is not runtime compatibility evidence.

## Build

Use **JDK 21**, Gradle **8.14.5** (the wrapper), Android Gradle Plugin **8.13.2**, Kotlin **2.3.10**, Android SDK **35**, build tools **35.0.0**, and NDK **29.0.13846066**. Android Java/Kotlin targets remain 21; the reflection/annotation-processor JVM libraries retain target 17 and build with JDK 21. The wrapper checksum is pinned.

```sh
git clone https://github.com/nullionn/AetherBox.git
cd AetherBox
# Set JAVA_HOME to JDK 21 and ANDROID_HOME to your SDK.
sdkmanager 'platforms;android-35' 'build-tools;35.0.0' 'ndk;29.0.13846066'
python tools/run_regression_tests.py
./gradlew :Bcore:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :diagnostic:assembleDebug :auth-fixture:assembleDebug --stacktrace --console=plain
```

On Windows use `gradlew.bat`. Use short paths without spaces for ndk-build; `subst W: <workspace-work-directory>` is one option. Set environment variables in the same terminal as Gradle. Do not commit local.properties or downloaded toolchains. Python 3 is needed only for test/evidence scripts.

Host APKs are under app/build/outputs/apk/debug/, named AetherBox_4.0.0_*.apk (ARM64, ARMv7, universal). Use ARM64 for the Samsung Galaxy S23 Ultra. Diagnostic normal/failing APKs and the external callback fixture build in their modules. Debug signing keys are local and are not production release keys.

The [debug validation workflow](.github/workflows/debug-build.yml) runs tests/builds and uploads downloadable APK artifacts. It needs no Telegram credentials and sends no messages. The former Telegram distribution workflow has been removed.

## Validation and limitations

- [Device testing and evidence collection](docs/DEVICE_TESTING.md)
- [Diagnostic guest and callback instructions](diagnostic/README.md)
- [Compatibility matrix and remaining work](docs/STABILITY_FOUNDATION.md)

Host compileSdk is 35, targetSdk remains 28, and manifest minSdk remains 21. The native makefile already requires API 24. These numbers describe compilation/packaging policy, not tested OS support. The native build contains ARM64 and ARMv7; x86/x86_64 host virtualization is not supplied. Android 14 and newer, including the primary Samsung device, require runtime checks. No universal application, Moonton login, or Facebook authentication compatibility is claimed.

Internal packages/JNI names and the existing WebView storage identity are retained. Generic external URI callbacks are constrained by Android real-package manifest/signing/app-link resolution; the diagnostic tests a supported PendingIntent callback contract.

## Attribution and license

Fork lineage: AetherBox to NewBlackbox/BlackBox (ALEX502). Upstream credits include VirtualApp, VirtualAPK, Dobby, xDL, BlackReflection, and FreeReflection. Source notices and bundled third-party attributions are retained.

Copyright 2022 BlackBox. Licensed under the Apache License, Version 2.0; see [LICENSE](LICENSE). The software is provided on an AS IS basis without warranties or conditions of any kind.

Build references: [AGP 8.13](https://developer.android.com/build/releases/agp-8-13-0-release-notes), [Kotlin/Gradle](https://kotlinlang.org/docs/gradle-configure-project.html), [Gradle Java](https://docs.gradle.org/current/userguide/compatibility.html).
