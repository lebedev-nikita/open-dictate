import SwiftUI
import OpenDictateCore

struct DictionarySettingsView: View {
    @ObservedObject var preferences: Preferences
    @State private var query: String
    @FocusState private var searchFocused: Bool

    init(preferences: Preferences, initialQuery: String = "") {
        self.preferences = preferences
        _query = State(initialValue: initialQuery)
    }

    private func t(_ en: String, _ ru: String) -> String { preferences.t(en, ru) }
    private var locale: Locale { Locale(identifier: preferences.isRussian ? "ru" : "en") }
    private var isSearching: Bool { !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    private var matches: [String] { DictionaryTerms.search(preferences.dictionary, query: query, locale: locale) }
    private var alreadyAdded: Bool { DictionaryTerms.contains(query, in: preferences.dictionary) }
    private var canAdd: Bool { DictionaryTerms.canAdd(query, to: preferences.dictionary) }
    private var atLimit: Bool { DictionaryTerms.normalize(preferences.dictionary).count >= DictionaryTerms.maxCount }

    var body: some View {
        VStack(alignment: .leading, spacing: Space.lg) {
            PageHeader(title: t("Dictionary", "Словарь"),
                       subtitle: t("Names, products and terms you want OpenAI to recognize. One per line.",
                                   "Имена, продукты и термины для распознавания. По одному на строку.")) {
                Button(t("Clean up", "Упорядочить")) { sortDictionary() }
                    .help(t("Sort and remove duplicates and empty lines", "Отсортировать, убрать повторы и пустые строки"))
            }
            VStack(alignment: .leading, spacing: Space.sm) {
                HStack(spacing: Space.xs) {
                    SettingsSearchField(
                        placeholder: t("Search dictionary", "Поиск по словарю"),
                        text: $query,
                        clearLabel: t("Clear search", "Очистить поиск"),
                        focus: $searchFocused,
                        onSubmit: addQuery
                    )
                    if isSearching {
                        if alreadyAdded {
                            StatusLabel(title: t("In dictionary", "В словаре"))
                                .padding(.horizontal, Space.xxs)
                                .fixedSize()
                        } else if DictionaryTerms.cleanTerm(query) != nil {
                            Button(t("Add", "Добавить"), action: addQuery)
                                .keyboardShortcut(matches.isEmpty && canAdd ? .defaultAction : nil)
                                .disabled(!canAdd)
                                .help(atLimit ? t("Maximum 200 terms", "Максимум 200 слов")
                                              : t("Add term to dictionary", "Добавить слово в словарь"))
                        }
                    }
                }.controlSize(.large)
                SettingsCard {
                    if isSearching {
                        searchResults
                    } else {
                        TextEditor(text: $preferences.dictionary).font(.body)
                            .scrollContentBackground(.hidden)
                            // NSTextView adds a 5 pt line-fragment inset, so 11 pt aligns text with Space.md (16 pt).
                            .padding(.horizontal, 11).padding(.vertical, Space.sm)
                            .frame(minHeight: 200, maxHeight: .infinity)
                            .accessibilityLabel(t("Dictionary terms", "Слова в словаре"))
                    }
                }
            }
        }
        .frame(maxHeight: .infinity, alignment: .top)
        .background {
            Button("") { searchFocused = true }
                .keyboardShortcut("f", modifiers: .command)
                .labelsHidden().opacity(0).frame(width: 0, height: 0)
                .accessibilityHidden(true)
        }
        // Terms are sorted on arrival and departure, never while typing, so the cursor stays put.
        .onAppear(perform: sortDictionary).onDisappear(perform: sortDictionary)
    }

    @ViewBuilder private var searchResults: some View {
        if matches.isEmpty {
            ContentUnavailableView {
                Label(t("Not in dictionary", "Нет в словаре"), systemImage: "book.closed")
            } description: {
                if canAdd {
                    Text(t("Click Add to save it.", "Нажмите «Добавить», чтобы сохранить."))
                } else if atLimit {
                    Text(t("Dictionary limit reached (200 terms).", "Достигнут лимит словаря (200 слов)."))
                } else {
                    Text(t("Try another search.", "Попробуйте другой запрос."))
                }
            }
            .frame(maxWidth: .infinity, minHeight: 200, maxHeight: .infinity)
        } else {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(matches.enumerated()), id: \.element) { index, term in
                        if index > 0 { RowDivider() }
                        HStack(spacing: Space.sm) {
                            Text(term).textSelection(.enabled)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Button {
                                preferences.dictionary = DictionaryTerms.remove(term, from: preferences.dictionary, locale: locale)
                            } label: {
                                Image(systemName: "trash")
                            }
                            .buttonStyle(.legibleBorderless)
                            .help(t("Remove term", "Удалить слово"))
                            .accessibilityLabel(t("Remove ", "Удалить ") + term)
                        }
                        .settingsRowPadding()
                    }
                }
            }
            .frame(minHeight: 200, maxHeight: .infinity)
        }
    }

    private func addQuery() {
        guard canAdd else { return }
        preferences.dictionary = DictionaryTerms.add(query, to: preferences.dictionary, locale: locale)
    }

    private func sortDictionary() {
        let sorted = DictionaryTerms.sorted(preferences.dictionary, locale: locale)
        if sorted != preferences.dictionary { preferences.dictionary = sorted }
    }
}
