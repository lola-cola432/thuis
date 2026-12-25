"""Bedient Thuis in een nep-tv, met de knoppen van een afstandsbediening.

    python3 test/nep_tv.py bedienen thuis.apk proef.apk
    python3 test/nep_tv.py home thuis.apk
    python3 test/nep_tv.py bijwerken thuis-oud.apk NIEUW_NUMMER

Schermfoto's komen in de map fotos.
"""
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET

APP = "nl.thuis.app"
OK, LINKS, RECHTS, OP, NEER, TERUG = (
    "DPAD_CENTER", "DPAD_LEFT", "DPAD_RIGHT", "DPAD_UP", "DPAD_DOWN", "BACK")
os.makedirs("fotos", exist_ok=True)


def adb(*wat):
    r = subprocess.run(["adb", *wat], capture_output=True, timeout=120)
    if r.returncode:
        stop(f"adb {wat[0]}: {(r.stdout + r.stderr).decode(errors='replace').strip()}")
    return r.stdout


def shell(*wat):
    r = subprocess.run(["adb", "shell", *wat], capture_output=True, timeout=120)
    return r.stdout.decode(errors="replace")


def foto(naam):
    r = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60)
    with open(f"fotos/{naam}.png", "wb") as f:
        f.write(r.stdout)


def stop(waarom):
    subprocess.run("adb exec-out screencap -p > fotos/FOUT.png", shell=True)
    print(shell("logcat", "-d", "-t", "400", "AndroidRuntime:E", "ActivityTaskManager:I", "PackageInstaller:V", "*:S"))
    sys.exit(f"FOUT: {waarom}")


def scherm():
    """Alles wat er op het scherm staat: (tekst, gekozen, pakket)."""
    for _ in range(4):
        shell("uiautomator", "dump", "/sdcard/ui.xml")
        r = subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui.xml"], capture_output=True, timeout=60)
        try:
            return [(n.get("text") or n.get("content-desc") or "", n.get("focused") == "true", n.get("package"))
                    for n in ET.fromstring(r.stdout).iter("node")]
        except ET.ParseError:
            time.sleep(1)
    return []


def gekozen():
    return next((t for t, f, _ in scherm() if f), None)


def wacht(test, wat, seconden=30):
    einde = time.time() + seconden
    while time.time() < einde:
        uitkomst = test()
        if uitkomst:
            print("goed:", wat)
            return uitkomst
        time.sleep(.5)
    stop(f"{wat}. Op het scherm: {[t for t, _, _ in scherm() if t]}")


def staat_er(tekst, seconden=30):
    gezien = {}

    def kijk():
        nu = [t for t, _, _ in scherm() if t]
        gezien.update(dict.fromkeys(nu))
        return any(tekst in t for t in nu)
    try:
        wacht(kijk, f"'{tekst}' staat er", seconden)
    except SystemExit:
        print("Gezien:", list(gezien))
        raise


def is_gekozen(tekst):
    wacht(lambda: (gekozen() or "").startswith(tekst), f"'{tekst}' is gekozen", 10)


def druk(*knoppen, lang=False):
    for knop in knoppen:
        shell("input", "keyevent", *(["--longpress"] if lang else []), knop)
        time.sleep(.4)


def naar(tekst, knop=NEER):
    """Loopt door een lijst tot deze regel gekozen is."""
    for _ in range(15):
        if (gekozen() or "").startswith(tekst):
            break
        druk(knop)
    is_gekozen(tekst)


def voorop():
    m = re.search(r"mCurrentFocus=.*? ([\w.]+)/", shell("dumpsys", "window"))
    return m.group(1) if m else ""


def start():
    uit = shell("am", "start", "-W", "-a", "android.intent.action.MAIN",
                "-c", "android.intent.category.LEANBACK_LAUNCHER", "-n", f"{APP}/.MainActivity")
    wacht(lambda: voorop() == APP, "Thuis staat open")
    m = re.search(r"TotalTime: (\d+)", uit)
    return int(m.group(1)) if m else -1


def nummer():
    m = re.search(r"versionCode=(\d+)", shell("dumpsys", "package", APP))
    return int(m.group(1)) if m else 0


def zeg_ja(woorden, klaar, seconden=90):
    """Drukt op de knop in een vraag van Android zelf, tot klaar() waar is."""
    einde = time.time() + seconden
    while not klaar() and time.time() < einde:
        for tekst in woorden:
            if voorop() != APP and any(t == tekst for t, _, _ in scherm()):
                foto("3-vraag-van-android")
                for knop in (LINKS, LINKS, RECHTS, RECHTS, NEER):
                    if gekozen() == tekst:
                        druk(OK)
                        break
                    druk(knop)
        time.sleep(1)


