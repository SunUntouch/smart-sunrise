"""Takes the store screenshots (English and German) on an emulator.

Usage: python tools/store_screenshots.py <serial> [--locale en-US|de-DE] [--only list,editor,...]

Needs an emulator with Android 13 or newer whose adb shell may use `su 0` (an image without Google Play), the debug
build installed, and Python with Pillow. Never run it on a real phone: it replaces all alarms and settings of the app
and changes the clock. The pictures go to app/fastlane/metadata/android/<locale>/images/phoneScreenshots.
"""
import argparse
import io
import os
import pathlib
import re
import sqlite3
import subprocess
import tempfile
import time
from xml.etree import ElementTree

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
SDK = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or "G:/Android/Sdk"
ADB = f"{SDK}/platform-tools/adb"
# The package of the classes. The debug build these scripts work with adds ".debug" to it for its application ID, so
# component names must be written out in full: the short form "pkg/.X" would look for the class in "pkg.X".
NAMESPACE = "de.sununtouch.smartsunrise"
PACKAGE = f"{NAMESPACE}.debug"
DATA = f"/data/user_de/0/{PACKAGE}"
MON, TUE, WED, THU, FRI, SAT, SUN = (1 << day for day in range(7))
WORKDAYS = MON | TUE | WED | THU | FRI

# name, minute of the day, days, switched on, effect, light minutes, start color, end color
ALARMS = {
    "en-US": ["Work", "Early run", "Weekend", "Nap"],
    "de-DE": ["Arbeit", "Laufrunde", "Wochenende", "Mittagsschlaf"],
}
ALARM_DATA = [
    (6 * 60 + 30, WORKDAYS, 1, "RISING_SUN", 30, 0xFFE03000, 0xFFDDEEFF),
    (5 * 60 + 45, TUE | THU, 0, "GRADIENT", 20, 0xFFE03000, 0xFFDDEEFF),
    (8 * 60 + 45, SAT | SUN, 1, "PLASMA", 45, 0xFFB03060, 0xFFFFD9A0),
    (14 * 60, 0, 0, "GRADIENT", 10, 0xFFE03000, 0xFFDDEEFF),
]
# Whole time and time left, both in seconds.
TIMERS = [(10 * 60, 6 * 60 + 24)]
SUNRISE = {"en-US": "Sunrise", "de-DE": "Sonnenaufgang"}
PIN_WIDGETS = {
    "en-US": ["Add the “Next alarm” widget", "Add the clock widget"],
    "de-DE": ["Widget „Nächster Wecker“ hinzufügen", "Uhr-Widget hinzufügen"],
}
SUNRISE_COLORS = 0xFFE03000 - (1 << 32), 0xFFFFC070 - (1 << 32)
PIN_BUTTONS = "Add to home screen", "Zum Startbildschirm hinzufügen"
GREETING = {"en-US": "Good morning", "de-DE": "Guten Morgen"}
ZONES = "America/New_York,America/Sao_Paulo,Europe/London,Asia/Tokyo,Australia/Sydney"


class Device:
    def __init__(self, serial):
        self.serial = serial

    def adb(self, *args, data=None):
        done = subprocess.run([ADB, "-s", self.serial, *args], input=data, capture_output=True, timeout=60)
        return done.stdout

    def shell(self, command):
        return self.adb("shell", command).decode("utf-8", "replace")

    def put(self, path, content):
        """Write a file as the app itself, so that owner and security label are right."""
        self.adb("push", self._temp(content), "/data/local/tmp/store-shot")
        self.shell(f"chmod 644 /data/local/tmp/store-shot; run-as {PACKAGE} sh -c "
                   f"'mkdir -p {os.path.dirname(path)} && cp /data/local/tmp/store-shot {path}'")

    @staticmethod
    def _temp(content):
        path = os.path.join(tempfile.mkdtemp(), "file")
        pathlib.Path(path).write_bytes(content)
        return path

    def nodes(self):
        self.shell("uiautomator dump /sdcard/u.xml")
        xml = self.adb("exec-out", "cat", "/sdcard/u.xml")
        for node in ElementTree.fromstring(xml).iter("node"):
            label = (node.get("text") or node.get("content-desc") or "").replace("\u00a0", " ")
            if label:
                yield label, [int(value) for value in re.findall(r"\d+", node.get("bounds"))]

    def tap(self, *labels, index=0):
        """Tap the node whose label is one of [labels]; stop with a clear message when none is there."""
        found = list(self.nodes())
        hits = [box for label, box in found if label in labels]
        if len(hits) <= index:
            raise SystemExit(f"not on the screen: {labels}; there is: {[label for label, _ in found]}")
        left, top, right, bottom = hits[index]
        self.shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
        time.sleep(1)


