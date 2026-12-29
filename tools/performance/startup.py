"""Run only on a clean disposable emulator with the acceptance build installed."""
import math
import pathlib
import re
import subprocess
import sys
import time

CONTROL = sys.argv[1] == 'control'
PACKAGE = 'app.somyo.startupcontrol' if CONTROL else 'app.somyo.profilesAcceptance.dev'
TARGET = PACKAGE + ('/.MainActivity' if CONTROL else '/eu.kanade.tachiyomi.ui.main.MainActivity')
PROBE = '''
                // KMK -->
                (context as? MainActivity)?.let { activity ->
                    val view = activity.window.decorView
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        view.viewTreeObserver.registerFrameCommitCallback {
                            android.util.Log.i("SomyoStartup", "library-frame")
                        }
                        view.postInvalidateOnAnimation()
                    }
                }
                // KMK <--
'''


def instrument():
    path = pathlib.Path('app/src/main/java/eu/kanade/tachiyomi/ui/library/LibraryTab.kt')
    source = path.read_text()
    marker = '(context as? MainActivity)?.ready = true'
    assert source.count(marker) == 1 and PROBE not in source
    path.write_text(source.replace(marker, marker + PROBE))
    main = path.parent.parent / "main/MainActivity.kt"
    marker = "val isLaunch = savedInstanceState == null"
    assert main.read_text().count(marker) == 1
    main.write_text(main.read_text().replace(marker, '// KMK -->\n        android.util.Log.i("SomyoStartup", "activity")\n        // KMK <--\n        ' + marker))


def adb(*args, data=None):
    return subprocess.run(['adb', *args], input=data, text=True, capture_output=True,
                          check=True, timeout=90).stdout.strip()


def sample(cold):
    if cold:
        adb('shell', 'am', 'force-stop', PACKAGE)
    before = adb('shell', 'pidof ' + PACKAGE + ' || true')
    assert bool(before) != cold, (before, cold)
    adb('logcat', '-c')
    result = adb('shell', 'log -t SomyoStartup begin && am start -W -a android.intent.action.MAIN '
                 '-c android.intent.category.LAUNCHER -f 0x10008000 -n ' + TARGET)
    assert 'Status: ok' in result, result
    pid = adb('shell', 'pidof', PACKAGE)
    assert cold or before == pid, (before, pid, result)
    for _ in range(50):
        logs = adb('logcat', '-d', '-v', 'epoch', 'SomyoStartup:I', '*:S')
        marks = re.findall(r'^\s*(\d+\.\d+)\s+(\d+)\s+.*SomyoStartup\s*:\s*(begin|activity|library-frame)', logs, re.M)
        starts = [float(t) for t, _, m in marks if m == 'begin']
        ends = [float(t) for t, p, m in marks if p == pid and m == 'library-frame']
        activities = [float(t) for t, p, m in marks if p == pid and m == 'activity']
        if starts and ends and activities:
            assert starts[0] <= activities[0] <= ends[0]
            print('to activity ms', round(1000 * (activities[0] - starts[0])), end=' ')
            return round(1000 * (ends[0] - starts[0]))
        time.sleep(.1)
    raise RuntimeError((result, logs[-1200:]))


def measure():
    assert adb('shell', 'getprop', 'ro.kernel.qemu') == '1'
    assert adb('shell', 'run-as', PACKAGE, 'pwd').endswith('/' + PACKAGE)
    adb('shell', 'run-as', PACKAGE, 'mkdir', '-p', 'shared_prefs')
    prefs = '<map><boolean name="__APP_STATE_onboarding_complete" value="true"/></map>'
    adb('shell', 'run-as ' + PACKAGE + " sh -c 'cat > shared_prefs/" + PACKAGE + "_preferences.xml'", data=prefs)
    print('Warmup', sample(True), sample(False))
    times = {'cold': [], 'warm': []}
    for _ in range(20):
        for mode in times:
            times[mode].append(sample(mode == 'cold'))
            print(mode, times[mode][-1])
    for mode, values in times.items():
        print(mode, 'P95 ms', sorted(values)[math.ceil(len(values)*.95)-1])


if __name__ == '__main__':
    {'control': measure, 'measure': measure, 'instrument': instrument}[sys.argv[1]]()
