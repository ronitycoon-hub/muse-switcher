import Foundation

/// Safe markdown for team/group bubbles, ported from Android
/// Markdown.kt (desktop src/shared/markdown.ts). The parser produces
/// blocks/spans the native UI renders; raw HTML in a reply is always
/// inert text, and only http/https links are ever linkified.
indirect enum MdSpan: Equatable {
    case text(String)
    case bold([MdSpan])
    case italic([MdSpan])
    case strike([MdSpan])
    case code(String)
    case link(label: [MdSpan], url: String)
    case mention(String)
}

enum MdBlock: Equatable {
    case heading(level: Int, spans: [MdSpan])
    case paragraph(lines: [[MdSpan]])
    case codeBlock(language: String, text: String)
    case quote(lines: [[MdSpan]])
    case list(ordered: Bool, items: [[MdSpan]], checks: [Bool?])
    case table(headers: [[MdSpan]], rows: [[[MdSpan]]])
    case rule
}

enum Markdown {

    static func escapeHtml(_ value: String) -> String {
        value
            .replacingOccurrences(of: "&", with: "&amp;")
            .replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;")
            .replacingOccurrences(of: "\"", with: "&quot;")
    }

    static func safeUrl(_ value: String) -> String? {
        let url = value.trimmingCharacters(in: .whitespacesAndNewlines)
        let lower = url.lowercased()
        return (lower.hasPrefix("https://") || lower.hasPrefix("http://")) ? url : nil
    }

