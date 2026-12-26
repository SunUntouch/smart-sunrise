# Features

The complete feature list of Smart Sunrise. For a short overview see the [README](../README.md); the German and English store texts live in `app/fastlane/metadata` (the bridge has its own in `bridge/fastlane/metadata`).

## ⏰ Alarms

- **New alarms** start with a sun rising over 30 minutes from a deep red orange to a bright cool white, the sound at half volume fading in over a minute, vibration at half strength, and the light staying on during up to three snoozes
- **Timing:** once or on chosen weekdays. A one-time alarm can delete itself after ringing
- **Sound:** system alarm sound, system sound, your own audio file, or the bird and sea sounds and signals that come with the app, each in their own menu like the sound picker of the system, with start position, volume and fade-in. A longer sound can blend softly into its own start when it repeats
- **Signals:** a soft gong and the double beep of an old digital alarm clock
- **Artificial bird, sea and wind:** written by the app with their own settings: pitch, tempo, twitter, trembling and a second bird; pace, power, brightness and foam of the waves; or strength, gusts, pitch and howling. All of them leave out high frequencies, as those bother cats
- **Sound before the alarm:** a separate, quiet sound with its own lead time, at one volume or moving from a start to an end volume. The main sound still rings at the wake-up time, so choose a bird there as well for birds only
- **Ringing:** duration, snooze, repeats without a reaction, and the pause between them
- **Gentler snooze:** the light can stay on during a snooze, and the number of snoozes can be limited
- **Light only while it is dark:** off by default, and switched on it starts from dusky and the sun by the time zone. Light and LED end as soon as the room is bright anyway, from dusky, bright or very bright on, with the reading of the sensor shown while setting it. A covered sensor, as with a phone lying on its face, falls back to the light as usual, the sun by the time zone without any permission, or the sun by the last known location, whose permission is only asked for when that is chosen. The alarm always rings on time
- **Task to stop:** off by default. Stopping can need a small task first: sums on an own number pad, dragging the sun over the horizon into a circle, repeating a sequence of nine colored tiles, optionally with a note for each, or shaking the phone. Each comes easy, medium or hard and can be tried out in the editor. The task also guards the Stop of the notification, the volume keys, the watch and other apps. Snoozing stays free, and an alarm nobody stops still ends after its ring time
- **Also:** vibration with adjustable strength, and the camera LED with its own lead time, which can grow brighter gradually on phones that can dim it

## 🌅 Effects

Each alarm has its own effect. **Simple** effects are computed by the processor, **Extended** ones on the graphics chip:

| Simple | What it shows |
| --- | --- |
| **Fade** | The whole screen fades through the colors |
| **Sun** | A sun rises from the edge pointing down, or stands in the middle of a phone lying flat |
| **Plasma** | Soft clouds of color drift across the screen, different on every run |
| **Fractal** | An endless zoom into the Mandelbrot set, at a random place on every run |

| Extended | What it shows |
| --- | --- |
| **Fade** | The same colors, with soft clouds that drift slowly across them |
| **Sun** | The same sun with rays, shimmering air and a softer glow |
| **Plasma** | The same clouds, swirled into each other |
| **Fractal** | The same zoom, computed anew for every picture and deeper |
| **Light play** | Light flows out of the rising sun and leaves soft trails, drawn on the graphics chip |

All effects can fade between two colors. Switching between simple and extended keeps the effect and its settings. A new
alarm starts with the extended sun; existing alarms keep their look.

Measured on one phone (Poco F5 Pro, December 2026, default settings, median of two or three runs, the light half way): the simple
sun took 159 mA and the extended one 220 mA, the simple fade 201 mA and the extended one 270 mA. That is less than 1 % of a new battery
more in half an hour of light. Plasma took the same both ways. The brightness matters more: near the end of the light the simple sun
took 318 mA. The exception is the extended fractal: at its deepest places it took 423 mA, and 1064 mA with high quality and 60
pictures per second. Other phones will differ.

<details>
<summary><strong>Settings of each effect</strong></summary>

**Fade**

