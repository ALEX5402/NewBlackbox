# Stability foundation: evidence and remaining work

Baseline: `89b59836c66f173756a4ae258cf379a957649820` on `main`. Implementation branch: `codex/stability-foundation`. Inspection found no repository AGENTS.md. Existing licenses and internal package/JNI names were retained.

## Implementation

| Area | Demonstrated defect | Change and limits |
| --- | --- | --- |
| Guest binding | Unbounded posted-task wait; success marker set before Application creation/onCreate; failed guest replaced by empty/fallback Application | One terminal startup state machine per OS process, shared concurrent waiters, 30-second wait/watchdog, original causes retained, success only after providers/onCreate/hook verification. Partial initialization terminates its process; a fresh process is required. A slow valid app can hit this limit, so investigate its recorded stage before adjusting policy. |
| Hook installation | Registration counted as installation; null targets silently skipped | Registered/skipped/injected/verified/failed status, exact target identity checks for critical hooks, no retry wrapping an existing proxy around itself. Noncritical injection is not claimed as runtime verification. |
| Process bookkeeping | User-qualified map key removed using app ID; nullable process enumeration/response; blocking Binder calls under process lock; stale death callbacks | Explicit virtual UID for registry, existing guest app-ID contract preserved, identity-based reservation/removal, initialization outside lock, bounded completion, PID returned by provider, causes retained. Timed-out Binder workers keep their slot reserved until they return; late responses cannot overwrite a replacement. Stop waits for Binder death before recycling known live clients. |
| WebView | Three unused interface proxies could not intercept constructors/static calls; undocumented properties and unsafe settings | Removed inert implementations. Documented suffix API runs before guest class/context/provider initialization and keeps `user:package:process` storage identity. System provider is reported, guest TLS/settings are preserved. API <28 suffix isolation is unavailable. |
| Outgoing activities | Unresolved virtual-owned explicit intent could start the installed real app | Reject unresolved explicit virtual targets. Legitimate external intents retain system routing. Mixed virtual/external activity stacks fail explicitly instead of leaking virtual targets. |
| Incoming callbacks | PendingIntent shadow lost filter identity/user routing; sender hook returned without sending; modern ActivityThread signature missed | Stable creator/user/filter identity; non-exported main-process relay; saved virtual user used after process death; real sender call; exact supported callback method probing. Immutable single-activity callback is exercised by the fixture. Mutable fill-ins and multi-activity semantics remain unverified. |
| Android boundaries | Tiramisu treated as API32 and U as API33 | Correct API33/API34 release boundaries, including previews. Receiver export flags are preserved; the framework applies the host target policy. LaunchActivityItem/API-specific paths still require runtime checks. |
| Native initialization | Uninitialized JNIEnv pointer, ignored JNI registration result, unchecked lookup failures, byte sizes used as pointer-array lengths, retained local class ref | Initialize/check JNIEnv, respect registration failures, retain pending Java lookup exceptions, bound ART scans by element width and reject unknown layout, keep a global method-helper class ref. Private ART layout/flags still require OS/OEM evidence; this is not proof of modern ART support. |
| Diagnostics | Original causes lost or startup failures swallowed; auth intents logged; keyword-based crash suppression and automatic raw-log upload | Structured stage/package/user/process events, cause-class/stack/suppressed chain logging with arbitrary messages omitted, URL/credential redaction, native-load failures, distinct uncaught-crash/timeout/observed-death events. Removed automatic uploads/default destination and keyword-based fatal-crash suppression. Stopped installing stack-filter/native-recovery/crash-monitor handlers that discarded the original Android handler or swallowed failures. Explicitly configured exports collect only redacted diagnostic tags; the bundled app hides the inactive upload control. Android/third-party logs need separate review. |
| Build | Stale JDK/SDK instructions, unsupported old Kotlin/AGP combination, Telegram-only distribution | JDK21, wrapper8.14.5 checksum, AGP8.13.2/Kotlin2.3.10, SDK35/NDK29 pinned, debug CI/artifacts without messaging, AetherBox user-visible names. |

## Validation ledger

The unchanged baseline was attempted first and failed during configuration because no Android SDK was installed. The machine had JDK25; JDK21 and pinned Android components were then installed locally under the workspace. A first changed build compiled core Java, then encountered a Windows Gradle cache-directory rename `AccessDeniedException`. It was retried with filesystem watching disabled and one worker. Final build/native results are recorded in [VERIFICATION.md](VERIFICATION.md).

