import Foundation

public struct EditableTextSnapshot: Equatable, Sendable {
    public let original: String
    public let selection: NSRange

    public init(original: String, selection: NSRange) {
        self.original = original
        let length = (original as NSString).length
        let start = min(max(0, selection.location), length)
        self.selection = NSRange(location: start, length: min(max(0, selection.length), length - start))
    }

    public func compose(_ transcript: String) -> String {
        (original as NSString).replacingCharacters(in: selection, with: transcript)
    }

    public func cursor(after transcript: String) -> NSRange {
        NSRange(location: selection.location + (transcript as NSString).length, length: 0)
    }

    public var selectedText: String { (original as NSString).substring(with: selection) }

    /// Dictated `transcript` with its first letter cased for the sentence before the selection.
    public func continuing(_ transcript: String) -> String {
        SentenceCase.fit(before: (original as NSString).substring(to: selection.location), transcript)
    }

    public var transformationTarget: EditableTextSnapshot {
        selection.length == 0
            ? Self(original: original, selection: NSRange(location: 0, length: (original as NSString).length))
            : self
    }
}

/// A user's own edits or cursor movement invalidate delivery, including within the same app.
public struct TextDeliveryGuard: Sendable {
    public let snapshot: EditableTextSnapshot
    public private(set) var expectedText: String
    public private(set) var expectedSelection: NSRange

    public init(snapshot: EditableTextSnapshot) {
        self.snapshot = snapshot
        expectedText = snapshot.original
        expectedSelection = snapshot.selection
    }

    public func accepts(text: String, selection: NSRange) -> Bool {
        text == expectedText && selection == expectedSelection
    }

    public mutating func didApply(_ transcript: String) {
        expectedText = snapshot.compose(transcript)
        expectedSelection = snapshot.cursor(after: transcript)
    }
}

/// Cases the first letter of dictated text by the text before the cursor. A transcript arrives as
/// a whole sentence, so it is lowercased inside an unfinished sentence and uppercased after a
/// sentence end or a line break. An empty field, a colon, an opening quote or a symbol leave the
/// model's casing alone, as do acronyms and the English "I".
public enum SentenceCase {
    private static let sentenceEnds: Set<Character> = [".", "!", "?", "…"]
    private static let closing: Set<Character> = ["\"", "'", "»", "”", "’", ")", "]", "}"]
    private static let continuing: Set<Character> = [",", ";", "("]
    private static let dashes: Set<Character> = ["-", "–", "—"]

    private enum Context { case start, continuation }

    public static func fit(before: String, _ transcript: String) -> String {
        guard let index = transcript.firstIndex(where: { !$0.isWhitespace }),
              transcript[index].isLetter, let context = context(before) else { return transcript }
        let first = String(transcript[index])
        let next = transcript.index(after: index)
        let cased: String
        switch context {
        case .start: cased = first.uppercased()
        case .continuation: cased = keepsCapital(transcript, index) ? first : first.lowercased()
        }
        // Some letters change length when cased (ß → SS); keep those as the model wrote them.
        guard cased != first, cased.count == 1 else { return transcript }
        return String(transcript[..<index]) + cased + String(transcript[next...])
    }

    private static func context(_ before: String) -> Context? {
        let chars = Array(before)
        var end = chars.count
        var lineBreak = false
        while end > 0, chars[end - 1].isWhitespace {
            if chars[end - 1].isNewline { lineBreak = true }
            end -= 1
        }
        guard end > 0 else { return nil }
        if lineBreak { return .start }
        var last = end - 1
        while last > 0, closing.contains(chars[last]) { last -= 1 }
        let char = chars[last]
        if sentenceEnds.contains(char) { return .start }
        if char.isLetter || char.isNumber || continuing.contains(char) { return .continuation }
        // A dash opening a line marks a list item or a dialogue line, not a pause in a sentence.
        if dashes.contains(char), !opensLine(chars, last) { return .continuation }
        return nil
    }

    private static func opensLine(_ chars: [Character], _ index: Int) -> Bool {
        var i = index - 1
        while i >= 0, !chars[i].isNewline {
            if !chars[i].isWhitespace { return false }
            i -= 1
        }
        return true
    }

    private static func keepsCapital(_ transcript: String, _ index: String.Index) -> Bool {
        let nextIndex = transcript.index(after: index)
        let next = nextIndex < transcript.endIndex ? transcript[nextIndex] : nil
        let acronym = next?.isUppercase == true
        let pronounI = transcript[index] == "I" && next?.isLetter != true
        return acronym || pronounI
    }
}

