# Smart Sunrise manual

This manual shows you step by step how to use Smart Sunrise. It explains how things work and does not list every
option. The complete list of functions is in [features.md](../features.md).

Deutsche Fassung: [de.md](de.md)

Names you see in the app are written in bold, exactly as the app shows them in English.

## Contents

1. [Install and first start](#1-install-and-first-start)
2. [Set your first alarm](#2-set-your-first-alarm)
3. [Adjust the light](#3-adjust-the-light)
4. [Sound, snooze and the task to stop](#4-sound-snooze-and-the-task-to-stop)
5. [Skip a day, copy, lock, templates](#5-skip-a-day-copy-lock-templates)
6. [Timer and stopwatch](#6-timer-and-stopwatch)
7. [World clock](#7-world-clock)
8. [Widgets](#8-widgets)
9. [Games](#9-games)
10. [Back up and restore, also onto a new phone](#10-back-up-and-restore-also-onto-a-new-phone)
11. [Remote control by an assistant](#11-remote-control-by-an-assistant)
12. [FAQ](#12-faq)

## 1. Install and first start

### Install the app

Smart Sunrise needs Android 8.0 or newer. It is not in the Play Store and not on F-Droid yet.

1. Open the Releases page of the project on GitHub. The link is in the [README](../../README.md#installation).
2. Download the APK file of the latest version.
3. Open the file. Android asks once whether your browser or file manager may install apps. Allow it.
4. Tap Install.

If you use the app Obtainium, you can add the address of the project there instead. Obtainium then installs new
versions for you.

### Install a new version

Install a new version over the old one: download the APK of the new version from the Releases page and open it. Your
alarms, templates and settings stay. Obtainium reports new versions by itself and installs them for you.

Under **Settings**, **About & licenses**, **Updates** you find your version's way to updates. If you installed the APK
by hand, **Look for a new version** opens the latest release in your browser.

### The first start

When you open the app for the first time, a short introduction with three pages appears.

1. The first page says hello. Tap **Next**.
2. The second page is called **So that the alarm rings for sure**. It lists the permissions an alarm needs, for
   example **Notifications** and **Battery without restrictions**. Tap **Allow** next to each entry. The app takes
   you to the right place in the system settings. Switch the permission on there and go back. The entry then shows
   **Allowed**.
3. The third page asks **How do you want to set alarms?**
   - **Simple** shows only the most important settings: time, days, sunrise, sound and snooze.
   - **Detailed** shows all settings.

   If you are not sure, choose **Simple**. You can change this later at any time.
4. Tap **Start tour** for a short guided tour, or **Skip**.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/welcome-permissions-light.png">
  <img src="images/en/welcome-permissions-dark.png" width="270" alt="the second page of the introduction with the permissions and their Allow buttons">
</picture>

Which permissions the list shows depends on your phone. Older Android versions grant some of them by themselves.

### The guided tour

The tour darkens the app and leaves one spot bright. It explains that spot. When it says "Tap the marked spot", tap
the bright spot. Tap **Next** to go on, or **End tour** to stop.

You can start the introduction again later: tap the gear symbol at the top of the alarm list to open **Settings**,
then **System and diagnostics**, then **Start the introduction again**.

### Change the editor later

Open **Settings**, then **Appearance**. Under **Alarm editor**, choose **Simple** or **Detailed**.

### If a permission is missing later

If a permission is missing, the alarm list shows a card called **Setup**. Tap **Fix** next to a step, and the app
takes you to the right place.

On Xiaomi phones the card also shows **Check the Xiaomi settings**. The app cannot read these switches, so tap
**Done** once you have set them. The step does not go away by itself.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/setup-card-light.png">
  <img src="images/en/setup-card-dark.png" width="270" alt="the Setup card at the top of the alarm list with a Fix button">
</picture>

## 2. Set your first alarm

1. Open the **Alarms** tab at the bottom.
2. Tap the plus button. A menu opens with ready-made alarms:
   - **Normal alarm**: sound only, no light.
   - **Gentle sunrise**: the screen slowly gets brighter before the sound starts.
   - **Hard to wake**: louder and longer, with sums you must solve to stop it, and one snooze.
   - **New empty alarm**: an alarm with the normal settings.

   If you have no alarm yet, you can also tap **Add first alarm**.
3. The time picker opens. Set the time and tap **OK**. The small keyboard symbol lets you type the time instead.
4. Under **Repeat**, tap the days on which the alarm should ring. If you choose no day, the alarm rings only once.
5. Under **Name**, you can give the alarm a name, for example "Work".
6. Check the other settings. In the simple editor these are **Sunrise before the alarm**, the sound with its
   **Volume**, **Snooze**, **Vibration** and **Task to stop**.
7. Tap **Save** at the top right.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/add-menu-light.png">
  <img src="images/en/add-menu-dark.png" width="270" alt="the open plus menu with the ready-made alarms and New empty alarm">
</picture>
<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/editor-simple-light.png">
  <img src="images/en/editor-simple-dark.png" width="270" alt="the simple editor with time, days, sunrise switch and sound">
</picture>

The list now shows the alarm as a card, and a short note tells you how long it is until the alarm rings, for example
"Rings in 9 h 12 min".

If the alarm was switched off, the app asks **Should the alarm be on or off after saving?** Tap **On**.

Good to know:

- The switch on a card turns the alarm on or off.
- Tap a card to change the alarm.
- For an alarm without days, the switch **Delete after the alarm has rung** removes it after it has rung.
- Want more settings? Tap **Show all settings** at the end of the simple editor. This shows all settings for this one
  alarm.

## 3. Adjust the light

The light is the special part of Smart Sunrise: before the alarm time, the screen slowly turns from a deep red orange
to a bright white, like a sunrise. Put the phone so that you can see the screen from your bed.

All of this is in the detailed editor. In the simple editor, tap **Show all settings** first.

### Switch the sunrise on and set its time

1. Open the alarm and tap the section **Sunrise**.
2. Switch on **Sunrise before the alarm**.
3. With **Starts before the alarm**, choose how many minutes before the alarm time the light begins. The app shows
   which range is recommended.
4. With **Brightness**, choose how bright the screen gets at the end.

### Choose the effect and the colors in the preview

1. In the section **Sunrise**, tap **Adjust and preview**. The sunrise now plays on the full screen, faster than at
   night.
2. Tap **Adjust**. A small window opens. Drag it by its title if it is in the way.
3. Choose **Simple** or **Extended** at the top. New alarms start with the extended sun. Extended uses the graphics
   chip and usually needs a little more battery: on our test phone, with the default settings, less than 1 % more in
   half an hour of light. The exception is the extended **Fractal** with high quality and 60 pictures per second: it can
   take up to 10 % in the same time. Switching keeps the effect and its settings. If an effect stutters on your
   phone, take **Simple**.
4. Choose an effect under **Effect**. **Simple** has:
   - **Fade**: the whole screen changes color.
   - **Sun**: a sun rises from the edge.
   - **Plasma**: soft clouds of color drift across the screen.
   - **Fractal**: an endless zoom into a colorful pattern.

   **Extended** has:
   - **Fade**: the same colors, with soft clouds drifting slowly across them. **Clouds** sets how thick they are,
     **Speed of the clouds** how fast they drift.
   - **Sun**: the same sun with **Rays**, **Shimmer** like hot air at its edge, and **Glow**, which makes the edge softer.
     Set each to 0 % to leave it out.
   - **Plasma**: the same clouds of color, swirled into each other. **Swirl** sets how strongly.
   - **Fractal**: the same zoom, more even and sharper. **Depth** sets how far it goes into each place.
   - **Light play**: light flows out of the rising sun as rays, an aurora or clouds. **Journey** goes from the aurora
     over clouds to rays, **Layered** shows all three at once.

   In front of the **Sun** you can place a **Landscape** in both kinds. **Silhouette** draws it dark and clear, **Haze** soft
   and brighter. Below that you set its height and the strength of the haze. With **Simple** the picture stands still, with
   **Extended** the landscape moves, and you set how much. By day the landscape has colors of its own, tinted by the
   end color of the light. While the phone lies flat, you see only the sun. You can choose:
   - **Sea**: waves reflect the light, with a sailing boat and a distant coast.
   - **Desert**: broad, round dunes with a small caravan. In motion it walks on, sand blows over the crests, and later the
     hot air shimmers.
   - **Forest**: a clearing among spruces. In motion the tops sway, mist drifts by, and a few dim fireflies glow at the start.
   - **Lake**: hills and sky are mirrored in the water, with reeds and a swan. In motion small waves run, the swan
     glides past, and mist drifts along the hills.
   - **City**: rows of houses with dimly lit windows until the day has come. In motion they go on and off one by one, and
     smoke rises.
   - **Low mountains**: wooded ridges with haze in the valleys. In motion, strands of mist drift through, and two buzzards
     circle.
   - **High mountains**: the first light glows on the summits and moves down into the valley. In motion, clouds drift between
     the ranges, and snow blows off the left summit.

   The settings of the effect are below it. All extended effects share these: with **Pulse with the sound** (Off, Gentle,
   Medium, Strong) the light moves along with the alarm sound. You can raise **Resolution** (for the
   fractal **Quality**) and **Frame rate**, which costs more battery. If your phone cannot draw an extended effect, the alarm shows the simple variant of the same
   effect, for the light play the plasma.
5. Tap a round color button to choose a color on the color wheel. With **Fade between two colors** switched on, the
   light moves from the start color to the end color.
6. The sun button turns the screen to full brightness while the preview is open, so you see the real colors.
7. Tap **Close** when you are done.
8. Tap **Save** in the editor. Only then are your changes kept.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/preview-adjust-light.png">
  <img src="images/en/preview-adjust-dark.png" width="270" alt="the full-screen preview with the sun effect and the open Adjust window">
</picture>

### Variety from day to day

An alarm with days can look different every morning. In the section **Sunrise**, choose under **Variety from day to
day**:

- **Off**: the same look every day.
- **Rotate**: each day shows the next of the effects you tick. They are listed under
  **Simple** and **Extended**. Extended effects join only when you tick them.
- **Random**: a new simple effect every day, from fade, sun, plasma and fractal. Switch on **Random colors too** for new colors as well.
- **Per day**: each weekday gets its own look. Choose the day in the preview under **Adjust and preview**. There you
  can also choose **Random on this day**, or copy one look with **Apply to all days**.

The brightness and the start time always stay as you set them.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/variety-light.png">
  <img src="images/en/variety-dark.png" width="270" alt="the Variety from day to day choice in the Sunrise section">
</picture>

### More light options

- **Light only while it is dark**: the light ends as soon as the room is bright anyway. The alarm still rings on time.
  With **When the sensor cannot see**, you choose what happens when the phone lies on its face.
- **Camera LED**: in the section **Signals**, the LED of the camera can shine as well. With **Grow gradually
  brighter**, it gets brighter slowly, if your phone can dim it.
- **Start without a bright moment**: does your phone light up brightly for a moment before the sunrise starts? Open
  **Settings**, then **Alarms**, and switch this on. Android then opens a list of apps: choose Smart Sunrise there and
  allow it to display over other apps. Without that, the light starts as before.

## 4. Sound, snooze and the task to stop

### Choose the sound

1. Open the alarm and tap the section **Sound**.
2. Tap the current sound. A list opens with, for example:
   - **System alarm sound**, the normal alarm sound of your phone
   - **System sound …**, another sound of your phone
   - **Own file …**, an audio file of your own
   - **Bird sounds**, **Sea sounds** and **Signals**, which come with the app
3. Tap a sound and then **OK**.
4. Set the **Volume**. With **Fade in sound** switched on, the sound starts quietly and gets louder.

The play button lets you listen to the sound. Some sounds, such as **Artificial bird**, are made by the app itself
and have their own settings, for example **Adjust the bird**.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/sound-picker-light.png">
  <img src="images/en/sound-picker-dark.png" width="270" alt="the list of sounds with the system sounds, own file and the bundled sounds">
</picture>

You want a quiet sound already during the sunrise? In the section **Sound before the alarm**, switch on **Play a quiet
sound before the alarm**.

### Snooze and ringing

In the section **Ringing**:

- **Snooze**: how many minutes the alarm waits before it rings again.
- **Snoozes allowed**: how often you may snooze.
- **Keep the light on while snoozing**: the screen stays bright while you snooze.
- **Ring duration**: how long the alarm rings if you do nothing.
- **Repeats without a reaction**: how often it rings again if nobody reacts.

**Vibration** and its **Strength** are in the section **Signals**.

### The task to stop

If you switch off the alarm in your sleep, a small task helps you to wake up. In the section **Task to stop**, choose:

- **None**: no task.
- **Sums**: solve a few sums.
- **Drag the sun**: drag the sun over the horizon into a circle.
- **Remember the order**: watch tiles light up and tap them in the same order.
- **Shake**: shake the phone.

With **Difficulty**, choose **Easy**, **Medium** or **Hard**. Tap **Try it out** to test the task right away.

Only stopping needs the task. Snoozing stays free, and the alarm still ends after its ring time. If a screen reader is
on, the app gives you a sum instead.

### When the alarm rings

The alarm screen shows two buttons:

- **Snooze**: the alarm rings again a few minutes later.
- **Stop**: ends the alarm. If a task is set, you solve it first.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/alarm-screen-light.png">
  <img src="images/en/alarm-screen-dark.png" width="270" alt="the ringing alarm screen with Snooze and Stop over the sunrise">
</picture>

While the light is still rising, the notification already has the buttons **Stop** and **Light off**. **Light off**
ends only the light, and the alarm still rings at its time.

You can also use the volume keys: open **Settings**, then **Alarms**, then **Volume keys on the alarm screen**, and
choose **No action**, **Snooze** or **Stop**.

## 5. Skip a day, copy, lock, templates

### Skip a day

You are on holiday tomorrow but want the alarm again the day after?

1. Tap the switch of the alarm.
2. The app asks **Switch off the alarm?**
3. Tap **Skip once on** with the date. The alarm stays on and only skips that one day.

The card then shows which day it skips. If you change your mind, tap the switch again. The question then offers to
ring on that day after all.

If you tap **Switch this alarm off** instead, the alarm is off until you switch it on again.

The question only appears while **Ask when switching off a repeating alarm** is on under **Settings** and **Alarms**.
It is on from the start.

You can also skip from a notification. Switch on **Notify one hour before ringing** under **Settings** and
**Notifications**. It is off from the start. A notification then appears one hour before the alarm. Its button
**Skip once** skips the coming alarm.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/switch-off-dialog-light.png">
  <img src="images/en/switch-off-dialog-dark.png" width="270" alt="the question when switching off a repeating alarm, with Skip once and Switch this alarm off">
</picture>

### The menu of an alarm

Tap the three dots on a card, or press and hold the card. The menu has:

- **Duplicate**: opens a copy with all settings. Change what you like and tap **Save**.
- **Save as template**: keeps all settings of this alarm, so you can start new alarms from them.
- **Choose lock**: protects the alarm.
- **Delete**: deletes the alarm.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/card-menu-light.png">
  <img src="images/en/card-menu-dark.png" width="270" alt="the open menu of an alarm card with Duplicate, Save as template, Choose lock and Delete">
</picture>

### Delete and undo

Swipe a card from right to left, or choose **Delete** in its menu. For a short time, the button **Undo** brings the
alarm back.

### Lock an alarm

Choose **Choose lock** in the menu of a card:

- **Unlocked**: the alarm can be changed and deleted.
- **Delete-protected**: the alarm can be changed, but not deleted.
- **Fully locked**: the alarm can only be switched on and off.

### Templates

1. In the menu of a card, choose **Save as template**.
2. Next time you tap the plus button, your template appears in the menu, below the ready-made ones.
3. Tap it, set the time and save.

To delete a template, tap the bin symbol next to it in the plus menu.

### Sort the list

Tap the sort symbol at the top of the alarm list. Choose **Time of day**, **Next alarm**, **Name** or **Created**, and
**Ascending** or **Descending**.

## 6. Timer and stopwatch

Both keep running when you close the app or restart the phone.

### Timer

1. Open the **Timer** tab at the bottom.
2. Swipe the three wheels to set hours, minutes and seconds. Or tap one of the fixed times or the times you used
   last.
3. Tap the play button.

A ring shows the remaining time. Tap or drag on the ring to change the time. The buttons pause or stop the timer, and
a button such as "+1 min" adds time. Switch on **Screen on** if the screen should stay on.

When the time is up, the timer rings. You can stop it in the app or in the notification.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/timer-light.png">
  <img src="images/en/timer-dark.png" width="270" alt="the running timer with its ring, the Screen on switch and the buttons">
</picture>

The gear symbol opens **Timer settings**. There you choose the sound, **Vibrate as well**, **Time before a timer gives
up**, the fixed **Times**, the **Time the add button gives**, and **Forget the times used last**.

An alarm always comes first: while an alarm can be heard, the timer stays silent and rings afterwards.

### Stopwatch

1. Open the **Stopwatch** tab at the bottom.
2. Tap the play button to start.
3. Tap the flag button for a new lap. The laps appear in a table with **Lap**, **Lap time** and **Total**.
4. Pause it with the pause button, and reset it to zero with the reset button. **Undo** brings the time back.

As long as the stopwatch is not at zero, it also shows in the notification and on the lock screen, with buttons that work without
unlocking.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/stopwatch-light.png">
  <img src="images/en/stopwatch-dark.png" width="270" alt="the stopwatch with a few laps in the table">
</picture>

The gear symbol opens **Stopwatch settings**. Under **Effects**, tap **Add effect** to let a short effect play on the
time, for example a pulse every minute.

## 7. World clock

The world clock shows the time in other cities.

1. Open the **World clock** tab at the bottom, or swipe across the background of the alarm list.
2. Tap the plus button. The window **Add a clock** opens.
3. Type a city into **Search for a city**. The search also finds countries and ignores accents.
4. Tap the city. Its clock now appears in the list.

Each clock shows the time, the day and the difference to your own time.

### Change the layout

Tap the layout symbol at the top and choose **List**, **Compact**, **Tiles** or **Map**. The map shows where it is
day and night right now. **Here** marks where you are.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/world-clock-map-light.png">
  <img src="images/en/world-clock-map-dark.png" width="270" alt="the world clock with the map of day and night above a compact list">
</picture>

### Color and removing

Tap the three dots on a clock, or press and hold it. Choose **Choose a color**, **Standard color** or **Remove**. You
can also swipe a clock aside to remove it. **Undo** brings it back.

## 8. Widgets

Smart Sunrise has two widgets for the home screen:

- **Next alarm**: shows your next alarm, how long until it rings and when its sunrise starts.
- **Clock**: shows the time and, if there is enough room, the date. It adapts to any size.

### Add a widget

1. Open **Settings**, then **Clocks and widgets**.
2. Tap **Add the clock widget** or **Add the “Next alarm” widget**.
3. Confirm the question of your home screen.

If your home screen does not allow this, the app tells you. Then add the widget the usual way: press and hold a free
spot on the home screen, choose the widgets and look for Smart Sunrise.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/widgets-home-light.png">
  <img src="images/en/widgets-home-dark.png" width="270" alt="the home screen with the Next alarm widget and the clock widget">
</picture>

### Change the look of the clock widget

Open **Settings**, then **Clocks and widgets**, then **Clock widget look**. A preview shows each change. You can
change, for example:

- the **Background**, with its color and opacity
- the **Time** and the **Date**, each with its own font and color
- an **Own text** above, below or beside the clock
- **Show the saved world clocks** to show your world clocks in the widget

Where the system allows widgets of other apps on the lock screen, both widgets can go there as well.

## 9. Games

Smart Sunrise hides a few little games, for a short break or to wake up.

1. Open **Settings**, then **About & licenses**.
2. Tap the app icon five times quickly.
3. **Little games** opens.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/games-grid-light.png">
  <img src="images/en/games-grid-dark.png" width="270" alt="the Little games screen with a picture for each game">
</picture>

Under **Games** you find nine games:

- **Sunrise hopper**: keep the sun in the air between the clouds.
- **Snooze hunt**: tap the alarm clocks before they ring.
- **Early bird**: catch worms and dodge falling alarm clocks.
- **Rooster against alarm**: stop the ringing clock as fast as you can, alone or with two players.
- **Sun 2048**: swipe tiles together up to the full sun.
- **Time sense**: stop a hidden watch at the right moment.
- **Star signs**: tap the stars in the order they lit up.
- **Counting sheep**: tap when a sheep is over the fence.
- **Light beam**: turn mirrors until the morning sun reaches the window.

Tap a game, then **Start**. Each game keeps its **Best results**. If you leave the app or an alarm rings, the game
pauses. Tap **Go on** to continue.

You can sort the games by **Name**, **Recent** or **Most played**, and switch **Sounds** and **Vibration**
on or off.

Under **Training** you can practise the four tasks that stop an alarm, without an alarm. Choose the level on the start
card. Each level keeps its own best times.

## 10. Back up and restore, also onto a new phone

A backup is one file with your alarms, templates, settings and game scores.

### Save a backup

1. Open **Settings**, then **Back up and restore**.
2. Tap **Save a backup**.
3. Choose a place for the file and confirm.
4. The app reports **Backup saved**.

Keep a copy outside the phone, for example on a computer. Otherwise the backup is lost together with the phone.

The file is not encrypted. It contains the names of your alarms.

### Back up every day

The app can write a backup into a folder on its own, once a day. This is off at first.

1. Open **Settings**, then **Back up and restore**.
2. Under **Automatic backup**, switch on **Back up every day**.
3. Choose a folder and allow access. The first backup follows right away.

The last seven files stay in the folder, the app deletes older ones. It only ever deletes files it wrote itself.
Smart Sunrise has no internet access. But if the folder is in Nextcloud, or another app uploads it, the backup also
ends up outside the phone.

If saving fails, for example because the folder was deleted, the page says so. After three days without a backup, a
silent notification **Daily backup not saved** appears as well. Tap it and choose the folder again. On a new phone,
choose the folder again too.

### Restore a backup

1. Open **Settings**, then **Back up and restore**.
2. Tap **Restore a backup** and choose the file.
3. The app asks **Restore this backup?** and shows the date of the file and what it holds.
4. Choose one of two ways:
   - **Add**: the alarms and templates of the file join yours. Your settings stay as they are.
   - **Replace everything**: deletes your alarms, templates, settings and scores, and takes those of the file
     instead. Confirm with **Replace**.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/backup-restore-light.png">
  <img src="images/en/backup-restore-dark.png" width="270" alt="the question Restore this backup? with the date, the contents, Add and Replace everything">
</picture>

While an alarm rings, shows its light or snoozes, the app does not restore. Stop the alarm first.

Not in the backup:

- Sound files of your own. An alarm whose sound file is missing rings with the alarm sound of the system.
- A running timer and the stopwatch.
- What the remote control may do and its guard window (chapter 11). On a new phone, you switch it on again yourself.

### Move to a new phone

1. On the old phone, save a backup as described above.
2. Copy the file to the new phone, for example with a cable through a computer.
3. Install Smart Sunrise on the new phone (see chapter 1) and go through the first start. Allow all permissions there.
4. Restore the backup. On an empty new phone, **Replace everything** takes over everything, also your settings.
5. Check your alarms. If an alarm used a sound file of your own, copy that file to the new phone and choose it again.

If Android's own backup is switched on in the system, it also includes your alarms, templates and settings, but not what
the remote control may do. The backup file is the way you control yourself.

## 11. Remote control by an assistant

With the remote control, an assistant such as Claude can read and change your alarms from another device. Instead of
Claude, any other program that speaks MCP (the Model Context Protocol) works too. You ask, for example, "Which alarms
ring tomorrow?" or say "Skip my alarm tomorrow".

The remote control is off from the start. You only need it if you run a server of your own, for example at home next to
Home Assistant. Without the remote control, Smart Sunrise works just as usual.

The remote control and the bridge exist from version 1.1.0 on.

### What you need

- **Smart Sunrise Bridge**: a small companion app on the same phone. Only the bridge has internet access; Smart Sunrise
  itself still has none. From the first release with the remote control on, you find it on the Releases page as the
  file `smart-sunrise-bridge-<version>.apk`. Take it from the same source as Smart Sunrise, best from the same
  release. Both apps must be signed with the same key, otherwise Smart Sunrise does not let the bridge in.
- A server of your own with sunrise-mcp: a small program from this project that you run yourself. There is no
  public service. The server needs an https address with a certificate that Android trusts. It should only be
  reachable from your home network or through a VPN. How to set it up is described in
  [server/README.md](../../server/README.md).
- Home Assistant with the companion app on the phone: through it the server wakes the bridge when a command waits
  (the "poke", see below). Without Home Assistant, the bridge only fetches commands when you tap **Fetch now** in it.
- On the go, a VPN into your home network, for example the VPN of your router.
- An assistant with MCP, which the person running the server gives the address and a key of its own.

This is how the parts fit together:

```
assistant ──► sunrise-mcp (your server) ──poke──► Home Assistant ──► bridge (phone) ──► Smart Sunrise
                    ▲                                                    │
                    └──── fetch commands, report results (https) ────────┘
```

### How a command travels

1. You ask the assistant, for example, to skip an alarm. The assistant hands the command to the server.
2. The server keeps the command ready for 90 seconds and pokes the bridge through Home Assistant.
3. The poke holds no command. It only wakes the bridge. The bridge then fetches the waiting commands from the server
   by itself, over https.
4. The bridge passes each command on to Smart Sunrise. Smart Sunrise checks it and decides whether it runs.
5. The bridge reports the result and the new state of your alarms to the server. The assistant tells you what
   happened.

If the bridge does not fetch a command within the 90 seconds, it expires. Nothing changes on the phone then.

Without a poke, the bridge never asks the server on its own. That saves battery, and no port on the phone is open to
the outside. When an alarm changes, though, the bridge reports the new state to the server by itself, as long as
**Read** is allowed. So the assistant also knows about changes you make in the app.

### Switch on the remote control in Smart Sunrise

1. Open **Settings**, then **Remote control**.
2. Under **Allowed**, switch on only what the assistant should be able to do. Each group has a switch of its own:
   - **Read**: the alarms, the next alarm and whether one is running right now.
   - **Switch on and off, and skip**
   - **Create, change, delete**
   - **Control the running alarm (stop, snooze, light off)**

   Switch on **Read** in any case. The bridge checks this switch, and without it the assistant learns nothing about the
   state of your alarms.
3. Choose the **Guard window**. It is set to 12 hours from the start. What it does is described further down. You can
   choose 2 to 24 hours or **Off**. At **Off** the page shows a red warning, because then a command can switch off an
   alarm that is about to ring without asking you.

At the bottom of the page you see whether the bridge is installed (**Bridge installed**), when the **Last command**
came, and with **View log** all commands of the recent past.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/remote-settings-light.png">
  <img src="images/en/remote-settings-dark.png" width="270" alt="the page Remote control with the switches of the groups, the guard window at 12 hours and Bridge installed">
</picture>

### Set up the bridge

1. Install the bridge the same way as the app itself (see chapter 1).
2. Open **Smart Sunrise Bridge**. The screen shows the state at the top, below it the cards **Pairing**, **Ready to
   use** and **Last commands**.
3. Go through the card **Ready to use** from top to bottom. For each open point, a button takes you to the right
   place:
   - **Smart Sunrise installed**: the bridge only passes commands on to the app.
   - **Remote control on in Smart Sunrise**: **Open** leads to the page **Remote control** of the app. Switch on
     **Read** there.
   - **Smart Sunrise lets the bridge in**: this point only shows when the app refuses the bridge. Then the two apps
     come from different sources. Install both from the same release.
   - **Access to the local network** (Android 17 and newer): tap **Allow**. Without this permission, the bridge cannot
     reach a server in your home network.
   - **Battery: no restrictions**: **Open** leads to the app info of the bridge. Set the battery use to "Unrestricted"
     there.
   - **Autostart allowed** (only on Xiaomi phones): **Open** leads to the autostart list. Switch the bridge on there.

When the card says **Everything is set up.**, only the pairing is left.

### Pair the bridge with your server

1. Have a pairing link made on the server (the command is in [server/README.md](../../server/README.md#deploy)). The
   link starts with `smartsunrise-bridge://pair` and holds the key of the bridge. Open it only on your phone, for
   example from a message to yourself, and do not pass it on.
2. Tap the link on the phone. The bridge asks **Pair the bridge?** and names the server.
3. Check that it really is your server, and tap **Pair**. Only pair if you started this yourself.
4. If Android then asks whether the bridge may use the local network, allow it.
5. The card **Pairing** now shows **Paired with** and the name of the server.
6. Tap **Fetch now** at the top. If the bridge reaches the server, it shows **Ready**.

A new pairing link replaces the old pairing, and the old key no longer works. With **Unpair**, the bridge forgets the
server and its key. Your alarms stay as they are.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/bridge-pair-dialog-light.png">
  <img src="images/en/bridge-pair-dialog-dark.png" width="270" alt="the question Pair the bridge? with the name of the server and the buttons Cancel and Pair">
</picture>
<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/bridge-main-light.png">
  <img src="images/en/bridge-main-dark.png" width="270" alt="the bridge with Paired, no contact yet, the card Pairing and the finished card Ready to use">
</picture>

The bridge keeps the key encrypted on the phone, and it goes into no backup. On a new phone, you therefore pair the
bridge again.

### Battery and autostart

Android stops apps in the background to save power, at night most of all (the "Doze" mode). For the bridge to answer
right away at night too, it needs the same permissions as the alarm itself:

- All phones: in the app info of the bridge, set the battery use to "Unrestricted".
- Xiaomi (HyperOS, MIUI): also allow "Autostart" and set the battery saver to "No restrictions". The bridge cannot
  always read the autostart switch. Then check it yourself.
- Samsung: set the battery use of the bridge to "Unrestricted", and make sure that the bridge is not on a list of
  sleeping apps in the battery settings.
- Other vendors: in the system settings of the bridge, look for battery, background or autostart, and allow it to
  run without restrictions. The names differ from vendor to vendor.

If the poke still does not arrive at night, give the same permissions to the Home Assistant companion app as well.

### The poke through Home Assistant

When a command waits, the server sends a special notification through Home Assistant to the companion app on your
phone. You do not see this notification. It only asks the companion app to give the bridge a short signal. The bridge
then fetches the commands, at most once every 5 seconds.

The poke only holds the word "POLL" and never a command. So neither Home Assistant nor any other app can change your
alarms through the poke. A false poke only starts a fetch in which nothing waits.

For the poke, the person running the server fills in three values: the address of Home Assistant, a key of a Home
Assistant user of its own without admin rights, and the name of your phone in Home Assistant. The details are in
[server/README.md](../../server/README.md#deploy).

Good to know:

- The companion app must be connected to your Home Assistant and able to receive notifications. The version from the
  Play Store can receive notifications on the go as well. The version without Google services (for example from
  F-Droid) may only receive them while it is connected to Home Assistant directly, so often only at home or through a
  VPN. How this works is described in the [companion app documentation on "Local Push"](https://companion.home-assistant.io/docs/notifications/notification-local/).
- On the go, the poke may arrive, but the bridge only reaches your server through the VPN. Without a VPN, the assistant
  reports that the phone was not reached, and nothing changes on the phone.

### What a command from outside may do, and what not

| Group | What the assistant can do |
|---|---|
| **Read** | list the alarms, name the next alarm with its alarm time and light start, say whether an alarm is running right now, and show the last commands |
| **Switch on and off, and skip** | switch an alarm on or off, skip its next run and take back the skip |
| **Create, change, delete** | create an alarm; change the time, the days, the name, the light on or off and the lead time of the light (0 to 120 minutes) of an alarm; delete an alarm |
| **Control the running alarm (stop, snooze, light off)** | stop or snooze the alarm that is running right now, or switch off its light |

These rules apply:

- Only some fields: the sound, the look of the light, the task to stop, snoozing and everything else are set only
  in the app. A new alarm from outside is switched on and gets the usual settings of a new alarm for everything else.
  Without days it rings once.
- Deleting takes two steps: the assistant first gets a preview with a code. Only when it confirms the code within 2
  minutes is the alarm deleted. The code works once.
- Locked alarms: an alarm that is **Delete-protected** or **Fully locked** (see chapter 5) can only be read from
  outside. So it cannot be switched on and off or skipped from outside either, and while it rings, not stopped or
  snoozed.
- Stop and the task to stop: if the ringing alarm has a task, a command from outside does not stop it. Instead the
  phone asks for the task, and the alarm keeps ringing until you solve it. Snoozing and **Light off** still work.
- The run counts: commands to a running alarm name exactly this alarm. If it has ended in the meantime, nothing
  happens, and the command does not hit another alarm either.
- Limits: at most 20 changes per hour. Each command counts only once and expires after 90 seconds. Smart Sunrise
  never repeats anything on its own.
- Not from outside: timer, stopwatch, templates and the world clock.

Any error and anything unclear leaves the alarm as it is.

### The guard window: asking on the phone

Some commands weaken an alarm: switching it off, skipping it, deleting it, moving it to a later time or taking days
away. More than 2 hours earlier counts too: moved from 6:30 am to 10:05 pm of the evening before, the alarm would ring
once at 10:05 pm and stay silent in the morning. If the next run of this alarm lies within the guard window, Smart Sunrise does not run such a command at once.
Instead a notification **Allow on the phone?** shows, for example "Claude wants to switch off “Work 6:30 AM”".

For a change, it names the old and the new value, for example "Claude wants to change “Work”: 6:30 AM → 11:45 AM,
Mon–Fri → only Mon", and for skipping the day. Take a moment to check that it is right.

- Tap **Allow**, and the command runs.
- Tap **Reject**, and everything stays as it is. The log then says **Rejected on the phone**.
- If you tap nothing for 10 minutes, the command expires. The log then says **No answer on the phone**.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/remote-approval-light.png">
  <img src="images/en/remote-approval-dark.png" width="270" alt="the notification Allow on the phone? with the buttons Allow and Reject">
</picture>

Switching on, creating and a time at most 2 hours earlier never ask.

While the alarm is running:

- Switching off, skipping and deleting ask, as they silence it. Without a guard window they only ask if **Control the
  running alarm** is off.
- **Stop** during the light asks, as the alarm would then not ring at all. If it already rings or snoozes, the command
  stops it right away.
- Snoozing only works once the alarm rings. During the light it is refused, and so it is while the alarm snoozes
  already.
- **Light off** only works while a light is on. Once the alarm rings, it is refused.

Skipping only works for an alarm that is on and repeats on weekdays. The assistant switches a one-time alarm off
instead.

Skipping always means the run that was the next one when the command was sent. If that run is over before you tap
**Allow**, nothing happens, and the alarm rings on the next day as usual. The log then says **Refused: that run is
already over**.

An example with the guard window at 12 hours: your alarm "Work" rings only on Mondays at 6:30. If the assistant
switches it off on Friday evening, the next run is more than 12 hours away, and the command runs right away. On Sunday
at 10 pm it is only 8 hours and 30 minutes away. Then the phone asks.

### Undo and the log

Every change to an alarm from outside shows a notification **Changed from outside**, for example "Claude switched off
“Work 6:30 AM”". With **Undo** you put the alarm back exactly as it was. That works for a deleted alarm too. An
alarm created from outside is removed again by **Undo**. The notification stays until the next run of the alarm, for
at most 24 hours.

If you or another command have changed, locked or deleted the alarm since, **Undo** takes nothing back, and the
notification says so. That way no later change gets lost. So undo several commands in the reverse order, the last one
first.

<picture>
  <source media="(prefers-color-scheme: light)" srcset="images/en/remote-undo-light.png">
  <img src="images/en/remote-undo-dark.png" width="270" alt="the notification Changed from outside with the button Undo">
</picture>

Stop, snooze and **Light off** on a running alarm show no such notification and cannot be undone.

All commands are in the log of the remote control: open **Settings**, then **Remote control**, and tap **View log**.
Each entry shows the time, who sent the command, what it wanted and what came of it. The app keeps the last 200
changes and, apart from them, the last 50 reads. The bridge shows the last ten under **Last commands**.

### Security and privacy

- Smart Sunrise stays without internet. Only the bridge has internet access, and it only talks to the server you
  paired it with. Neither of the two apps has ads or trackers.
- Only the matching bridge gets in. Android only lets an app reach the remote control if it is signed with the
  same key as Smart Sunrise. Smart Sunrise checks the signature once more by itself. Other apps on the phone cannot
  reach your alarms.
- You decide on the phone. The four switches, the guard window and the locks apply whatever the server allows. On
  the server, each assistant also gets a key of its own and fixed groups. So an assistant can, for example, be allowed
  to read only.
- Switching it off works at any time: switch the groups off in the settings, tap **Unpair** in the bridge, or
  uninstall the bridge.

### When something does not work

#### The assistant reports that the phone was not reached, or the command waits to be fetched

The bridge has not fetched the command.

1. Open the bridge and read what it says at the top (see the table below).
2. Tap **Fetch now**. If the command still waits, the bridge fetches it now. Otherwise the fetch tests the connection.
3. If you are on the go, switch on the VPN into your home network.
4. Check that the Home Assistant companion app is connected and receives notifications.

A command that expired has changed nothing. Ask the assistant to try again.

| The bridge shows | What you can do |
|---|---|
| **Ready** | All is well. |
| **Paired, no contact yet** | Tap **Fetch now** to test the connection. |
| **No contact since** … | This is normal while no commands came. Tap **Fetch now** to test the connection. |
| **Not paired** | Pair the bridge as described above. |
| **Home network blocked** | Under **Ready to use**, allow **Access to the local network**. |
| **Pairing no longer valid** | A newer pairing link was made since. Have a new one made and open it on this phone. |
| **Server not reachable** | Check the Wi-Fi or the VPN, and whether the server is running. |
| **Smart Sunrise not reached** | Under **Ready to use**, check that Smart Sunrise is installed and lets the bridge in. Your alarms were not changed. |

#### It works during the day, but not at night

Then Android holds the bridge or the companion app back while the phone sleeps. Check the permissions under
[Battery and autostart](#battery-and-autostart).

#### The command was refused

The log says why:

- **Refused: switched off in the settings**: the group is switched off on the page **Remote control**.
- **Refused: the alarm is locked**: take the lock away in the app if the assistant should change the alarm.
- **Refused: the clock of the sender is ahead**: the clock of the server or of the phone is wrong. Let both take their
  time from the network automatically.
- **Refused: too many changes in the last hour**: wait a while.
- **Refused: expired**: the command arrived too late, for example on a bad network. Nothing changed on the alarm.
- **Rejected on the phone** and **No answer on the phone**: see
  [The guard window](#the-guard-window-asking-on-the-phone).
- There are a few more self-explanatory ones: **Refused: sent twice**, **Refused: no such alarm**,
  **Refused: the alarm is not running**, **Refused: the alarm cannot snooze**, **Refused: not readable** and
  **Refused: unknown command**. Then, too, nothing changed on the alarm.

#### The assistant does not know about a change yet

The assistant answers from the last state the bridge reported, and names the time of that state (the server writes
"Stand:" and the time, as it answers in German). Ask it for a fresh list, and it fetches the state from the phone
again.

## 12. FAQ

### Why does my alarm not ring, or ring too late?

Most often the system stopped the app to save power. Check these points one by one:

1. Is the alarm switched on? Its switch on the card must be on.
2. Does the alarm list show the card **Setup**? Then tap **Fix** next to each open step, for example **Allow exact
   alarms**, **Allow full-screen alarms** or **Battery optimization off**.
3. Some phones limit apps in the background very strictly, for example Xiaomi with HyperOS. On Xiaomi phones, the
   app shows the extra step **Check the Xiaomi settings**. There, in the system settings of the app, allow "Autostart"
   and "Show on lock screen", and set "Battery saver" to "No restrictions". Then tap **Done**, as the app cannot
   read these switches.
4. On other phones, open the system settings of Smart Sunrise and look for settings about battery, background or
   autostart. Allow the app to run without restrictions. The names differ from vendor to vendor.
5. Is the time of the phone right? **Settings**, then **System and diagnostics**, then **Date and time of the phone**
   takes you there.

If it still happens, record a log (see [How do I send a log?](#how-do-i-send-a-log)).

### Does the alarm ring after a restart?

Yes. The app sets its alarms again after a restart, even before you unlock the phone for the first time. On some
phones this needs the autostart permission (see the question above).

If the phone was switched off at the alarm time, an alarm that was missed by up to 30 minutes rings right away once
the phone is on again.

### Can my voice assistant set and stop alarms?

Voice assistants, calendars and other apps can ask a clock app for alarms and timers. What they may do is set under
**Settings**, then **Requests of other apps**:

- **Set alarms** and **Set timers**
- **Open alarms and timer**
- **Stop and snooze what rings**
- **Alarms set from outside get the sunrise**
- **Set alarms right away when the app asks for it**

If you stop an alarm this way while only its light is on, just the light ends. The alarm still rings at its time.

Whether this works depends on the assistant. Android has no setting for a default alarm app. Google Assistant and
Gemini seem to ask the clock app of the system directly, so they may not reach Smart Sunrise.

An assistant on another device, for example Claude on a computer, can read and change your alarms through the remote
control. For that you need a server of your own and the companion app Smart Sunrise Bridge (see
[chapter 11](#11-remote-control-by-an-assistant)).

### Does the app need internet?

No. Smart Sunrise has no internet permission, no ads and no trackers. Your data stays on the phone. Only the optional
light setting **Sun by the location** asks for your approximate location, and only when you choose it.

This also holds with the remote control: then only the companion app Smart Sunrise Bridge has internet access, and it
only talks to your own server (see [chapter 11](#11-remote-control-by-an-assistant)). If you do not use the remote
control, you do not install the bridge.

### How do I report a bug or a wish?

Best as an issue on GitHub: open [this page](https://github.com/SunUntouch/smart-sunrise/issues/new/choose) and choose "Bug report" for a bug or "Feature request" for an
idea. You need a free GitHub account for it.

Without an account: tell the person you got the app from.

Say which phone and which Android version you have, what you expected and what happened instead. If an alarm rang
late or not at all, a log helps a lot (see the next section).

### How do I send a log?

A log records what the app does. It helps to find out why an alarm was late or silent.

1. Open **Settings**, then **System and diagnostics**.
2. Under **Log**, switch on **Record what the app does**.
3. Use the app as usual until the problem happens again.
4. Tap **Export the log** and choose a place for the file. The app reports **Log saved**.
5. Send the file, for example attached to a bug report. How to report a bug is described in the
   [contribution guide](../../CONTRIBUTING.md).

The log stays on your phone until you export it yourself. It may contain the names of your sound files.