- Extended only: clouds, 0 to 100 %, 25 % by default (thicker clouds take more light away), and their speed, 50 to 200 %

**Sun**

- Style: natural or gradient
- Direction: from below or from above
- Size: constant, growing or shrinking, with its sizes
- Transition: the width of the glow
- Landscape in front of the sun: none (default), sea, desert, forest, lake, city, low mountains or high mountains. Its style is haze, which leaves more light, or silhouette; its height
  goes from 12 to 45 % of the screen (29 % by default) and the haze from 0 to 100 % (50 %). By day the land
  has colors of its own, tinted by the end color. It stands still with the simple sun and moves with the extended one, 0 to 100 % (50 %). A phone that lies flat shows the sun without it
- Extended only: rays (40 % by default), shimmer of hot air at the sun (30 %) and glow, how softly the sun blends into the
  sky (40 %), each 0 to 100 %

**Plasma**

- Size of the clouds: 50 to 200 %
- Speed: 50 to 200 %
- Extended only: swirl, 0 to 100 %, 40 % by default

**Fractal**

- Rings of color: 50 to 200 %
- Speed: 50 to 500 %
- Start depth: 0 to 10
- Jumps per place: 2 to 10
- Quality: 320, 640 or 960 pixels on the short side of the screen, medium by default
- Automatic rotation
- Extended only: depth, 0 to 100 %, 40 % by default. At 0 % the zoom goes as deep as the simple one.

**Light play**

- Style: rays, aurora, clouds, journey (aurora at night, clouds at dawn, rays once the sun is up) or layered (all
  three at once)

**All extended effects**

- Pulse with the sound: off, gentle, medium or strong. The light follows the loudness of the alarm sound and of the
  sound before the alarm, off by default. The app works out the loudness from the sound file ahead of time, so it
  needs no microphone.
- Resolution (1/8, 1/4 or 1/2 of the screen, 1/8 by default; the fractal has its quality instead) and frame rate (20, 24, 30 or 60 per second, 24 by
  default): more costs battery, the soft light rarely shows a difference.
- Phones without OpenGL ES 3.0 show the simple variant of the effect instead, the plasma for the light play.

</details>

## 🎛️ Adjust and preview

The alarm card holds the switch, the lead time and the brightness. Everything else is in a full-screen preview
that plays while you change it. Changes are kept when the alarm is saved.

- **Round color buttons** open the color wheel, and the effect behind it follows at once.
- **The sun button** turns the screen to full brightness while the preview is open.
- **Adjust** opens a floating window. Drag it by its title, or hold its eye to hide it for a moment.
- **The pose of the phone** counts, just like on the alarm screen.
- **Sliders** show dots at their default, at neutral values such as 100 % of a pitch, and at round values, and catch them with a short vibration. A tint marks the usual range for waking up on the lead times, the fade in and the snooze.

## 🎲 Variety from day to day

An alarm with weekdays can change its look from run to run:

| Mode | What it does |
| --- | --- |
| **Off** | The same look on every run |
| **Rotate** | Each run shows the next of the chosen effects; the extended effects only when ticked |
| **Random** | Effect and settings change on every run, optionally the colors too; always one of the simple effects |
| **Per day** | Each weekday has its own look, and a single day can also be random |

Brightness and lead time always stay as set, so an alarm can neither wake you more harshly than chosen nor start
at another time. A snooze on the same day keeps the look.

## 📱 Alarm list and widget

