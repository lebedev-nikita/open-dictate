import AppKit
import ApplicationServices
import XCTest
import OpenDictateCore
@testable import OpenDictate

@MainActor
private final class Editor: TextAccessibility {
    var text: String
    var range: NSRange
    var focused = true
    var delayedSelection = false
    var losesFocusWhenSelecting = false
    var selectionWrites = 0
    var onSelectionWrite: ((NSRange) -> Void)?
    var onSelectionApplied: ((NSRange) -> Void)?
    /// The text before the caret by range, when it differs from the value's prefix.
    var textBeforeCaret: String?

    init(_ snapshot: EditableTextSnapshot) { text = snapshot.original; range = snapshot.selection }
    func isFocused(_ element: AXUIElement, pid: pid_t) -> Bool { focused }
    func value(_ element: AXUIElement) -> String? { text }
    func selection(_ element: AXUIElement) -> NSRange? { range }
    func setSelection(_ range: NSRange, in element: AXUIElement) -> Bool {
        selectionWrites += 1
        let apply = { self.range = range; self.onSelectionApplied?(range) }
        if delayedSelection { DispatchQueue.main.asyncAfter(deadline: .now() + 0.03, execute: apply) }
        else { apply() }
        onSelectionWrite?(range)
        if losesFocusWhenSelecting { focused = false }
        return true
    }
    func text(before location: Int, in element: AXUIElement) -> String? { textBeforeCaret }
    func insert(_ text: String) {
        self.text = (self.text as NSString).replacingCharacters(in: range, with: text)
        range = NSRange(location: range.location + (text as NSString).length, length: 0)
    }
    func target(_ snapshot: EditableTextSnapshot, clipboard: any TextPasting, transform: Bool = false) -> TextTarget {
        TextTarget(element: AXUIElementCreateApplication(getpid()), application: .current,
                   snapshot: snapshot, transform: transform, accessibility: self, clipboard: clipboard)
    }
}

@MainActor
private final class Paste: TextPasting {
    let editor: Editor
    var text = ""
    var sends = 0
    var stages = 0
    var restores = 0
    var delayed = false
    var ignored = false
    var beforeSend: (() -> Void)?
    init(_ editor: Editor) { self.editor = editor }
    func stage(_ text: String) -> Bool { stages += 1; self.text = text; beforeSend?(); return true }
    func send(to pid: pid_t) -> Bool {
        sends += 1
        if ignored { return true }
        if delayed { DispatchQueue.main.asyncAfter(deadline: .now() + 0.03) { self.editor.insert(self.text) } }
        else { editor.insert(text) }
        return true
    }
    func restore() { restores += 1 }
}

final class AccessibilityTests: XCTestCase {
    @MainActor func testEveryEditorUsesOneFinalClipboardPasteWithoutAXTextWrites() async {
        let snapshot = EditableTextSnapshot(original: "🙂 old after", selection: NSRange(location: 3, length: 3))
        let editor = Editor(snapshot), paste = Paste(editor)
        let target = editor.target(snapshot, clipboard: paste)
        let result = await target.paste("Новое 🎤")
        XCTAssertTrue(result)
        XCTAssertEqual(editor.text, snapshot.compose("Новое 🎤"))
        XCTAssertEqual(editor.range, snapshot.cursor(after: "Новое 🎤"))
        XCTAssertEqual(editor.selectionWrites, 0)
        XCTAssertEqual(paste.sends, 1)
        XCTAssertEqual(paste.restores, 1)
    }

