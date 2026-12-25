OpenDictate for macOS **0.10.4** enables ordinary dictation in Zed and other custom-rendered editors whose windows do not expose Accessibility text fields. Requires macOS 14.2+ on Apple Silicon or Intel.

- Ordinary dictation now starts from shortcuts and the menu bar in Zed (GPUI) and other apps whose focused window exposes only standard window chrome, as well as non-secure text controls without readable Accessibility value or selection metadata.
- Delivers one clipboard paste after rechecking process and window focus, waits briefly for the target app to process `Cmd+V` before restoring the previous clipboard, and keeps focus-switch detachment, exclusion checks, and secure-field rejection intact.
- Voice editing and adding selected text to the dictionary continue to require readable Accessibility text.

Upgrade with Homebrew or download the universal DMG and replace OpenDictate in Applications. This release is ad-hoc signed and **not notarized**. Verify the attached SHA-256 checksum.
