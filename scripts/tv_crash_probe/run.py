"""Temporary probe: walks a debug Aura on an Android TV emulator, with and without Google services (Amazon has none)."""
import os, re, subprocess, sys, time

PKG, OUT = "iad1tya.aura.music", sys.argv[1]
os.makedirs(OUT, exist_ok=True)
APK = [os.path.join(d, f) for d, _, fs in os.walk("apk") for f in fs if f.endswith(".apk")][0]


def adb(*a, raw=False, data=None):
    try:
        r = subprocess.run(["adb", *a], capture_output=True, timeout=120, input=data)
    except subprocess.TimeoutExpired:
        return b"" if raw else "TIMEOUT"
    return r.stdout if raw else (r.stdout + r.stderr).decode("utf-8", "replace")


def shot(name):
    open(f"{OUT}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", raw=True))


def ui():
    adb("shell", "rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml")
    x = adb("exec-out", "cat", "/sdcard/u.xml")
    nodes = re.findall(r'text="([^"]+)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
    return [(t, (int(a) + int(c)) // 2, (int(b) + int(d)) // 2) for t, a, b, c, d in nodes]


def start():
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LEANBACK_LAUNCHER", "1")


def alive(step):
    top = re.search(r"(?:mResumedActivity|topResumedActivity|ResumedActivity)[:=].*", adb("shell", "dumpsys activity activities"))
    procs = [l.split()[-1] for l in adb("shell", "ps -A").splitlines() if PKG in l]
    print(f"  [{step}] procs={procs} top={(top.group(0)[-90:] if top else '?')}", flush=True)


def field(n, b):
    return bytes([n << 3 | 2]) + (bytes([len(b)]) if len(b) < 128 else bytes([len(b) & 127 | 128, len(b) >> 7])) + b


def entry(k, v):
    return field(1, field(1, k.encode()) + field(2, v))


DUMMY = entry("innerTubeCookie", field(5, b"SAPISID=probe; __Secure-3PAPISID=probe")) + \
    entry("welcome_v2_done", b"\x08\x01") + entry("onboardingArtistsDone", b"\x08\x01")

for mode in ("google", "nogoogle"):
    print("=====", mode, flush=True)
    if mode == "nogoogle":
        for p in ("com.google.android.gms", "com.google.android.gsf", "com.android.vending"):
            print(p, adb("shell", "pm", "uninstall", "--user", "0", p).strip())
    adb("uninstall", PKG)
    adb("logcat", "-c")
    print(adb("install", "-g", APK).strip()[-60:])
    start(); time.sleep(12); alive("first start"); shot(f"{mode}-0-start")
    for i in range(5):
        u = ui()
        print("  ui:", " | ".join(t[:40] for t, _, _ in u[-9:]), flush=True)
        hit = next(((t, x, y) for t, x, y in u if t in ("Accept and continue", "Continue", "Set up without the phone")), None)
        if not hit:
            break
        adb("shell", "input", "tap", str(hit[1]), str(hit[2])); time.sleep(5)
    alive("gates"); shot(f"{mode}-1-gate")
    # A made-up session on this throw-away emulator, only to draw the screens behind the sign-in.
    adb("shell", "am", "force-stop", PKG); time.sleep(2)
    f = "files/datastore/settings.preferences_pb"
    old = adb("exec-out", "run-as", PKG, "cat", f, raw=True)
    open("/tmp/s.pb", "wb").write(old + DUMMY)
    adb("push", "/tmp/s.pb", "/data/local/tmp/s.pb"); adb("shell", "chmod 644 /data/local/tmp/s.pb")
    print("  prefs", len(old), adb("shell", f"run-as {PKG} cp /data/local/tmp/s.pb {f}").strip())
    start(); time.sleep(25); alive("home"); shot(f"{mode}-2-home")
    print("  ui:", " | ".join(t[:40] for t, _, _ in ui()[:12]), flush=True)
    for i, keys in enumerate(("20 20", "20 20 23", "4 21 20 23", "4 21 20 20 23", "4 21 20 20 20 23")):
        for k in keys.split():
            adb("shell", "input", "keyevent", k); time.sleep(0.8)
        time.sleep(5); alive(f"keys {keys}"); shot(f"{mode}-3-{i}")
    adb("shell", f"am start -p {PKG} -a android.intent.action.VIEW -d https://music.youtube.com/watch?v=dQw4w9WgXcQ")
    time.sleep(25); alive("play a song"); shot(f"{mode}-4-play")
    log = adb("logcat", "-d", "-b", "main,system,crash")
    open(f"{OUT}/{mode}-logcat.txt", "w").write(log)
    lines = log.splitlines()
    bad = [i for i, l in enumerate(lines) if f"Process: {PKG}" in l or f">>> {PKG}" in l or f"ANR in {PKG}" in l]
    print("  CRASHES:", len(bad), flush=True)
    for i in bad[:4]:
        print("\n".join(l[:230] for l in lines[i - 1:i + 30]))