def varint(number):
    number &= (1 << 64) - 1
    out = b""
    while True:
        out += bytes([number & 127 | (128 if number > 127 else 0)])
        number >>= 7
        if not number:
            return out


def preferences(values):
    """The file format of Preferences DataStore: a protobuf map from names to typed values."""
    def block(field, content):
        return varint(field << 3 | 2) + varint(len(content)) + content
    out = b""
    for key, value in values.items():
        if isinstance(value, bool):
            typed = varint(1 << 3) + varint(value)
        elif isinstance(value, int):
            typed = varint(3 << 3) + varint(value)
        else:
            typed = block(5, value.encode())
        out += block(1, block(1, key.encode()) + block(2, typed))
    return out


def set_clock(device, stamp):
    """[stamp] is MMDDhhmm[.ss] in the time zone of the emulator."""
    device.shell(f"settings put global auto_time 0; su 0 date {stamp} > /dev/null")


def demo_bar(device, clock):
    """A tidy status bar: fixed time, full battery, no notification icons."""
    base = "am broadcast -a com.android.systemui.demo -e command"
    device.shell("settings put global sysui_demo_allowed 1; " + "; ".join(f"{base} {part} > /dev/null" for part in (
        "enter", f"clock -e hhmm {clock}", "battery -e level 100 -e plugged false",
        "network -e wifi show -e level 4 -e fully true", "network -e mobile hide", "status -e alarm hide", "notifications -e visible false")))


def set_system_language(device, locale):
    """The home screen writes the date of the clock widget in the language of the system, not in that of the app."""
    if device.shell("getprop persist.sys.locale").strip() == locale:
        return
    device.shell(f"su 0 setprop persist.sys.locale {locale}; su 0 setprop sys.boot_completed 0; su 0 stop; su 0 start")
    for _ in range(90):
        time.sleep(1)
        if device.shell("getprop sys.boot_completed").strip() == "1":
            time.sleep(8)
            return
    raise SystemExit("the emulator did not come back after the change of its language")


def prepare(device, locale, alarms_on=True, timers_on=False, dark=True, settings=None):
    """Resets the app to the sample alarms and settings. [settings] are added to the sample settings or replace them."""
    device.shell(f"am force-stop {PACKAGE}; cmd uimode night {'yes' if dark else 'no'}; settings put system font_scale 1.0; "
                 f"settings put system accelerometer_rotation 0; settings put system user_rotation 0; "
                 f"settings put system time_12_24 {12 if locale == 'en-US' else 24}; "
                 f"cmd locale set-app-locales {PACKAGE} --locales {locale}; su 0 cmd alarm set-timezone Europe/Berlin; "
                 f"pm grant {PACKAGE} android.permission.POST_NOTIFICATIONS; cmd deviceidle whitelist +{PACKAGE}; "
                 f"settings put secure immersive_mode_confirmations confirmed; svc power stayon true; "
                 # A slow emulator else covers the picture with "System UI isn't responding".
                 "settings put global hide_error_dialogs 1")
    set_clock(device, "05102140")
    now = int(device.shell("date +%s")) * 1000
    timers = ",".join(f"{number}:{whole * 1000}:{now + left * 1000}:{whole * 1000}"
                      for number, (whole, left) in enumerate(TIMERS if timers_on else [], 1))
    device.put(f"{DATA}/files/datastore/settings.preferences_pb", preferences({
        "tutorial_done": True, "editor_mode_chosen": True, "simple_editor": False, "vendor_hint_dismissed": True,
        "theme_mode": "DARK" if dark else "LIGHT", "world_clocks": ZONES, "world_clock_layout": "MAP", "timer_volume": 0,
        "timers": timers, **(settings or {}),
    }))
    with tempfile.TemporaryDirectory() as folder:
        for suffix in ("", "-wal", "-shm"):
            content = device.adb("exec-out", f"run-as {PACKAGE} cat {DATA}/databases/alarms.db{suffix} 2>/dev/null")
            pathlib.Path(folder, f"alarms.db{suffix}").write_bytes(content)
        base = sqlite3.connect(f"{folder}/alarms.db")
        base.execute("DELETE FROM alarms")
        needed = {row[1]: "" if row[2] == "TEXT" else 0
                  for row in base.execute("PRAGMA table_info(alarms)") if row[3] and row[4] is None}
        for number, (name, (minute, days, enabled, effect, lead, start, end)) in enumerate(
                zip(ALARMS[locale], ALARM_DATA), 1):
            row = dict(needed, id=number, name=name, minuteOfDay=minute, repeatDaysMask=days, enabled=int(enabled and alarms_on), snoozeMinutes=10,
                       soundVolumePercent=70, soundFadeInEnabled=1, soundFadeInSeconds=60, vibrationStrengthPercent=50,
                       screenEnabled=1, screenBrightnessPercent=100, screenLeadMinutes=lead, screenEffect=effect,
                       screenStartColor=start - (1 << 32), screenEndColor=end - (1 << 32), screenFadeBetweenColors=1)
            base.execute(f"INSERT INTO alarms ({','.join(row)}) VALUES ({','.join('?' * len(row))})", [*row.values()])
        base.commit()
        base.execute("PRAGMA wal_checkpoint(TRUNCATE)")
        base.close()
        device.shell(f"run-as {PACKAGE} sh -c 'rm -f {DATA}/databases/alarms.db-wal {DATA}/databases/alarms.db-shm'")
        device.put(f"{DATA}/databases/alarms.db", pathlib.Path(folder, "alarms.db").read_bytes())