    @MainActor func testDictationContinuesTheSentenceAtTheCursorWhenPasted() async {
        let captured = EditableTextSnapshot(original: "Done", selection: NSRange(location: 4, length: 0))
        let editor = Editor(captured), paste = Paste(editor)
        let target = editor.target(captured, clipboard: paste)
        // The user finishes the sentence before stopping; delivery follows the field at paste time.
        editor.text = "Done. "; editor.range = NSRange(location: 6, length: 0)
        let result = await target.paste("next step")
        XCTAssertTrue(result)
        XCTAssertEqual(editor.text, "Done. Next step")

        let unfinished = EditableTextSnapshot(original: "Buy bread, ", selection: NSRange(location: 11, length: 0))
        let other = Editor(unfinished), otherPaste = Paste(other)
        let pasted = await other.target(unfinished, clipboard: otherPaste).paste("Milk and eggs")
        XCTAssertTrue(pasted)
        XCTAssertEqual(other.text, "Buy bread, milk and eggs")
    }

    @MainActor func testDictationReadsTheSentenceBeforeTheCaretByItsRange() async {
        // Measured in Chrome: a quote chip adds line breaks to the value but not to the caret's
        // offsets, so the value's prefix ends inside a word of a finished sentence.
        let value = "Создал.\n\n Пункты 2 и 3 одобряю, 5 разрешаю."
        let snapshot = EditableTextSnapshot(original: value, selection: NSRange(location: 41, length: 0))
        let editor = Editor(snapshot), paste = Paste(editor)
        editor.textBeforeCaret = "Создал. Пункты 2 и 3 одобряю, 5 разрешаю. "
        _ = await editor.target(snapshot, clipboard: paste).paste("К ревьюерам мы еще вернемся.")
        XCTAssertEqual(paste.text, "К ревьюерам мы еще вернемся.")

        // Without a range reading the value's prefix still decides.
        let plain = EditableTextSnapshot(original: "Buy bread, ", selection: NSRange(location: 11, length: 0))
        let other = Editor(plain), otherPaste = Paste(other)
        other.textBeforeCaret = ""
        _ = await other.target(plain, clipboard: otherPaste).paste("Milk")
        XCTAssertEqual(otherPaste.text, "milk")
    }

    @MainActor func testVoiceEditKeepsTheModelsCasing() async {
        let snapshot = EditableTextSnapshot(original: "Intro, old", selection: NSRange(location: 7, length: 3))
        let editor = Editor(snapshot), paste = Paste(editor)
        let result = await editor.target(snapshot, clipboard: paste, transform: true).paste("New")
        XCTAssertTrue(result)
        XCTAssertEqual(editor.text, "Intro, New")
    }

    @MainActor func testDelayedPasteReadbackIsVerifiedWithoutRepeatingPaste() async {
        let snapshot = EditableTextSnapshot(original: "before old after", selection: NSRange(location: 7, length: 3))
        let editor = Editor(snapshot), paste = Paste(editor); paste.delayed = true
        let result = await editor.target(snapshot, clipboard: paste).paste("new words")
        XCTAssertTrue(result)
        XCTAssertEqual(editor.text, snapshot.compose("new words"))
        XCTAssertEqual(paste.sends, 1)
        XCTAssertEqual(paste.restores, 1)
    }

    @MainActor func testIgnoredPasteIsNotReportedAsDeliveredOrRetried() async {
        let snapshot = EditableTextSnapshot(original: "old", selection: NSRange(location: 0, length: 3))
        let editor = Editor(snapshot), paste = Paste(editor); paste.ignored = true
        let result = await editor.target(snapshot, clipboard: paste).paste("new")
        XCTAssertFalse(result)
        XCTAssertEqual(editor.text, "old")
        XCTAssertEqual(paste.sends, 1)
        XCTAssertEqual(paste.restores, 1)
    }

    @MainActor func testTypingLettersDigitsAndSpacesKeepsDictationTargetAndPastesAtLatestCaret() async {
        let snapshot = EditableTextSnapshot(original: "before old after", selection: NSRange(location: 7, length: 3))
        let editor = Editor(snapshot), paste = Paste(editor)
        let target = editor.target(snapshot, clipboard: paste)
        for text in ["a", "7", " ", "🙂"] {
            editor.insert(text)
            // AppModel.tick uses this exact check to decide whether to stop/detach.
            XCTAssertTrue(target.isCurrent)
        }
        let result = await target.paste("spoken words")
        XCTAssertTrue(result)
        XCTAssertEqual(editor.text, "before a7 🙂spoken words after")
        XCTAssertEqual(paste.sends, 1)
        XCTAssertEqual(editor.selectionWrites, 0)
    }

