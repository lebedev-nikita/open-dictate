import AppKit
import XCTest
@testable import OpenDictate

final class StatusMenuTests: XCTestCase {
    @MainActor func testStatusMenuListsAllAppSectionsInEnglishAndRussian() throws {
        let suite = "com.opendictate.tests.status-menu.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let model = AppModel(localOnly: true, defaults: defaults)
        defer { model.shutdown() }
        let meetings = MeetingController(store: MeetingStore(inMemory: true),
                                         preferences: model.preferences,
                                         replacements: model.replacements)
        defer { meetings.shutdown() }
        let delegate = AppDelegate()

        let expectedByLanguage: [(String, [String], String, String)] = [
            ("en",
             ["Dictation", "Dictionary", "Replacements", "History", "Meetings", "Keyboard shortcuts", "Settings"],
             "Transcription: ",
             "Quit OpenDictate"),
            ("ru",
             ["Диктовка", "Словарь", "Автозамена", "История", "Встречи", "Горячие клавиши", "Настройки"],
             "Распознавание: ",
             "Завершить OpenDictate")
        ]

        for (language, expectedTitles, modePrefix, quitTitle) in expectedByLanguage {
            model.preferences.interfaceLanguage = language
            let menu = NSMenu()
            delegate.populateStatusMenu(menu, model: model, meetings: meetings)

            let modeIndex = try XCTUnwrap(menu.items.firstIndex { $0.title.hasPrefix(modePrefix) })
            let quitIndex = try XCTUnwrap(menu.items.firstIndex { $0.title == quitTitle })

            // Sections sit in their own block between Transcription mode and Quit.
            XCTAssertTrue(menu.items[modeIndex + 1].isSeparatorItem)
            XCTAssertTrue(menu.items[quitIndex - 1].isSeparatorItem)

            let sectionItems = Array(menu.items[(modeIndex + 2)..<(quitIndex - 1)])
            XCTAssertEqual(sectionItems.map(\.title), expectedTitles)
            XCTAssertEqual(sectionItems.compactMap { $0.representedObject as? String },
                           SettingsPage.allCases.map(\.rawValue))
            XCTAssertTrue(sectionItems.allSatisfy { $0.isEnabled && $0.submenu == nil })
        }
    }

    @MainActor func testClickingStatusMenuSectionOpensTargetPageAndClearsMeetingDetail() throws {
        let suite = "com.opendictate.tests.status-menu-open.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let model = AppModel(localOnly: true, defaults: defaults)
        defer { model.shutdown() }
        let meetings = MeetingController(store: MeetingStore(inMemory: true),
                                         preferences: model.preferences,
                                         replacements: model.replacements)
        defer { meetings.shutdown() }
        let delegate = AppDelegate()

        var opened: [(String?, UUID?)] = []
        delegate.onOpenSettings = { page, meeting in opened.append((page, meeting)) }

        model.preferences.interfaceLanguage = "en"
        let menu = NSMenu()
        delegate.populateStatusMenu(menu, model: model, meetings: meetings)

        for page in SettingsPage.allCases {
            delegate.navigation.meeting = UUID()
            let item = try XCTUnwrap(menu.items.first { ($0.representedObject as? String) == page.rawValue })
            let action = try XCTUnwrap(item.action)
            XCTAssertTrue(NSApp.sendAction(action, to: item.target, from: item))
            XCTAssertEqual(delegate.navigation.page, page.rawValue)
            XCTAssertNil(delegate.navigation.meeting)
        }

        XCTAssertEqual(opened.map(\.0), SettingsPage.allCases.map(\.rawValue))
        XCTAssertTrue(opened.allSatisfy { $0.1 == nil })
    }
}