def open_route(device, route):
    device.shell(f"am start -S -W -n {PACKAGE}/{NAMESPACE}.MainActivity --es open_route '{route}'")
    time.sleep(2.5)


def shot_alarm(device, locale):
    """The alarm screen halfway through a sunrise of 30 minutes, in warm colors. The other alarms are off, else a missed one would take the screen."""
    prepare(device, locale, alarms_on=False)
    set_clock(device, "05110645.10")
    # The first start after a force-stop plans all alarms anew and would move the test alarm to tomorrow.
    open_route(device, "list")
    device.shell("input keyevent 3; input keyevent 223")
    time.sleep(1)
    wake_in = 7 * 3600 - int(device.shell("date +%s")) % 86400 - 2 * 3600  # 07:00 in Berlin summer time
    start, end = SUNRISE_COLORS
    device.shell(f"am broadcast -n {PACKAGE}/{NAMESPACE}.debug.TestAlarmReceiver --ei wakeIn {wake_in} --ei screenIn {wake_in - 1800} "
                 f"--ei volume 0 --ei ring 1 --es effect RISING_SUN --ei startColor {start} --ei endColor {end} --es name '{GREETING[locale]}'")
    time.sleep(8)


def shot_list(device, locale):
    demo_bar(device, "2140")
    open_route(device, "list")


def shot_editor(device, locale):
    demo_bar(device, "2140")
    open_route(device, "editor/1")
    device.tap(SUNRISE[locale])
    device.shell("input swipe 540 1700 540 1000 600")
    time.sleep(1.5)


def shot_world(device, locale):
    demo_bar(device, "2140")
    open_route(device, "worldClock")


def shot_timer(device, locale):
    prepare(device, locale, timers_on=True)
    demo_bar(device, "2140")
    open_route(device, "timer")


def shot_widgets(device, locale):
    """The home screen; empties it and adds the widgets through the settings of the app."""
    demo_bar(device, "2140")
    launcher = re.search(r"packageName=(\S+)", device.shell(
        "cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME")).group(1)
    device.shell(f"pm clear {launcher}; input keyevent 3")  # an empty home screen
    time.sleep(4)
    for label in PIN_WIDGETS[locale]:
        open_route(device, "settings?page=clocks")
        device.tap(label)
        time.sleep(1)
        device.tap(*PIN_BUTTONS)
        time.sleep(1)
    open_route(device, "list")
    device.shell("cmd wallpaper set-dim-amount 0.6; input keyevent 3")
    time.sleep(3)


# In the order in which the stores show them.
SHOTS = [("alarm", shot_alarm), ("list", shot_list), ("editor", shot_editor), ("world", shot_world),
         ("timer", shot_timer), ("widgets", shot_widgets)]


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("serial")
    parser.add_argument("--locale", choices=list(ALARMS))
    parser.add_argument("--only", default="")
    arguments = parser.parse_args()
    if not arguments.serial.startswith("emulator-"):
        raise SystemExit("only for emulators: the script replaces the alarms of the app")
    device = Device(arguments.serial)
    only = [name for name in arguments.only.split(",") if name]
    for locale in [arguments.locale] if arguments.locale else list(ALARMS):
        folder = ROOT / "app/fastlane/metadata/android" / locale / "images/phoneScreenshots"
        folder.mkdir(parents=True, exist_ok=True)
        set_system_language(device, locale)
        for number, (name, take) in enumerate(SHOTS, 1):
            if only and name not in only:
                continue
            prepare(device, locale)
            take(device, locale)
            picture = folder / f"{number}_{name}.png"
            shot = Image.open(io.BytesIO(device.adb("exec-out", "screencap", "-p")))
            shot.convert("RGB").save(picture, optimize=True)  # the stores refuse an alpha channel
            print(f"{locale} {picture.name}")
            device.shell("input keyevent 224; am broadcast -a com.android.systemui.demo -e command exit")


if __name__ == "__main__":
    main()
