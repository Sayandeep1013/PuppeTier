"""Uses the phone app like a person would, on an Android emulator, with the pretend laptop (tools/link-test) on this computer.
Run by .github/workflows/devices.yml. Screenshots go to ./shots: look at them, not every problem is a failed check."""
import html, os, re, subprocess, sys, time

APP = 'com.puppetier.app'
APK, OUT = sys.argv[1], 'shots'
LINK = os.path.join(os.path.dirname(__file__), '..', '..', 'tools', 'link-test')
os.makedirs(OUT, exist_ok=True)
results, count, unread = [], 0, 0


def adb(*a, check=False, timeout=90):
    r = subprocess.run(['adb', *a], capture_output=True, timeout=timeout)
    if check and r.returncode: raise SystemExit(f'adb {a}: {r.stderr.decode(errors="replace")}')
    return r.stdout.decode('utf-8', 'replace')


def sh(cmd): return adb('shell', cmd)


def shot(name):
    global count
    count += 1
    with open(f'{OUT}/{count:02d}-{name}.png', 'wb') as f:
        f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout)


def screen(again=True):
    """[(text, (x1, y1, x2, y2))] of everything on screen."""
    global unread
    for _ in range(4):
        said = sh('rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml 2>&1')
        x = sh('cat /sdcard/ui.xml')
        if '<node' in x: break
        print('couldn\'t read the screen:', said.strip()[:200], flush=True)
        unread += 1
        if unread == 2: print('what keeps changing:', sh('timeout 6 uiautomator events 2>&1 | head -12'), flush=True)
        if unread == 12: shot('unreadable'); give_up()
        time.sleep(1)
    out = []
    for m in re.finditer(r'<node [^>]*>', x):
        get = lambda k: html.unescape((re.search(rf' {k}="([^"]*)"', m.group(0)) or [0, ''])[1])
        t = get('text') or get('content-desc')
        if t: out.append((t, tuple(map(int, re.findall(r'\d+', get('bounds'))))))
    # A slow emulator's own programs stop responding now and then. That isn't about PuppeTier.
    stuck = next((t for t, _ in out if "isn't responding" in t or 'keeps stopping' in t), None)
    button = next((b for t, b in out if t in ('Close app', 'Wait')), None)
    if stuck and button and 'PuppeTier' not in stuck and again:
        print('emulator:', stuck, flush=True); tap((stuck, button)); start(); return screen(again=False)
    return out


def give_up():
    """Android 9's emulator can't be read while anything on screen moves: then only check that the app opens and stays open."""
    bad, alive = crashes(), APP in sh('dumpsys window | grep -E "mCurrentFocus|mFocusedApp"')
    ok = api == '28' and alive and not bad
    note = f'Android API {api}: {"opens and stays open" if alive and not bad else "PROBLEM"}. The rest was NOT tested: this emulator never says what is on the screen. {bad[:3]}'
    print(note, flush=True)
    with open(os.environ.get('GITHUB_STEP_SUMMARY', os.devnull), 'a', encoding='utf-8') as f: f.write(f'### {note}\n')
    sys.exit(0 if ok else 1)


def find(*labels, exact=False, items=None):
    items = screen() if items is None else items
    for l in labels:
        for t, b in items:
            if (t == l if exact else l.lower() in t.lower()) and b[3] > b[1]: return t, b
    return None


def wait(*labels, seconds=20, exact=False):
    end = time.time() + seconds
    while time.time() < end:
        hit = find(*labels, exact=exact)
        if hit: return hit
        time.sleep(0.5)
    return None


def tap(hit): b = hit[1]; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1.2)


def size():
    w, h = map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1])
    return (h, w) if 'mCurrentRotation=ROTATION_90' in sh('dumpsys window displays') or 'rotation=1' in sh('dumpsys display | grep -m1 mOverrideDisplayInfo') else (w, h)


def scroll(up=False):
    w, h = size()
    a, b = int(h * .72), int(h * .35)
    sh(f'input swipe {w//2} {b if up else a} {w//2} {a if up else b} 350'); time.sleep(0.8)


def seek(*labels, tries=16):
    """Looks for something, scrolling down like a person would."""
    for _ in range(tries):
        hit = find(*labels)
        if hit: return hit
        scroll()
    return find(*labels)


