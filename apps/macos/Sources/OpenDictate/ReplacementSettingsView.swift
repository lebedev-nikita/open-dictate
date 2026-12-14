import SwiftUI
import OpenDictateCore

struct ReplacementSettingsView: View {
    @ObservedObject var store: ReplacementStore
    @ObservedObject var preferences: Preferences
    @State private var draft = ReplacementDraft()
    @State private var editingID: String?
    @State private var edit = ReplacementDraft()
    @State private var query: String
    @FocusState private var addFocused: Bool
    @FocusState private var editFocused: Bool
    @FocusState private var searchFocused: Bool

    init(store: ReplacementStore, preferences: Preferences, initialQuery: String = "") {
        self.store = store
        self.preferences = preferences
        _query = State(initialValue: initialQuery)
    }

    private func t(_ en: String, _ ru: String) -> String { preferences.t(en, ru) }
    private var locale: Locale { Locale(identifier: preferences.isRussian ? "ru" : "en") }
    private var isSearching: Bool { !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    private var displayedRules: [WordReplacementSearch.Match] {
        WordReplacementSearch.filter(store.rules, query: query, locale: locale)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: Space.lg) {
            PageHeader(title: t("Word replacements", "Автозамена"))
            SettingsCard {
                SettingsRow(title: t("Enable word replacements", "Включить автозамену")) {
                    Toggle(t("Enable word replacements", "Включить автозамену"), isOn: $store.enabled)
                        .labelsHidden().toggleStyle(.switch).controlSize(.small)
                }
            }
            SettingsSection(title: t("Add a replacement", "Добавить замену")) {
                editor($draft, id: nil, focus: $addFocused, isDefault: editingID == nil && !searchFocused).padding(Space.md)
            }
            if store.status == .storageError {
                Text(t("Couldn't read saved replacements. Your saved data was kept. Restore your preferences before editing.",
                       "Не удалось прочитать автозамены. Данные сохранены. Восстановите настройки перед редактированием."))
                    .foregroundStyle(.red)
            }
            VStack(alignment: .leading, spacing: Space.xs) {
                HStack(alignment: .firstTextBaseline) {
                    Text(t("Rules", "Правила"))
                        .font(.system(size: 13, weight: .semibold)).foregroundStyle(.secondary)
                        .accessibilityAddTraits(.isHeader)
                    Spacer(minLength: 0)
                    if isSearching && !store.rules.isEmpty {
                        Text(t("\(displayedRules.count) of \(store.rules.count)",
                               "\(displayedRules.count) из \(store.rules.count)"))
                            .font(.caption).monospacedDigit().foregroundStyle(.secondary)
                    }
                }
                if !store.rules.isEmpty {
                    SettingsSearchField(
                        placeholder: t("Search rules or test a word", "Поиск правил или проверка слова"),
                        text: $query,
                        clearLabel: t("Clear search", "Очистить поиск"),
                        focus: $searchFocused
                    )
                }
                SettingsCard {
                    if store.rules.isEmpty {
                        Text(t("No replacements yet. For example: “open dictate” → “OpenDictate”.", "Пока нет замен. Например: «опен диктейт» → «OpenDictate»."))
                            .foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true).settingsRowPadding()
                    } else if displayedRules.isEmpty {
                        ContentUnavailableView {
                            Label(t("No matching rules", "Подходящих правил нет"), systemImage: "magnifyingglass")
                        } description: {
                            Text(t("Try another search, or add a rule above.",
                                   "Попробуйте другой запрос или добавьте правило выше."))
                        }.frame(minHeight: 140)
                    } else {
                        LazyVStack(alignment: .leading, spacing: 0) {
                            ForEach(Array(displayedRules.enumerated()), id: \.element.id) { index, match in
                                if index > 0 { RowDivider() }
                                // The rule is edited in its own row, so the list never moves under the pointer.
                                if editingID == match.rule.id { editor($edit, id: match.rule.id, focus: $editFocused, isDefault: true).padding(Space.md) }
                                else { ruleRow(match) }
                            }
                        }
                    }
                }
                Text(t("Without “Whole word”, a rule also matches inside longer words. Case is ignored unless “Match case” is on. $1 inserts a group.",
                       "Без «Слово целиком» правило срабатывает и внутри других слов. Регистр не учитывается, если не включено «Учитывать регистр». $1 — группа."))
                    .font(.caption).foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .background {
            if !store.rules.isEmpty {
                Button("") { searchFocused = true }
                    .keyboardShortcut("f", modifiers: .command)
                    .labelsHidden().opacity(0).frame(width: 0, height: 0)
                    .accessibilityHidden(true)
            }
        }
        .onChange(of: query) {
            if let editingID, !displayedRules.contains(where: { $0.rule.id == editingID }) {
                self.editingID = nil
            }
        }
    }
    private func ruleRow(_ match: WordReplacementSearch.Match) -> some View {
        let rule = match.rule
        return HStack(alignment: .top, spacing: Space.sm) {
            Toggle(t("Enable replacement", "Включить замену"), isOn: Binding(get: { rule.enabled }, set: { store.update(rule, enabled: $0) }))
                .labelsHidden().toggleStyle(.checkbox).accessibilityLabel("\(rule.source): " + t("Enable replacement", "Включить замену"))
            VStack(alignment: .leading, spacing: Space.xxs) {
                HStack(alignment: .firstTextBaseline, spacing: Space.xs) {
                    Text(rule.source).foregroundStyle(.secondary).font(rule.regex ? .body.monospaced() : .body)
                    // The tags sit further from the source than from each other, so they read as one group.
                    if rule.regex || rule.matchCase || !rule.wholeWord {
                        HStack(alignment: .firstTextBaseline, spacing: Space.xxs) {
                            if rule.regex { badge(".*", t("Regular expression", "Регулярное выражение"), design: .monospaced) }
                            if rule.matchCase { badge("Aa", t("Match case", "Учитывать регистр")) }
                            // Whole words are the default, so only rules that also match inside words are tagged.
                            if !rule.wholeWord { badge("…ab…", t("Matches inside words", "Срабатывает внутри слов")) }
                        }
                    }
                }
                Text(rule.replacement).textSelection(.enabled)
                if match.showsPreview, let applied = match.applied {
                    HStack(alignment: .firstTextBaseline, spacing: Space.xs) {
                        Text(rule.enabled ? t("Matches", "Совпадает") : t("Matches (off)", "Совпадает (выкл.)"))
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(rule.enabled ? AnyShapeStyle(Surface.matchBadgeText) : AnyShapeStyle(.secondary))
                            .padding(.horizontal, 6).padding(.vertical, 2)
                            .background(rule.enabled ? AnyShapeStyle(Surface.matchBadgeFill) : AnyShapeStyle(.primary.opacity(0.08)),
                                        in: RoundedRectangle(cornerRadius: 4))
                        if applied.isEmpty {
                            Text(t("Deletes text", "Удаляет текст"))
                                .font(.callout).foregroundStyle(.secondary)
                        } else {
                            HStack(alignment: .firstTextBaseline, spacing: Space.xxs) {
                                Text("→").foregroundStyle(.secondary)
                                Text(applied).foregroundStyle(rule.enabled ? .primary : .secondary).textSelection(.enabled)
                            }.font(.callout)
                        }
                    }
                    .padding(.top, 2)
                }
            }.frame(maxWidth: .infinity, alignment: .leading)
            Button {
                editingID = rule.id; edit = ReplacementDraft(rule); draft.invalid = false; editFocused = true
            } label: { Image(systemName: "pencil") }.help(t("Edit replacement", "Изменить замену"))
                .accessibilityLabel(t("Edit replacement for ", "Изменить замену для ") + rule.source)
            Button {
                store.delete(rule); if editingID == rule.id { editingID = nil }
            } label: { Image(systemName: "trash") }.help(t("Delete replacement", "Удалить замену"))
                .accessibilityLabel(t("Delete replacement for ", "Удалить замену для ") + rule.source)
        }.buttonStyle(.legibleBorderless).padding(Space.md)
    }
    private func editor(_ draft: Binding<ReplacementDraft>, id: String?, focus: FocusState<Bool>.Binding, isDefault: Bool) -> some View {
        ReplacementEditor(draft: draft, sourceFocused: focus, status: store.status, isDefault: isDefault, t: t,
                          onSave: { save(draft, id: id) }, onCancel: id == nil ? nil : { editingID = nil })
    }
    private func save(_ draft: Binding<ReplacementDraft>, id: String?) {
        let value = draft.wrappedValue
        guard value.canSave else { return }
        if store.save(id: id, source: value.source, replacement: value.replacement, regex: value.regex, matchCase: value.matchCase,
                      wholeWord: value.wholeWord) {
            if id == nil { draft.wrappedValue = ReplacementDraft() } else { editingID = nil }
        } else { draft.wrappedValue.invalid = true }
    }
    /// Marks a rule option with the glyph find-and-replace fields use for it, so the list needs no translated tag.
    private func badge(_ glyph: String, _ label: String, design: Font.Design = .default) -> some View {
        // A tint rather than an outline: the tag is a label, not a control.
        Text(glyph).font(.system(size: 11, weight: .medium, design: design)).foregroundStyle(.secondary)
            .padding(.horizontal, 6).padding(.vertical, 2)
            .background(.primary.opacity(0.08), in: RoundedRectangle(cornerRadius: 4)).help(label).accessibilityLabel(label)
    }
}

struct ReplacementDraft {
    /// New rules match whole words; patterns saved before the option keep matching inside words until it is turned on.
    var source = "", replacement = "", regex = false, matchCase = false, wholeWord = true, invalid = false
    init() {}
    init(_ rule: WordReplacement) {
        source = rule.source; replacement = rule.replacement; regex = rule.regex; matchCase = rule.matchCase; wholeWord = rule.wholeWord
    }
    var canSave: Bool {
        regex ? !source.isEmpty : !source.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
            !replacement.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
}

/// Fields for a new rule, or for an existing one in place of its row.
private struct ReplacementEditor: View {
    @Binding var draft: ReplacementDraft
    var sourceFocused: FocusState<Bool>.Binding
    let status: ReplacementStore.Status
    /// Only one editor answers Return, so the add form stays inert while a rule is edited.
    let isDefault: Bool
    let t: (String, String) -> String
    let onSave: () -> Void
    let onCancel: (() -> Void)?

