import SwiftUI
import UIKit

/// Native rendering of the safe Markdown parser's blocks/spans.
/// Raw HTML never reaches a web view; links only open http/https.
struct MarkdownView: View {
    let text: String
    var mentionColors: [String: Color] = [:]
    var baseColor: Color = .primary
    var linkColor: Color = .accentColor

    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ForEach(Array(Markdown.parse(text, mentionNames: Array(mentionColors.keys)).enumerated()),
                    id: \.offset) { _, block in
                blockView(block)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private func blockView(_ block: MdBlock) -> some View {
        switch block {
        case .heading(let level, let spans):
            spansText(spans)
                .font(level <= 2 ? .title3.weight(.bold) : .headline)
                .foregroundStyle(baseColor)
        case .paragraph(let lines):
            VStack(alignment: .leading, spacing: 2) {
                ForEach(Array(lines.enumerated()), id: \.offset) { _, line in
                    spansText(line).foregroundStyle(baseColor)
                }
            }
        case .quote(let lines):
            HStack(alignment: .top, spacing: 10) {
                RoundedRectangle(cornerRadius: 2)
                    .fill(baseColor.opacity(0.35))
                    .frame(width: 3)
                VStack(alignment: .leading, spacing: 2) {
                    ForEach(Array(lines.enumerated()), id: \.offset) { _, line in
                        spansText(line).foregroundStyle(baseColor.opacity(0.85))
                    }
                }
            }
        case .codeBlock(let language, let code):
            VStack(alignment: .leading, spacing: 0) {
                HStack {
                    Text(language)
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(.secondary)
                    Spacer()
                    Button {
                        UIPasteboard.general.string = code
                    } label: {
                        Image(systemName: "doc.on.doc")
                            .font(.caption)
                    }
                    .frame(minWidth: 44, minHeight: 32)
                    .accessibilityLabel(tr("Copy code"))
                }
                .padding(.horizontal, 10)
                ScrollView(.horizontal, showsIndicators: false) {
                    Text(code)
                        .font(.system(.caption, design: .monospaced))
                        .foregroundStyle(baseColor)
                        .textSelection(.enabled)
                        .padding(.horizontal, 10)
                        .padding(.bottom, 10)
                }
            }
            .background(
                RoundedRectangle(cornerRadius: 10)
                    .fill(Color.primary.opacity(0.07)))
        case .list(let ordered, let items, let checks):
            VStack(alignment: .leading, spacing: 4) {
                ForEach(Array(items.enumerated()), id: \.offset) { index, item in
                    HStack(alignment: .top, spacing: 8) {
                        if index < checks.count, let done = checks[index] {
                            Image(systemName: done ? "checkmark.square.fill" : "square")
                                .foregroundStyle(done ? Color.green : baseColor.opacity(0.6))
                                .font(.subheadline)
                        } else {
                            Text(ordered ? "\(index + 1)." : "•")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(baseColor.opacity(0.7))
                                .frame(minWidth: 18, alignment: .trailing)
                        }
                        spansText(item).foregroundStyle(baseColor)
                    }
                }
            }
        case .table(let headers, let rows):
            ScrollView(.horizontal, showsIndicators: false) {
                Grid(alignment: .leading, horizontalSpacing: 14, verticalSpacing: 6) {
                    GridRow {
                        ForEach(Array(headers.enumerated()), id: \.offset) { _, header in
                            spansText(header)
                                .font(.subheadline.weight(.bold))
                                .foregroundStyle(baseColor)
                        }
                    }
                    Divider()
                    ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                        GridRow {
                            ForEach(Array(row.enumerated()), id: \.offset) { _, cell in
                                spansText(cell).foregroundStyle(baseColor)
                            }
                        }
                    }
                }
                .padding(10)
            }
            .background(
                RoundedRectangle(cornerRadius: 10)
                    .fill(Color.primary.opacity(0.05)))
        case .rule:
            Divider()
        }
    }

    private func spansText(_ spans: [MdSpan]) -> Text {
        spans.reduce(Text("")) { result, span in
            result + spanText(span)
        }
    }

    private func spanText(_ span: MdSpan) -> Text {
        switch span {
        case .text(let text):
            return Text(text)
        case .bold(let children):
            return spansText(children).bold()
        case .italic(let children):
            return spansText(children).italic()
        case .strike(let children):
            return spansText(children).strikethrough()
        case .code(let text):
            return Text(text)
                .font(.system(.subheadline, design: .monospaced))
                .foregroundColor(baseColor)
        case .link(let label, let url):
            // AttributedString link, http/https only (parser enforced).
            if let parsed = URL(string: url),
               parsed.scheme == "https" || parsed.scheme == "http" {
                var attributed = AttributedString(spansPlain(label))
                attributed.link = parsed
                attributed.foregroundColor = linkColor
                attributed.underlineStyle = .single
                return Text(attributed)
            }
            return spansText(label)
        case .mention(let name):
            return Text("@\(name)")
                .bold()
                .foregroundColor(mentionColors[name] ?? linkColor)
        }
    }

    private func spansPlain(_ spans: [MdSpan]) -> String {
        spans.map { span in
            switch span {
            case .text(let text): return text
            case .bold(let children): return spansPlain(children)
            case .italic(let children): return spansPlain(children)
            case .strike(let children): return spansPlain(children)
            case .code(let text): return text
            case .link(let label, _): return spansPlain(label)
            case .mention(let name): return "@\(name)"
            }
        }.joined()
    }
}
