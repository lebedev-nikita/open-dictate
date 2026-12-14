import XCTest
@testable import OpenDictateCore

final class TextTests: XCTestCase {
    func testCumulativePartialsAlwaysReplaceOriginalSelection() {
        let snapshot = EditableTextSnapshot(original: "before old after", selection: NSRange(location: 7, length: 3))
        XCTAssertEqual(snapshot.compose("new"), "before new after")
        XCTAssertEqual(snapshot.compose("new words"), "before new words after")
        XCTAssertEqual(snapshot.cursor(after: "new words"), NSRange(location: 16, length: 0))
    }
    func testUTF16SelectionPreservesEmojiAndCyrillic() {
        let snapshot = EditableTextSnapshot(original: "🙂 старое!", selection: NSRange(location: 3, length: 6))
        XCTAssertEqual(snapshot.selectedText, "старое")
        XCTAssertEqual(snapshot.compose("🎤 новое"), "🙂 🎤 новое!")
        XCTAssertEqual(snapshot.cursor(after: "🎤 новое").location, 11)
    }
    func testBoundsAreClampedWithoutOverflow() {
        XCTAssertEqual(EditableTextSnapshot(original: "abc", selection: NSRange(location: Int.max, length: Int.max)).compose("x"), "abcx")
        XCTAssertEqual(EditableTextSnapshot(original: "abc", selection: NSRange(location: -1, length: 20)).compose("x"), "x")
    }
    func testNoSelectionTransformsWholeField() {
        let snapshot = EditableTextSnapshot(original: "A whole sentence.", selection: NSRange(location: 5, length: 0))
        XCTAssertEqual(snapshot.transformationTarget.selectedText, "A whole sentence.")
        XCTAssertEqual(snapshot.transformationTarget.compose("Changed"), "Changed")
    }
    func testDeliveryRejectsTypingAndCursorMovement() {
        var guardState = TextDeliveryGuard(snapshot: EditableTextSnapshot(original: "old", selection: NSRange(location: 0, length: 3)))
        XCTAssertTrue(guardState.accepts(text: "old", selection: NSRange(location: 0, length: 3)))
        guardState.didApply("new")
        XCTAssertTrue(guardState.accepts(text: "new", selection: NSRange(location: 3, length: 0)))
        XCTAssertFalse(guardState.accepts(text: "new!", selection: NSRange(location: 4, length: 0)))
        XCTAssertFalse(guardState.accepts(text: "new", selection: NSRange(location: 1, length: 0)))
    }
    func testDictionaryRejectsInvalidKeywordsAndDuplicates() {
        XCTAssertEqual(DictionaryTerms.normalize(" OpenDictate \n\nopendictate\r\n<API>\nSwift"), ["OpenDictate", "API", "Swift"])
    }

