"""Takes the pictures of the manual (docs/manual), in German and English, dark and light, on an emulator.

Usage: python tools/manual_screenshots.py <serial> [--locale de-DE|en-US] [--theme dark|light] [--only timer,card-menu]

Needs the same as store_screenshots.py: an emulator with Android 13 or newer whose adb shell may use `su 0` (an image
without Google Play), the debug build installed, and Python with Pillow. The pictures of the remote control also need
the debug build of the bridge (`./gradlew :bridge:assembleDebug`), which they install; they pair it with a made-up
server, so it never reaches one. Never run it on a real phone: it replaces all
alarms and settings of the app and changes the clock.

Each picture belongs to a placeholder `<!-- screenshot: <name> - ... -->` in docs/manual/de.md and en.md and is saved
as docs/manual/images/<de|en>/<name>-<dark|light>.png, at half the width of the screen. The buttons to tap are found
by their texts in the string resources of the app, so a changed text does not break the script, and a missing button
stops it with a message that names what is on the screen instead.
"""
import argparse
import io
import re
import time
from xml.etree import ElementTree

from PIL import Image

from store_screenshots import (
    ALARMS, DATA, GREETING, NAMESPACE, PACKAGE, ROOT, SUNRISE_COLORS, Device, demo_bar, open_route, preferences, prepare,
    set_clock, set_system_language, shot_widgets, shot_world,
)

WIDTH = 540
TIME_ZONE_NOTE = "0|android|1001|TimeZoneDetector|1000"
LANGUAGES = {"de-DE": "de", "en-US": "en"}
RES = ROOT / "app/src/main/res"
BRIDGE_NAMESPACE = f"{NAMESPACE}.bridge"
BRIDGE_PACKAGE = f"{BRIDGE_NAMESPACE}.debug"
BRIDGE_RES = ROOT / "bridge/src/main/res"
# A pairing link with a made-up server and a token of the right form: the bridge pairs without asking the server.
PAIR_LINK = "smartsunrise-bridge://pair?u=https%3A%2F%2Fsunrise.example.org&t=" + "x" * 43
# The remote control with the first three groups on and the guard window at its default of 12 hours, in the file of its own
# (RemotePermissions.kt), with the mark that the app has nothing to take over from the settings.
REMOTE_PERMISSIONS = {"remote_group_1": True, "remote_group_2": True, "remote_group_3": True, "remote_guard_hours": 12,
                      "moved_from_settings": True}


def strings(locale, res=RES):
    """The string resources of the app (or of the bridge, [res]) in [locale], English where a German text is missing."""
    texts = {}
    for folder in ["values"] + (["values-de"] if locale == "de-DE" else []):
        for node in ElementTree.parse(res / folder / "strings.xml").getroot().iter("string"):
            texts[node.get("name")] = (node.text or "").replace("\\'", "'").replace('\\"', '"')
    return texts


class Manual:
    """What every motif needs: the emulator, the language and the theme."""

    def __init__(self, device, locale, dark):
        self.device = device
        self.locale = locale
        self.dark = dark
        self.text = strings(locale)
        self.bridge_text = strings(locale, BRIDGE_RES)

    def prepare(self, **arguments):
        # Without this, setting the time zone in prepare() leaves the note "Time zone changed" in the status bar.
        self.device.shell("settings put global auto_time_zone 0")
        prepare(self.device, self.locale, dark=self.dark, **arguments)

    def tap(self, *names, index=0):
        self.device.tap(*[self.text[name] for name in names], index=index)

    def tap_text(self, *labels, index=0):
        self.device.tap(*labels, index=index)

    def boxes(self, check):
        """The bounds of all nodes on the screen for which [check] of the node is true."""
        self.device.shell("uiautomator dump /sdcard/u.xml")
        xml = self.device.adb("exec-out", "cat", "/sdcard/u.xml")
        return [[int(value) for value in re.findall(r"\d+", node.get("bounds"))]
                for node in ElementTree.fromstring(xml).iter("node") if check(node)]

    def tap_box(self, box):
        left, top, right, bottom = box
        self.device.shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
        time.sleep(1.5)

    def swipe_up(self, distance=700):
        self.device.shell(f"input swipe 540 1800 540 {1800 - distance} 600")
        time.sleep(1.5)

    def scroll_to(self, name, top=500):
        """Scrolls until the text [name] is on the screen, then moves it up to about [top]."""
        label = self.text[name]
        for _ in range(8):
            boxes = [box for text, box in self.device.nodes() if text == label]
            if boxes and boxes[0][1] < 2100:
                lift = boxes[0][1] - top
                if lift > 50:
                    self.device.shell(f"input swipe 540 1600 540 {1600 - lift} 900")
                    time.sleep(1.5)
                return
            self.swipe_up()
        raise SystemExit(f"not found by scrolling: {label}")


