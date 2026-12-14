OpenDictate for macOS **0.10.3** removes the menu bar icon tooltip so macOS can no longer leave stray `OpenDictate · Ready` popups floating over other windows. Requires macOS 14.2+ on Apple Silicon or Intel.

- Removed the native `NSStatusBarButton` tooltip on the menu bar icon, preventing the AppKit menu bar tooltip bug from surfacing orphan popups in unrelated apps.
- Status, active shortcut, and meeting state remain available in the menu bar menu; the icon keeps its `OpenDictate` VoiceOver description.

Upgrade with Homebrew or download the universal DMG and replace OpenDictate in Applications. This release is ad-hoc signed and **not notarized**. Verify the attached SHA-256 checksum.