def check(name, ok, note=''):
    results.append((name, bool(ok), note))
    print(f'{"PASS" if ok else "FAIL"}  {name}{"  " + str(note) if note else ""}', flush=True)
    if not ok:
        shot('FAIL-' + re.sub(r'\W+', '-', name)[:40])
        print('      on screen:', [t for t, _ in screen()][:40], flush=True)
    return ok


def allow_everything():
    """Says yes to Android's own questions, however this version words them."""
    asked = 0
    for _ in range(6):
        hit = find('While using the app', 'Only while using the app', 'Allow only while using', exact=False) or find('Allow', 'ALLOW', exact=True)
        if not hit or 'grantpermission' not in sh('dumpsys window | grep -E "mCurrentFocus|mFocusedApp"').lower().replace('permissionsactivity', 'permission'): break
        shot('permission'); tap(hit); asked += 1
    return asked


def start(): sh(f'am start -W -n {APP}/com.pptier.remote.MainActivity'); time.sleep(3)


def crashes(): return [l for l in adb('logcat', '-d', '-b', 'crash').splitlines() if APP in l]


api = sh('getprop ro.build.version.sdk').strip()
print(f'Android {sh("getprop ro.build.version.release").strip()} (API {api}), screen {sh("wm size").strip()}, {sh("wm density").strip()}', flush=True)
adb('logcat', '-b', 'all', '-c')
# Moving pictures keep Android from saying what's on the screen.
for scale in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh(f'settings put global {scale} 0')
adb('install', '-r', APK, check=True, timeout=300)
start(); shot('home-first-time')

# ---- every way to connect is there before anything is allowed
check('Home offers Wi-Fi, hotspot or USB', seek('Wi-Fi, hotspot or USB cable'))
check('Home offers the keyboard for a laptop without PuppeTier', seek('Laptop without PuppeTier'))
shot('home-ways')
for _ in range(4): scroll(up=True)

# ---- connecting to the pretend laptop
adb('forward', 'tcp:41235', 'tcp:41235', check=True)
print('udp to the phone:', adb('emu', 'redir', 'add', 'udp:41235:41235').strip(), flush=True)
log = open('laptop.log', 'w+', encoding='utf-8')


def laptop(*more):
    return subprocess.Popen(['node', os.path.join(LINK, 'fake-laptop.js'), '--name', 'Orange Guava', '--state', 'laptop.json', '--loopback', '--allow-after', '12', *more], stdout=log, stderr=subprocess.STDOUT)


def laptop_said(text, seconds=15):
    end = time.time() + seconds
    while time.time() < end:
        said = open('laptop.log', encoding='utf-8').read()
        if text in said: return said
        time.sleep(0.4)
    return None


pretend = laptop()
tap(seek('Wi-Fi, hotspot or USB cable')); time.sleep(1)
shot('wifi')
asked = allow_everything()
button = find('Allow', 'Continue', exact=True)
if button: tap(button); asked += allow_everything()
print('permission questions answered:', asked, flush=True)
found = wait('Orange Guava, over', seconds=25)
if found:
    check('The phone finds the laptop by itself', True); shot('found'); tap(found)
else:
    # The Android 8 and 9 emulators don't pass announcements on from outside. Say one inside the phone itself instead.
    print('No announcement from outside arrived; trying inside the phone, then by address.', flush=True); shot('not-found')
    print(sh('ip -4 addr | grep inet; cat /proc/net/udp /proc/net/udp6 | grep -i :A113'), flush=True)
    sh("""echo '{"app":"pptier","v":1,"t":"here","id":"0123456789abcdef","name":"Inner Voice"}' | timeout 3 nc -u 127.0.0.1 41235""")
    check('The app itself hears announcements', wait('Inner Voice', seconds=6)); time.sleep(10)
    pretend.terminate(); pretend = laptop('--no-announce', '--dial', '127.0.0.1')
    if check('By address: the phone asks before connecting', wait('wants to connect', seconds=15)):
        tap(find('Connect', exact=True))

said = laptop_said(', code ', 15)
code = re.findall(r', code (\d{4})', said or '')
check('A secure link is made', code)
if code: check('Both screens show the same 4 digits', wait(code[-1], seconds=10), code[-1]); shot('code')
check('The remote opens after Allow', wait('Next slide', seconds=30)); shot('remote')
w, h = size()
hit = find('Start slideshow')
check('Start is in view without scrolling', hit and hit[1][3] - hit[1][1] > 30 and hit[1][3] < h, hit and hit[1])
if hit: tap(hit)
check('Start reaches the laptop', laptop_said('<- start', 8))
hit = find('Next slide')
if hit: tap(hit)
check('NEXT reaches the laptop', laptop_said('<- next', 8))
check('The phone shows the next slide', wait('Slide 2 of 6', seconds=8))
check('Slide pictures arrive', laptop_said('<- picture', 10)); time.sleep(2); shot('presenting')