- **Alarm cards** show a still of their effect, with its name and variety mode. A switched off alarm stays neutral.
- **Deleting** with a swipe can be undone. The offer sits next to the add button, can be swiped away, and its time is a setting.
- **Duplicating** from a long press on a card or from its menu opens a copy with all settings, switched off until it is changed.
- **Locks** on each card protect an alarm from deleting, also from deleting itself after ringing, or lock it completely, so that only switching and copying are left.
- **Templates** keep everything of an alarm apart from its time. A long press on a card saves one, and the add button then offers them next to an empty alarm
- **Ready-made templates** come with the app in the add menu, above the own ones: a normal alarm with sound only, a gentle sunrise with the defaults, and one for deep sleepers with sums to stop it, louder, longer and with one snooze
- **Introduction at the first start:** three pages explain the sunrise, ask for the permissions an alarm needs with their state, and offer the simple or detailed editor. A guided tour then dims the app apart from the real element it explains, which stays usable: making the first alarm from a template, time, days, light and saving, the switch and the card, what happens when it rings, and the settings. Every page and step can be skipped, the settings start it again, and an update never shows it by itself.
- **Simple or detailed editor:** asked once at the first start, and changed in the settings under Appearance, Alarm editor. The simple editor shows the time, days, name, whether the sun rises, the sound with its volume, snooze, vibration and the task to stop it. Everything else keeps its values, and "Show all settings" opens it for that alarm, each with a button to delete it, which can be undone.
- **Sorting** by time of day, next ring, name or creation, each in both directions, from the menu in the top bar. Alarms without a next ring or a name stay at the end, and the choice is kept.
- **Switching off a repeating alarm** asks whether to skip only its next run or to switch it off. While the alarm runs, skipping it, switching it off or deleting it ends that run.
- **Saving** an alarm that is on keeps it on, and the list then says when it rings ("Rings in 9 h 12 min"). An alarm that is off, such as a copy or a one-time alarm that has rung, asks whether it should be on or off, so that it is never kept off without a word. A setting asks for every alarm. A new alarm opens the time picker right away, with a switch to type the time.
- **A damaged settings file** is replaced by the defaults, so that the alarms ring on. A card on the alarm list says that the settings, timers, world clocks and game scores were reset while alarms and templates are still there, and leads to restoring a backup.
- **The background** of the alarm list and the world clock shows the logo faintly, as if punched out.
- **The Next alarm widget** shows the next alarm calmly on a plain card, with its name, how long until it rings and when the sunrise begins. It follows every change at once, and counts down once a minute on the last day, without waking the phone.

## 🌍 World clock

The navigation bar, or a swipe across the background, leads to saved clocks of any city, with their time, day and difference to the local time. City names follow the language of the phone.

- **Layouts:** a list, a compact list, tiles in two columns, or a world map above a compact list
- **World map:** day, night and dusk as they are right now, drawn once a minute from the position of the sun, with the sun, a mark with name and time for each clock, and one for the phone itself. The names find a free place around their mark
- **Places:** the cities of the time zones, and more than 34,000 further cities, such as Seattle or Barcelona, saved with their own name and place and the time of their zone. The search ignores accents and also finds the country, and the list sorts by name, country or time, either way round
- **Tiles:** each one shows large or small digits, or hands with marks, numbers or nothing around them, chosen from a menu on the tile. Two small tiles fill the room next to a large one by themselves
- **Colors:** each clock can have its own color, and the cards stay slightly see-through
- **Menu:** color, standard color and removing sit in a menu on each clock, which a long press opens too, and which screen readers offer as actions
- **Removing** a clock with a swipe or from its menu can be undone, which brings back its place, color and face

## ⏱️ Stopwatch

Counts with laps, and goes on while the app is closed or the phone restarts, without any service running in the background.

- **Screen:** the time stands in the middle and moves up with the first lap, with large round buttons below it. The laps form a table with lap, lap time and total, newest first
- **Notification:** while it is not at zero, it shows in the status bar and on the lock screen, with buttons for lap, pause, resume and reset that work without unlocking. A tap opens the stopwatch
- **Status bar:** from Android 16 on, it sits there as a live update with the running time, which needs the plain layout of the system. HyperOS shows it on its island instead, with a large turning stopwatch, the counting time with the lap below it, and large buttons, like its own clock. Its settings switch both off, which brings back the own layout with round buttons
- **Reset** on the screen can be undone
- **Effects** of its own settings play on the time whenever it passes a chosen interval, from 5 seconds to an hour: pulse, fade, echo, color change, shake, ring, sun rays, hopping digits or random. A rule can play several at once, rules that meet can play together, and their color follows the theme, an own color or a new rainbow color each time
- **Screen on:** a labelled switch keeps the screen on, as on the timer

## ⏲️ Timer

