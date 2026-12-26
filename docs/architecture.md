# Architecture

How the code is built and why. The fallbacks under [Reliability](#reliability) exist on purpose, so keep them when changing code. Build, test and release notes are in [development.md](development.md).

The code has six parts in the package `de.sununtouch.smartsunrise`:

| Package | Responsibility |
| --- | --- |
| `domain` | Pure Kotlin without Android: the alarm model, when an alarm fires, how the effects look |
| `data` | Storage: alarms in Room, settings in DataStore, and the log |
| `backup` | Writing and reading backup files. `BackupTransfer` runs them in a scope of the app, so that an import never stops halfway when its screen closes. `BackupManager` does one export or import at a time, so a backup holds the state before or after an import; a one-time alarm that rings or snoozes goes into the file switched off, unless it was set to a time still ahead meanwhile (`Alarm.wakeAtAfterRun`). A file may be damaged or changed by hand: `BackupJson` brings its values into `AlarmLimits`, and an alarm that does not tell when it rings comes in switched off. `AutoExporter` writes the daily backup, started by `AutoExportJob` through the `JobScheduler` of Android |
| `alarm` | Running alarms and timers: system alarms, the foreground services, sound, vibration, LED, notifications |
| `remote` | The remote control: `RemoteControlProvider` lets the bridge app in, `RemoteCommandExecutor` checks and runs its commands with the guard window of `domain/GuardWindow.kt`, keeps what is needed to undo them as long as nobody changed the alarm since, and `RemoteBridgeNotifier` tells the bridge about changes. What it may do lies in a file of its own (`RemotePermissions` in `data`), as neither a backup of Android nor one of the app may switch it on on another phone. The contract is [remote-protocol.md](remote-protocol.md) |
| `ui` | The screens in Compose. They show state and send actions, but make no alarm decisions |

The app never gets the INTERNET permission; only the bridge app in `bridge/` talks to the network, for the remote control. The CI enforces this on the finished release APKs, after the manifest merger has added the manifests of all libraries: every permission must be on `config/allowed-permissions/app.txt` or `bridge.txt`, and whoever needs a new one adds it to the right list with a comment why.

## How an alarm runs

1. `AlarmController` stores the next wake-up time, and `SystemAlarmScheduler` sets a system alarm clock for it, plus an exact alarm allowed while idle for the start of the light phase. Only the wake-up time shows as the next alarm of the system. Each alarm and kind has one pending intent, which a cancel never cancels, and planning runs one call at a time: otherwise two plannings at once can leave a system alarm on a cancelled pending intent that no later cancel reaches (smart-sunrise#103).
2. `AlarmReceiver` receives it and starts `SunriseService`, which performs the run.
3. `AlarmActivity` only draws the state published through `AlarmRunStore`. While no run is published, `NextRun` tells it whether to close: it waits a few seconds for the next alarm that is due, or for the service after a restart of the app, and else closes at once.
4. Stop or Snooze returns to `AlarmController`, which plans the next run.

A run has two notifications: the one of the foreground service, and the alert with the full-screen intent once the screen has to light up. `RunStatus` decides what they tell and which buttons they have. While the alert is up, it carries the status and the one of the service folds away without buttons, so that there is only one set of them. If the alert is swiped away, the one of the service takes over again. While the alarm screen is in view, the alert is posted silently, as it would show as a heads-up over the screen otherwise. With the optional dark start, `DarkStart` opens the alarm screen behind the dark display and turns the display on 0.6 s later, because the lock screen on top of it would keep the brightness of the system; the alert then follows silently.

Every way to stop, from the screen, the notifications, the volume keys, the watch or another app, ends as `ACTION_STOP` in `SunriseService`. A request of another app only counts as a stop once the alarm has rung, which `AlarmRunStore.hasRung` tells; before that, it ends the light like its button, and the alarm still rings (smart-sunrise#168). For an alarm with a `DismissTask`, the service only stops with `EXTRA_TASK_SOLVED`, which only `AlarmActivity` sends after the task. Any other stop brings up the alarm screen with the task instead, through `AlarmRunStore.requestTask`, and the Stop button of the alert opens it directly with `EXTRA_SHOW_TASK`. Snoozing and the end of the ring time never need the task. The `AlarmController` ends a run that way too, through `RunControl`, when its alarm is called off while it runs. `WearableAlert` adds a plain notification while ringing, for the apps of fitness watches, which skip ongoing ones.

## How stopwatch and timer run

Both only store moments in the settings, such as when a timer ends, so they survive anything that ends the app and need no service while they count. Every button only changes what is stored, and `SmartSunriseApplication` lets the system follow it from there.

1. `TimerSync` keeps one exact system alarm for each running timer, and one notification, which the system counts down by itself. A timer that rings gets no system alarm again, as the system moves one in the past a few seconds ahead, which would ring it a second time.
2. `TimerReceiver` receives the end and starts `TimerRingService`, which ignores an outdated system alarm. Where Android refuses that start, see "Reliability", a notification with a sound of its own tells instead.
3. Stop removes the timer from the settings, and `TimerSync` follows.

The technique allows several timers, while the screen shows one for now.

Every notification has its own ID in `NotificationIds`, as one with the same ID replaces the one before it.

On HyperOS, `HyperOsFocus` adds the extras of a focus notification of Xiaomi to the notifications of timer, stopwatch and running alarm: a description in JSON in `miui.focus.param`, the buttons in `miui.focus.actions` and the pictures in `miui.focus.pics`. The format is not documented in public and was copied from timer and stopwatch of the clock of the system, read with `adb shell dumpsys notification --noredact`. HyperOS only draws it for a notification that is no live update of Android, and the app asks `content://miui.statusbar.notification.public` with `canShowFocus` first, so other systems get the live update. The buttons draw their own faint circle, as HyperOS only draws the ring.

## How generated sounds work

An alarm stores the settings of a generated sound as its URI, such as `smartsunrise://sea?pace=100`, so it needs no column of its own and works wherever a sound does. `GeneratedSoundFile` writes the samples of a `GeneratedVoice` to a file when it is first played, which any player can then open. All of them pass `GentleHighs`, which takes away what lies above 5 kHz, as cats react strongly to that range. A change to what a voice renders has to raise `RENDER_VERSION`.

## Choosing recordings

A license on Wikimedia Commons is only what the uploader claims. Before a recording goes into the app, read its page for a deletion request and confirm the license at the original source, as described under [Bundled recordings](development.md#bundled-recordings).

## How the effects draw

The logic is pure Kotlin in `domain` and has unit tests. The small canvases in `ui/common` only put the result on
the screen, and the alarm screen and the preview share them.

| Effect | Logic | Drawing | Saving power |
| --- | --- | --- | --- |
| Sun | `SunScene` | `SunSceneCanvas` | The frame rate follows the length of the sunrise |
| Landscape of the simple sun | `StillLandscape` | `StillLandscapePictures`, laid over the sun by `SunSceneCanvas` | One picture of half the screen's size per step, 120 steps for the whole sunrise, computed off the main thread and faded into each other |
| Plasma | `PlasmaScene`, `WavePalette` | `PlasmaCanvas` | A small picture scaled up, 15 frames per second on its own clock |
| Fractal | `MandelbrotZoom`, `WavePalette` | `MandelbrotCanvas` | A new picture only every 20 s at normal speed, enlarged by the screen in between |
| Extended sun | `SunScene`, `ExtendedSunScene` (values for the shader, stills, text colors) | `ExtendedSunShader`, one pass like the plasma | As the light play, without any buffer |
| Extended plasma | `PlasmaWaves`, `PlasmaScene` (stills), `WavePalette` | `PlasmaShader`, drawn in one pass by the renderer of the light play | As the light play, without any buffer |
| Extended fractal | `MandelbrotCourse` (zoom and reference orbit), `MandelbrotZoom` (stills), `WavePalette` | `MandelbrotShader`, drawn by the renderer of the light play, in two passes while it moves | As the light play, with one feedback pair; a pixel stops early where the rings are finer than the picture, at most after 560 steps |
| Light play | `LightPlayScene` (stills, text colors), `ShaderTuning` | `ui/lightplay`: GLSL ES 3.0 feedback shader on a `GLSurfaceView` | A surface of 1/8, 1/4 or 1/2 the screen size that the display enlarges, a frame rate of 20 to 60 per second asked for by `Choreographer`, nothing drawn while paused; the layered style keeps three feedback buffers |

The stills on the alarm cards and the widget come from `renderEffectStill`.

The extended fractal computes in 32-bit floats, which tell neighboring pixels apart only down to about level 14 to 17 of the
zoom, less than the settings of the simple fractal allow. So `MandelbrotCourse` computes the orbit of the point the zoom
heads for in double precision, and the shader only the distance of each pixel to it. A pixel that comes nearer to 0 than to
the orbit starts over on the orbit with its whole value, which keeps the result exact.

Its fine threads are thinner than a pixel, so each picture samples different ones, and a higher resolution flickers just as much. A
moving picture is therefore mixed with the one before (temporal antialiasing, `SmoothedSource`): 80 % of the old picture,
moved along by the known zoom and turn, and 20 % of a new one that looks at a slightly different spot of each pixel. Only
the height of the wave is kept, with 10 bits; the colors come in a second pass, so the pulse and the sunrise do not lag. The old
picture is read with a Catmull-Rom filter, as a linear one would blur it a little more with every picture.

The pulse of the extended effects needs no microphone: `SoundEnvelopes` decodes the alarm sound once with `MediaCodec` into
its loudness, 50 values per second, while the light phase runs, and the screen reads that envelope at the playback
position that `AudioController` publishes in `PlayingSounds`. A sound that cannot be decoded simply gives no pulse.
The default alarm sound (`content://settings/system/alarm_alert`) cannot be opened by `MediaExtractor` itself, so
`SoundEnvelopes` reads it the way `MediaPlayer` does: the copy the system keeps of it (`alarm_alert_cache`), then the
sound the setting points to.

### Simple and extended effects

A simple effect is computed by the processor, an extended one on the graphics chip. They are separate values of
`SunriseEffect`, so the stored effect alone says what is drawn, and `simpleVariant` / `extendedVariant` say which belong
together. New values go **at the end**: the rotation goes through the values in their order, and the random look only
picks from `SunriseEffect.AUTOMATIC`, a fixed list. Tests pin both, so that existing alarms keep their look.

**One renderer.** `LightPlayRenderer` on its `LightPlaySurface` draws every extended effect. Resolution, frame rate and
pulse are the `lightPlay...` settings of `ScreenLight`, shared by all of them; only the fractal takes its resolution from
its quality (`ShaderTuning.pictureSize`), as fine lines need more pixels than soft light. The light play feeds its pictures back (see
below); any other effect is an `EffectShader`, which computes each picture on its own in one pass, except for the
moving fractal (see above).

**Fallback.** Without OpenGL ES 3.0 or after a failure, `LightPlaySupport.shownLight` puts `SunriseEffect.fallback` in the
place of the effect: its simple variant, or the plasma for the light play. An effect whose shader does not compile
(`EffectShaderException`) falls back alone, a failure of the driver takes all extended effects with it, both until the
process ends. The sound of the alarm runs in the service and depends on none of this.

**Storage.** What only extended effects have is in `ExtendedEffects`, stored as JSON in the one column
`screenExtendedEffects`. Reading never fails: missing or unreadable values take their default, values out of range are
clamped. A new setting therefore needs **no new database version**, and it goes along into backups, templates and the
looks of weekdays by itself.

To add an extended effect:

1. `SunriseEffect`: a value at the end, its `simpleVariant`, its place in `EXTENDED`. The compiler then names every `when`
   that has to know it: the still in `renderEffectStill`, the controls in `SunriseControls`, the label, the shader.
2. Its shader: an `EffectShader` in a file of its own, like `PlasmaShader`, registered in `EffectShader.of`. The contract
   is on the interface: `vec3 effect(vec2 uv)`, never brighter than the simple variant apart from the pulse, motion from
   phases wrapped on the processor.
3. Its settings: a property with default and range in `ExtendedEffects`, a key in `ExtendedEffectsJson`. What the simple
   variant has already is shared, not copied.
4. One composable with its controls beside `ExtendedPlasmaControls`; pulse, resolution and frame rate follow by themselves.
5. Places the compiler does not name, as they ask for one effect or have an `else`: the colors behind the texts of the
   alarm screen and its turning with the phone (`AlarmScreen`, waves are covered), the header (`Sky`), the sun of the
   overview (`AlarmOverview`), and the pose and flatness of the preview (`SunrisePreview`). The extended sun needs them all.

An extended effect that depends on how the phone lies gets `flatness` and `quarterTurns` in its `EffectFrame` and turns its
own picture: the system draws the surface outside of the layers of Compose, so no layer can turn it.

`ExtendedSunShader` builds its picture from the back to the front with one function per layer (`skyAt`, `withRays`,
`withSun`), so that a layer in front of the sun can follow them and ask for the color of the sky at any place.

### Landscapes in front of the sun

Both variants of the sun can rise behind a `Landscape`: the extended one moves it in its shader, the simple one shows it
still. A landscape is one file in `domain/landscape` with a `LandscapeScenery`, which draws the same land twice: in GLSL and
on the processor. `SeaLandscape` is the example. The processor draws the simple sun, the stills and the header; its picture
is the one of the shader without motion.

- `LandscapeScene` holds the settings of one alarm for both. `LANDSCAPE_GLSL` and `LandscapeLight` are the shared tools, one
  function each for the same thing: the sky at a place, the air at the horizon, the color of a layer, mist, sharp edges.
- **Colors by day** are a `LandTone` for each part of the land, read by the shader and by the painter. The end color of the
  alarm tints them, and in a very colorful light it takes over, so that a green wood is not black in a red one.
- **Only the chosen landscape is in the program.** `EffectScene.ownSource` lets a scene bring the source of its shader, here
  `ExtendedSunShader.sourceWith(land)`. Without a landscape the source is the one of the plain extended sun.
- **Places** count in short sides of the screen from the middle of the edge that points down, whether the sun comes from
  below or from above. The land turns with a phone that stands on its side and fades out while the phone lies flat, as there
  is no "down" then.
- **Colors behind the texts** come from `SunBackdrop`, for the sun and its land. A landscape reports the darkest and
  brightest colors it can show through `LandscapePainter.extremes`.
- **A failure** of the picture of the simple sun, or too little memory, leaves the plain sun.

To add a landscape (its value in `Landscape`, its name and its texts exist already):

1. `domain/landscape/<Name>Landscape.kt`: an `internal object` with the GLSL and the painter. The contract is on
   `LandscapeScenery`: only `mix` colors over the picture, nothing brighter than sun and sky, motion from `uLandDrift` alone,
   names in GLSL that start with the name of the landscape.
2. Its line in `LandscapeScenery.of`. From then on the editor offers it, and `LandscapeSceneryTest` checks it like the others:
   dark at the start, no pixel brighter than the sun, enough light left, `foot`, `top` and `extremes` keep their word.
3. Its line in the manual (`docs/manual/de.md`, `en.md`), in `docs/features.md` and in the changelog.

The two versions are compared by eye or by a harness outside of the tests, which have no graphics chip.

`TestAlarmReceiver` in the debug build takes `--es landscape <NAME>`, `landscapeStyle`, `landscapeHeight`, `landscapeHaze`
and `landscapeMotion`. It also takes `--es breakShader <EFFECT>`, which makes the shaders of that effect fail to
compile, to see its fallback on a device.

### Light play styles as snippets

Each style of the light play is a `LightPlaySnippet`: a piece of GLSL ES 3.00 with a fixed contract, so that the
built-in styles are building blocks and a style of one's own could later be checked and compiled the same way. A
snippet defines exactly three functions:

| Function | Meaning |
| --- | --- |
| `float decay()` | How much of the old light stays per 1/30 s, below 1 |
| `vec2 warp(vec2 uv, float amount)` | Where a pixel takes the old picture from after `amount` thirtieths of a second |
| `vec3 light(vec2 uv, vec2 p)` | The light added per 1/30 s; `p` is the position relative to the sun |

It may use only the shared uniforms (`uTime`, `uProgress`, `uAspect`, `uStep`, `uFeedback`, `uBeat`, `uLevel`,
`uStartColor`, `uEndColor`) and helpers (`sunCenter`, `fromSun`, `sunColor`, `hash`, `noise`) of
`LightPlayShaders.HEADER`; its own helpers start with its name. A program is the header, the snippet and a common
main (feedback, decay step, new light); the present pass adds the sky, the sun disc and the tone mapping.

- **Rays, aurora, clouds:** one snippet each, one program each.
- **Journey:** a generated wrapper renames the three snippets' functions with the preprocessor (`rays_warp`, ...) and
  blends decay, warp and light by weights over the progress, in one feedback picture.
- **Layered:** the three single programs, each into a feedback pair of its own, added up in the present pass. Its
  still uses a wrapper that adds the three lights.

Programs are built on first use. One that fails to compile or link makes the light play fall back to the plasma, so a
broken snippet never leaves the alarm dark.

## Other building blocks

- **`SunriseVariator`** decides the look of a run from the alarm and the day. Random results follow from those
  alone, and rotation only stores the effect and day of the last run.
- **`ExtendedEffectsJson`** stores the settings of the extended effects, see
  [Simple and extended effects](#simple-and-extended-effects).
- **`ShaderMath`** has the noise of the shaders on the processor, for the stills of the light play and of the extended
  gradient.
- **`DayLooksJson`** stores the looks of the weekdays. An entry it cannot read falls back to the common look, as it
  must not stop an alarm.
- **`TonalPalette`** finds the shades of the theme by perceived lightness. Tones at least 50 apart reach a contrast
  of 4.5 to 1 for any color, which `TonalPaletteTest` checks.
- **`HsvColor`** drives the color wheel and keeps the hue while a color is black.
- **`ClockWidgetLook`** decides what the clock widget shows at which size, as pure logic with tests. `ClockWidget` only applies it, and the `TextClock` views keep the time up to date without any timer. A launcher refuses a widget that changes a layout orientation or a font directly, so side by side is a layout of its own, and font and weight travel as formatting of the clock format. It also reuses the views of a widget, so whatever an update does not hide stays visible.
- **`SliderMarks`** holds the marks of a slider: the default and neutral values, round values and a recommended
  range. It catches a value near a mark, never at the ends of the range, and leaves out marks that come too close to
  each other on the track, so that `LabeledSlider` draws and catches the same ones.
- **`AlarmSort`** orders the alarm list. Alarms without a value for the chosen order stay last in both directions.
- **`AlarmLock`** protects an alarm. `AlarmController.delete` and deleting after ringing respect it, so the screens
  only grey out what it forbids.
- **`StopwatchEffectRule`** decides which effects play when the stopwatch passes an interval, and `EffectTime` draws
  them, several at once, each in its own duration.
- **`AlarmRequest`** reads what another app asks for through `AlarmClock`, for `AlarmClockIntentActivity`, which takes
  the requests through four activity aliases. `ExternalRequestSync` switches the aliases off with their settings.
- **`AutoLight`** and **`BrightRoomJudge`** decide when a room is bright: only after a while, and a bright reading counts even with the proximity sensor reporting something near, as a lamp close above the phone does that. `SunPosition` gives the height of the sun after the NOAA equations, and `ZonePlaces` the places of the zones from `res/raw/zone_places.txt`, made from `zone.tab` and `zone1970.tab` of the public domain time zone database. `AutoLightWatcher` reads the sensors in `SunriseService` from the start of the light until the wake-up time.
- **`DismissTask`** holds the tasks that stopping can need, as pure logic with tests: `MathProblem`, `SunGoal`, `TileSequence` with the notes of its tiles, and `ShakeCounter`, which counts a swing only once the force has dropped again. `ui/alarm/DismissTaskPanel` draws them in a dark variant of the theme, and `TileTones` makes the notes itself.
- **`WorldMap`** projects longitude and latitude evenly between 84° north and 58° south, works out the darkness of a place from the point where the sun stands right above, and places the labels of the marks where they cover nothing. `WorldCities` reads the GeoNames list, whose zones are numbered in a line of their own to keep the file small. A clock of the list is saved as `zone|name|latitude|longitude`, which `WorldClock.zoneOf` and `customName` take apart, so plain zone IDs keep working.
- **`MiniGames`** and **`NewGames`** hold the logic of the nine games on a field one unit wide, with tests, and `ui/games` only draws. `GameRecords` keeps the best five of each game with the number of rounds, `GameSession` leads a visit from the start card to the end card, and `GameFeedback` makes the sounds itself, on the media volume
  them on a canvas. `GameLoop` steps them by the frame while the app is in front.
- **`TutorialFlow`** decides the way through the guided tour as pure logic with tests: a step that opens another screen goes on there, and leaving the editor early goes on at the list. `TutorialController` holds the state, `Modifier.tutorialTarget` reports where an element is and scrolls it into view, and `TutorialOverlay` cuts the hole into the dim layer. Compose gives a touch to one node only, so four blocks around the hole catch the taps and the hole itself stays free.
- **`AutoExport`** decides when the daily backup is due, how its files are called and which are too old. The job comes twice a day and writes once per calendar day. `AutoExporter` deletes only files whose address it stored itself, so the files of another phone or of an earlier installation stay. If the seven files that stay all hold no alarm, the newest older one with alarms stays too, and while a loss of the alarms or templates or an import that was cut off is open (`DatabaseLoss`, `RestoreMark`), nothing is written or deleted. The address of a new file is stored before its content is written, so that the next backup can delete one left unfinished. A failure is stored and shown in the settings, the next job tries again, and after three days of failures `AutoExportNotification` tells once.
- **`AppLog`** replaces Android's `Log`. It also writes to a size limited file together with crashes, on a thread of
  its own, and a failure to write never reaches the alarm.

## Reliability

An alarm must not stay silent. These fallbacks exist on purpose, so please keep them when changing the code:

| Risk | Fallback |
| --- | --- |
| The system kills the service during the sunrise | A second system alarm at the wake-up time restarts the run |
| The process dies during a run and Android does not bring it back | The start of a run of a repeating alarm plans the next regular run beside it as a follow-up, with system alarms of its own, until the end of the run plans it properly. A snooze does the same, also for a one-time alarm that was set for another time while it rang. The stored wake-up time stays as it is, as `RunQueue.isOutdatedByPlanning` would otherwise drop a run that does come back |
| An alarm gets a time while it rings or snoozes, by the editor, the remote control, its undo or another app | `Alarm.wakeAtAfterRun` stores the wake-up time that the alarm was last set for, whether a run is in progress or not. The end of a run at any other time leaves the alarm on for it, also a one-time one, after the process died in a snooze, and when the phone was off through the snooze. It is a moment and not a flag, so it means nothing once that moment has come. Nothing else clears it before the end of a run, above all not the start of one: the light of the new time can be due while the old run still rings. A value too many costs an extra ring at most, a missing one a silent alarm. Every planning works it out again, for a changed clock or time zone |
| Another alarm or timer is due in the very moment one ends | The services end with `stopSelfResult` and the ID of the last start they have seen, and not while a run or a timer is still being looked up. With a further start on its way, they go on. A plain `stopSelf` would take that start down with them |
| The clock is set during the light, or the service runs late | The service looks at the clock again every ten seconds instead of waiting for a fixed time, so the alarm rings when the new clock shows its time. The system alarm at the wake-up time also rings a run that is still in its light, see `RunQueue.isWakeCall` |
| The LED, the vibration, the automatic light or the sound before the alarm fails | `shielded` keeps the failure of an extra in the log, and the alarm rings without it |
| The time of an alarm is changed during its run | A light ends, after the task if there is one, and a ringing alarm rings on. Either way the end of the run keeps the new time, also for a one-time alarm, see `Alarm.wakeAtAfterRun` above |
| The chosen sound cannot be played, or its player breaks later | System alarm sound, system ringtone, then a generated tone |
| Device restarted and not yet unlocked | Data in device-protected storage, components are direct boot aware |
| Device was off at the wake-up time | Runs missed by up to 30 minutes ring right away |
| System events are blocked by the vendor | All alarms are replanned whenever the app opens. A planned run that is still ahead stays as it is, so that a run stopped during its light does not come back, and only a change of the clock or the time zone plans from now |
| Something goes wrong and nobody knows why | The log records every run, every change of an alarm and every setting, with the start and wake-up time of each planned run |
| The dark start does not bring the alarm screen into view | After about two seconds the alert opens it with its full-screen intent, as without the dark start |
| Something covers the alarm screen, such as a vendor app lock | The service opens it again on a sleeping or locked device |
| A permission is missing | The alarm list shows a warning that links to the fix |
| Exact alarms are not allowed, which only Android 12 and 12L let the user choose | Android drops all system alarms then. Alarms are still stored, a notification tells that none can ring as soon as the process runs again, and getting the permission back plans them all at once through `RescheduleReceiver`. There is no inexact alarm instead, as Android 12 does not let one start the service that rings |
| One alarm cannot be planned | `AlarmController.rescheduleAll` logs it and goes on with the others |
| The process ends while the alarm volume is raised | `AlarmVolume` keeps the volume of the user in a file and puts it back with the next start of the process, unless the user has changed it since |
| Nobody reacts | The run ends after its ring time and repeats after a pause, then a notification reports the missed alarm |
| Another alarm is due while one still rings | The due alarm takes over, so that it rings on time, and an open alarm screen stays for it |
| A timer ends without the permission for exact alarms (Android 12 and 12L) | Its inexact alarm may come late and does not let the app start `TimerRingService` from the background. `TimerRunOutNotification` then tells with the alarm sound of the system, once, and removes the timer |
| A timer ends while an alarm can be heard | The alarm stops the timer sound before starting its own, and the timer rings on afterwards. Both share `AlarmVolume`, which puts the volume back only when nothing plays any more |
| The system restarts while a timer runs | Every start of the process plans the system alarms of the timers again |
| The widget fails to update | The failure is logged and the widget stays as it was |
| The settings file is damaged | `settingsCorruptionHandler` copies it aside as `settings.preferences_pb.corrupt` and replaces it with the defaults, marked so that a card on the alarm list tells the user. Alarms and templates are in their own databases and stay |
| The file with the permissions of the remote control is damaged or cannot be read | All groups count as off and the guard window as 12 hours, see `RemotePermissionsRepository`. Its error never reaches the flow `settings`, and `readForRinging` does not read it at all, so a ring neither fails nor waits because of it |
| The database of the alarms is damaged | `KeepDamagedDatabase` copies it aside as `alarms.db.corrupt` before Android replaces it with an empty one. `DatabaseLoss` remembers that in a file of its own, and a notification and a card on the alarm list tell the user. Until the user confirms the card or restores alarms, a planned run whose alarm is missing counts as unreadable and rings, see below. System alarms do not survive a restart, so after one only the notification is left |
| The database of the templates is damaged | Kept and remembered in the same way, but only a card tells, as nothing rings wrong. It is found once the alarm list or a daily backup reads the templates. `ImportMode.TEMPLATES` brings back only the templates that are missing, without a change to alarms or settings, so it is allowed while an alarm runs. It does not settle a `RestoreMark` from before |
| Restoring a backup fails or the process ends in between | `AlarmController.import` exchanges the alarms in one transaction and plans the wake-up times of the new ones before the commit, beside the system alarms of the old ones, which it takes back after it. So the stored alarms have their system alarms at any moment, and a run whose alarm was never stored or is replaced finds none and ends. Templates and settings are changed before that and put back after a failure. `RestoreMark` is a file that exists meanwhile, so that a card tells after the next start if the process ended |
| An alarm goes off while a backup is restored | A run that begins before the commit keeps everything as it was. The start of a run never waits for the lock of `AlarmController`, so one can still come in after that: `AlarmRepository` remembers the replaced alarms, and the run rings with its light and sound to its end, also through snoozes |
| The stored alarm cannot be read when its run begins or ends | `AlarmRepository.readForRinging` tells this apart from a deleted alarm. The run rings at its wake-up time as `standInAlarm`, with the system sound and without light, and a snooze ends with the alarm as it was before. `AlarmController.planUnread` then sets only the system alarms, by what was known at the start of the run or else for the next day, and stores nothing over the real alarm |
| The settings cannot be read for a while, or hold a value that cannot be decoded | Ringing alarms and timers go on with the defaults through `SettingsRepository.readForRinging`, without saving anything. The flow `settings` still fails, so that nobody writes the defaults over the real values or drops the system alarms of the timers, and every follower in `SmartSunriseApplication` logs the error instead of ending the process |
| A fractal needs more memory than there is | Smaller pictures, then only the plain sunrise color |
| An alarm with a task to stop it | Every way to stop needs the task, but snoozing stays free and the ring time still ends the run, so that the task can never make an alarm endless |

