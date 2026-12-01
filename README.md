# OpenDictate

Dictate into the app you're already using, on **Android and macOS**.
This monorepo contains two native applications: an Android app with a floating
keyboard overlay and a macOS menu bar app with global keyboard shortcuts.
Both insert transcriptions into the currently focused text field.

OpenDictate sends audio directly to OpenAI using your own API key. There is
no backend, analytics or account to create.

[Install on Android](#install-on-android) · [Install on macOS](#install-on-macos) ·
[Build from source](#repository-and-builds)

| | Android | macOS |
|---|---|---|
| Start / finish | Tap the keyboard overlay | **Option + Space** |
| Voice editing | Long-press → Voice editing | **Option + Shift + Space** |
| Installation | Signed APK | Universal DMG, Apple Silicon + Intel |
| Requires | Android 8+ | macOS 14.2+ |
| Downloads | [Android releases](https://github.com/lebedev-nikita/open-dictate/releases/latest) | [macOS releases](https://github.com/lebedev-nikita/open-dictate/releases?q=macos-v) |

## Features

- **Live** (`gpt-live-transcribe`) inserts text as you speak.
- **Accurate** (`gpt-transcribe`) transcribes a completed recording.
- **On device** (Android phones that recognize the dictation language themselves)
  recognizes speech on the phone through ML Kit, with Gemini Nano where Android AICore
  offers it. Text appears as you speak, audio stays on the phone, and no API key is
  needed. Voice editing and spoken commands still use the OpenAI text model.
- **Post-processing → Enabled by default** chooses the main Android button's Accurate behavior.
  Punctuation and value-formatting settings stay available when it is off; changing
  the default preserves those rules.
- Start one recording with the opposite post-processing setting from the bottom of
  Android's actions menu. macOS offers a separate processed dictation action and
  configurable shortcut. These actions use Accurate and leave the main mode unchanged.
  If all processing rules are off, the one-session **With post-processing** action uses punctuation correction.
- Voice-directed editing of the selection, or the whole field without a selection,
  using the shared text model (GPT-6 Luna by default).
- Android: an editable actions menu, opened by holding the button above the keyboard or
  by a phone button. Remove, re-add and reorder its actions, and add your own written
  requests that rewrite the selection or the field with the text model. Opened by a
  phone button without a text field, it offers only the agent command.
- Configurable Accurate post-processing with punctuation and editable value-format examples, a transcription dictionary, local history with request durations and on-device search.
- Android AI agent commands: a spoken command calls one tool of your MCP servers. Start it
  from a phone button, Android's accessibility button, a fingerprint swipe, the digital
  assistant gesture, a launcher shortcut, the actions menu or a Quick Settings tile.
- English/Russian settings, automatic speech language detection and language hints.
- Focus guards prevent delayed text from being inserted in another field or app.
- Optional [ChatGPT plan usage](docs/chatgpt-plan.md) for Luna text processing; transcription still requires an API key.
- Android: an optional own text API for text processing, voice editing and agent commands —
  OpenAI or Anthropic with your key, or a compatible proxy at home (plain HTTP only on a
  local network). With On device recognition, no OpenAI key is needed at all.
- macOS meeting transcripts: the microphone is "Me", the call app's audio is "Other speaker".
  Each phrase is transcribed with `gpt-transcribe` as it ends and saved locally as a
  timestamped transcript you can copy or export as Markdown. Other participants' speech
  goes to OpenAI; getting their consent is your responsibility.
- Encrypted credentials: Android Keystore on Android, Keychain on macOS.
- Optional Google Drive sync for the dictionary, post-processing, word replacements, dictation
  mode and selected recognition/text models. [Setup and conflict behavior](docs/google-drive-sync.md).

## Install on macOS

Install the latest stable macOS release with Homebrew:

```bash
brew install --cask lebedev-nikita/tap/open-dictate
```

After installation, continue with step 3 below to launch and set up OpenDictate.

Quit OpenDictate before updating:

```bash
brew update
brew upgrade --cask lebedev-nikita/tap/open-dictate
```

Stable macOS releases automatically update the
[tap](https://github.com/lebedev-nikita/homebrew-tap#opendictate-maintenance)
after publication, with a scheduled check every six hours as a fallback. The
updater verifies the DMG checksum before updating the cask. Android releases and
release candidates are excluded.
For an identical manually installed release, quit the app and use
`brew install --cask --adopt lebedev-nikita/tap/open-dictate`.
Settings, history and Keychain credentials are retained.

To install from a DMG instead:

1. Choose a release from [macOS Releases](https://github.com/lebedev-nikita/open-dictate/releases?q=macos-v)
   and download its universal DMG for Apple Silicon and Intel. Releases marked
   **Pre-release** are release candidates.
2. Open it, drag **OpenDictate** into **Applications**, and eject the disk image.
3. Launch OpenDictate. GitHub release builds are locally signed and **not notarized**.
   If macOS blocks launching it, choose **System Settings → Privacy & Security →
   Open Anyway** for OpenDictate, then launch it again.
4. Save your own OpenAI API key and allow **Microphone** and **Accessibility**
   with the setup buttons. Reopen the app if macOS requests it.
5. Focus a text field in another app. Press **Option + Space** to start and again
   to finish. **Escape** cancels. Add **Shift** to edit text with a spoken instruction.

OpenDictate lives in the menu bar. Its menu provides Settings, mode selection,
copy/paste of the latest transcript and adding selected text to the dictionary.
Dictation and voice-editing shortcuts are configurable independently, including
Globe/Fn and modifier-only taps. Excluded apps and launch at login are configurable.
The compact recording indicator stays out of keyboard focus; its red finish
button submits the recording. Processing stages use icons inside a progress ring;
ordinary dictation without post-processing uses a native spinner.

macOS retains the latest ordinary recording in memory for explicit Accurate
retranscription until the next ordinary recording or app exit. Completed transcripts remain available in
local history, which can be disabled or deleted. Editors without writable
Accessibility text use a final clipboard paste. Previous clipboard contents
are restored if unchanged. Secure fields are excluded.

API billing is separate from a ChatGPT subscription. A model must be available
to your OpenAI API project. See [macOS documentation](apps/macos/README.md).

## Install on Android

1. Download and install the latest signed APK from [Android Releases](https://github.com/lebedev-nikita/open-dictate/releases/latest).
2. Save your OpenAI API key, grant microphone access and enable the OpenDictate
   service in the system accessibility settings.
3. Open a text field and tap the overlay to dictate. Long-press for voice editing,
   the dictionary, last recording retry and paste-last actions. Choose and order the
   menu's items in Settings → Ways to start → Actions menu.

The overlay appears while the keyboard and an editable field are present.
Tap again to finish and transcribe. Closing the keyboard cancels the active
session, including any pending transcription, and undoes Live partial text.
In Settings → Keyboard → Apps, choose all apps except selected ones or only
selected apps. Each mode remembers its own selection; an empty selection in
Only selected apps hides the button everywhere.
Swipe right to dismiss it until the keyboard closes. Add dictionary words from
Android's text selection or Share menu. Android retains one private recording
for retry; the next dictation replaces it.

Automation apps can start and stop dictation, for example from a hardware
button, and can request text through Android's standard speech recognition
intent. See [Control Android dictation from other apps](docs/android-automation.md).
In Settings → Keyboard, turn off the button above the keyboard to show it only
while dictating, or assign a hardware button, such as volume, to hold for dictation.

Preview APKs install separately as `com.opendictate.app.preview`. Disable the
stable accessibility service before enabling the preview service.

Use the theme button at the top right of Settings on either platform to choose
System, Light or Dark appearance. The choice is saved locally. Android follows
the system by default; macOS keeps its previous dark default.

## Repository and builds

```text
apps/android/   Kotlin/Jetpack Compose application, Gradle wrapper and tests
apps/macos/     SwiftUI/AppKit menu bar application, Swift package and tests
docs/          Public website
.github/       Platform verification and release workflows
```

### Android

Android requires JDK 17+ and Android SDK 37. The root wrapper forwards to
`apps/android` so existing commands keep working:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew lintRelease assembleRelease
```

`testDebugUnitTest` includes scenario tests: they run the app's own services on
the JVM against a local stand-in for OpenAI and check each way to start
dictation, voice editing and agent commands, from the trigger to the text in the
field.

Run the dictation settings and native Accessibility delivery checks on a fresh
emulator debug installation (without an API key):

```bash
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.opendictate.app.ui.DictationSettingsTest
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.opendictate.app.service.DictationDeliveryTest
```

These checks verify settings after upgrading, text insertion, processing
animation and cancellation using synthetic provider results, and make no
OpenAI requests. The editor fixture is included only in debug builds.

APKs are under `apps/android/app/build/outputs/apk/`.
Release signing requires the environment variables listed below.

### macOS

Build on macOS 14.2+ with Xcode 16+:

```bash
swift test --package-path apps/macos
apps/macos/scripts/package.sh
open dist/macos/OpenDictate.app
```

The packaging script builds both architectures, creates and verifies a signed
`.app`, and packages a DMG and SHA-256 checksum in `dist/macos/`.
Build output is ignored by Git. No third-party Swift dependencies are needed.
See the [macOS developer guide](apps/macos/README.md) for architecture,
permission testing, native smoke checks, shortcut configuration and packaging.

## Releases

Stable releases, including patches, are published immediately. Release candidates
remain draft prereleases until explicitly published.

- Android: `v*` tags publish signed APKs through `release.yml`. Signing uses
  `SIGNING_KEY`, `KEY_ALIAS`, `KEY_PASSWORD` and `STORE_PASSWORD` Actions secrets.
  Preview builds retain the weekly/manual `preview.yml` workflow.
- macOS: `macos-v*` tags publish universal DMGs and checksums through
  `macos-release.yml`. The version must match `apps/macos/VERSION`.
  macOS releases do not replace the latest Android download.
- Local macOS packaging also supports Developer ID signing and notarization
  when an identity and notary profile are supplied; see the platform README.

## Privacy and security

The only external service is OpenAI. Voice editing sends only the selected
text (or whole focused field) and the recorded instruction; a written request from
the menu sends the same text with its saved instruction. History search runs
entirely on-device. Unrelated screen contents are not collected. See [PRIVACY.md](PRIVACY.md) and [SECURITY.md](SECURITY.md).

## License

MIT. See [third-party notices](THIRD_PARTY_NOTICES.md).

## Word replacements

Both Android and macOS support local word and phrase replacements in Settings.
Add a recognized phrase and its preferred spelling, edit or delete it, disable
individual rules, or turn replacements off. Live and Accurate dictation apply
the same rules; longer phrases win and replacements do not cascade. With “Whole
word”, a rule matches only text with no letter, digit or underscore on either
side; without it, `читшит` also turns `читшиты` into `cheatsheetы`. The option is on
for new rules and for phrases saved before it existed, and off for regular
expressions saved before it existed, so saved rules keep their behavior.
A rule can instead be a regular expression. Its replacement may insert groups with `$1` or `${12}`, use `$$` for
a literal dollar sign, or be empty to delete the match. The earliest match wins,
then the longer one, then phrase rules. Rules ignore case unless “Match case” is
on: the regular expressions `ё` → `е` and `Ё` → `Е` with “Match case” replace the
letter inside words and keep capitals. Documents containing regular expressions
use replacement schema version 2, those with case-sensitive rules version 3,
those with whole-word expressions version 4 and those with phrases matching inside words version 5;
older app versions reject them and stop syncing until updated. Changes take effect with the next recording. Android retry also
applies the current rules. Voice editing is unchanged. Rules are separate from
the recognition dictionary and are not sent to OpenAI. Connecting Google Drive
syncs the rule list, each rule’s enabled state and the master switch across devices.