def stuur(wat, bestand):
    """Doet wat de webpagina op je telefoon doet."""
    alles = " ".join(t for t, _, _ in scherm())
    m = re.search(r"\d+\.\d+\.\d+\.\d+:(\d+)\s+Code: (\d{3}) (\d{3})", alles)
    if not m:
        stop(f"geen adres en code: {alles}")
    adb("forward", "tcp:9080", f"tcp:{m.group(1)}")
    with open(bestand, "rb") as f:
        vraag = urllib.request.Request(f"http://127.0.0.1:9080/{m.group(2)}{m.group(3)}/{wat}", data=f.read())
    try:
        print("goed: gestuurd:", urllib.request.urlopen(vraag, timeout=60).read().decode())
    except urllib.error.HTTPError as e:
        stop(f"sturen: {e.code} {e.read().decode()}")


def sturen(proef):
    """Een app en een foto sturen, en de app echt installeren."""
    shell("svc", "wifi", "enable")
    shell("svc", "data", "enable")
    # Zo geef je op de tv één keer toestemming.
    shell("appops", "set", APP, "REQUEST_INSTALL_PACKAGES", "allow")
    time.sleep(10)
    shell("am", "force-stop", APP)
    start()
    druk(OP, OK)
    naar("Nieuwe apps")
    druk(OK)
    is_gekozen("Play Store")
    foto("10-nieuwe-apps")
    druk(OK)
    wacht(lambda: voorop() not in ("", APP), "de Play Store staat open")
    print("Play Store opent:", voorop())
    start()
    is_gekozen("Nieuwe apps")
    druk(OK, NEER, OK)
    is_gekozen("Klaar")
    foto("10-sturen")
    stuur("app", proef)
    staat_er("Proefapp installeren?")
    foto("10-app-vraag")
    druk(OK)
    zeg_ja(("Install", "Installeren"), lambda: "nl.thuis.proef" in shell("pm", "list", "packages"))
    staat_er("Proefapp is ge")
    foto("10-app-klaar")
    if not any(t == "Proefapp" for t, _, _ in scherm()):
        stop("de nieuwe app staat niet op het scherm")

    naar("Achtergrond", OP)
    druk(OK)
    naar("Kies een eigen foto")
    druk(OK)
    is_gekozen("Klaar")
    stuur("foto", "fotos/4-aanpassen.png")
    staat_er("Je foto is nu de achtergrond")
    time.sleep(1)
    foto("11-eigen-foto")
    shell("am", "force-stop", APP)
    print("openen met foto:", start(), "ms")
    time.sleep(2)
    foto("11-thuis-met-foto")
    print("geheugen met foto:", geheugen(), "MB")


def geheugen():
    m = re.search(r"TOTAL PSS:\s+(\d+)", shell("dumpsys", "meminfo", APP))
    return int(m.group(1)) // 1024 if m else "?"


