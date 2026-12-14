import AppKit
import SwiftUI
import XCTest
@testable import OpenDictate

final class SettingsViewLayoutTests: XCTestCase {
    @MainActor func testScrollViewStartsAtTopRegardlessOfSyncVisibility() throws {
        let suite = "settings-layout-\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let model = AppModel(localOnly: true, defaults: defaults)
        defer { model.shutdown() }

        for (width, language, appearance) in [(900.0, "en", NSAppearance.Name.darkAqua),
                                              (740.0, "ru", NSAppearance.Name.aqua)] {
            for enabled in [false, true] {
                model.preferences.driveSyncEnabled = enabled
                model.preferences.interfaceLanguage = language
                model.preferences.theme = appearance == .darkAqua ? .dark : .light
                let host = NSHostingView(rootView: SettingsView(model: model, preferences: model.preferences,
                    history: model.history, replacements: model.replacements))
                host.appearance = NSAppearance(named: appearance)
                host.frame = NSRect(x: 0, y: 0, width: width, height: 650)
                host.layoutSubtreeIfNeeded()
                let scrollView = try XCTUnwrap(descendants(of: host).compactMap { $0 as? NSScrollView }.first)
                let scrollFrame = scrollView.convert(scrollView.bounds, to: host)
                let topInset = host.isFlipped ? scrollFrame.minY : host.bounds.maxY - scrollFrame.maxY
                XCTAssertEqual(topInset, 0, accuracy: 0.5, "Sync controls in the sidebar must not reserve header space")
                if let output = ProcessInfo.processInfo.environment["OPENDICTATE_VIEW_CAPTURES"] {
                    let bitmap = try XCTUnwrap(host.bitmapImageRepForCachingDisplay(in: host.bounds))
                    host.cacheDisplay(in: host.bounds, to: bitmap)
                    let data = try XCTUnwrap(bitmap.representation(using: .png, properties: [:]))
                    let directory = URL(fileURLWithPath: output)
                    try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
                    try data.write(to: directory.appendingPathComponent("settings-sync-\(enabled)-\(language).png"))
                }
            }
        }
    }

    @MainActor func testSettingsCardShadowFallsBelowCardInOffscreenCapture() throws {
        let view = SettingsCard { Color.clear.frame(height: 60) }
            .padding(24)
            .background(Surface.page)
        let host = NSHostingView(rootView: view)
        host.appearance = NSAppearance(named: .aqua)
        host.frame = NSRect(x: 0, y: 0, width: 240, height: 108)
        let window = NSWindow(contentRect: host.frame, styleMask: [.titled], backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false; window.contentView = host; window.appearance = host.appearance
        defer { window.close() }
        window.makeKeyAndOrderFront(nil); host.layoutSubtreeIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.15))
        let bitmap = try XCTUnwrap(host.bitmapImageRepForCachingDisplay(in: host.bounds))
        host.cacheDisplay(in: host.bounds, to: bitmap)

        func red(atY y: Int) -> Int {
            var pixel = [Int](repeating: 0, count: 4)
            bitmap.getPixel(&pixel, atX: bitmap.pixelsWide / 2, y: y)
            return pixel[0]
        }
        let scale = Int(round(Double(bitmap.pixelsHigh) / host.bounds.height))
        let pageRed = red(atY: 4 * scale)
        // Top card edge sits at y = 24 pt; bottom edge sits at y = 84 pt.
        let darkerAbove = (19 * scale ..< 24 * scale).filter { red(atY: $0) < pageRed - 1 }.count
        let darkerBelow = (84 * scale ..< 89 * scale).filter { red(atY: $0) < pageRed - 1 }.count
        XCTAssertEqual(darkerAbove, 0, "Card drop shadow must not bleed above the top edge")
        XCTAssertGreaterThan(darkerBelow, 0, "Card drop shadow must fall below the bottom edge")
    }

    @MainActor private func descendants(of view: NSView) -> [NSView] {
        view.subviews.flatMap { [$0] + descendants(of: $0) }
    }
}