def welcome_permissions(m):
    """The second page of the first start, with the permissions still to allow."""
    # The app greets only a fresh install that was never updated, so install it anew. The first start makes the
    # database that prepare() fills.
    apk = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
    m.device.adb("uninstall", PACKAGE)
    m.device.adb("install", str(apk))
    m.device.shell(f"am start -W -n {PACKAGE}/{NAMESPACE}.MainActivity")
    time.sleep(4)
    m.prepare(settings={"tutorial_done": False, "editor_mode_chosen": False})
    m.device.shell(f"pm revoke {PACKAGE} android.permission.POST_NOTIFICATIONS; cmd deviceidle whitelist -{PACKAGE}")
    demo_bar(m.device, "2140")
    m.device.shell(f"am start -S -W -n {PACKAGE}/{NAMESPACE}.MainActivity")
    time.sleep(3)
    m.device.shell("input swipe 950 1200 100 1200 300")
    time.sleep(2)


def setup_card(m):
    """The setup card on top of the list, with one step left."""
    m.prepare()
    m.device.shell(f"pm revoke {PACKAGE} android.permission.POST_NOTIFICATIONS")
    demo_bar(m.device, "2140")
    open_route(m.device, "list")
    # The app asks for the permission at once; without an answer the card shows the step as open.
    m.device.shell("input keyevent 4")
    time.sleep(1.5)


def add_menu(m):
    m.prepare()
    demo_bar(m.device, "2140")
    open_route(m.device, "list")
    m.tap("alarm_add")


def editor_simple(m):
    m.prepare(settings={"simple_editor": True})
    demo_bar(m.device, "2140")
    open_route(m.device, "editor/1")


def preview_adjust(m):
    m.prepare()
    demo_bar(m.device, "2140")
    open_route(m.device, "editor/1")
    m.tap("editor_section_sunrise")
    m.scroll_to("sunrise_time_lapse")
    m.tap("sunrise_time_lapse")
    # The preview takes 20 seconds, and finding the two buttons takes some of them: the sun should be up, but the sky not
    # white yet.
    m.tap("sunrise_adjust")
    # The look a new alarm starts with; the sample alarms are simple ones.
    m.tap("sunrise_variant_extended")


def variety(m):
    m.prepare()
    demo_bar(m.device, "2140")
    open_route(m.device, "editor/1")
    m.tap("editor_section_sunrise")
    m.scroll_to("sunrise_variation", top=700)
    m.tap("sunrise_variation")


def sound_picker(m):
    m.prepare()
    demo_bar(m.device, "2140")
    open_route(m.device, "editor/1")
    m.tap("alarm_sound")
    m.tap("alarm_sound_default")
    m.scroll_to("alarm_sound_default", top=720)


def alarm_screen(m):
    """The ringing alarm over a sunrise that started 30 minutes before."""
    m.prepare(alarms_on=False)
    set_clock(m.device, "05110659.40")
    # The first start after a force-stop plans all alarms anew and would move the test alarm to tomorrow.
    open_route(m.device, "list")
    m.device.shell("input keyevent 3; input keyevent 223")
    time.sleep(1)
    start, end = SUNRISE_COLORS
    m.device.shell(f"am broadcast -n {PACKAGE}/{NAMESPACE}.debug.TestAlarmReceiver --ei wakeIn 5 --ei screenIn -1795 "
                   f"--ei volume 0 --ei ring 1 --es effect RISING_SUN --ei startColor {start} --ei endColor {end} "
                   f"--es name '{GREETING[m.locale]}'")
    time.sleep(14)


def switch_off_dialog(m):
    m.prepare()
    demo_bar(m.device, "2140")
    open_route(m.device, "list")
    switches = m.boxes(lambda node: node.get("checkable") == "true" and node.get("checked") == "true")
    if not switches:
        raise SystemExit("no switched on alarm on the list")
    m.tap_box(switches[0])


def card_menu(m):
    m.prepare()
    demo_bar(m.device, "2140")
    open_route(m.device, "list")
    # The label names time and name of the alarm, such as "More actions for 06:30 Work".
    prefix = m.text["alarm_more_actions_for"].split("%s")[0]
    name = ALARMS[m.locale][0]
    m.tap_box(m.boxes(lambda node: node.get("content-desc", "").startswith(prefix)
                      and node.get("content-desc", "").endswith(name))[0])


