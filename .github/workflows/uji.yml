"""Uji asap di emulator: daftar, rekam (GPS simulasi), simpan, buka ulang, hapus."""
import os, re, subprocess, time, traceback
import xml.etree.ElementTree as ET

PKG = "id.ragantara"
OUT = "hasil-uji"
os.makedirs(OUT, exist_ok=True)
lines = []

def adb(*a, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120)
    return r.stdout if binary else r.stdout.decode(errors="replace")

def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))

def nodes():
    for _ in range(5):
        adb("shell", "rm", "-f", "/sdcard/ui.xml")
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        xml = adb("shell", "cat", "/sdcard/ui.xml")
        if xml.startswith("<?xml"):
            return list(ET.fromstring(xml.encode()).iter("node"))
        time.sleep(1)
    return []

def texts():
    return [n.get("text") for n in nodes() if n.get("text")]

def find(text, wait=20):
    end = time.time() + wait
    swipes = 0
    while time.time() < end:
        hit = [n for n in nodes() if n.get("text") == text]
        if hit:
            return hit[-1]
        if time.time() > end - wait / 2 and swipes < 2:
            adb("shell", "input", "swipe", "500", "1600", "500", "700", "300")
            swipes += 1
        time.sleep(1)
    raise AssertionError(f"teks '{text}' tidak muncul; di layar: {texts()}")

def tap(text):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", find(text).get("bounds")))
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    time.sleep(1)

def geo(lat):
    adb("emu", "geo", "fix", "106.8000000", f"{lat:.7f}")

def start_app():
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(5)

def step(name):
    shot(name)
    lines.append(f"LOLOS {name}")
    print(lines[-1], flush=True)

def main():
    geo(-6.4)
    start_app()
    if "Sign in" in texts():
        raise AssertionError("APK memakai mode server; uji ini untuk mode lokal (tanpa SUPABASE_KEY)")
    tap("Name"); adb("shell", "input", "text", "Uji")
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "4")
    tap("Start"); find("No activities yet"); step("01-daftar")

    tap("Record"); find("Pace"); step("02-layar-rekam")
    tap("Start"); find("Pause")
    lat = -6.4
    for i in range(30):  # sekitar 300 m, 5 m/detik
        lat += 0.00009; geo(lat); time.sleep(2)
        if i == 10:
            adb("shell", "input", "keyevent", "223")  # layar mati
        if i == 20:
            adb("shell", "input", "keyevent", "224"); adb("shell", "wm", "dismiss-keyguard")
    time.sleep(3); step("03-merekam")
    tap("Pause"); find("Resume"); step("04-jeda")
    tap("Finish"); tap("Save")
    find("My activity"); step("05-detail")

    km = [float(m.group(1)) for t in texts() if (m := re.fullmatch(r"(\d+[.,]\d+) km", t))]
    assert km and 0.22 <= km[0] <= 0.36, f"jarak {km} km, seharusnya sekitar 0,30"
    lines.append(f"LOLOS jarak {km[0]} km (simulasi 0,30 km, termasuk layar mati)")

    adb("shell", "am", "force-stop", PKG); start_app()
    find("My activity"); step("06-data-tetap-ada")
    adb("shell", "cmd", "uimode", "night", "yes"); time.sleep(3); step("07-mode-gelap")
    tap("My activity"); tap("Delete"); tap("Delete")
    find("No activities yet"); step("08-hapus")

try:
    main()
except Exception as e:
    shot("99-gagal")
    lines.append(f"GAGAL {e}")
    traceback.print_exc()
    raise SystemExit(1)
finally:
    crash = adb("logcat", "-d", "-b", "crash")
    open(f"{OUT}/crash.txt", "w").write(crash)
    open(f"{OUT}/ringkasan.txt", "w").write("\n".join(lines) + "\n")
    print("\n".join(lines))
