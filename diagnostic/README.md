# AetherBox diagnostic guest

This synthetic guest and `auth-fixture` exercise engine behavior without real credentials. They are test tools, not evidence of runtime compatibility. Minimum API 28, compile/guest target 35; the host keeps its separate target SDK.

## Build and install

From the repository with the toolchain in the main README:

```sh
./gradlew :diagnostic:assembleNormalDebug :diagnostic:assembleFailingDebug :auth-fixture:assembleDebug
adb install -r diagnostic/build/outputs/apk/normal/debug/AetherBox_Diagnostic_normalDebug.apk
adb install -r auth-fixture/build/outputs/apk/debug/AetherBox_AuthFixture_debug.apk
```

On Windows use `gradlew.bat`. Import `dev.aetherbox.diagnostic` into AetherBox user 0 and a second virtual user (for example 1). Install the external auth fixture only in Android; importing it would no longer test external routing. The original installed diagnostic copy is useful for detecting a callback that incorrectly escapes virtualization.

The `dev.aetherbox.diagnostic.failing` APK always throws in `Application.attachBaseContext`. Import it separately for deterministic failed-startup testing. Do not confuse it with the normal guest.

## Exercise the guest

- **Startup:** the `StartupProbeProvider` initializes `CookieManager` before `Application.onCreate`, checking that WebView storage was prepared early enough. A launch is ready only after `ACTIVITY_READY` and `RESUMED`; a window or a process PID alone is not success.
- **Cold launches:** use **Flush storage and stop guest process**, relaunch from the same AetherBox user, and record 20 ready/resumed launches with changed PIDs and the same displayed instance ID. Do not use `adb force-stop` on the real diagnostic package as a substitute for terminating its virtual process.
- **Background/resume:** press Home and return through recents 20 times. Verify increasing `RESUMED` counters, the same instance, and no crash/ANR. Rotation or activity recreation is a different test.
- **Failure/recovery:** press **Fail next Application.onCreate and stop process**. The next launch must fail, release engine waiters, and terminate that virtual process. The following launch must succeed with the original instance ID. The persisted marker is cleared immediately before the intentional exception, allowing exactly one failed launch. Separately test the always-failing flavor without looping forever.
- **Second process:** **Open second guest process** starts `:probe`. Its own process, WebView storage, and instance ID should remain stable over its relaunches and differ from the main guest process. It uses a separate preferences file because Android does not synchronize `SharedPreferences` across processes.
- **Routing boundary:** **Verify missing virtual activity stays virtual** must report rejection. **Open external HTTPS browser** must retain the normal external flow.

## WebView redirect and persistence

```sh
python tools/web_fixture.py
# in another terminal
adb reverse tcp:8765 tcp:8765
```

Press **Load local HTTP redirect + persistent storage**. The server must show `GET /start -> 302 /page` then `GET /page -> 200`. The WebView shows a storage ID, load count, and cookie. Repeat after process death; the ID and cookie must persist, and the load count must increase. Repeat in the second virtual user and `:probe`; each must have distinct storage. Keep both users alive to detect lock or cross-user collisions.

The fixture uses cleartext only on loopback. No guest-wide TLS bypass, certificate override, Safe Browsing change, or mixed-content override is used. JavaScript and DOM storage are enabled by this diagnostic guest as part of its own requirements. Debug variants allow WebView inspection through Chrome's `chrome://inspect` for navigation/request evidence. The fixture accepts no credentials and logs no query parameters, cookies, or request bodies.

## External callback and process death

Press **External auth-style callback**. The real `dev.aetherbox.authfixture` activity receives an immutable, one-shot `PendingIntent` created by the guest. Press **Return to initiating virtual instance** and require `CALLBACK_MATCH`, the original instance ID, and the original virtual user. Repeat with users 0 and 1, including leaving both flows outstanding. Repeat after killing the initiating virtual process while the fixture is foreground; the host relay must restart the correct virtual user and must not open the original installed diagnostic app.

