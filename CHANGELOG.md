# Changelog

All notable changes to Smart Sunrise are listed here, newest first. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

1.0.0 is the first tagged release. From 1.0.0 on, versions read `major.minor.patch` (see
[Version numbers](docs/development.md#version-numbers)). Before that, the third part counted the commits within the minor
version, so each 0.9 section names the last version of that day. Version 0.9.0 stands for everything built before a
version scheme existed.

## [Unreleased]

### Fixed

- Closing the app or a screen at the very moment an alarm is saved, switched, skipped, restored or deleted can no longer
  leave an alarm that is on but does not ring
- A new time set while the light or the alarm is already running is no longer lost: stopping used to switch a one-time
  alarm off together with its new time. During the light, a new time or new days now end the light, after the task if the
  alarm has one, and the alarm rings at the new time only. If it is already ringing, it goes on until you stop it
- A repeating alarm rings on the next day even if the phone kills the app while it rings. It stayed silent until the app
  was opened
- A repeating alarm that is moved by a few minutes while it rings, and that nobody stops, rings at its new time. It waited
  for the end of the pause before ringing again
- A one-time alarm that is renamed or otherwise changed while it rings no longer rings again on the next day if the phone
  ends the app at that moment. It goes on ringing instead
- An alarm rings even if the phone cannot read it from its storage at that moment: at its time, with the system sound and
  without light. The app used to end instead. Stopping, snoozing and ringing again work then as well
- A backup file with an impossible date, in a game record or a skipped day, no longer makes the settings or the alarms
  unreadable, which could end the app and keep an alarm with light from ringing
- If the phone damages the file with the alarms, they no longer vanish without a word: a notification and a card in the
  alarm list tell you, a copy of the damaged file is kept, and a run that was already planned still rings, with the system
  sound. The card opens the last daily backup that holds alarms
- If the phone damages the file with your templates, a card in the alarm list tells you, and the daily backup pauses until
  you have decided what to do. Restoring a backup now also offers "Only templates": it adds the templates that you do not
  have and leaves alarms, settings and scores as they are, even while an alarm is running
- Daily backup: backups without any alarm no longer push out the last one with alarms. After a loss of all alarms, the
  daily backup pauses until you have decided what to do
- Daily backup: a file left unfinished because the phone ended the app is deleted with the next backup
- After damaged settings, the card also says that the daily backup is off and that its folder has to be chosen again
- Remote control: skipping, switching off or deleting an alarm that is running waits for a tap on the phone. It used to
  silence a ringing alarm at once, even with "Control the running alarm" switched off
- Remote control: moving an alarm more than 2 hours earlier waits for a tap inside the guard window. The alarm could be
  moved to the evening before, ring there and stay silent in the morning
- Remote control: skipping the next run never skips the day after instead, if the run is over before the command arrives
  or is allowed. Skipping during a snooze ends only the snooze
- Remote control: skipping a one-time alarm is refused. It used to ring at the same time on the next day instead. Skipping
  an alarm that is off is refused too, as it has no run to skip
- Remote control: stopping an alarm during its light waits for a tap inside the guard window, and snoozing it then is
  refused, as the alarm has not rung yet
- Remote control: snoozing an alarm that already snoozes, ending a light that is not on, and a running alarm that cannot be
  reached are no longer reported as done
- Remote control: reading no longer pushes changes out of the log. It keeps the last 200 changes and, apart from them, the
  last 50 reads
- Remote control: Undo no longer overwrites what was changed after the command, on the phone or by another command. It then
  undoes nothing and says so. A change from before this update can no longer be undone
- Remote control: the notifications about a change, and the question before one, name the old and the new values, such as
  "6:30 → 11:45". The question used to show only the old time. Before skipping, it names the day
- Remote control: Undo after skipping an alarm whose light was on brings it back for the same day. It said nothing and the
  alarm stayed silent
- Remote control: the notification about a skipped run no longer names a day that was skipped earlier
- Remote control: stopping an alarm is reported as done only if the alarm does not ask for a task. A task switched off while
  the alarm was already running used to be overlooked
- Remote control: what it may do and the guard window no longer move to another phone with Android's own backup, as the
  backup file of the app has always left them out. On a new phone, the remote control starts switched off. An update keeps
  your choice
- Remote control: the answer names day and age of an old state, and a run that is over is never called the next alarm
- Remote control: reading is limited to 60 commands per hour and client on the server and no longer holds up changes
- Remote control: if the result of a command gets lost, the server asks the phone for it
- Remote control: if its saved state is damaged, the log no longer holds the names and times of alarms from it
- The stopwatch stands in the middle of an upright screen again, with its buttons at the bottom. The first lap moves the
  time to the top to make room for the laps
- Android 12: without the permission "Alarms & reminders", the app no longer crashes at every start. A notification and the
  card in the alarm list tell that no alarm can ring, and giving the permission back plans all alarms again at once
- Android 12 without the permission for alarms and reminders: a timer that runs out while the app is closed no longer
  crashes it. It cannot ring then, so a notification with the alarm sound tells that the time is up
- Remote control: after the clock of the phone was set back, the bridge no longer waits that long before it fetches
  commands again
- An alarm or timer that is due in the very moment another one ends is no longer lost
- If the clock of the phone is set while the light is on, the alarm rings when the new clock shows its time. It used to ring
  too late or too early
- A failure of the camera LED, the vibration or the automatic light can no longer keep an alarm from ringing, and a sound
  that breaks while it starts or plays makes way for the next one
- The alarm volume of the phone no longer stays at its maximum if the phone ends the app while an alarm rings. It comes back
  with the next start of the app, unless you have changed it since
- Restoring a backup: an alarm whose time or days are damaged in the file comes in switched off, and the app tells how many
  there are before you restore. It used to ring at 07:00 without a word. Entries that cannot be restored are counted too
- Restoring a backup: a one-time alarm that was due after the backup was made comes in switched off. It used to ring once
  more on the next day
- Restoring a backup: a changed or damaged file can no longer make the alarms unreadable with a huge name, start the light
  far too early or end the app
- Restoring a backup: if something goes wrong, for example because the storage is full, your alarms stay exactly as they
  were. Old and new alarms could end up side by side and all ring
- Restoring a backup: if the phone ends the app meanwhile, a card in the alarm list tells you after the next start. The
  daily backup pauses until you have confirmed it
- Restoring a backup: an alarm that goes off at that very moment is no longer silenced. The app then leaves everything as
  it was and asks you to stop the alarm first
- A backup written while another one is being restored no longer holds the old and the new alarms together
- A one-time alarm that rings or snoozes while a backup is written comes back switched off. Restored on the same day, it
  used to ring once more on the next one
- When another app or a voice assistant stops an alarm during its light, only the light ends and the alarm still rings, as
  a short message tells. It used to silence the alarm. Snoozing does nothing before the alarm has rung
- A one-time alarm that is set again for its own time while it rings, by another app or by switching it off and on, stays on
  for the next day. Stopping used to switch it off
- Remote control: undoing a new time while the alarm already rings or shows its light at that time brings the old time back.
  A one-time alarm used to be switched off by the stop, and stayed silent at the old time
- A new time set while a one-time alarm rings is also kept if you snooze after that and the phone ends the app or is off
  meanwhile

## [1.2.0] - 2026-12-23

The sunrise looks better, and existing alarms keep their look.

### Added

- Extended effects: Sun, Fade, Plasma and Fractal can also be drawn on the graphics chip. The sun gets rays, shimmering
  air and a softer glow, soft clouds drift across the fade, the plasma swirls, and the fractal moves evenly, stays sharp
  and goes deeper. "Adjust" starts with the choice of Simple or Extended. A phone that cannot draw an extended effect
  shows its simple variant. On a Poco F5 Pro the extended effects took less than 1 % more battery in half an hour of
  light with the default settings; other phones and the warmth of the phone over the whole light were not measured. The
  extended fractal with high quality and 60 pictures per second can take up to 10 % in that time
- Landscapes for the sun: it can rise over the sea, a desert, a forest, a lake, a city, low mountains or high mountains,
  as a silhouette or in haze. In the extended sun the landscape moves. Off by default
- Light play, an effect of its own: light flows out of the rising sun as rays, an aurora or clouds, one after the other
  or all at once
- Extended effects can pulse with the alarm sound in three strengths. This needs no microphone. Off by default
- Start without a bright moment, in the settings of the alarms: some phones light up for a moment before the sunrise.
  With this, the display only turns on once the dark alarm screen is ready. It needs the new permission to display over
  other apps, which the app uses for nothing else and only asks for when this is switched on. Off by default

### Changed

- New alarms start with the extended sun. Existing alarms and templates keep their look, and Simple can be chosen at any
  time
- A phone set to a language the app does not have, with German second, now shows the app in German instead of English.
  The few texts that came from libraries no longer appear in languages the app does not have

### Fixed

- Skipping an alarm or switching it on or off while its editor was open is no longer undone by saving. The editor and the
  remote control only write what was changed there
- On the alarm screen the texts and buttons stay readable where a darker or brighter part of the plasma or the fractal
  passes behind them, and the veil behind the texts fades out softly instead of ending in a box

## [1.1.0] - 2026-12-22

### Added

- A remote control for an assistant on your own server, switched off by default
  ([README](README.md#remote-control-and-the-bridge)). The app gets a settings page with four groups of commands
  (read; switch on and off; create, change, delete; control the running alarm), a guard window that asks on the phone
  before an alarm about to ring is switched off, skipped, deleted or moved later, a notification with Undo for every
  change of an alarm from outside, a log, and whether the bridge is installed and when the last command came. The next run it reports and guards is the run as it is planned, so a run stopped
  during its light no longer counts. The app itself still has no internet access and only answers a bridge app signed
  with the same key
- Smart Sunrise Bridge, the companion app of the remote control and the only part with internet access. It fetches
  the commands from your server when Home Assistant pokes it and hands them to the app. Its screen shows the pairing,
  the state of the last contact with what to do about it, a "Fetch now" button, a check list of what the remote control
  needs (the app, the remote control switched on, the local network on Android 17, no battery restrictions, autostart
  on Xiaomi phones), whose buttons open the matching screen (the remote control page of the app, the autostart list of
  the Xiaomi security center), and the last ten commands. It pairs through an https link with a new token from the server, only after a tap
- sunrise-mcp, the server of the remote control, in Python without dependencies, with a systemd unit and install
  scripts ([server/README.md](server/README.md)). Each assistant gets a token of its own and a fixed set of command
  groups
- The build checks the permissions of the finished release APKs against a list, so that no library can bring in a
  permission unnoticed and the app can never get internet access
- The about page says where updates come from. After installing the APK by hand it links to the latest release and
  names Obtainium; the app still has no internet access
- Debug builds install next to the release app under their own name, "Smart Sunrise Debug", with an orange badge on
  the icon, and answer no requests of other apps by default
- A timer set by another app, such as a voice assistant asked for "a timer for pizza", shows its label in the timer
  page and its notifications instead of "Timer"

### Changed

- The alarm screen needs far less work during the sunrise: a colour step of the light is only drawn, the screen is no
  longer built anew on every step, and colour steps too small to see are taken at once. With the gradient effect the
  app used about a fifth of the CPU time of 1.0.0 in an emulator measurement

### Fixed

- At a font size of 150 % and more the time dialog starts with typing fields, where the numbers of the clock face no
  longer overlap; the switch to the clock face stays
- Long titles at the top of a page break at their hyphen instead of in the middle of a word, for example
  "Stoppuhr- / Einstellungen" at a large font size
- A link to the editor of an alarm that no longer exists goes back to the list with a short note, instead of an empty
  editor whose save button did nothing
- Restoring a backup is no longer refused because of a snooze that ended long ago
- After an alarm was stopped during its light, changing it before its wake-up time, even only its name, no longer
  makes it ring once more at that wake-up time, and skipping its next run skips the next one instead of the run that
  had already ended
- When the alarms were planned twice at the same moment, for example after an update while the app was opening, a
  system alarm could be left behind that no later change or deletion reached. It never started the alarm, but it
  stayed in the list of system alarms, as a second light start or wake-up time, until its time had passed
- Two changes of alarms at the same moment, for example the planning after an update while the next run was being
  skipped from a notification, could undo one of them, or leave the system alarm on the older plan, so that an alarm
  rang late, started its light at the old time or did not ring at all. Changes of alarms now run one after another

## [1.0.0] - 2026-12-19

First release.

### Added

- Project files for contributors: this changelog, issue templates, a [security policy](SECURITY.md) and a
  [contribution guide](CONTRIBUTING.md)
- A new look for the alarm overview, the editor and the alarm screen: a sky band with the next alarm, cards with a
  menu, a two-pane layout on tablets and a navigation rail on wide screens
- A time picker with keyboard input, and a note after saving that says in how long the alarm rings
- A banner with Snooze and Stop in the alarm list while an alarm runs
- A new look for the settings: a short main list with one page per topic, side by side on tablets and in landscape,
  a language choice in the app from Android 13 on, and buttons that put the widgets on the home screen
- Back up and restore in the settings: alarms, templates, settings and game scores in one file, which a new phone can
  add to its alarms or take over as a whole
- An optional daily backup into a folder of your choice, which keeps the last seven files and which an app such as
  Nextcloud can upload. A silent notification tells if it fails for three days
- World clocks can be removed with a swipe, which can be undone, and have a menu for color and removing
- A new look for the games: a grid with a picture per game, a tab for the trainings and color gradients in every
  game; Sun 2048 has a layout of its own in landscape
- The about page names everything the app builds on, now also the Material Icons, the time zone database and Protocol
  Buffers, and shows the license texts without internet access
- A link to support the app with a donation on Liberapay, at the end of the about page
- A silent test alarm in the guided tour, so that Android's one-time full screen hint shows up while awake and not
  over the first real alarm
- A user manual in English and German ([docs/manual](docs/manual/en.md)), arranged by tasks and with a FAQ

### Changed

- Saving no longer asks whether the alarm should be on or off unless it is switched off (the setting can turn the
  question back on)
- The alarm screen turns with the device instead of staying in portrait, and offers a sum as the dismiss task when a
  screen reader is on
- Timer and stopwatch: a labelled "Screen on" switch instead of the sun button, a "+1 min" button, a ring whose time
  grows with it, a landscape layout with the ring beside the buttons, and a lap table; the logo behind them is gone
- The Next alarm widget is calmer and counts down once a minute on the last day; the clock widget text has a shadow
- Notifications of alarms, timers and the stopwatch each have their own small icon, and the timer buttons fit at large
  font sizes
- Sun Hopper starts flying with "Start" instead of waiting for a first tap
- Android's own backup now covers the alarms, templates and settings only, and no logs or generated sounds
- Versions read `major.minor.patch` and no longer count commits and builds
- The README is shorter, and the details moved to `docs/`

### Fixed

- A full storage while an alarm or template is saved or deleted no longer ends the app. The app says that it was not
  saved, and an alarm that rang or was snoozed still gets its next system alarm
- A damaged settings file no longer ends the app or keeps an alarm or timer from ringing: it is put aside and replaced
  by the defaults, and a card on the alarm list tells about it, without asking for the editor mode again or starting
  the guided tour over. A file that cannot be read for a while leaves alarms
  and timers ringing with the defaults, without overwriting anything
- The app could crash as an alarm started and come back two seconds later, sometimes without the alarm screen
- A snoozing alarm no longer holds back other alarms, and changing it during the snooze no longer switches it off
- The notification of a running alarm no longer pops up or stays over the alarm screen, also when the screen is opened
  from the app
- The alarm screen stays open when a second alarm takes over from a ringing one, instead of closing on an unlocked
  phone, and waits for its alarm after Android restarted the app
- A game pauses when an alarm or a timer rings while it is played, and a running game is no longer lost when
  the phone is turned
- With light before the alarm, the lock screen, the quick settings and other apps showed the start of the light instead
  of the wake-up time as the next alarm
- A stopped repeating alarm no longer rings again after Android ended the app in the background, and a stop or snooze
  pressed just as an alarm ends no longer hits the next one
- The world clocks no longer run below the system buttons in landscape, and the buttons of the time picker and of the
  city search and the offers to undo stay readable at 200 % font size
- The training tasks of the games fit on a phone in landscape as a whole, without scrolling
- Dragging the sun to stop an alarm fits on a tablet in landscape as a whole, without scrolling
- Light beam has a larger grid in landscape, with the texts beside it. In Rooster against alarm the choice of players no
  longer covers the round at a large font size, and the score at the top counts as the lower player sees it
- The arrow of "Recent" and "Most played" in the list of games points down, as the latest or most played game comes first
- The notification of a ringing timer looks like the one of the running timer and counts the time since its end. Over
  another app it now pops up with its buttons
- The snooze button of the alarm notification is no longer cut off at a large font size in German, and the
  notifications of a ringing alarm or timer follow a change of language or font size at once

## [0.9.47] - 2026-12-08

### Added

- An introduction at the first start: what the sunrise does, the permissions an alarm needs with their live state,
  and the choice between the simple and the detailed editor, followed by a guided tour of the real screens that can
  be skipped at any step and started again from the settings
- A visible status while an alarm runs, naming its phase (waiting, light, light ended, ringing, snoozed) with a
  counting time and the fitting buttons to stop it, end the light or snooze
- An optional live update of the running alarm in the status bar from Android 16 on, and the island on HyperOS,
  switched off by default

## [0.9.44] - 2026-12-02

### Fixed

- Skipping, switching off or deleting an alarm while its light already runs now stops that run instead of letting it
  ring
- The watch alert of an alarm no longer replaces the notification of the coming alarm
- A ringing timer no longer rings a second time and keeps its island on HyperOS

## [0.9.42] - 2026-11-04

### Added

- Ready-made templates (normal, gentle sunrise, deep sleeper) next to the own ones, and a simple editor as an
  alternative to the detailed one
- Start and end cards, a best five, sounds, vibration and a pause for the small games, which got polished
- Four new games: time sense, star signs, counting sheep and light beam
- A training of the tasks that can stop an alarm, with best times per level
- The log records alarm changes, settings and the start of each planned run

### Fixed

- Opening the app no longer brings back a run that was stopped during its light
- A kept run keeps its whole light phase when alarms are planned again

## [0.9.34] - 2026-11-03

### Added

- An alarm can end its light and LED when the room is bright anyway, decided by the light sensor or by the height of
  the sun at the place of the time zone or the last known location (off by default)
- An optional plain notification while an alarm or timer rings, for fitness watches that skip ongoing notifications
- An optional task to stop an alarm: sums, dragging the sun, repeating colored tiles or shaking
- A world map layout of the world clock with day, night and dusk, and more than 34,000 cities to add

### Fixed

- An unknown screen route no longer crashes the app

## [0.9.27] - 2026-11-02

### Added

- Alarms can be duplicated from the list or the editor, and saved as templates
- Sorting of the alarm list by time, next ring, name or creation
- Marks on all sliders for defaults, neutral and round values, which catch the slider with a short vibration
- Effects on the stopwatch time at chosen intervals, and a button that keeps the screen on
- A lock per alarm that protects it from deleting or locks it completely
- Other apps can set, show, stop and snooze alarms and timers through the Android alarm intents, each switchable
- Timer and stopwatch as live updates in the status bar from Android 16 on, and on the island of HyperOS
- Both widgets may go on the lock screen where the system allows it
- Five small games behind the logo in the about dialog

### Changed

- New alarms start with gentler defaults: a red orange to cool white sunrise, half volume fading in over a minute,
  half vibration and the light staying on during up to three snoozes; existing alarms keep their settings
- Delete protection shows a shield, the variation is chosen from a list and clock faces from a menu

### Fixed

- The logo stays sharp on Android 8
- A slider no longer catches a mark that is not drawn, and a locked alarm can no longer be deleted from the list

## [0.9.13] - 2026-11-01

### Added

- Alarm cards show a still of their effect, and saving asks whether the alarm is on or off
- An about dialog with the version and the credits of the recordings and map data
- A home screen widget for the next alarm, and a configurable clock widget
- An exportable log of what the app does, including crashes
- Skipping only the next run of a repeating alarm, and volume key actions to snooze or stop
- A due alarm takes over from one that still rings, a notification one hour before an alarm, a limit for snoozes, the
  light staying on during a snooze and a camera LED that grows brighter on phones that can dim it
- Bird song, sea and wind sounds, an artificial bird, a separate sound before the alarm and soft blending into longer
  sounds
- A world clock with list, compact and tile layouts, own colors and clock faces
- A stopwatch with laps and a notification with its buttons, and a timer with its own sound and settings
- An adjustable time for undo messages

### Changed

- The settings are grouped and can open the date and time of the phone
- Generated sounds are filtered of high frequencies

### Fixed

- A recording with doubts about its license was replaced with a verified one

## [0.9.0] - 2026-10-31

The first version of the rewrite.

### Added

- Alarms that rise like a sunrise with screen light, camera LED, sound and vibration, run in a foreground service
- Alarms ring after a reboot without unlocking, and an alarm missed by up to 30 minutes rings right away
- Fallbacks against killed services, lost system alarms and vendor restrictions, with checks in the alarm list that
  link to the matching system screen
- An alarm list, an editor in collapsible sections with live previews of sound, light and vibration, and settings
- Configurable ring duration and repeats of unanswered alarms, delete after ringing, and swipe to delete with undo
- The effects rising sun (following how the phone lies), plasma and Mandelbrot zoom, with a time-lapse preview and a
  color wheel
- Variety from day to day: rotating effects, random looks or a look per weekday
- A selectable theme color, the app icon, and support for screen readers

### Fixed

- Compared with the earlier app: correct times across daylight saving changes, and a snooze always lasts its full
  duration