public enum TranscriptFormatter {
    public static func format(_ text: String) -> String {
        text.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

public enum DictionaryTerms {
    public static let maxCount = 200
    public static let maxTermLength = 120

    public static func normalize(_ input: String) -> [String] {
        var seen = Set<String>()
        return input.components(separatedBy: .newlines).compactMap { line in
            guard let term = cleanTerm(line), seen.insert(term.lowercased()).inserted else { return nil }
            return term
        }.prefix(maxCount).map { $0 }
    }

    public static func cleanTerm(_ input: String) -> String? {
        let term = input.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "<", with: "").replacingOccurrences(of: ">", with: "")
        guard !term.isEmpty, !term.contains(where: \.isNewline) else { return nil }
        return String(term.prefix(maxTermLength))
    }

    /// The normalized terms in alphabetical order, ignoring case, one per line.
    public static func sorted(_ input: String, locale: Locale = .current) -> String {
        normalize(input).sorted {
            $0.compare($1, options: [.caseInsensitive], locale: locale) == .orderedAscending
        }.joined(separator: "\n")
    }

    /// Whether the dictionary already contains this term under `normalize`'s deduplication rules.
    public static func contains(_ term: String, in input: String) -> Bool {
        guard let candidate = cleanTerm(term)?.lowercased() else { return false }
        return normalize(input).contains { $0.lowercased() == candidate }
    }

    /// Whether `term` can be added without duplicating an existing term or exceeding `maxCount`.
    public static func canAdd(_ term: String, to input: String) -> Bool {
        guard let candidate = cleanTerm(term)?.lowercased() else { return false }
        let terms = normalize(input)
        return terms.count < maxCount && !terms.contains { $0.lowercased() == candidate }
    }

    /// Appends `term` when valid and new, returning the sorted dictionary.
    public static func add(_ term: String, to input: String, locale: Locale = .current) -> String {
        guard let candidate = cleanTerm(term), canAdd(candidate, to: input) else { return input }
        let combined = input.isEmpty ? candidate : input + "\n" + candidate
        return sorted(combined, locale: locale)
    }

    /// Removes `term` (case-insensitively) and returns the sorted dictionary.
    public static func remove(_ term: String, from input: String, locale: Locale = .current) -> String {
        guard let target = cleanTerm(term)?.lowercased() else { return input }
        return normalize(input).filter { $0.lowercased() != target }.sorted {
            $0.compare($1, options: [.caseInsensitive], locale: locale) == .orderedAscending
        }.joined(separator: "\n")
    }

    /// Normalized terms matching `query`, with exact and prefix matches first.
    public static func search(_ input: String, query: String, locale: Locale = .current) -> [String] {
        let terms = normalize(input).sorted {
            $0.compare($1, options: [.caseInsensitive], locale: locale) == .orderedAscending
        }
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return terms }
        let foldedQuery = trimmed.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: locale)
        let words = foldedQuery.split(whereSeparator: { $0.isWhitespace }).map(String.init)
        guard !words.isEmpty else { return terms }
        let exact = cleanTerm(trimmed)?.lowercased()
        return terms.filter { term in
            let folded = term.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: locale)
            return words.allSatisfy { folded.contains($0) }
        }.sorted { left, right in
            let leftRank = rank(left, exact: exact, foldedQuery: foldedQuery, locale: locale)
            let rightRank = rank(right, exact: exact, foldedQuery: foldedQuery, locale: locale)
            if leftRank != rightRank { return leftRank < rightRank }
            return left.compare(right, options: [.caseInsensitive], locale: locale) == .orderedAscending
        }
    }

    private static func rank(_ term: String, exact: String?, foldedQuery: String, locale: Locale) -> Int {
        if let exact, term.lowercased() == exact { return 0 }
        let folded = term.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: locale)
        if folded == foldedQuery { return 1 }
        if folded.hasPrefix(foldedQuery) { return 2 }
        return 3
    }
}

public struct HistoryEntry: Codable, Identifiable, Equatable, Sendable {
    public let id: UUID
    public let date: Date
    public let text: String
    public let mode: String
    public let transcriptionMillis: Int64?
    public let postProcessingMillis: Int64?
    public let transcriptionModelID: String?
    public let postProcessingModelID: String?
    public let postProcessingServiceTier: String?
    public init(id: UUID = UUID(), date: Date = Date(), text: String, mode: String,
                transcriptionMillis: Int64? = nil, postProcessingMillis: Int64? = nil,
                transcriptionModelID: String? = nil, postProcessingModelID: String? = nil,
                postProcessingServiceTier: String? = nil) {
        self.id = id; self.date = date; self.text = text; self.mode = mode
        self.transcriptionMillis = mode == "live" ? nil : transcriptionMillis.flatMap { $0 >= 0 ? $0 : nil }
        self.postProcessingMillis = mode == "live" ? nil : postProcessingMillis.flatMap { $0 >= 0 ? $0 : nil }
        self.transcriptionModelID = transcriptionModelID
        self.postProcessingModelID = mode == "live" ? nil : postProcessingModelID
        self.postProcessingServiceTier = mode == "live" ? nil : postProcessingServiceTier
    }
}

public enum HistorySearch {
    public static func matches(_ text: String, query: String) -> Bool {
        let haystack = text.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: .current)
        let words = query.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: .current)
            .split(whereSeparator: { $0.isWhitespace }).map(String.init)
        return words.allSatisfy { word in
            if haystack.contains(word) { return true }
            guard word.count >= 4 else { return false }
            return haystack.split(whereSeparator: { !$0.isLetter && !$0.isNumber }).contains {
                distance(String($0), word) <= 1
            }
        }
    }

    private static func distance(_ a: String, _ b: String) -> Int {
        let left = Array(a), right = Array(b)
        guard abs(left.count - right.count) <= 1 else { return 2 }
        var row = Array(0...right.count)
        for (i, char) in left.enumerated() {
            var next = [i + 1]
            for (j, other) in right.enumerated() {
                next.append(min(next[j] + 1, row[j + 1] + 1, row[j] + (char == other ? 0 : 1)))
            }
            row = next
        }
        return row.last ?? 0
    }
}