    func testDictionarySortsAlphabeticallyIgnoringCase() {
        let english = Locale(identifier: "en")
        XCTAssertEqual(DictionaryTerms.sorted("Swift\napi\nOpenDictate\n\nswift", locale: english), "api\nOpenDictate\nSwift")
        XCTAssertEqual(DictionaryTerms.sorted("Никита\nЖук\nЛебедев\nёлка", locale: Locale(identifier: "ru")), "ёлка\nЖук\nЛебедев\nНикита")
        XCTAssertEqual(DictionaryTerms.sorted(" \n\n", locale: english), "")
    }
    func testDictionarySearchAndMembershipHelpers() {
        let english = Locale(identifier: "en")
        let russian = Locale(identifier: "ru")
        let dictionary = "Kotlin\nOpenAI\nOpenDictate\nReopen\nSwiftUI\nЯндекс\nёлка"

        XCTAssertEqual(DictionaryTerms.search(dictionary, query: "open", locale: english), ["OpenAI", "OpenDictate", "Reopen"])
        XCTAssertEqual(DictionaryTerms.search(dictionary, query: "opendictate", locale: english), ["OpenDictate"])
        XCTAssertEqual(DictionaryTerms.search(dictionary, query: "swift ui", locale: english), ["SwiftUI"])
        XCTAssertEqual(DictionaryTerms.search(dictionary, query: "елка", locale: russian), ["ёлка"])
        XCTAssertEqual(DictionaryTerms.search(dictionary, query: "   ", locale: english).count, 7)
        XCTAssertEqual(DictionaryTerms.search(dictionary, query: "Kubernetes", locale: english), [])

        XCTAssertTrue(DictionaryTerms.contains("opendictate", in: dictionary))
        XCTAssertFalse(DictionaryTerms.contains("open", in: dictionary))
        XCTAssertFalse(DictionaryTerms.contains("елка", in: dictionary))
        XCTAssertTrue(DictionaryTerms.canAdd("Kubernetes", to: dictionary))
        XCTAssertFalse(DictionaryTerms.canAdd("OPENDICTATE", to: dictionary))
        XCTAssertFalse(DictionaryTerms.canAdd("<>", to: dictionary))

        let added = DictionaryTerms.add("Kubernetes", to: dictionary, locale: english)
        XCTAssertTrue(DictionaryTerms.contains("kubernetes", in: added))
        XCTAssertEqual(DictionaryTerms.search(added, query: "kube", locale: english), ["Kubernetes"])
        let removed = DictionaryTerms.remove("kubernetes", from: added, locale: english)
        XCTAssertFalse(DictionaryTerms.contains("Kubernetes", in: removed))

        let full = (1...DictionaryTerms.maxCount).map { "Term\($0)" }.joined(separator: "\n")
        XCTAssertFalse(DictionaryTerms.canAdd("Overflow", to: full))
        XCTAssertEqual(DictionaryTerms.add("Overflow", to: full, locale: english), full)
    }
    func testSearchIsLocalCaseInsensitiveAndTypoTolerant() {
        XCTAssertTrue(HistorySearch.matches("OpenDictate release résumé", query: "opendictat resume"))
        XCTAssertTrue(HistorySearch.matches("Привет, мир", query: "МИР"))
        XCTAssertFalse(HistorySearch.matches("another topic", query: "meeting"))
        XCTAssertTrue(HistorySearch.matches("anything", query: ""))
    }
    func testDictationContinuesAnUnfinishedSentenceInLowercase() {
        XCTAssertEqual(SentenceCase.fit(before: "Привет, ", "Как дела?"), "как дела?")
        XCTAssertEqual(SentenceCase.fit(before: "Bread, milk ", "And more"), "and more")
        XCTAssertEqual(SentenceCase.fit(before: "Встреча в 5 ", "Часов"), "часов")
        XCTAssertEqual(SentenceCase.fit(before: "Москва — ", "Столица"), "столица")
        XCTAssertEqual(SentenceCase.fit(before: "Он сказал «привет» ", "И ушёл"), "и ушёл")
    }
    func testDictationAfterASentenceEndStartsWithACapital() {
        XCTAssertEqual(SentenceCase.fit(before: "Привет. ", "как дела?"), "Как дела?")
        XCTAssertEqual(SentenceCase.fit(before: "Really?", "why"), "Why")
        XCTAssertEqual(SentenceCase.fit(before: "He said \"stop.\" ", "then"), "Then")
        XCTAssertEqual(SentenceCase.fit(before: "First line,\n", "second line"), "Second line")
        XCTAssertEqual(SentenceCase.fit(before: "Ну…", "далее"), "Далее")
    }
    func testUnclearContextKeepsTheModelsCasing() {
        XCTAssertEqual(SentenceCase.fit(before: "", "Hello"), "Hello")
        XCTAssertEqual(SentenceCase.fit(before: "Note: ", "Buy milk"), "Buy milk")
        XCTAssertEqual(SentenceCase.fit(before: "Он сказал: «", "Привет"), "Привет")
        XCTAssertEqual(SentenceCase.fit(before: "Список:\n- ", "Купить хлеб"), "Купить хлеб")
        XCTAssertEqual(SentenceCase.fit(before: "🙂 ", "Thanks"), "Thanks")
        XCTAssertEqual(SentenceCase.fit(before: "Он сказал ", "«Привет»"), "«Привет»")
        XCTAssertEqual(SentenceCase.fit(before: "Done. ", "straße"), "Straße")
    }
    func testDictationKeepsAcronymsAndTheEnglishI() {
        XCTAssertEqual(SentenceCase.fit(before: "Sadly the ", "API is down"), "API is down")
        XCTAssertEqual(SentenceCase.fit(before: "Well, ", "I think so"), "I think so")
        XCTAssertEqual(SentenceCase.fit(before: "Sorry, ", "I'm late"), "I'm late")
        XCTAssertEqual(SentenceCase.fit(before: "Sorry, ", "It works"), "it works")
    }
    func testSnapshotFitsTheTranscriptToTheTextBeforeItsUTF16Selection() {
        let snapshot = EditableTextSnapshot(original: "🙂 Привет, мир. Пока", selection: NSRange(location: 11, length: 3))
        XCTAssertEqual(snapshot.continuing("Друг"), "друг")
    }
    func testFormattingTrimsWhitespaceAndPreservesProviderPunctuation() {
        XCTAssertEqual(TranscriptFormatter.format(" Hello. "), "Hello.")
        XCTAssertEqual(TranscriptFormatter.format("Hello"), "Hello")
        XCTAssertEqual(TranscriptFormatter.format("Wait..."), "Wait...")
        XCTAssertEqual(TranscriptFormatter.format("Really?"), "Really?")
    }
}