def timer(m):
    m.prepare(timers_on=True)
    demo_bar(m.device, "2140")
    open_route(m.device, "timer")


def stopwatch(m):
    # Paused after three laps; the screen works out the time of each lap from the totals.
    m.prepare(settings={"stopwatch": "252370;;78410,159920,243150"})
    demo_bar(m.device, "2140")
    open_route(m.device, "stopwatch")


def world_clock_map(m):
    m.prepare()
    shot_world(m.device, m.locale)


def widgets_home(m):
    m.prepare()
    shot_widgets(m.device, m.locale)


def games_grid(m):
    m.prepare()
    demo_bar(m.device, "2140")
    open_route(m.device, "games")


def backup_restore(m):
    """Saves a backup through the file picker of the system, then opens it again, up to the question."""
    m.prepare()
    demo_bar(m.device, "2140")
    # Old backups would stand beside the new one in the picker: only one file with the suggested name may be there.
    # A picker left open by a stopped run would cover the app.
    m.device.shell("rm -f /sdcard/Download/smart-sunrise-backup-*; am force-stop com.google.android.documentsui; "
                   "am force-stop com.android.documentsui")
    open_route(m.device, "settings?page=backup")
    m.tap("backup_export")
    time.sleep(3)
    # The file picker of the system suggests a name with the date; keep it and save.
    m.tap_box(m.boxes(lambda node: node.get("resource-id", "").endswith(":id/button1")
                      or node.get("text", "").upper() in ("SAVE", "SPEICHERN"))[-1])
    time.sleep(3)
    m.device.shell("input keyevent 4")  # the note "Backup saved"
    time.sleep(1)
    m.tap("backup_import")
    time.sleep(3)
    m.tap_box(m.boxes(lambda node: node.get("text", "").startswith("smart-sunrise-backup-"))[0])
    time.sleep(3)


def prepare_remote(m):
    """The sample alarms with the remote control switched on, the debug bridge installed and no earlier commands."""
    m.device.adb("install", "-r", str(ROOT / "bridge/build/outputs/apk/debug/bridge-debug.apk"))
    m.prepare()
    m.device.put(f"{DATA}/files/datastore/remote-permissions.preferences_pb", preferences(REMOTE_PERMISSIONS))
    m.device.shell(f"run-as {PACKAGE} rm -f {DATA}/files/remote-state.json {DATA}/files/remote-log.json")


def remote_command(m, op, alarm_id=None):
    """Runs one command through the executor of the app, as the bridge would, by the debug-only TestRemoteReceiver."""
    alarm = f" --ei alarmId {alarm_id}" if alarm_id else ""
    m.device.shell(f"am broadcast -n {PACKAGE}/{NAMESPACE}.debug.TestRemoteReceiver --es op {op}{alarm} --es client claude")
    time.sleep(3)


def remote_settings(m):
    """The page Remote control, with one command in the log, so that the last command shows a time."""
    prepare_remote(m)
    demo_bar(m.device, "2140")
    remote_command(m, "state.snapshot")
    open_route(m.device, "settings?page=remote")


def remote_notification(m, op, alarm_id):
    """The notification shade with the one notification [op] on [alarm_id] leads to."""
    prepare_remote(m)
    demo_bar(m.device, "2140")
    open_route(m.device, "list")
    m.device.shell("input keyevent 3")
    # The shade shows every notification: put away those of the emulator itself, such as "Serial console enabled" or
    # the keyboard layout after a cold start.
    for key in m.device.shell("cmd notification list").split():
        if f"|{PACKAGE}|" not in key:
            m.device.shell(f"cmd notification snooze --for 86400000 '{key}'")
    remote_command(m, op, alarm_id)
    m.device.shell("cmd statusbar expand-notifications")
    time.sleep(2)


def remote_approval(m):
    # Sunday 21:40: "Work" rings on Monday at 6:30, within the guard window, so switching it off waits for a tap.
    remote_notification(m, "alarm.disable", 1)


def remote_undo(m):
    # "Weekend" rings on Saturday, far outside the guard window, so switching it off goes through with Undo.
    remote_notification(m, "alarm.disable", 3)