    var body: some View {
        VStack(alignment: .leading, spacing: Space.sm) {
            TextField(draft.regex ? t("Pattern", "Шаблон") : t("Recognized word or phrase", "Распознанное слово или фраза"), text: $draft.source)
                .font(draft.regex ? .body.monospaced() : .body).settingsField(focus: sourceFocused)
            TextField(draft.regex ? t("Replace with, $1 for a group", "Заменить на, $1 — группа") : t("Replace with", "Заменить на"), text: $draft.replacement)
                .settingsField().onSubmit(onSave)
            // The buttons move below the options rather than wrapping the option labels.
            // Option labels never wrap: the buttons move below them, then the options stack.
            ViewThatFits(in: .horizontal) {
                HStack(spacing: Space.md) { HStack(spacing: Space.md) { options }.fixedSize(); Spacer(minLength: 0); buttons }
                VStack(alignment: .trailing, spacing: Space.sm) {
                    HStack(spacing: Space.md) { HStack(spacing: Space.md) { options }.fixedSize(); Spacer(minLength: 0) }
                    HStack(spacing: Space.md) { buttons }
                }
                VStack(alignment: .leading, spacing: Space.sm) {
                    HStack(spacing: Space.md) { regexToggle; matchCaseToggle }.fixedSize()
                    HStack(spacing: Space.md) { wholeWordToggle.fixedSize(); Spacer(minLength: 0); buttons }
                }
                VStack(alignment: .trailing, spacing: Space.sm) {
                    VStack(alignment: .leading, spacing: Space.sm) { options }.frame(maxWidth: .infinity, alignment: .leading)
                    HStack(spacing: Space.md) { buttons }
                }
            }.toggleStyle(.checkbox).onChange(of: draft.regex) { draft.invalid = false }.onChange(of: draft.matchCase) { draft.invalid = false }
                .onChange(of: draft.wholeWord) { draft.invalid = false }
            if draft.invalid {
                Text(status == .invalidPattern
                     ? t("Invalid pattern. It must not match empty text, and $n must refer to an existing group.",
                         "Неверный шаблон. Он не должен совпадать с пустым текстом, а $n — ссылаться на существующую группу.")
                     : t("Use a unique phrase (up to 256 characters) and a replacement (up to 2,048). Maximum 500 rules.",
                         "Введите уникальную фразу до 256 символов и замену до 2048. Максимум 500 правил."))
                    .font(.callout).foregroundStyle(.red).fixedSize(horizontal: false, vertical: true)
            }
        }
    }
    @ViewBuilder private var options: some View { regexToggle; matchCaseToggle; wholeWordToggle }
    private var regexToggle: some View { Toggle(t("Regular expression", "Регулярное выражение"), isOn: $draft.regex) }
    private var matchCaseToggle: some View { Toggle(t("Match case", "Учитывать регистр"), isOn: $draft.matchCase) }
    private var wholeWordToggle: some View { Toggle(t("Whole word", "Слово целиком"), isOn: $draft.wholeWord) }
    @ViewBuilder private var buttons: some View {
        if let onCancel { Button(t("Cancel", "Отмена"), action: onCancel).keyboardShortcut(.cancelAction) }
        Button(onCancel == nil ? t("Add", "Добавить") : t("Save", "Сохранить"), action: onSave)
            .keyboardShortcut(isDefault ? .defaultAction : nil)
            .disabled(!draft.canSave || status == .storageError)
    }
}
