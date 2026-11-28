#!/usr/bin/env python3
"""Run production Java state/identity helpers without an Android SDK or mock framework."""
import os, pathlib, shutil, subprocess, tempfile
root=pathlib.Path(__file__).resolve().parents[1]
base=root/'Bcore/src/main/java/top/niunaijun/blackbox'
sources=['app/StartupGate.java','core/system/ProcessRegistry.java','core/system/ProcessInitialization.java','utils/DiagnosticRedactor.java','utils/PendingIntentIdentity.java','utils/compat/AndroidVersion.java','utils/compat/WebViewIdentity.java','utils/compat/NewIntentDispatcher.java']
def jdk(tool):
    home=os.environ.get('JAVA_HOME')
    return str(pathlib.Path(home)/'bin'/tool) if home else tool
with tempfile.TemporaryDirectory(prefix='aetherbox-tests-') as out:
    subprocess.run([jdk('javac'),'--release','17','-encoding','UTF-8','-d',out]+[str(base/s) for s in sources]+[str(p) for p in (root/'tests/java').rglob('*.java')],check=True)
    for cls in ['app.StartupGateTest','core.system.ProcessRegistryTest','utils.DiagnosticTest']:
        subprocess.run([jdk('java'),'-ea','-cp',out,'top.niunaijun.blackbox.'+cls],check=True,timeout=15)
    subprocess.run([jdk('java'),'-ea','-cp',out,'WebViewAndPendingIdentityTest'],check=True,timeout=15)
    subprocess.run([jdk('java'),'-ea','-cp',out,'NewIntentDispatcherTest'],check=True,timeout=15)

# The callback suite also covers category ordering and delimiter ambiguity.