def bedienen(apk, proef):
    adb("install", "-r", apk)
    # Het startscherm moet zonder internet werken. In bouwen.yml krijgt deze nep-tv
    # ook een dood adresboek (dns), zodat hij GitHub echt niet kan vinden.
    shell("svc", "wifi", "disable")
    shell("svc", "data", "disable")
    shell("logcat", "-c")
    print("eerste keer openen:", start(), "ms")
    staat_er("Aanpassen")
    wacht(gekozen, "er is een app gekozen")
    time.sleep(2)
    foto("1-thuis")
    eerste = gekozen()
    if eerste == "Aanpassen":
        stop("er staan geen apps")

    druk(OK, lang=True)
    is_gekozen("Verplaatsen")
    foto("2-menu")
    druk(NEER, OK)
    staat_er(f"{eerste} is verborgen")
    druk(TERUG)
    is_gekozen(eerste)

    druk(OK, lang=True)
    druk(OK, RECHTS)
    foto("3-verplaatsen")
    druk(OK)
    staat_er(f"{eerste} staat nu hier")
    druk(LINKS)
    wacht(lambda: gekozen() not in (None, eerste), "de volgorde is veranderd")

    # Blijft de volgorde bewaard als Thuis helemaal opnieuw start?
    tweede = gekozen()
    shell("am", "force-stop", APP)
    print("opnieuw openen:", start(), "ms")
    is_gekozen(tweede)

    druk(OP)
    is_gekozen("Aanpassen")
    druk(OK)
    is_gekozen("Apps.")
    foto("4-aanpassen")
    naar("Tegels")
    druk(OK, OK)
    is_gekozen("Gewoon, 8")
    druk(NEER, OK)
    time.sleep(1)
    foto("4-klein")
    druk(TERUG)
    is_gekozen("Grootte. Klein")
    druk(TERUG, NEER, OK, NEER, OK)
    is_gekozen("Blauw")
    foto("4-blauw")
    druk(TERUG)
    naar("Bijwerken")
    druk(OK)
    staat_er("Geen verbinding", 90)
    foto("5-geen-internet")
    naar("Gewoon startscherm")
    druk(OK)
    wacht(lambda: voorop() not in ("", APP), "het gewone startscherm staat open")
    foto("6-gewoon-startscherm")

    start()
    druk(TERUG)
    is_gekozen("Aanpassen")
    druk(RECHTS)
    is_gekozen("Instellingen")
    druk(OK)
    wacht(lambda: voorop() not in ("", APP), "Instellingen staat open")
    foto("7-instellingen")
    druk(TERUG)
    wacht(lambda: voorop() == APP, "Terug gaat naar Thuis")
    druk(NEER)
    druk(OK, lang=True)
    druk(NEER, NEER)
    is_gekozen("Bijwerken")
    print("menu:", gekozen())
    foto("8-bijwerken")
    druk(OK)
    wacht(lambda: voorop() not in ("", APP), "Bijwerken opent een andere app")
    print("bijwerken opent:", voorop())
    time.sleep(2)
    foto("8-bijwerken-open")
    start()
    druk(OK, lang=True)
    naar("Info en verwijderen")
    druk(OK)
    wacht(lambda: voorop() not in ("", APP), "app-info staat open")
    foto("8-app-info")
    druk(TERUG)
    wacht(lambda: voorop() == APP, "Terug gaat naar Thuis")
    druk(OK)
    wacht(lambda: voorop() not in ("", APP), "OK opent de app")
    foto("9-app-open")

    start()
    app = gekozen()
    druk(OK, lang=True)
    naar("Groep kiezen")
    druk(OK)
    naar("Muziek", OP)
    foto("9-groep-kiezen")
    druk(OK)
    is_gekozen(app)
    staat_er("Muziek")
    staat_er("Andere apps")
    foto("9-groepen")
    print("geheugen:", geheugen(), "MB")
    sturen(proef)
    home_knop(apk)
    if "FATAL EXCEPTION" in shell("logcat", "-d", "AndroidRuntime:E", "*:S"):
        stop("er is iets gecrasht")


HOME_DIENST = f"{APP}/{APP}.HomeDienst"


def echte_home(seconden=.1):
    """Drukt op Home op een nagemaakte afstandsbediening.

    'input keyevent' gaat langs de dienst heen, een echte afstandsbediening niet.
    """
    toets = 172  # KEY_HOMEPAGE
    regels = [
        {"id": 1, "command": "register", "name": "Nep-afstandsbediening", "vid": 0x18d1, "pid": 0x4e51, "bus": "usb",
         "configuration": [{"type": 100, "data": [1]}, {"type": 101, "data": [toets]}]},
        {"id": 1, "command": "delay", "duration": 2000},
        {"id": 1, "command": "inject", "events": [1, toets, 1, 0, 0, 0]},
        {"id": 1, "command": "delay", "duration": int(seconden * 1000)},
        {"id": 1, "command": "inject", "events": [1, toets, 0, 0, 0, 0]},
        {"id": 1, "command": "delay", "duration": 1000},
    ]
    r = subprocess.run(["adb", "shell", "uinput", "-"], input="\n".join(map(json.dumps, regels)).encode(),
                       capture_output=True, timeout=60)
    fout = (r.stdout + r.stderr).decode(errors="replace").strip()
    if fout:
        print("uinput:", fout[:600])


def thuis_blijft(wat):
    wacht(lambda: voorop() == APP, wat, 60)
    time.sleep(4)
    if voorop() != APP:
        stop(f"{wat}, maar daarna staat {voorop()} er")


