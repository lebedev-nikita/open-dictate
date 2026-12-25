import AppKit
import ApplicationServices
import OpenDictateCore

@MainActor
protocol TextAccessibility {
    func isFocused(_ element: AXUIElement, pid: pid_t) -> Bool
    func value(_ element: AXUIElement) -> String?
    func selection(_ element: AXUIElement) -> NSRange?
    func setSelection(_ range: NSRange, in element: AXUIElement) -> Bool
    /// The text before `location`, counted as the selection counts it. Chromium editors put
    /// inline objects such as chips into the value differently, so the value's own prefix can
    /// end mid-word. Nil when the element cannot read a range.
    func text(before location: Int, in element: AXUIElement) -> String?
}

extension TextAccessibility {
    func text(before location: Int, in element: AXUIElement) -> String? { nil }
}

@MainActor
final class TextTarget {
    struct WindowChildSummary: Equatable {
        let role: String
        let subrole: String
        let isWindowDecoration: Bool
    }

    let element: AXUIElement
    let pid: pid_t
    let applicationName: String
    private let delivery: TextDeliveryGuard?
    private let capturedSnapshot: EditableTextSnapshot?
    private let accessibility: any TextAccessibility
    private let clipboard: any TextPasting
    private let opaquePasteSettleNanoseconds: UInt64

    init(element: AXUIElement, application: NSRunningApplication, snapshot: EditableTextSnapshot?, transform: Bool = false,
         accessibility: (any TextAccessibility)? = nil, clipboard: (any TextPasting)? = nil,
         opaquePasteSettleNanoseconds: UInt64 = 250_000_000) {
        self.accessibility = accessibility ?? SystemAccessibility()
        self.clipboard = clipboard ?? ClipboardPaste()
        self.element = element; pid = application.processIdentifier
        applicationName = application.localizedName ?? "App"
        capturedSnapshot = snapshot
        replacementSnapshot = transform ? snapshot?.transformationTarget : nil
        delivery = snapshot.map(TextDeliveryGuard.init(snapshot:))
        self.opaquePasteSettleNanoseconds = opaquePasteSettleNanoseconds
    }

