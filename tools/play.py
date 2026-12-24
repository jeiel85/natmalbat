"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The moves made are read back from the app's own save, so a touch that only looks right does not pass.
The syllables of the field and the words to find are read from what the game tells a screen reader; where each word lies is looked for here, as a player would.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.natmalbat.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="field" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "낱말 하나 찾아 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="field" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.natmalbat.ui.MainActivity"); began = time.time()
    while "번째 낱말밭" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
def find(words, xml=None):
    """The middle of the thing on the screen that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
_start = start
def start(n=None):
    """Starts the game and finds its two buttons where the screen says they are."""
    global bulb, again
    _start(n); xml = screen(); bulb = find(BULB, xml) or bulb; again = find("하나 되돌리기", xml) or again
def field(xml=None):
    """The field as the screen tells it: its subject, how wide and how tall it is, the syllable on every cell, the middle of every cell, the cell a tap has chosen (or None),
    and the words to find, each with whether it is found. None once every word is found, or while the screen is not all there."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 낱말밭, 주제 ([^,"]+), 낱말 (\d+)개 가운데 (\d+)개를 찾았어요"', xml)
    if not m: return None
    cells = {}
    for k in re.finditer(r'content-desc="(\d+)행 (\d+)열 ([가-힣])(, 고름)?"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        cells[(int(k[1]) - 1, int(k[2]) - 1)] = (k[3], bool(k[4]), ((int(k[5]) + int(k[7])) / 2, (int(k[6]) + int(k[8])) / 2))
    words = [(k[1], k[2] == "찾음") for k in re.finditer(r'content-desc="([가-힣]+), (찾음|아직)"', xml)]
    if not cells or len(words) != int(m[2]) or sum(1 for _, got in words if got) != int(m[3]): return None
    tall = max(r for r, c in cells) + 1; wide = max(c for r, c in cells) + 1
    if len(cells) != wide * tall: return None
    flat = [cells[(i // wide, i % wide)] for i in range(wide * tall)]
    return {"subject": m[1], "wide": wide, "tall": tall, "letters": [s for s, _, _ in flat], "at": [p for _, _, p in flat],
            "chosen": next((i for i, c in enumerate(flat) if c[1]), None), "words": [w for w, _ in words], "found": [got for _, got in words]}
def places(f, word):
    """Every place where the word can be read along a straight line, looking from every cell in each of the eight directions.
    Each place is (first cell, last cell, step across, step down). A word that reads the same both ways is found twice over the same cells: that is one place, told the way words are written (the ways tried last here)."""
    out = {}
    for c in range(len(f["letters"])):
        for dx, dy in ((-1, 0), (0, -1), (-1, -1), (-1, 1), (1, 0), (0, 1), (1, 1), (1, -1)):
            x, y = c % f["wide"], c // f["wide"]; cs = [(x + dx * i, y + dy * i) for i in range(len(word))]
            if all(0 <= a < f["wide"] and 0 <= b < f["tall"] for a, b in cs) and all(f["letters"][b * f["wide"] + a] == word[i] for i, (a, b) in enumerate(cs)):
                out[frozenset(cs)] = (c, cs[-1][1] * f["wide"] + cs[-1][0], dx, dy)
    return list(out.values())
def read(what, wide=None, tall=None, count=None, ways=None):
    """Reads the field, checks its size, and finds every word of its list: each lies there once only, running one of the ways this field allows."""
    f = wait(field, 10); check(f is not None, f"{what}: the field tells a screen reader its syllables and the words to find")
    if wide: check((f["wide"], f["tall"], len(f["words"])) == (wide, tall, count) and not any(f["found"]), f"{what} is {wide} by {tall} with {count} words to find, none found yet")
    lies = [places(f, w) for w in f["words"]]
    check(all(len(p) == 1 for p in lies) and (ways is None or all(p[0][2:] in ways for p in lies)), f"{what}: every word of the list ({' '.join(f['words'])}) lies in the field just once, as found here" + (f", running one of {len(ways)} ways" if ways else ""))
    return f, [p[0] for p in lies]
def got(): f = field(); return None if f is None else f["found"]
ACROSS_DOWN = ((1, 0), (0, 1)); SLANT = ACROSS_DOWN + ((1, 1),); ALL = SLANT + ((1, -1),)

settle(); start()
shot("1-start")
f, lies = read("field 1", 5, 5, 3, ACROSS_DOWN); at = f["at"]; n = len(f["words"])
check(f["subject"] == "과일", "its subject is fruit, the first of the subjects")
a, b = lies[0][:2]
tap(at[a]); check(lambda: (lambda v: v and v["chosen"] == a)(field()) and steps() == [], f"a tap on the first syllable of {f['words'][0]} chooses that cell, and nothing is found yet", 8)
tap(at[b]); check(lambda: steps() == [f"{a}-{b}"], f"a tap on its last syllable picked the line: {f['words'][0]} was written down as found", 10)
check(lambda: (lambda v: v and v["found"] == [True] + [False] * (n - 1) and v["chosen"] is None)(field()), "the list tells it as found, and no cell is chosen any more", 8)
shot("2-found")
press(again, lambda: steps() == [], "the button took the find back"); check(lambda: got() == [False] * n, "and the word is to be found again", 8)
# A stroke along a word finds it, whichever end it starts from.
c, d = lies[1][:2]
drag(at[c], at[d]); check(lambda: steps() == [f"{c}-{d}"] and got() == [False, True] + [False] * (n - 2), f"a stroke from the first syllable of {f['words'][1]} to its last found it", 10)
e, g = lies[2][:2]
drag(at[g], at[e]); check(lambda: steps() == [f"{c}-{d}", f"{g}-{e}"] and got() == [False, True, True] + [False] * (n - 3), f"a stroke backwards along {f['words'][2]} found it too", 10)
press(again, lambda: steps() == [f"{c}-{d}"], "one find taken back"); press(again, lambda: steps() == [], "and the other")
# What is no word finds nothing: two syllables side by side that spell none, two cells that lie on no straight line, a part of a word, a word already found.
spelt = set(f["words"]) | {w[::-1] for w in f["words"]}
p = next(i for i in range(len(at) - 1) if i % f["wide"] < f["wide"] - 1 and f["letters"][i] + f["letters"][i + 1] not in spelt)
tap(at[p]); tap(at[p + 1]); time.sleep(1.2); v = field()
check(steps() == [] and v is not None and not any(v["found"]) and v["chosen"] is None, f"the two syllables {f['letters'][p]}{f['letters'][p + 1]} side by side spell no word of the list: nothing was found")
tap(at[0]); tap(at[f["wide"] + 2]); time.sleep(1.2); v = field()
check(steps() == [] and v is not None and not any(v["found"]) and v["chosen"] is None, "two cells on no straight line found nothing")
tap(at[0]); check(lambda: (lambda v: v and v["chosen"] == 0)(field()), "a tap chooses a cell", 8); tap(at[0]); check(lambda: (lambda v: v and v["chosen"] is None)(field()), "and a second tap on it lets it go", 8)
# A tap near the corner of a cell is still a tap on that cell, not a stroke to the cell beside it.
step = at[1][0] - at[0][0]; corner = (at[a][0] + step * .4, at[a][1] + step * .4)
tap(corner); check(lambda: (lambda v: v and v["chosen"] == a)(field()) and steps() == [], f"a tap near the corner of the first syllable of {f['words'][0]} chooses that cell", 8)
tap((at[b][0] - step * .4, at[b][1] + step * .4)); check(lambda: steps() == [f"{a}-{b}"], "and a tap near a corner of its last syllable picked the line", 10)
press(again, lambda: steps() == [], "taken back")
long = max(range(n), key=lambda i: len(f["words"][i])); la, lb, ldx, ldy = lies[long]
if len(f["words"][long]) > 2:
    drag(at[la], at[lb - ldx - ldy * f["wide"]]); time.sleep(1.2); check(steps() == [] and got() == [False] * n, f"a stroke over all but the last syllable of {f['words'][long]} found nothing")
tap(at[a]); tap(at[b]); check(lambda: steps() == [f"{a}-{b}"], "the first word found again", 10)
drag(at[a], at[b]); time.sleep(1.2); check(steps() == [f"{a}-{b}"], "a stroke along a word already found finds nothing more")
start(); check(lambda: steps() == [f"{a}-{b}"] and got() == [True] + [False] * (n - 1), "the word is still found after a restart", 10)
for i in range(1, n): tap(at[lies[i][0]]); tap(at[lies[i][1]])
xml = wait(lambda: (lambda x: x if "다음 낱말밭으로" in x else None)(screen()), 12) or ""
check("모두 찾았어요" in xml and steps() == [f"{lies[i][0]}-{lies[i][1]}" for i in range(n)], "every word found where it was looked for here: the field is done, and the game says so")
time.sleep(2.5); shot("3-done")
tap(find("다음 낱말밭으로")); time.sleep(1.5); check(lambda: number() == 2 and steps() == [], "the next field came")

def helped(times, what):
    """Presses help so many times, each press waiting to be written down. Stops when every word is found."""
    for k in range(times):
        if "다음 낱말밭으로" in screen(): return k
        m = len(steps()); press(bulb, lambda: len(steps()) > m or "다음 낱말밭으로" in screen(), f"{what}: help found word {k + 1}", 10)
    return times
for number_, wide, tall, count, ways in ((7, 6, 6, 5, SLANT), (13, 6, 7, 6, SLANT), (25, 7, 8, 7, ALL), (41, 7, 9, 8, ALL), (66, 7, 9, 8, ALL)):
    start(number_); f, lies = read(f"field {number_}", wide, tall, count, ways); at = f["at"]
    # A word that runs aslant, if this field has one, is found by a stroke; then help finds the first two words still missing, in the order of the list.
    slant = next((i for i in range(count) if lies[i][2] and lies[i][3]), None); want = []
    if slant is not None:
        drag(at[lies[slant][0]], at[lies[slant][1]]); want = [f"{lies[slant][0]}-{lies[slant][1]}"]
        check(lambda: steps() == want, f"a stroke along {f['words'][slant]}, which runs aslant ({lies[slant][2]}, {lies[slant][3]}), found it", 10)
    helped(2, f"field {number_}"); time.sleep(.8); two = [i for i in range(count) if i != slant][:2]
    want += [f"{lies[i][0]}-{lies[i][1]}" for i in two]
    check(steps() == want and got() == [i == slant or i in two for i in range(count)], f"help found the first two words still missing of field {number_}, where they lie as found here")
    shot(f"field-{number_:02d}")
# Help alone finds every word.
start(3); f, lies = read("field 3", 5, 6, 4, ACROSS_DOWN); made = helped(9, "field 3")
check(lambda: "다음 낱말밭으로" in screen() and "모두 찾았어요" in screen(), f"help alone found the words of field 3 in {made} presses", 10)
check(made == 4 and steps() == [f"{p[0]}-{p[1]}" for p in lies], "four finds were written down, in the order of the list")
time.sleep(2.5); shot("field-03-done")
start(14); tap(find("찾은 낱말밭 보기")); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(27); shot(f"size-{size}")
    sw, shh = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * sw, y * shh))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 60 --pct-motion 30 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Natmalbat:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.natmalbat/.ui.MainActivity")
check(lambda: "com.jeiel85.natmalbat/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")