    @MainActor func testDictationUsesLatestSelectionEvenWithoutPollingBeforePaste() async {
        let snapshot = EditableTextSnapshot(original: "old", selection: NSRange(location: 0, length: 3))
        let editor = Editor(snapshot), paste = Paste(editor)
        let target = editor.target(snapshot, clipboard: paste)
        editor.insert("typed 🙂 text")
        editor.range = NSRange(location: 6, length: 2)
        let result = await target.paste("spoken")
        XCTAssertTrue(result)
        XCTAssertEqual(editor.text, "typed spoken text")
        XCTAssertEqual(paste.sends, 1)
    }

    @MainActor func testVoiceEditFocusCaretAndUserEditsRejectPasteBeforeClipboardChanges() async {
        let snapshot = EditableTextSnapshot(original: "old", selection: NSRange(location: 0, length: 3))
        for change in 0..<3 {
            let editor = Editor(snapshot), paste = Paste(editor)
            let target = editor.target(snapshot, clipboard: paste, transform: true)
            if change == 0 { editor.focused = false }
            if change == 1 { editor.range = NSRange(location: 3, length: 0) }
            if change == 2 { editor.text = "user edit" }
            let result = await target.paste("new")
            XCTAssertFalse(result)
            XCTAssertEqual(paste.stages, 0)
            XCTAssertEqual(paste.sends, 0)
        }
    }

    @MainActor func testDictationFocusLossAndInvalidSelectionRejectDelivery() async {
        let snapshot = EditableTextSnapshot(original: "old", selection: NSRange(location: 3, length: 0))
        for change in 0..<4 {
            let editor = Editor(snapshot), paste = Paste(editor)
            let target = editor.target(snapshot, clipboard: paste)
            if change == 0 { editor.focused = false }
            if change == 1 { editor.range = NSRange(location: NSNotFound, length: 0) }
            if change == 2 { editor.range = NSRange(location: 2, length: 2) }
            if change == 3 { editor.range = NSRange(location: 0, length: -1) }
            XCTAssertFalse(target.isCurrent)
            let result = await target.paste("new")
            XCTAssertFalse(result)
            XCTAssertEqual(paste.stages, 0)
        }
    }

    @MainActor func testTypingDuringClipboardStagingRejectsPasteWithoutOverwritingUserText() async {
        let snapshot = EditableTextSnapshot(original: "old", selection: NSRange(location: 3, length: 0))
        let editor = Editor(snapshot), paste = Paste(editor)
        paste.beforeSend = { editor.insert("7 ") }
        let result = await editor.target(snapshot, clipboard: paste).paste("new")
        XCTAssertFalse(result)
        XCTAssertEqual(editor.text, "old7 ")
        XCTAssertEqual(paste.sends, 0)
        XCTAssertEqual(paste.restores, 1)
    }

    @MainActor func testFocusChangeDuringClipboardStagingPreventsPasteAndRestoresClipboard() async {
        let snapshot = EditableTextSnapshot(original: "old", selection: NSRange(location: 0, length: 3))
        let editor = Editor(snapshot), paste = Paste(editor)
        paste.beforeSend = { editor.focused = false }
        let result = await editor.target(snapshot, clipboard: paste).paste("new")
        XCTAssertFalse(result)
        XCTAssertEqual(paste.sends, 0)
        XCTAssertEqual(paste.restores, 1)
        XCTAssertEqual(editor.text, "old")
    }