Goes on while the app is closed or the phone restarts.

- **Setting:** three wheels for hours, minutes and seconds that fill the screen and turn with a swipe, adjustable fixed times one tap away, and below them the times used last, as many as fit in two rows
- **Running:** a ring empties clockwise with the remaining time, which grows with the ring, and shows the total time in words. A tap or drag on the ring sets the remaining time. It can pause, stop, get an adjustable amount of time with a labelled button such as "+1 min", and keep the screen on with a labelled switch. In landscape the ring stands left of the buttons
- **Notification:** in the status bar and on the lock screen with buttons, the round ones of the app when the status bar display is off, and with stop and more time when the time is up, in the same look and counting up while it rings, which on HyperOS stays on the island. A tap opens the timer
- **Status bar:** as for the stopwatch, a live update with its time from Android 16 on, which then tells when the timer ends instead of counting. HyperOS shows it on its island instead, with a large hourglass, the counting time and large buttons for adding time, pause with a ring of the remaining time, and reset, like its own clock. Its settings switch both off
- **Own settings:** the double beep of an old digital alarm clock to begin with, with adjustable pitch and pauses, a soft gong, or any other sound, its volume, optional vibration, the time until it gives up, the fixed times and the amount of the add button
- **An alarm has priority:** while one can be heard a timer stays silent, and it rings on after the alarm. A timer that ended more than 30 minutes ago, say with the phone off, no longer rings

## 🕰️ Clock widget

A clock for the home screen that adapts to any size, and needs no timer and no power, as the system keeps it up to date by itself. Both widgets may also go on the lock screen where the system allows widgets of other apps there, which HyperOS does not.

- **What it shows:** only the time when small, then a short date, and then the long date. On a wide and low widget the date stands beside the time, however low it gets
- **Sizes:** the date has its size from the fonts in use, and the system fits the time into the rest, from small to very large, so that neither gets cut off. Time and date can each be small, medium or large
- **Own text:** a line above, below or beside the clock, with its own text size, on widgets with room for it
- **World clocks:** the saved clocks above, below or beside the clock, as many as fit. A tap opens the world clock. If they take the place of the own text, the two swap
- **Background:** any color and opacity, or a gradient to a second color towards the top or bottom, the left or right, or a corner

Time, date, own text and world clocks each have their own font, weight, color, opacity, alignment and optional outline, whose color and width can be set. All of it is in the app settings, with a preview that stays in view.

## ⚙️ App settings

A short main list leads to one page per topic: appearance, alarms, notifications, requests of other apps, clocks and widgets, backup, remote control, system and diagnostics, and about. On tablets and in landscape the list and the page stand side by side.