    /// Anchored regex match; returns capture groups (whole match first).
    private static func matchPrefix(_ pattern: String, _ text: String) -> [String]? {
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return nil }
        let ns = text as NSString
        guard let match = regex.firstMatch(
            in: text, range: NSRange(location: 0, length: ns.length)),
            match.range.location == 0 else { return nil }
        return (0..<match.numberOfRanges).map { index in
            let range = match.range(at: index)
            return range.location == NSNotFound ? "" : ns.substring(with: range)
        }
    }

    private static func matchesWhole(_ pattern: String, _ text: String) -> Bool {
        guard let groups = matchPrefix(pattern, text) else { return false }
        return groups[0].count == text.count
    }

    static func parse(_ raw: String, mentionNames: [String] = []) -> [MdBlock] {
        let lines = raw
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
            .components(separatedBy: "\n")
        var out: [MdBlock] = []
        var paragraph: [String] = []
        var quote: [String] = []
        var listOrdered: Bool? = nil
        var listItems: [[MdSpan]] = []
        var listChecks: [Bool?] = []

        func flushParagraph() {
            if paragraph.isEmpty { return }
            out.append(.paragraph(lines: paragraph.map { parseInline($0, mentionNames: mentionNames) }))
            paragraph = []
        }
        func flushQuote() {
            if quote.isEmpty { return }
            out.append(.quote(lines: quote.map { parseInline($0, mentionNames: mentionNames) }))
            quote = []
        }
        func flushList() {
            guard let ordered = listOrdered else { return }
            out.append(.list(ordered: ordered, items: listItems, checks: listChecks))
            listOrdered = nil
            listItems = []
            listChecks = []
        }
        func flushAll() { flushParagraph(); flushList(); flushQuote() }

        var i = 0
        while i < lines.count {
            let line = lines[i]
            let trimmed = line.trimmingCharacters(in: .whitespaces)

            if let fence = matchPrefix("^```([\\w+-]*)\\s*$", trimmed) {
                flushAll()
                var code: [String] = []
                i += 1
                while i < lines.count && lines[i].trimmingCharacters(in: .whitespaces) != "```" {
                    code.append(lines[i])
                    i += 1
                }
                out.append(.codeBlock(
                    language: fence[1].isEmpty ? "code" : fence[1],
                    text: code.joined(separator: "\n")))
                i += 1
                continue
            }
            if trimmed.isEmpty { flushAll(); i += 1; continue }

            if trimmed.contains("|"), i + 1 < lines.count,
               matchesWhole("^\\|?[\\s:|-]+\\|?$", lines[i + 1].trimmingCharacters(in: .whitespaces)),
               lines[i + 1].contains("-") {
                flushAll()
                let headers = splitTableRow(trimmed)
                i += 2
                var rows: [[String]] = []
                while i < lines.count && lines[i].trimmingCharacters(in: .whitespaces).contains("|") {
                    rows.append(splitTableRow(lines[i]))
                    i += 1
                }
                out.append(.table(
                    headers: headers.map { parseInline($0, mentionNames: mentionNames) },
                    rows: rows.map { row in
                        headers.indices.map { index in
                            parseInline(index < row.count ? row[index] : "", mentionNames: mentionNames)
                        }
                    }))
                continue
            }

            if let heading = matchPrefix("^(#{1,6})\\s+(.+)$", trimmed) {
                flushAll()
                out.append(.heading(
                    level: heading[1].count,
                    spans: parseInline(heading[2], mentionNames: mentionNames)))
                i += 1
                continue
            }
            if matchesWhole("^(-{3,}|\\*{3,}|_{3,})$", trimmed) {
                flushAll()
                out.append(.rule)
                i += 1
                continue
            }
            if trimmed.hasPrefix(">") {
                flushParagraph()
                flushList()
                var text = String(trimmed.dropFirst())
                if text.hasPrefix(" ") { text = String(text.dropFirst()) }
                quote.append(text)
                i += 1
                continue
            }
            flushQuote()

            let unordered = matchPrefix("^[-*+]\\s+(.+)$", trimmed)
            let ordered = matchPrefix("^\\d+[.)]\\s+(.+)$", trimmed)
            if unordered != nil || ordered != nil {
                flushParagraph()
                let isOrdered = ordered != nil
                if listOrdered != isOrdered {
                    flushList()
                    listOrdered = isOrdered
                }
                var item = (unordered ?? ordered)![1]
                if let task = matchPrefix("^\\[( |x|X)\\]\\s+(.+)$", item) {
                    listChecks.append(task[1].lowercased() == "x")
                    item = task[2]
                } else {
                    listChecks.append(nil)
                }
                listItems.append(parseInline(item, mentionNames: mentionNames))
                i += 1
                continue
            }
            flushList()
            paragraph.append(line)
            i += 1
        }
        flushAll()
        return out
    }

    private static func splitTableRow(_ line: String) -> [String] {
        var text = line.trimmingCharacters(in: .whitespaces)
        if text.hasPrefix("|") { text = String(text.dropFirst()) }
        if text.hasSuffix("|") { text = String(text.dropLast()) }
        return text.components(separatedBy: "|").map {
            $0.trimmingCharacters(in: .whitespaces)
        }
    }

    static func parseInline(_ raw: String, mentionNames: [String] = []) -> [MdSpan] {
        var spans: [MdSpan] = []
        let mentions = mentionNames
            .filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
            .sorted { $0.count > $1.count }
        let chars = Array(raw)
        var i = 0
        var text = ""

        func flushText() {
            if !text.isEmpty {
                spans.append(.text(text))
                text = ""
            }
        }

        while i < chars.count {
            let rest = String(chars[i...])

            if let code = matchPrefix("^`([^`\\n]+)`", rest) {
                flushText()
                spans.append(.code(code[1]))
                i += code[0].count
                continue
            }
            if let image = matchPrefix("^!\\[([^\\]]*)\\]\\(([^)\\s]+)\\)", rest) {
                flushText()
                let alt = image[1]
                if let url = safeUrl(image[2]) {
                    spans.append(.link(label: [.text(alt.isEmpty ? url : alt)], url: url))
                } else if !alt.isEmpty {
                    spans.append(.text(alt))
                }
                i += image[0].count
                continue
            }
            if let link = matchPrefix("^\\[([^\\]]+)\\]\\(([^)\\s]+)\\)", rest) {
                flushText()
                let label = parseInline(link[1], mentionNames: mentions)
                if let url = safeUrl(link[2]) {
                    spans.append(.link(label: label, url: url))
                } else {
                    spans.append(contentsOf: label)
                }
                i += link[0].count
                continue
            }
            if let bold = matchPrefix("^(\\*\\*|__)([^*_\\n]+)\\1", rest) {
                flushText()
                spans.append(.bold(parseInline(bold[2], mentionNames: mentions)))
                i += bold[0].count
                continue
            }
            if let strike = matchPrefix("^~~([^~\\n]+)~~", rest) {
                flushText()
                spans.append(.strike(parseInline(strike[1], mentionNames: mentions)))
                i += strike[0].count
                continue
            }
            if chars[i] == "@" && !mentions.isEmpty {
                let hit = mentions.first { name in
                    guard rest.hasPrefix("@" + name) else { return false }
                    let afterIndex = name.count + 1
                    if afterIndex >= rest.count { return true }
                    let after = Array(rest)[afterIndex]
                    return !(after.isLetter || after.isNumber || after == "_" || after == "-")
                }
                if let hit {
                    flushText()
                    spans.append(.mention(hit))
                    i += hit.count + 1
                    continue
                }
            }
            if let italic = matchPrefix("^([*_])([^*_\\n]+)\\1", rest),
               i == 0 || !(chars[i - 1].isLetter || chars[i - 1].isNumber) {
                flushText()
                spans.append(.italic(parseInline(italic[2], mentionNames: mentions)))
                i += italic[0].count
                continue
            }
            text.append(chars[i])
            i += 1
        }
        flushText()
        return spans
    }

    /// Escaping HTML serializer (desktop renderMarkdown shape).
    static func renderHtml(_ raw: String, mentionNames: [String] = []) -> String {
        var out = ""
        for block in parse(raw, mentionNames: mentionNames) {
            switch block {
            case .heading(let level, let spans):
                let tag = min(6, level + 2)
                out += "<h\(tag)>\(spansHtml(spans))</h\(tag)>"
            case .paragraph(let lines):
                out += "<p>" + lines.map { spansHtml($0) }.joined(separator: "<br />") + "</p>"
            case .quote(let lines):
                out += "<blockquote>" + lines.map { spansHtml($0) }.joined(separator: "<br />") + "</blockquote>"
            case .codeBlock(let language, let text):
                out += "<div class=\"md-code\"><div class=\"md-code-head\"><span>"
                    + escapeHtml(language) + "</span></div><pre><code>"
                    + escapeHtml(text) + "</code></pre></div>"
            case .list(let ordered, let items, let checks):
                let tag = ordered ? "ol" : "ul"
                out += "<\(tag)>"
                for (index, item) in items.enumerated() {
                    out += "<li>"
                    if index < checks.count, let done = checks[index] {
                        out += "<span class=\"md-task-check\(done ? " done" : "")\"></span>"
                    }
                    out += spansHtml(item) + "</li>"
                }
                out += "</\(tag)>"
            case .table(let headers, let rows):
                out += "<div class=\"md-table-wrap\"><table><thead><tr>"
                for header in headers { out += "<th>\(spansHtml(header))</th>" }
                out += "</tr></thead><tbody>"
                for row in rows {
                    out += "<tr>"
                    for cell in row { out += "<td>\(spansHtml(cell))</td>" }
                    out += "</tr>"
                }
                out += "</tbody></table></div>"
            case .rule:
                out += "<hr />"
            }
        }
        return out
    }

    private static func spansHtml(_ spans: [MdSpan]) -> String {
        spans.map { span in
            switch span {
            case .text(let text): return escapeHtml(text)
            case .bold(let children): return "<strong>\(spansHtml(children))</strong>"
            case .italic(let children): return "<em>\(spansHtml(children))</em>"
            case .strike(let children): return "<del>\(spansHtml(children))</del>"
            case .code(let text): return "<code>\(escapeHtml(text))</code>"
            case .link(let label, let url):
                return "<a href=\"#\" data-open-url=\"\(escapeHtml(url))\">\(spansHtml(label))</a>"
            case .mention(let name):
                return "<span class=\"md-mention\">@\(escapeHtml(name))</span>"
            }
        }.joined()
    }

    /// Plain text of a markdown reply, for quotes and previews.
    static func plainText(_ raw: String) -> String {
        func spansText(_ spans: [MdSpan]) -> String {
            spans.map { span in
                switch span {
                case .text(let text): return text
                case .bold(let children): return spansText(children)
                case .italic(let children): return spansText(children)
                case .strike(let children): return spansText(children)
                case .code(let text): return text
                case .link(let label, _): return spansText(label)
                case .mention(let name): return "@\(name)"
                }
            }.joined()
        }
        return parse(raw).map { block -> String in
            switch block {
            case .heading(_, let spans): return spansText(spans)
            case .paragraph(let lines): return lines.map { spansText($0) }.joined(separator: "\n")
            case .quote(let lines): return lines.map { spansText($0) }.joined(separator: "\n")
            case .codeBlock(_, let text): return text
            case .list(_, let items, _): return items.map { spansText($0) }.joined(separator: "\n")
            case .table(let headers, let rows):
                return ([headers] + rows).map { row in
                    row.map { spansText($0) }.joined(separator: " | ")
                }.joined(separator: "\n")
            case .rule: return ""
            }
        }.filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
            .joined(separator: "\n\n")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
