# Physical-device validation

Primary target: stock, unrooted Samsung Galaxy S23 Ultra SM-S918W. No device was connected during the implementation session. Every runtime target below is pending until actual evidence is recorded.

## Install and record the environment

Enable USB debugging, authorize the computer, unlock the device, and keep it awake. Use the generated ARM64 host APK. Paths assume a repository build.

```sh
adb devices -l
adb install -r app/build/outputs/apk/debug/AetherBox_4.0.0_arm64-v8a-debug.apk
adb install -r diagnostic/build/outputs/apk/normal/debug/AetherBox_Diagnostic_normalDebug.apk
adb install -r auth-fixture/build/outputs/apk/debug/AetherBox_AuthFixture_debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
python tools/collect_device_evidence.py --output device-evidence/before
```

If an existing installation has a different signing certificate, preserve needed virtual data before deciding to uninstall. Start AetherBox once and complete its permission/setup screens. Keep the external fixture outside virtualization.

The collector records model, OS/API, One UI property, ABI, page size, security patch, selected WebView provider/version, structured startup/guest logs, and allowlisted OS exit-classification fields. Also record the human-readable One UI version from Settings → About phone → Software information. Do not infer it from the model. Use `--serial` for multiple connected devices. Record the host commit/APK SHA256 and each real guest's package/version/target SDK.

## Automated cold-launch and resume target

```sh
adb shell am instrument -w -e class top.niunaijun.blackboxa.StabilitySmokeTest top.niunaijun.blackbox.test/androidx.test.runner.AndroidJUnitRunner
python tools/collect_device_evidence.py --output device-evidence/after
```

The test imports the normal diagnostic guest into virtual users 0 and 1, requests 20 cold launches, then 20 Home/resume cycles, then checks persistent instance separation. Atomic guest markers must have a fresh elapsed-realtime timestamp and changed launch/resume counters. Cold launches require changed PIDs; resume cycles require unchanged PID/activity-create count. A Binder return, accepted request, or stale marker is never counted as success. The test changes diagnostic installations/processes, without deleting users or clearing guest data. Keep the screen unlocked and inspect system dialogs if it fails.

The following remain separate interactive tests, using the [guest instructions](../diagnostic/README.md):

1. Fail one `Application.onCreate`, verify failure/termination, then relaunch successfully. Test the always-failing flavor's `attachBaseContext`. Confirm waiters release and fresh process reservation; do not endlessly retry.
2. Start main and `:probe` in both users; verify separate, persistent storage after process death.
3. Run `python tools/web_fixture.py` and `adb reverse tcp:8765 tcp:8765`. Verify 302/200 navigation, localStorage/cookie persistence, and user/process isolation.
4. Start callbacks for both users. Return to the correct instance, including after terminating its process. The original installed diagnostic copy must not receive the callback.
5. Verify unresolved explicit virtual activities are rejected and ordinary external browser launch still works.

## Log interpretation

```sh
adb logcat -v threadtime AetherBoxStartup:I AetherBoxGuest:I '*:S'
```

`stage=complete` means guest binding finished. `bind-failed:<stage>` retains the original failure in memory and logs class, stack and cause chain while omitting arbitrary exception messages. Attachment/bind timeouts are not proof of an Android ANR. `crash.uncaught` records an uncaught Java exception. `process.death.observed` means Binder death only; use Android's exit reason to distinguish crash, ANR, low-memory kill, or user/system stop. Native tombstones need separate collection and review.

Structured logs omit intents and redact URL/credential fields. System and third-party logs can still contain secrets; review them locally before sharing. Do not upload authentication HAR files, cookie stores, or credential-bearing URLs. Diagnose Moonton's `ERR_CACHE_MISS` using request method, redirect/status sequence, provider, storage errors and network state. A passing synthetic GET fixture does not establish the real login outcome.

## Native packaging

```sh
python tools/inspect_apk.py app/build/outputs/apk/debug/AetherBox_4.0.0_arm64-v8a-debug.apk
# Add --require-16k to fail on any included library/ZIP alignment defect.
```

The script checks every packaged ELF LOAD segment and uncompressed ZIP data offset. Compressed native entries are extracted during installation; ZIP alignment is marked not applicable. Passing inspection still requires actual 4 KB/16 KB runtime tests, especially for bundled native dependencies and ART hooks.