Five plain-JVM suites run production helper code: startup concurrent waiter release/original failure/timeout/no late success; user-qualified process identity/death/replacement/slot separation and attachment failure; redaction/API boundaries; stable WebView/PendingIntent identities; modern/historical new-intent dispatch and exception preservation. Five Gradle/JUnit tests (three proxy tests and two crash-reporting policy tests) cover null targets, target replacement/reinjection, original exception propagation, and invalid non-interface targets. These do not substitute for Binder/ART/WebView/device execution.

The diagnostic guest includes normal and intentional attach-failure flavors, one-shot onCreate failure, a provider that touches WebView before Application.onCreate, two processes, persistent instance/lifecycle markers, local redirect/cookie/storage fixture, and an external immutable callback fixture. The host instrumentation test requests 20 cold launches and 20 resume cycles, requiring fresh markers and correct PID/counter/instance behavior. Runtime targets are not recorded as passes unless executed.

## Compatibility matrix

| Target | Source inspection | Build checks | Emulator | Physical device | Status |
| --- | --- | --- | --- | --- | --- |
| Host compileSdk35 / targetSdk28 | Preserved; distinct from guest SDK | See final verification report | Not run | Not run | Build policy only |
| Android14 / API34, ARM64 | API boundaries and callback signatures checked; private framework/ART hooks remain | APK compilation cannot validate OS | Not run | Not run | Unverified |
| Android15 / API35, ARM64 4KB | Callback contract checked; native loading/permissions/background behavior need tests | Actual APK native report supplied | Not run | Not run | Unverified |
| Android15+ ARM64 16KB | Bounded ART scan; linker flags present | Inspect each ELF and ZIP entry; report any dependency failure | Not run | Not run | Unverified even if alignment passes |
| Android16 / API36 and newer | No full framework/ART audit | compileSdk35 does not verify API36 runtime | Not run | Not run | Unverified |
| Samsung SM-S918W, stock One UI | Target identified by user | ARM64 APK intended for testing | N/A | No adb device attached | Actual API/One UI/ABI/page size/provider pending |
| ARMv7 | Existing build retained | See APK report | Not run | Not run | Unverified |
| x86 / x86_64 | Not included in native build | No host APK ABI supplied | Not run | N/A | Unavailable in current build |
| API21–27 | Manifest min21, native APP_PLATFORM24; no WebView suffix below28 | No compatibility claim | Not run | Not run | Minimum-policy discrepancy remains |
| Mobile Legends / Moonton / Facebook | Reported symptoms only; provider restrictions not bypassed | No real-app runtime evidence | Not run | App versions not supplied/tested | Unresolved |

## Next milestone

1. Execute the [device path](DEVICE_TESTING.md) on the SM-S918W and record actual OS, One UI, page size, ABI and WebView provider/version. Capture all 20/20 cycles, failures/relaunch, two users/processes, persistence, and callbacks. Classify native crashes, Java crashes, ANRs and OS termination separately.
2. Exercise representative real applications with versions recorded. For Moonton, collect credential-free request method/redirect/status and provider/storage/network evidence before changing behavior. For Facebook, identify the provider's redirect contract, original-app resolution, package/signature expectations and supported relay path.
3. Validate every bundled native dependency on 16KB ARM64. Rebuild incompatible dependencies from attributed source if any fail inspection. Audit Dobby/xDL/ART flag assumptions on each OS version; do not infer runtime support from ELF alignment.
4. Audit remaining broad host initialization exception swallowing, optional/no-op service hooks, manifest permission duplication/package visibility, background launches, service/receiver lifecycle, pending-intent mutable fill-ins/back stacks, and lock ordering in activity/service managers. The process service no longer holds its own registry lock during attachment, but callers' locks require a separate audit.
5. Reconcile minimum SDK policy with native API24 and API28 WebView isolation after deciding supported older-device scope. Raising targetSdk requires its own behavior/permission regression work.

References: [WebView suffix contract](https://developer.android.com/reference/android/webkit/WebView#setDataDirectorySuffix(java.lang.String)), [16KB native packaging](https://developer.android.com/guide/practices/page-sizes), [Android13 IActivityManager](https://android.googlesource.com/platform/frameworks/base/+/android-13.0.0_r1/core/java/android/app/IActivityManager.aidl). Callback/framework references and fixture constraints are in the diagnostic README.
