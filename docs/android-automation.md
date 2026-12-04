# Control Android dictation from other apps

Automation apps such as Automate, Tasker or Key Mapper can start dictation from a
hardware button, shortcut or Quick Settings tile. OpenDictate has no
device-specific button code; map the button in the automation app and send a
command, or let OpenDictate learn a button from the system log.

Enable **Settings → Advanced → From other apps** for the commands and
requests below. It is off by default; while it is off, their entry points are
disabled Android components. A hardware button needs no such setting.

## Hardware button

**Settings → Advanced → Phone buttons and gestures** binds a button by its press.
Hold the button in a text field to dictate and release it to finish. Elsewhere
the button keeps its usual behavior. A volume button starts dictation only after
a 0.4-second hold; a shorter press still changes the volume. Other buttons start
dictation as soon as they are pressed in a text field. Pressing the button during
a session started another way stops it.

Android sends key presses to OpenDictate only while a button is bound or being
learned, and only through its accessibility service. Back, Home, Recents and
Power cannot be bound. Android does not pass on buttons it cannot name, such as
some manufacturer keys. Use an automation app for those if it can detect them,
and send the commands below.

## Buttons that Android hides from apps

Some manufacturer buttons, such as the Plus Key on OnePlus phones, never reach
apps as key events but leave a line in the system log. OpenDictate can watch for
that line. Reading the log needs a permission that only adb can grant:

```bash
adb shell pm grant com.opendictate.app android.permission.READ_LOGS
```

The app shows these steps itself: while **Another button** waits for a press,
**Button not responding?** opens them with the command to share to your
computer. Android may close
OpenDictate when the permission is granted; open it again.

## Phone buttons and gestures

**Settings → Advanced → Phone buttons and gestures** lists the actions a
button can run: dictation, dictation with the opposite post-processing setting,
editing text by voice, and the actions menu that holding the button above the
keyboard opens. Choose a button and a gesture for each:

- **Press** starts the action; the next press of a bound button finishes it.
- **Hold** runs the action until you let go.
- **Double press** starts the action; the next press finishes it. When the same
  button also has a press, the press starts at once and a second press soon
  after replaces it. **Double press interval** on the same screen sets how
  soon, from 300 to 1500 ms (500 ms by default).

Each gesture of a button runs one action, and several buttons can be bound. A
button that Android reports as a key is bound by its first press under
**Another button**. Volume buttons work by holding, so a short press still
changes the volume, and a key works as usual when none of its actions can start.
Field actions start with or without an open keyboard when a button found in the
log runs them.

Its gesture opens the actions menu in a text field, and the same gesture closes
it. With the keyboard open, the button above the keyboard shows with its menu
even when it is turned off. With dictation on the Plus Key's press and the
menu on its double press, the second press cancels the dictation the first one
started and opens the menu instead.

With log access, **Another button** also finds a button that Android hides.
Follow its three steps: press the button three times, press both volume buttons,
then try the button. OpenDictate finds the line that only your button leaves,
and the last step names each gesture and the action it runs. A button that
leaves no line when it comes up cannot be held.

### Android's accessibility shortcut and the fingerprint sensor

Under **Android features**, the button list also offers triggers that Android
recognizes itself. They work in any app, with or without a keyboard:

- **Accessibility button** runs on a press or a double press of the shortcut
  assigned to the separate **OpenDictate shortcut** service: the floating
  accessibility button, the accessibility gesture or holding both volume keys.
  Until the service is on, the row opens the steps and Android's accessibility
  settings, where you turn it on and choose its shortcut; when you return with
  it on, it is chosen. That service reads no events, windows or keys; Android
  ties a service that receives the shortcut to it, so the main service never
  asks for it. Android does not report a release, so it cannot be held.
- **Fingerprint sensor** runs on a swipe up, down, left or right. It is offered
  only on phones whose sensor reports swipes; most sensors under the screen or
  in the power button do not. The main service takes the swipes only while one
  is bound, and meanwhile Android performs none of its own sensor gestures, such
  as opening notifications.

