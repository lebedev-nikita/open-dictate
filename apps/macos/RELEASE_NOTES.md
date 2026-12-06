OpenDictate for macOS **0.10.1** fixes sentence casing next to inline objects. Requires macOS 14.2+ on Apple Silicon or Intel.

- Dictation after a finished sentence now starts with a capital in Chrome and Electron apps whose field holds a chip, mention or other inline object before the cursor. Such fields count the object differently in their text and in the cursor position, so the sentence end was missed and the dictation started in lowercase.
- Other fields are unchanged.

Upgrade with Homebrew or download the universal DMG and replace OpenDictate in Applications. This release is ad-hoc signed and **not notarized**. Verify the attached SHA-256 checksum.
