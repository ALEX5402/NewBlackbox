#!/usr/bin/env python3
"""Collect allowlisted metadata and structured logs, never authentication traffic."""
import argparse, datetime, json, pathlib, re, subprocess
p = argparse.ArgumentParser()
p.add_argument('--adb', default='adb')
p.add_argument('--serial')
p.add_argument('--output', type=pathlib.Path, default=pathlib.Path('device-evidence'))
a = p.parse_args()
base = [a.adb] + (['-s', a.serial] if a.serial else [])
def run(*args):
    result = subprocess.run(base + list(args), capture_output=True, text=True,
                            encoding='utf-8', errors='replace', timeout=30)
    if result.returncode:
        raise RuntimeError('adb command failed: ' + ' '.join(args) + '; ' + result.stderr.strip())
    return result.stdout.strip()
def redact(text):
    text = re.sub(r'(?i)\b[a-z][a-z0-9+.-]*://[^\s<>]+', '[redacted-url]', text)
    return re.sub(r'(?i)(authorization|set-cookie|cookie|password|passwd|access_token|refresh_token|id_token|token|code|state|secret)\s*[:=]\s*[^\r\n]*', r'\1=[redacted]', text)
run('get-state')
metadata = {'captured_utc': datetime.datetime.now(datetime.timezone.utc).isoformat()}
for key in ['ro.product.manufacturer', 'ro.product.model', 'ro.product.device',
            'ro.build.version.release', 'ro.build.version.sdk', 'ro.build.version.oneui',
            'ro.product.cpu.abilist', 'ro.build.version.security_patch']:
    metadata[key] = run('shell', 'getprop', key)
metadata['page_size'] = run('shell', 'getconf', 'PAGE_SIZE')
webview = run('shell', 'dumpsys', 'webviewupdate')
metadata['webview'] = [line.strip() for line in webview.splitlines()
                       if 'Current WebView package' in line or 'Preferred WebView package' in line]
a.output.mkdir(parents=True, exist_ok=True)
(a.output / 'device.json').write_text(json.dumps(metadata, indent=2), encoding='utf-8')
logs = run('logcat', '-d', '-v', 'threadtime', 'AetherBoxStartup:I', 'AetherBoxGuest:I', '*:S')
(a.output / 'aetherbox-logcat.txt').write_text(redact(logs), encoding='utf-8')
# Descriptions/traces may contain arbitrary app data. Retain classification fields only.
exit_info = run('shell', 'dumpsys', 'activity', 'exit-info', 'top.niunaijun.blackbox')
fields = [line for line in exit_info.splitlines()
          if re.match(r'^\s*(timestamp|pid|process|processName|reason|status|importance|pss|rss)=', line)]
(a.output / 'process-exit-classification.txt').write_text(redact('\n'.join(fields)), encoding='utf-8')
print('Wrote structured evidence to', a.output)