- **Language:** English or German, from Android 13 on also chosen in the app apart from the system; widgets and notifications follow it
- **Theme:** system, light or dark, which the system bars follow as well
- **Theme color:** the system colors, ten ready colors, or any color from the wheel, which the notifications of stopwatch, timer and coming alarms take on too
- **Alarm behavior:** both questions above can be turned off, the brightness steps of the sunrise, and how long the offer to undo a deletion stays, which can also be swiped away
- **Start without a bright moment:** off by default. Some phones light up at the brightness of the system for a moment before the sunrise. With this, the display turns on about half a second later, once the dark alarm screen is ready. It needs the permission to display over other apps, and without it the light starts as before
- **Volume keys on the alarm screen:** no action, snooze or stop. Before the alarm rings, snooze only ends the light
- **Coming alarms:** a silent notification one hour before ringing, and an entry on the lock screen for the next 12 hours. It shows the next alarm, with a button to skip its next run or, for a one-time alarm, to switch it off. Once the run of that alarm has begun, the notification of the run takes its place
- **Running alarm:** one notification tells what the run does and counts the time: down to the wake-up time, such as with the light on or after it was ended, and up while ringing. Its buttons are Stop, Light off while the light is on, and Snooze while ringing. With the notifications about coming alarms switched on, it shows in plain sight and on the lock screen, and else folded away
- **Running alarm in the status bar:** off by default, from Android 16 on. The run then sits in the status bar with its time, on HyperOS on the island with large buttons, and elsewhere as a live update. A sleeping or locked phone still gets the plain alert that opens the alarm screen; the alert only moves into the status bar while the phone is in use
- **Fitness watch:** if switched on, a ringing alarm or timer also posts a short plain notification, which the app of a watch such as Mi Fitness passes on, as those apps skip the ongoing ones. It goes away when the ringing ends, and has a stop button of its own. For a timer the phone shows it bundled with the ringing notification
- **Requests of other apps:** sleep apps, calendars, automations and voice assistants can set alarms and timers, open them, and stop or snooze what rings, as with the clock of the system. Each kind can be switched off, and then Android no longer offers the app for it. Alarms set this way get the sunrise and are set right away when the asking app wants that, both of which can be changed. Android has no role for a default alarm app, and Google Assistant and Gemini seem to ask the clock of the system directly
- **Stopwatch:** a link to its own settings, which the stopwatch screen also opens
- **Timer:** a link to its own settings, which the timer screen also opens
- **Clock widget:** a link to the settings of its look, and buttons that put either widget on the home screen
- **Back up and restore:** writes the alarms, templates, settings and the scores of the games into one file at a place of your choice, without an extra permission. Restoring first shows the date of the file and what it holds, and then either adds its alarms and templates or replaces everything. It is refused while an alarm rings, shows its light or snoozes. Running timers and the stopwatch are not part of the file, nor are sound files of your own: an alarm whose sound is missing rings with the alarm sound of the system. The file is not encrypted
- **Back up every day:** off by default. Writes the same file once a day into a folder of your choice, where the last seven stay. The app has no internet access, but another app such as Nextcloud can upload the folder. Only files written by this installation are ever deleted. If a backup fails, such as after the folder was deleted, the settings say so, and after three days a silent notification does too. Choosing the folder again is needed on a new phone
- **Remote control:** off by default. Lets an assistant such as Claude, or any other MCP client, read and change the alarms from another device, through the separate app Smart Sunrise Bridge and the server sunrise-mcp that you run yourself; the app itself keeps having no internet access. Four groups are switched on one by one: read; switch on and off and skip; create, change and delete; control the running alarm. A guard window of 2 to 24 hours (12 by default, or off) holds back a command that would switch off, skip, delete or move later an alarm that rings within it, until it is allowed or rejected in a notification on the phone, which names the old and the new values. Every change of an alarm from outside shows a notification with Undo, which puts the alarm back exactly until its next run, at most for 24 hours, and only while nobody has changed it since. The page shows whether the bridge is installed, when the last command came, and a log of the last 200 changes and the last 50 reads. More than 20 changes in an hour are refused, and a locked alarm can only be read. How it works: [remote-protocol.md](remote-protocol.md)
- **Date and time** of the phone, one tap away
- **Log** of what the app does, to export when looking into a failed alarm. Off by default in release builds and on by default in debug builds; a choice made in the settings is kept
- **About Smart Sunrise**, with the version, where updates come from (after an installation by hand a link to the latest release), a link to GitHub, the recordings with links to their sources and a link for donations on Liberapay, and a small secret for those who tap the logo often enough: nine little games, each with a start card, the best five results with their day and a pulsing "new record". The games stand in a grid with a picture each, which sorts by name, last played or most played, sounds and vibration can be switched on, and a game pauses with a resume card as soon as the app is left or an alarm or timer rings. A running game survives turning the phone. Sunrise hopper fades its stars with the dawn and grows faster, Snooze hunt has golden clocks, sleeping cats to spare and a combo, Early Bird has big worms, coffee for slow motion and steering by tilting, Rooster against alarm, the reaction duel, has five rounds alone or a match of two on one phone, and Sun 2048 has one undo, a record of the highest tile and a celebration of the full sun. Four more came later: Time sense, stopping a hidden watch at a given time; Star signs, tapping stars again in the order they lit up; Counting sheep, tapping to the beat when a sheep is over the fence; and Light beam, turning mirrors until the morning sun reaches the window. A training tab beside them plays the four tasks that can stop an alarm, at a chosen level with its own best times