    @MainActor func testCancelledDeliveryLeavesOriginalTextAndClipboardUntouched() async {
        let snapshot = EditableTextSnapshot(original: "old", selection: NSRange(location: 0, length: 3))
        let editor = Editor(snapshot), paste = Paste(editor)
        let target = editor.target(snapshot, clipboard: paste)
        let task = Task { await target.paste("new") }; task.cancel()
        let result = await task.value
        XCTAssertFalse(result)
        XCTAssertEqual(editor.text, "old")
        XCTAssertEqual(paste.stages, 0)
    }

    @MainActor func testCancellationDuringVoiceEditSelectionRestoresOriginalCaretWithoutPasting() async throws {
        let snapshot = EditableTextSnapshot(original: "original", selection: NSRange(location: 3, length: 0))
        let editor = Editor(snapshot), paste = Paste(editor); editor.delayedSelection = true
        let target = editor.target(snapshot, clipboard: paste, transform: true)
        let restored = expectation(description: "Original caret restored after selection acknowledgement")
        var task: Task<Bool, Never>?
        // Cancel exactly while the selection write is pending. Timer-based cancellation
        // can run after the paste on a busy CI main actor and test a different scenario.
        editor.onSelectionWrite = { _ in task?.cancel() }
        editor.onSelectionApplied = { range in
            if range == snapshot.selection { restored.fulfill() }
        }
        defer { editor.onSelectionWrite = nil; editor.onSelectionApplied = nil }
        task = Task { await target.paste("new") }
        let result = await task!.value
        await fulfillment(of: [restored], timeout: 2)
        XCTAssertFalse(result)
        XCTAssertEqual(editor.text, snapshot.original)
        XCTAssertEqual(editor.range, snapshot.selection)
        XCTAssertEqual(paste.sends, 0)
        XCTAssertEqual(paste.stages, 0)
    }

    @MainActor func testVoiceEditAtCaretSelectsAndReplacesWholeFieldAfterReadback() async {
        let snapshot = EditableTextSnapshot(original: "🙂 original", selection: NSRange(location: 3, length: 0))
        let editor = Editor(snapshot), paste = Paste(editor); editor.delayedSelection = true
        let target = editor.target(snapshot, clipboard: paste, transform: true)
        let result = await target.paste("Новое 🎤")
        XCTAssertTrue(result)
        XCTAssertEqual(editor.text, "Новое 🎤")
        XCTAssertEqual(editor.range, NSRange(location: 8, length: 0))
        XCTAssertEqual(paste.sends, 1)
    }

    @MainActor func testFocusLossDuringVoiceEditSelectionPreventsPaste() async {
        let snapshot = EditableTextSnapshot(original: "original", selection: NSRange(location: 3, length: 0))
        let editor = Editor(snapshot), paste = Paste(editor); editor.losesFocusWhenSelecting = true
        let target = editor.target(snapshot, clipboard: paste, transform: true)
        let result = await target.paste("new")
        XCTAssertFalse(result)
        XCTAssertEqual(editor.text, "original")
        XCTAssertEqual(paste.sends, 0)
    }

    @MainActor func testClipboardPreservesAllTypesAndDoesNotOverwriteNewUserCopy() {
        let board = NSPasteboard.withUniqueName(); defer { board.releaseGlobally() }
        let custom = NSPasteboard.PasteboardType("com.opendictate.test")
        let item = NSPasteboardItem(); item.setString("existing", forType: .string); item.setData(Data([1, 2, 3]), forType: custom)
        board.writeObjects([item])
        let paste = ClipboardPaste(pasteboard: board, post: { _ in true })
        XCTAssertTrue(paste.stage("transcript"))
        XCTAssertEqual(board.string(forType: .string), "transcript")
        XCTAssertNotNil(board.data(forType: NSPasteboard.PasteboardType("org.nspasteboard.ConcealedType")))
        paste.restore()
        XCTAssertEqual(board.string(forType: .string), "existing")
        XCTAssertEqual(board.data(forType: custom), Data([1, 2, 3]))
        XCTAssertTrue(paste.stage("another transcript"))
        board.clearContents(); board.setString("new user copy", forType: .string)
        XCTAssertFalse(paste.send(to: getpid()))
        paste.restore()
        XCTAssertEqual(board.string(forType: .string), "new user copy")
    }