    static func capture(exclusions: [String], transform: Bool = false) throws -> TextTarget {
        guard AXIsProcessTrusted() else { throw DictationError.accessibility }
        guard let app = NSWorkspace.shared.frontmostApplication,
              app.processIdentifier != ProcessInfo.processInfo.processIdentifier else { throw DictationError.noField }
        guard !exclusions.contains(app.bundleIdentifier ?? "") else { throw DictationError.excluded }
        ApplicationAccessibility(pid: app.processIdentifier).prepare()
        guard NSWorkspace.shared.frontmostApplication?.processIdentifier == app.processIdentifier else {
            throw DictationError.noField
        }
        guard let element = focused(in: app.processIdentifier) else {
            guard !transform, let window = focusedWindow(in: app.processIdentifier),
                  isOpaqueWindow(window) else { throw DictationError.noField }
            return TextTarget(element: window, application: app, snapshot: nil, transform: false)
        }
        let role = string(element, kAXRoleAttribute)
        let subrole = string(element, kAXSubroleAttribute)
        guard subrole != kAXSecureTextFieldSubrole else { throw DictationError.secureField }
        let isTextRole = [kAXTextFieldRole, kAXTextAreaRole, kAXComboBoxRole].contains(role)
        if (isTextRole || range(element) != nil),
           let text = value(element), let selection = range(element),
           selection.location >= 0, selection.length >= 0,
           selection.location <= (text as NSString).length,
           selection.length <= (text as NSString).length - selection.location {
            let captured = EditableTextSnapshot(original: text, selection: selection)
            let snapshot = transform ? captured.transformationTarget : captured
            if transform && snapshot.selectedText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                throw DictationError.noField
            }
            // Whole-field voice edits retain the captured caret as their delivery guard.
            return TextTarget(element: element, application: app, snapshot: captured, transform: transform)
        }
        // Custom GPU-rendered editors such as Zed (GPUI) expose only a chrome-only AXWindow
        // without AX text elements, and some editors expose text roles without AXValue/range.
        // Ordinary dictation can still paste into them; voice editing still needs readable text.
        guard !transform, isTextRole || isOpaqueWindow(element) else {
            throw DictationError.noField
        }
        return TextTarget(element: element, application: app, snapshot: nil, transform: false)
    }

    static func isOpaqueWindow(role: String, children: [WindowChildSummary]) -> Bool {
        guard role == kAXWindowRole else { return false }
        return children.allSatisfy(isWindowChrome)
    }

    private static func isWindowChrome(_ child: WindowChildSummary) -> Bool {
        if child.isWindowDecoration || child.role == kAXGrowAreaRole { return true }
        guard child.role == kAXButtonRole else { return false }
        return [
            kAXCloseButtonSubrole,
            kAXMinimizeButtonSubrole,
            "AXFullScreenButton",
            kAXZoomButtonSubrole,
            kAXToolbarButtonSubrole,
        ].contains(child.subrole)
    }

    private let replacementSnapshot: EditableTextSnapshot?
    var snapshot: EditableTextSnapshot? { replacementSnapshot ?? capturedSnapshot }
    var hasReadableText: Bool { capturedSnapshot != nil }

    var isCurrent: Bool {
        if let delivery {
            guard let current = currentSnapshot else { return false }
            // Ordinary dictation follows edits/caret movement in the same field.
            // Voice edits must still replace exactly the source sent to the model.
            return replacementSnapshot == nil || delivery.accepts(text: current.original, selection: current.selection)
        }
        return accessibility.isFocused(element, pid: pid)
    }

    private var currentSnapshot: EditableTextSnapshot? {
        guard accessibility.isFocused(element, pid: pid),
              let text = accessibility.value(element), let selection = accessibility.selection(element) else { return nil }
        let length = (text as NSString).length
        guard selection.location >= 0, selection.length >= 0,
              selection.location <= length, selection.length <= length - selection.location else { return nil }
        return EditableTextSnapshot(original: text, selection: selection)
    }

    private(set) var isUpdating = false

    /// All editors receive one final paste, after validating the original target.
    func paste(_ result: String) async -> Bool {
        guard !isUpdating, !Task.isCancelled else { return false }
        guard let capturedSnapshot else { return await pasteOpaque(result) }
        guard let current = currentSnapshot else { return false }
        if replacementSnapshot != nil {
            guard delivery?.accepts(text: current.original, selection: current.selection) == true else { return false }
        }
        // Freeze the latest ordinary dictation destination for this paste. All
        // subsequent checks stay strict, including changes during staging/readback.
        let snapshot = replacementSnapshot ?? current
        // A voice edit replaces its source as a whole; dictation joins the sentence before the cursor.
        let transcript = replacementSnapshot == nil ? continuing(result, at: snapshot) : result
        let delivery = TextDeliveryGuard(snapshot: replacementSnapshot == nil ? current : capturedSnapshot)
        isUpdating = true
        defer { isUpdating = false }
        let selection = snapshot.selection
        let originalSelection = delivery.expectedSelection
        var posted = false
        defer {
            clipboard.restore()
            // A failed whole-field voice edit must not leave our temporary selection behind.
            if !posted, selection != originalSelection,
               matches(text: delivery.expectedText, selection: selection) {
                _ = accessibility.setSelection(originalSelection, in: element)
            }
        }
        if selection != originalSelection {
            guard accessibility.setSelection(selection, in: element),
                  await settle(text: delivery.expectedText, selection: selection,
                               previousSelection: originalSelection, finishAcknowledgedWrite: true) else { return false }
        }
        guard !Task.isCancelled, matches(text: delivery.expectedText, selection: selection),
              clipboard.stage(transcript),
              matches(text: delivery.expectedText, selection: selection), !Task.isCancelled,
              clipboard.send(to: pid) else { return false }
        posted = true
        // Posting a key event is not proof of insertion. Never repeat an unacknowledged paste.
        return await settle(text: snapshot.compose(transcript), selection: snapshot.cursor(after: transcript),
                            previousText: delivery.expectedText, previousSelection: selection,
                            finishAcknowledgedWrite: true)
    }

    private func pasteOpaque(_ result: String) async -> Bool {
        guard accessibility.isFocused(element, pid: pid) else { return false }
        isUpdating = true
        defer { isUpdating = false }
        defer { clipboard.restore() }
        guard !Task.isCancelled, accessibility.isFocused(element, pid: pid),
              clipboard.stage(result),
              accessibility.isFocused(element, pid: pid), !Task.isCancelled,
              clipboard.send(to: pid) else { return false }
        // Without AX text readback, keep the staged transcript on the clipboard briefly
        // so the target process reads it for Cmd+V before restoring the previous contents.
        await settleOpaquePaste()
        return true
    }

    private func settleOpaquePaste() async {
        guard opaquePasteSettleNanoseconds > 0 else { return }
        let delay = DispatchTimeInterval.nanoseconds(Int(min(opaquePasteSettleNanoseconds, UInt64(Int.max))))
        await withCheckedContinuation { continuation in
            DispatchQueue.main.asyncAfter(deadline: .now() + delay) { continuation.resume() }
        }
    }

    /// Only the end of the text decides the case, so a bounded tail is enough for long documents.
    fileprivate static let sentenceContextLength = 1_000

    private func continuing(_ transcript: String, at snapshot: EditableTextSnapshot) -> String {
        guard snapshot.selection.location > 0,
              let before = accessibility.text(before: snapshot.selection.location, in: element),
              !before.isEmpty else { return snapshot.continuing(transcript) }
        return SentenceCase.fit(before: before, transcript)
    }

    private func matches(text: String, selection: NSRange) -> Bool {
        accessibility.isFocused(element, pid: pid)
            && accessibility.value(element) == text && accessibility.selection(element) == selection
    }

    private func settle(text: String, selection: NSRange, previousText: String? = nil,
                        previousSelection: NSRange, finishAcknowledgedWrite: Bool = false) async -> Bool {
        let deadline = ContinuousClock.now.advanced(by: .milliseconds(800))
        while finishAcknowledgedWrite || !Task.isCancelled {
            guard accessibility.isFocused(element, pid: pid) else { return false }
            let actual = accessibility.value(element)
            let range = accessibility.selection(element)
            if actual == text && range == selection { return true }
            guard actual == text || actual == (previousText ?? text),
                  range == selection || range == previousSelection,
                  ContinuousClock.now < deadline else { return false }
            // Finish acknowledged selection/paste readback even when cancelled; never repeat the write.
            await withCheckedContinuation { continuation in
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.01) { continuation.resume() }
            }
        }
        return false
    }

    struct SystemAccessibility: TextAccessibility {
        func isFocused(_ element: AXUIElement, pid: pid_t) -> Bool {
            AXIsProcessTrusted() && NSWorkspace.shared.frontmostApplication?.processIdentifier == pid
                && (TextTarget.focused(in: pid) ?? TextTarget.focusedWindow(in: pid)).map { CFEqual($0, element) } == true
                && TextTarget.string(element, kAXSubroleAttribute) != kAXSecureTextFieldSubrole
        }
        func value(_ element: AXUIElement) -> String? { TextTarget.value(element) }
        func selection(_ element: AXUIElement) -> NSRange? { TextTarget.range(element) }
        func setSelection(_ range: NSRange, in element: AXUIElement) -> Bool {
            var range = CFRange(location: range.location, length: range.length)
            guard let value = AXValueCreate(.cfRange, &range) else { return false }
            return AXUIElementSetAttributeValue(element, kAXSelectedTextRangeAttribute as CFString, value) == .success
        }
        func text(before location: Int, in element: AXUIElement) -> String? {
            let length = min(location, TextTarget.sentenceContextLength)
            var range = CFRange(location: location - length, length: length)
            guard length > 0, let value = AXValueCreate(.cfRange, &range) else { return nil }
            var result: CFTypeRef?
            guard AXUIElementCopyParameterizedAttributeValue(element, kAXStringForRangeParameterizedAttribute as CFString,
                                                             value, &result) == .success else { return nil }
            return result as? String
        }
    }

    private static func focused(in pid: pid_t) -> AXUIElement? {
        ApplicationAccessibility(pid: pid).focusedElement()
    }
    private static func focusedWindow(in pid: pid_t) -> AXUIElement? {
        ApplicationAccessibility(pid: pid).focusedWindow()
    }
    private static func isOpaqueWindow(_ element: AXUIElement) -> Bool {
        guard string(element, kAXRoleAttribute) == kAXWindowRole,
              let windowChildren = children(of: element) else { return false }
        let titleElement = elementAttribute(element, kAXTitleUIElementAttribute)
        let proxyElement = elementAttribute(element, kAXProxyAttribute)
        for child in windowChildren {
            AXUIElementSetMessagingTimeout(child, 0.15)
            let isDecoration = (titleElement.map { CFEqual(child, $0) } == true)
                || (proxyElement.map { CFEqual(child, $0) } == true)
            let summary = WindowChildSummary(
                role: string(child, kAXRoleAttribute),
                subrole: string(child, kAXSubroleAttribute),
                isWindowDecoration: isDecoration
            )
            if !isWindowChrome(summary) { return false }
        }
        return true
    }
    private static func children(of element: AXUIElement) -> [AXUIElement]? {
        var result: CFTypeRef?
        let error = AXUIElementCopyAttributeValue(element, kAXChildrenAttribute as CFString, &result)
        switch error {
        case .success:
            return result as? [AXUIElement] ?? []
        case .attributeUnsupported, .noValue, .notImplemented:
            return []
        default:
            return nil
        }
    }
    private static func elementAttribute(_ element: AXUIElement, _ attribute: String) -> AXUIElement? {
        var result: CFTypeRef?
        guard AXUIElementCopyAttributeValue(element, attribute as CFString, &result) == .success,
              let result, CFGetTypeID(result) == AXUIElementGetTypeID() else { return nil }
        return unsafeBitCast(result, to: AXUIElement.self)
    }
    private static func string(_ element: AXUIElement, _ attribute: String) -> String {
        var result: CFTypeRef?
        AXUIElementCopyAttributeValue(element, attribute as CFString, &result)
        return result as? String ?? ""
    }
    private static func value(_ element: AXUIElement) -> String? {
        var result: CFTypeRef?
        guard AXUIElementCopyAttributeValue(element, kAXValueAttribute as CFString, &result) == .success else { return nil }
        return result as? String
    }
    private static func range(_ element: AXUIElement) -> NSRange? {
        var result: CFTypeRef?
        guard AXUIElementCopyAttributeValue(element, kAXSelectedTextRangeAttribute as CFString, &result) == .success,
              let result, CFGetTypeID(result) == AXValueGetTypeID() else { return nil }
        let value = unsafeBitCast(result, to: AXValue.self)
        var range = CFRange()
        guard AXValueGetValue(value, .cfRange, &range) else { return nil }
        return NSRange(location: range.location, length: range.length)
    }
}