The incoming live-activity path checks the real framework new-intent method contract. Android 14/15 take `ActivityClientRecord,List`; the old implementation checked only `IBinder,List` and could silently drop callbacks. Historical contracts remain probed explicitly, and missing contracts or guest exceptions retain a diagnostic failure.

The engine's relay uses stored virtual user identity and an opaque, stable key derived from `Intent.filterEquals` fields plus creator package/user. It no longer depends on a recyclable process slot. The relay and legacy pending-activity components are non-exported; only holders of a host-created PendingIntent may invoke them. The test rejects mismatched/replayed synthetic callback state and does not log it.

This tests providers that support an explicit PendingIntent callback contract. It does **not** implement arbitrary Facebook/Moonton URI interception. Android resolves a callback URI against real installed manifest filters; a virtual APK's filters are not registered with Android. A provider that insists on an original package, signing certificate, verified app link, or its own registered redirect cannot be made compatible just by redirecting every external intent. Those flows require provider-specific evidence and an authorized callback integration.

## Evidence and automated markers

```sh
adb logcat -v threadtime AetherBoxGuest:I AetherBoxStartup:D AndroidRuntime:E ActivityManager:I '*:S'
```

The marker file is `<virtual data>/files/aetherbox-diagnostic-main.properties` (or `-probe.properties`). It is written atomically with `stage`, `instance`, `creates`, `resumes`, `callbackMatches`, `pid`, and `uptime` (elapsed realtime). Host-side instrumentation can use `BEnvironment.getDataDir(package,user)` to read it. Require a fresh uptime and expected counter/PID changes; stale files are not successful launches. A ready marker is emitted after WebView construction, then updated on resume/callback. No auth nonce appears in the marker.

Record actual OS/API, One UI, ABI, page size, WebView provider/version, host commit/build, guest version, user and process, and observed crash/ANR/system termination separately. For `ERR_CACHE_MISS`, record whether the failing request was GET or POST, redirect history, response codes, storage failures, provider errors, and network conditions. A synthetic passing GET redirect does not prove that Moonton's login works.

## Source decisions

The removed `WebViewProxy`, `WebViewFactoryProxy`, and `IWebViewUpdateServiceProxy` had null injection targets, empty inject methods, no registration, and no callers. Java interface proxies cannot intercept WebView constructors or static APIs. Their fake provider returns and security-setting overrides were therefore removed, not activated. For example, the Android 15 `IWebViewUpdateService.getValidWebViewPackages` contract returns `WebViewProviderInfo[]`, whereas the dead proxy fabricated `PackageInfo[]`. No private provider interface is intercepted. Activity `PendingIntent` wrapping is restricted to virtual targets; external targets retain system resolution. Mixed virtual/external `startActivities` back stacks are rejected because splitting them would change semantics and forwarding them could open original apps. Mutable PendingIntent fill-in payloads and multi-activity PendingIntent back-stack behavior remain outside the validated callback fixture. `SocialMediaAppCrashPrevention` no longer claims to install a WebView constructor hook or sets undocumented `webview.*` properties.

`WebViewCompat.prepare` uses the documented API 28 suffix before guest context/class loading and retains the existing `user:package:process` format so existing cookies are not stranded. It reports late initialization as a real startup failure instead of silently sharing a directory. Provider identity comes from the system-selected `WebView.getCurrentWebViewPackage`, without replacing its contracts. API levels below 28 lack this suffix mechanism and remain unverified for WebView isolation.

References: [WebView data-directory API](https://developer.android.com/reference/android/webkit/WebView#setDataDirectorySuffix(java.lang.String)), [PendingIntent identity and mutability](https://developer.android.com/reference/android/app/PendingIntent), [Android deep-link routing](https://developer.android.com/training/app-links/create-deeplinks), [Android 15 WebView update-service AIDL](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android15-release/core/java/android/webkit/IWebViewUpdateService.aidl).