# ---- leaving and coming back
sh('input keyevent KEYCODE_HOME'); time.sleep(6); start()
if '--dial' not in pretend.args:
    # It may have stayed connected all along. What counts: no question, and NEXT works again.
    def presses(): return open('laptop.log', encoding='utf-8').read().count('<- next')
    before, hit = presses(), wait('Connected over', seconds=20) and find('Next slide')
    if hit: tap(hit); time.sleep(2)
    check('Works again after leaving the app', presses() > before)
    # The laptop's app closes and opens again: the phone has to come back by itself, with its key.
    pretend.terminate(); time.sleep(12); pretend = laptop()
    check('Comes back by itself when the laptop does', laptop_said('proof: good', 40) and wait('Connected over', seconds=10))
sh('input keyevent KEYCODE_BACK'); time.sleep(1.5)
check('Back asks before leaving', wait('Leave', seconds=6)); shot('back')
sh('input keyevent KEYCODE_BACK'); time.sleep(1)


# ---- small screens, big text, sideways, light and dark: the important buttons must be reachable
def variant(name, *commands, undo=()):
    for c in commands: sh(c)
    time.sleep(3); start()
    shown = wait('Next slide', seconds=25); shot(f'{name}-remote')
    w, h = size()
    whole = shown and shown[1][0] >= 0 and shown[1][3] <= h + 2 and shown[1][2] <= w + 2 and shown[1][3] - shown[1][1] > 40
    check(f'{name}: NEXT is on screen', whole, shown and shown[1])
    for c in undo: sh(c)
    time.sleep(1)


normal = [re.findall(r'(\d+)', sh('wm density'))[0]]
variant('big-text', 'settings put system font_scale 2.0')
sh('settings put system font_scale 1.0')
variant('small-phone', 'wm size 720x1280', 'wm density 360', undo=('wm size reset', 'wm density reset'))
variant('small-phone-big-text', 'wm size 720x1280', 'wm density 360', 'settings put system font_scale 1.5')
sh('wm size reset; wm density reset; settings put system font_scale 1.0')
variant('sideways', 'settings put system accelerometer_rotation 0', 'settings put system user_rotation 1', 'cmd window user-rotation lock 1 || wm set-user-rotation lock 1',
        undo=('settings put system user_rotation 0', 'cmd window user-rotation lock 0 || wm set-user-rotation lock 0'))
variant('tablet', 'wm size 1600x2560', 'wm density 320', undo=('wm size reset', 'wm density reset'))
if int(api) >= 29:
    variant('light', 'cmd uimode night no'); variant('dark', 'cmd uimode night yes')

# ---- the other screens on a small phone with big text
pretend.terminate(); time.sleep(1)
sh('wm size 720x1280; wm density 360; settings put system font_scale 1.5'); sh(f'am force-stop {APP}'); start()
for _ in range(2):
    hit = find('Switch laptop', 'Cancel', 'Stop')
    if hit: tap(hit)
shot('home-small')
hit = seek('Laptop without PuppeTier')
check('Small phone, big text: every way is reachable', hit); shot('home-small-ways')
if hit:
    tap(hit); time.sleep(2); allow_everything(); shot('keyboard-mode'); scroll(); shot('keyboard-mode-2')
sh('wm size reset; wm density reset; settings put system font_scale 1.0')

bad = crashes()
check('No crashes', not bad, bad[:3])
print('\n--- phone log\n' + adb('logcat', '-d', '-s', 'PPTierLan')[-4000:])
print('\n--- laptop log\n' + open('laptop.log', encoding='utf-8').read()[-6000:])
failed = [r for r in results if not r[1]]
with open(os.environ.get('GITHUB_STEP_SUMMARY', os.devnull), 'a', encoding='utf-8') as f:
    f.write(f'### Android API {api}\n' + ''.join(f'- {"✅" if ok else "❌"} {n} {note if not ok else ""}\n' for n, ok, note in results))
print(f'\n{len(results) - len(failed)} passed, {len(failed)} failed: {[f[0] for f in failed]}')
sys.exit(1 if failed else 0)