@MainActor
protocol TextPasting {
    func stage(_ text: String) -> Bool
    func send(to pid: pid_t) -> Bool
    func restore()
}

/// Owns one temporary clipboard replacement; preserves every previous item/type.
@MainActor
final class ClipboardPaste: TextPasting {
    private let pasteboard: NSPasteboard
    private let post: (pid_t) -> Bool
    private var backup: [NSPasteboardItem] = []
    private var changeCount: Int?

    init(pasteboard: NSPasteboard = .general, post: ((pid_t) -> Bool)? = nil) {
        self.pasteboard = pasteboard
        self.post = post ?? Self.postPaste
    }

    func stage(_ text: String) -> Bool {
        guard changeCount == nil else { return false }
        backup = (pasteboard.pasteboardItems ?? []).map { item in
            let copy = NSPasteboardItem()
            for type in item.types {
                if let data = item.data(forType: type) { copy.setData(data, forType: type) }
            }
            return copy
        }
        let item = NSPasteboardItem()
        item.setString(text, forType: .string)
        item.setData(Data(), forType: NSPasteboard.PasteboardType("org.nspasteboard.ConcealedType"))
        pasteboard.clearContents()
        let written = pasteboard.writeObjects([item])
        changeCount = pasteboard.changeCount
        return written
    }

    func send(to pid: pid_t) -> Bool {
        guard let changeCount, pasteboard.changeCount == changeCount else { return false }
        return post(pid)
    }

    func restore() {
        defer { backup = []; changeCount = nil }
        guard let changeCount, pasteboard.changeCount == changeCount else { return }
        pasteboard.clearContents()
        if !backup.isEmpty { pasteboard.writeObjects(backup) }
    }

    private static func postPaste(to pid: pid_t) -> Bool {
        guard let source = CGEventSource(stateID: .combinedSessionState),
              let down = CGEvent(keyboardEventSource: source, virtualKey: 9, keyDown: true),
              let up = CGEvent(keyboardEventSource: source, virtualKey: 9, keyDown: false) else { return false }
        down.flags = .maskCommand; up.flags = .maskCommand
        down.postToPid(pid); up.postToPid(pid)
        return true
    }
}