def home_knop(apk):
    """De Home-knop en het opstarten. Hier geen scherm() gebruiken: die zet de dienst even uit."""
    shell("settings", "put", "secure", "enabled_accessibility_services", HOME_DIENST)
    shell("settings", "put", "secure", "accessibility_enabled", "1")
    time.sleep(3)
    shell("am", "start", "-a", "android.settings.SETTINGS")
    wacht(lambda: voorop() not in ("", APP), "er staat een andere app open")
    echte_home()
    thuis_blijft("de Home-knop opent Thuis")
    # Zonder de dienst is dit de Home-knop van Android. Zo komt Google vanzelf vooraan.
    shell("am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(2)
    shell("input", "keyevent", "HOME")
    time.sleep(1)
    thuis_blijft("Google komt vooraan en Thuis neemt het over")
    echte_home(1.2)
    wacht(lambda: voorop() not in ("", APP), "Home lang opent Google")
    time.sleep(4)
    print("Home lang:", voorop())
    if voorop() == APP:
        stop("Google mag blijven staan als je er zelf voor kiest")
    foto("12-home-lang")
    echte_home()
    thuis_blijft("Home opent daarna weer Thuis")
    shell("input", "keyevent", "SLEEP")
    time.sleep(3)
    shell("input", "keyevent", "WAKEUP")
    thuis_blijft("na de slaapstand staat Thuis er")

    # De eerste app kiezen als app die vanzelf start.
    echte_home()
    thuis_blijft("Home opent Thuis")
    druk(OP, OP, OK, *[NEER] * 8, OK, NEER, OK)
    foto("12-start-app")
    druk(NEER, OK)
    time.sleep(1)
    foto("12-start-app-gekozen")

    print("opnieuw opstarten")
    begin = time.time()
    adb("reboot")
    subprocess.run(["adb", "wait-for-device"], timeout=180)
    einde = time.time() + 180
    while shell("getprop", "sys.boot_completed").strip() != "1" and time.time() < einde:
        time.sleep(1)
    klaar = time.time()
    print(f"Android klaar na {klaar - begin:.0f} s")
    # Eerst komt Thuis in beeld. Pas daarna start de gekozen app vanzelf.
    verloop, foto_klaar = [], False
    app = ""
    while time.time() - klaar < 90 and not app:
        nu = voorop()
        if not verloop or verloop[-1][1] != nu:
            verloop.append((round(time.time() - klaar, 1), nu))
        gezien = [tijd for tijd, wie in verloop if wie == APP]
        if nu == APP and not foto_klaar and time.time() - klaar - gezien[0] > 3:
            foto("12-start-zo")
            foto_klaar = True
        if gezien and nu not in ("", APP) and time.time() - klaar - gezien[0] > 5:
            app = nu
        time.sleep(.3)
    print("verloop na opstarten:", verloop)
    if not app or "launcher" in app:
        print(shell("logcat", "-d", "-t", "300", "ActivityTaskManager:I", "ActivityManager:W", "AndroidRuntime:E", "*:S"))
        stop("na het opstarten komt Thuis, en daarna de gekozen app")
    print("goed: na het opstarten staat Thuis er vanzelf, en daarna start", app)
    foto("12-na-opstarten")
    shell("am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(3)
    echte_home()
    thuis_blijft("de Home-knop werkt ook na het opstarten")
    # Een update installeert Thuis over zichzelf heen.
    adb("install", "-r", apk)
    time.sleep(3)
    shell("am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(3)
    echte_home()
    thuis_blijft("de Home-knop werkt ook na een update")


def bijwerken(apk, nieuw):
    adb("install", "-r", apk)
    # Net als in Zwelgje geef je hiervoor op de tv één keer toestemming.
    shell("appops", "set", APP, "REQUEST_INSTALL_PACKAGES", "allow")
    start()
    # De stille controle meldt de nieuwe versie uit zichzelf.
    staat_er("Er is een nieuwe versie van Thuis", 40)
    foto("1-melding")
    druk(OK, lang=True)
    druk(OK, RECHTS, OK)  # indeling veranderen, om te zien of die blijft
    volgorde = [t for t, _, _ in scherm() if t][:8]
    druk(OP, OK)
    # Tot en met 0.15 stond de knop bovenaan. Daarna staat hij in het paneel rechts.
    bovenaan = any(t == "Uiterlijk" for t, _, _ in scherm())
    if bovenaan:
        druk(OP)
    for _ in range(8):
        if not (gekozen() or "").startswith("Nieuwe versie"):
            druk(RECHTS if bovenaan else NEER)
    is_gekozen("Nieuwe versie")
    foto("2-knop")
    druk(OK)
    zeg_ja(("Update", "Install", "Bijwerken", "Installeren"), lambda: nummer() == nieuw)
    if nummer() != nieuw:
        stop(f"versie {nummer()} in plaats van {nieuw}")
    print("goed: bijgewerkt naar", nieuw)
    time.sleep(3)
    start()
    wacht(gekozen, "Thuis werkt na het bijwerken")
    time.sleep(1)
    foto("4-na-bijwerken")
    nu = [t for t, _, _ in scherm() if t]
    app_namen = [t for t in volgorde if t in nu and t not in ("Aanpassen", "Instellingen")]
    if [t for t in nu if t in app_namen] != app_namen:
        stop(f"de indeling is veranderd: eerst {volgorde}, nu {nu}")
    print("goed: de indeling is bewaard")


if sys.argv[1] == "bedienen":
    bedienen(sys.argv[2], sys.argv[3])
elif sys.argv[1] == "home":
    adb("install", "-r", sys.argv[2])
    start()
    home_knop(sys.argv[2])
else:
    bijwerken(sys.argv[2], int(sys.argv[3]))