    @MainActor func testNativeTextViewReceivesClipboardReplacement() async {
        let board = NSPasteboard.withUniqueName(); defer { board.releaseGlobally() }
        let snapshot = EditableTextSnapshot(original: "🙂 old after", selection: NSRange(location: 3, length: 3))
        let editor = Editor(snapshot)
        let view = NSTextView(); view.string = snapshot.original; view.setSelectedRange(snapshot.selection)
        let paste = ClipboardPaste(pasteboard: board, post: { _ in
            view.insertText(board.string(forType: .string)!, replacementRange: view.selectedRange())
            editor.text = view.string; editor.range = view.selectedRange(); return true
        })
        let result = await editor.target(snapshot, clipboard: paste).paste("Проверка 🎤")
        XCTAssertTrue(result)
        XCTAssertEqual(view.string, "🙂 Проверка 🎤 after")
    }

    @MainActor func testOpaqueWindowDetectionAcceptsChromeOnlyWindowsAndRejectsContentTrees() {
        let zedChrome = [
            TextTarget.WindowChildSummary(role: kAXButtonRole, subrole: kAXCloseButtonSubrole, isWindowDecoration: false),
            TextTarget.WindowChildSummary(role: kAXButtonRole, subrole: "AXFullScreenButton", isWindowDecoration: false),
            TextTarget.WindowChildSummary(role: kAXButtonRole, subrole: kAXMinimizeButtonSubrole, isWindowDecoration: false),
        ]
        XCTAssertTrue(TextTarget.isOpaqueWindow(role: kAXWindowRole, children: zedChrome))
        XCTAssertTrue(TextTarget.isOpaqueWindow(role: kAXWindowRole, children: []))
        XCTAssertTrue(TextTarget.isOpaqueWindow(role: kAXWindowRole, children: zedChrome + [
            TextTarget.WindowChildSummary(role: kAXGrowAreaRole, subrole: "", isWindowDecoration: false),
            TextTarget.WindowChildSummary(role: kAXStaticTextRole, subrole: "", isWindowDecoration: true),
            TextTarget.WindowChildSummary(role: kAXImageRole, subrole: "", isWindowDecoration: true),
            TextTarget.WindowChildSummary(role: kAXButtonRole, subrole: kAXZoomButtonSubrole, isWindowDecoration: false),
            TextTarget.WindowChildSummary(role: kAXButtonRole, subrole: kAXToolbarButtonSubrole, isWindowDecoration: false),
        ]))

        // Non-window elements (such as Finder's AXGroup or browser AXButton) are never opaque windows.
        XCTAssertFalse(TextTarget.isOpaqueWindow(role: kAXGroupRole, children: []))
        XCTAssertFalse(TextTarget.isOpaqueWindow(role: kAXButtonRole, children: []))
        XCTAssertFalse(TextTarget.isOpaqueWindow(role: "AXWebArea", children: []))

        // Windows that expose any content element (Electron AXGroup, native AXScrollArea, regular buttons, etc.) are not opaque.
        for contentChild in [
            TextTarget.WindowChildSummary(role: kAXGroupRole, subrole: "", isWindowDecoration: false),
            TextTarget.WindowChildSummary(role: kAXScrollAreaRole, subrole: "", isWindowDecoration: false),
            TextTarget.WindowChildSummary(role: kAXButtonRole, subrole: "", isWindowDecoration: false),
            TextTarget.WindowChildSummary(role: kAXStaticTextRole, subrole: "", isWindowDecoration: false),
        ] {
            XCTAssertFalse(TextTarget.isOpaqueWindow(role: kAXWindowRole, children: zedChrome + [contentChild]))
        }
    }