def prepare_bridge(m, over_app=False):
    """
    A fresh debug bridge beside the app with the remote control on, everything on its check list done, and its question
    before pairing on the screen: over the page Remote control of the app with [over_app], else over the home screen.
    The page of the app names no app, unlike the list, whose title would read "Smart Sunrise Debug".
    """
    prepare_remote(m)
    # The app plans its alarms anew when it starts and tells the bridge, which would then try the made-up server and
    # show "Server not reachable". So start the app first and let that pass, then give the bridge a fresh start.
    open_route(m.device, "list")
    time.sleep(8)
    m.device.shell(f"pm clear {BRIDGE_PACKAGE}; pm grant {BRIDGE_PACKAGE} android.permission.ACCESS_LOCAL_NETWORK; "
                   f"cmd deviceidle whitelist +{BRIDGE_PACKAGE}")
    demo_bar(m.device, "2140")
    if over_app:
        open_route(m.device, "settings?page=remote")
    else:
        m.device.shell("input keyevent 3")
        time.sleep(1)
    m.device.shell(f"am start -W -a android.intent.action.VIEW -d '{PAIR_LINK}' {BRIDGE_PACKAGE}")
    time.sleep(2.5)


def bridge_pair_dialog(m):
    """The question of the bridge before it pairs, opened by a pairing link, as if it came from a message."""
    prepare_bridge(m, over_app=True)


def bridge_main(m):
    """The screen of the bridge, paired with the made-up server and not yet in touch with it."""
    prepare_bridge(m)
    # The dialog of the platform writes its buttons in capitals.
    confirm = m.bridge_text["pair_confirm"]
    m.tap_text(confirm, confirm.upper())
    time.sleep(1.5)
    m.device.shell(f"am start -W -n {BRIDGE_PACKAGE}/{BRIDGE_NAMESPACE}.MainActivity")
    time.sleep(3)


# The names of the placeholders in the manual, in the order of its chapters.
SHOTS = [
    ("welcome-permissions", welcome_permissions), ("setup-card", setup_card), ("add-menu", add_menu),
    ("editor-simple", editor_simple), ("preview-adjust", preview_adjust), ("variety", variety),
    ("sound-picker", sound_picker), ("alarm-screen", alarm_screen), ("switch-off-dialog", switch_off_dialog),
    ("card-menu", card_menu), ("timer", timer), ("stopwatch", stopwatch), ("world-clock-map", world_clock_map),
    ("widgets-home", widgets_home), ("games-grid", games_grid), ("backup-restore", backup_restore),
    ("remote-settings", remote_settings), ("bridge-main", bridge_main), ("bridge-pair-dialog", bridge_pair_dialog),
    ("remote-approval", remote_approval), ("remote-undo", remote_undo),
]


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("serial")
    parser.add_argument("--locale", choices=list(LANGUAGES))
    parser.add_argument("--theme", choices=["dark", "light"])
    parser.add_argument("--only", default="")
    arguments = parser.parse_args()
    if not arguments.serial.startswith("emulator-"):
        raise SystemExit("only for emulators: the script replaces the alarms of the app")
    only = [name for name in arguments.only.split(",") if name]
    unknown = set(only) - {name for name, _ in SHOTS}
    if unknown:
        raise SystemExit(f"unknown pictures: {sorted(unknown)}")
    device = Device(arguments.serial)
    for locale in [arguments.locale] if arguments.locale else list(LANGUAGES):
        folder = ROOT / "docs/manual/images" / LANGUAGES[locale]
        folder.mkdir(parents=True, exist_ok=True)
        set_system_language(device, locale)
        for theme in [arguments.theme] if arguments.theme else ["dark", "light"]:
            manual = Manual(device, locale, dark=theme == "dark")
            for name, take in SHOTS:
                if only and name not in only:
                    continue
                take(manual)
                device.shell(f"cmd notification snooze --for 86400000 '{TIME_ZONE_NOTE}'")
                time.sleep(1.5)
                picture = folder / f"{name}-{theme}.png"
                shot = Image.open(io.BytesIO(device.adb("exec-out", "screencap", "-p"))).convert("RGB")
                shot = shot.resize((WIDTH, round(shot.height * WIDTH / shot.width)), Image.LANCZOS)
                # 256 colours look the same here, also in the soft light of the sunrise, at 40 % of the size.
                shot = shot.quantize(256, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.FLOYDSTEINBERG)
                shot.save(picture, optimize=True)
                print(f"{locale} {picture.relative_to(ROOT)}")
                device.shell("input keyevent 4; input keyevent 224; am broadcast -a com.android.systemui.demo -e command exit")


if __name__ == "__main__":
    main()