Android asks to allow log access each time the app starts reading, and only
while the app is open. After a restart of the phone or the app, a notification
asks you to open OpenDictate once. Key presses sent through adb can leave the
same log line and count as presses.

## Commands: dictate into the focused field

Send an explicit broadcast to package `com.opendictate.app` with one of these actions:

| Action | Effect |
|---|---|
| `com.opendictate.app.action.DICTATION_START` | Start dictation into the focused field |
| `com.opendictate.app.action.DICTATION_STOP` | Stop recording and deliver the text |
| `com.opendictate.app.action.DICTATION_TOGGLE` | Start when idle, otherwise stop |
| `com.opendictate.app.action.DICTATION_CANCEL` | Discard the session; Live text is undone |

Commands use the same path as the button above the keyboard: the current
Live or Accurate mode, the focused-field and app guards, the app filter, and
cancellation when the keyboard closes. Start requires the OpenDictate
accessibility service, an open keyboard and a focused text field. Stop, toggle
and cancel act on whichever session is running. Commands never return text.

When **Button above the keyboard** is off, a banner at the top of the screen
shows a running session: recording, then transcription and processing. Your text
goes straight into the field. Tap the banner to stop or swipe it up or aside to
cancel.

- **Hold to talk in Automate**: a *Key pressed* block takes its YES path on
  press and its UP path on release. Send `DICTATION_START` from YES and
  `DICTATION_STOP` from UP.
- **Key Mapper** runs an action on press only. Use an Intent action with target
  *Broadcast receiver* and `DICTATION_TOGGLE`.

### Apps that can only open activities

Some button remappers can only open an activity. Start an activity with one of
the actions above in package `com.opendictate.app`, or with the component
`com.opendictate.app/.ui.DictationCommandActivity`. It has no window and closes
at once.

Opening any activity switches apps, and Android closes the keyboard. A session
started this way therefore needs only a focused text field and continues while
that field keeps focus; tap the field to bring the keyboard back. It is
cancelled if focus stays elsewhere for a second. Stop it with the same command
or the indicator; cancel it with the indicator or `DICTATION_CANCEL`.

For example, Plus Key Remapper on OnePlus phones maps the Plus Key with a custom
intent: action `com.opendictate.app.action.DICTATION_TOGGLE`, package
`com.opendictate.app` and component class
`com.opendictate.app.ui.DictationCommandActivity`. Without the class it opens
the app instead.

## Return text to the calling app

OpenDictate answers the standard `android.speech.action.RECOGNIZE_SPEECH`
activity request. The caller must start it for a result, for example with
Automate's *App decision* block. The first request from each app asks for
permission. Revoke access under **From other apps** in settings.

A request records with a small panel and transcribes with the Accurate path,
current post-processing, dictionary and replacements. When the dictation mode
is **On device**, it uses the phone's own recognition instead, with replacements
and without post-processing. The panel's **Done**
button, `DICTATION_STOP` or `DICTATION_TOGGLE` finishes it. Cancel, back or
`DICTATION_CANCEL` discards it. The transcript is saved to history; its audio
is a temporary cache file and is not kept for retry.

The result uses `RecognizerIntent` codes:

| Result | Extras |
|---|---|
| `RESULT_OK` | `android.speech.extra.RESULTS` (one string) and `com.opendictate.app.extra.TEXT` |
| Other codes | `com.opendictate.app.extra.ERROR` |

`ERROR` is one of `cancelled`, `not_allowed`, `busy`, `missing_api_key`,
`microphone_permission`, `network`, `timeout`, `server`, `empty`,
`on_device_unavailable`, `on_device_busy` or `unexpected`.
Without the overlay privilege, Automate opens the panel from a notification;
enable *Show window* and grant the privilege to open it directly.

## Security

Android does not identify broadcast senders, so any app can send a command
while the feature is on. A command's text goes only into the field the user is
editing, and the session is visible. The recording indicator, Android's
microphone indicator and cancel are always available. Text is returned only to
apps the user allowed, which Android identifies through the activity result.