    @MainActor func testOpaqueTargetPastesOnceAndWaitsBeforeRestoringClipboard() async {
        final class OpaqueAccessibility: TextAccessibility {
            var focused = true
            func isFocused(_ element: AXUIElement, pid: pid_t) -> Bool { focused }
            func value(_ element: AXUIElement) -> String? { nil }
            func selection(_ element: AXUIElement) -> NSRange? { nil }
            func setSelection(_ range: NSRange, in element: AXUIElement) -> Bool { false }
        }
        final class TimedPaste: TextPasting {
            var staged = ""
            var stages = 0
            var sends = 0
            var restores = 0
            var sentAt: ContinuousClock.Instant?
            var restoredAt: ContinuousClock.Instant?
            var beforeSend: (() -> Void)?
            var onSend: (() -> Void)?
            func stage(_ text: String) -> Bool { stages += 1; staged = text; beforeSend?(); return true }
            func send(to pid: pid_t) -> Bool { sends += 1; sentAt = .now; onSend?(); return true }
            func restore() { restores += 1; restoredAt = .now }
        }

        let accessibility = OpaqueAccessibility()
        let paste = TimedPaste()
        let target = TextTarget(element: AXUIElementCreateApplication(getpid()), application: .current,
                                snapshot: nil, accessibility: accessibility, clipboard: paste,
                                opaquePasteSettleNanoseconds: 60_000_000)
        XCTAssertFalse(target.hasReadableText)
        XCTAssertTrue(target.isCurrent)

        let delivered = await target.paste("Dictated into Zed")
        XCTAssertTrue(delivered)
        XCTAssertEqual(paste.staged, "Dictated into Zed")
        XCTAssertEqual(paste.stages, 1)
        XCTAssertEqual(paste.sends, 1)
        XCTAssertEqual(paste.restores, 1)
        if let sentAt = paste.sentAt, let restoredAt = paste.restoredAt {
            XCTAssertGreaterThanOrEqual(sentAt.duration(to: restoredAt), .milliseconds(45))
        } else {
            XCTFail("Expected both send and restore timestamps")
        }

        // Focus loss during staging rejects paste without sending and restores immediately.
        let lostFocusPaste = TimedPaste()
        lostFocusPaste.beforeSend = { accessibility.focused = false }
        let blocked = TextTarget(element: AXUIElementCreateApplication(getpid()), application: .current,
                                 snapshot: nil, accessibility: accessibility, clipboard: lostFocusPaste,
                                 opaquePasteSettleNanoseconds: 60_000_000)
        accessibility.focused = true
        let blockedResult = await blocked.paste("Should not send")
        XCTAssertFalse(blockedResult)
        XCTAssertEqual(lostFocusPaste.sends, 0)
        XCTAssertEqual(lostFocusPaste.restores, 1)
        XCTAssertFalse(blocked.isCurrent)

        // Cancellation after Cmd+V is posted still finishes settling before restoring clipboard.
        accessibility.focused = true
        let cancelledPaste = TimedPaste()
        let settledTarget = TextTarget(element: AXUIElementCreateApplication(getpid()), application: .current,
                                       snapshot: nil, accessibility: accessibility, clipboard: cancelledPaste,
                                       opaquePasteSettleNanoseconds: 60_000_000)
        var task: Task<Bool, Never>?
        cancelledPaste.onSend = { task?.cancel() }
        task = Task { await settledTarget.paste("Already posted") }
        let cancelledResult = await task!.value
        XCTAssertTrue(cancelledResult)
        XCTAssertEqual(cancelledPaste.sends, 1)
        XCTAssertEqual(cancelledPaste.restores, 1)
        if let sentAt = cancelledPaste.sentAt, let restoredAt = cancelledPaste.restoredAt {
            XCTAssertGreaterThanOrEqual(sentAt.duration(to: restoredAt), .milliseconds(45))
        } else {
            XCTFail("Expected send and restore timestamps after post")
        }
    }
}
