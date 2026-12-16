package com.fallahibagaskara.museswitcher

/**
 * Safe markdown for team/group bubbles, ported from the desktop
 * src/shared/markdown.ts. Pure Kotlin (no Android types): the parser
 * produces blocks/spans the native UI renders, and renderHtml is the
 * escaping serializer. Raw HTML in a reply is always inert text, and
 * only http/https links are ever linkified.
 */
sealed class MdSpan {
    data class Text(val text: String) : MdSpan()
    data class Bold(val children: List<MdSpan>) : MdSpan()
    data class Italic(val children: List<MdSpan>) : MdSpan()
    data class Strike(val children: List<MdSpan>) : MdSpan()
    data class Code(val text: String) : MdSpan()
    data class Link(val label: List<MdSpan>, val url: String) : MdSpan()
    data class Mention(val name: String) : MdSpan()
}

sealed class MdBlock {
    data class Heading(val level: Int, val spans: List<MdSpan>) : MdBlock()
    data class Paragraph(val lines: List<List<MdSpan>>) : MdBlock()
    data class CodeBlock(val language: String, val text: String) : MdBlock()
    data class Quote(val lines: List<List<MdSpan>>) : MdBlock()
    data class ListBlock(
        val ordered: Boolean,
        val items: List<List<MdSpan>>,
        val checks: List<Boolean?>
    ) : MdBlock()
    data class Table(
        val headers: List<List<MdSpan>>,
        val rows: List<List<List<MdSpan>>>
    ) : MdBlock()
    object Rule : MdBlock()
}

object Markdown {

    fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    /** Only http/https ever becomes a link (desktop also allowed mailto). */
    fun safeUrl(value: String): String? {
        val url = value.trim()
        return if (url.startsWith("https://", true) ||
            url.startsWith("http://", true)) url else null
    }

    fun parse(raw: String, mentionNames: List<String> = emptyList()): List<MdBlock> {
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val out = mutableListOf<MdBlock>()
        var paragraph = mutableListOf<String>()
        var quote = mutableListOf<String>()
        var listOrdered: Boolean? = null
        var listItems = mutableListOf<List<MdSpan>>()
        var listChecks = mutableListOf<Boolean?>()

        fun flushParagraph() {
            if (paragraph.isEmpty()) return
            out.add(MdBlock.Paragraph(
                paragraph.map { parseInline(it, mentionNames) }))
            paragraph = mutableListOf()
        }
        fun flushQuote() {
            if (quote.isEmpty()) return
            out.add(MdBlock.Quote(quote.map { parseInline(it, mentionNames) }))
            quote = mutableListOf()
        }
        fun flushList() {
            val ordered = listOrdered ?: return
            out.add(MdBlock.ListBlock(ordered, listItems, listChecks))
            listOrdered = null
            listItems = mutableListOf()
            listChecks = mutableListOf()
        }
        fun flushAll() { flushParagraph(); flushList(); flushQuote() }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            val fence = Regex("^```([\\w+-]*)\\s*$").matchEntire(trimmed)
            if (fence != null) {
                flushAll()
                val code = mutableListOf<String>()
                i++
                while (i < lines.size && lines[i].trim() != "```") {
                    code.add(lines[i]); i++
                }
                out.add(MdBlock.CodeBlock(
                    fence.groupValues[1].ifEmpty { "code" },
                    code.joinToString("\n")))
                i++
                continue
            }
            if (trimmed.isEmpty()) { flushAll(); i++; continue }

            if (trimmed.contains("|") && i + 1 < lines.size &&
                Regex("^\\|?[\\s:|-]+\\|?$").matches(lines[i + 1].trim()) &&
                lines[i + 1].contains("-")) {
                flushAll()
                val headers = splitTableRow(trimmed)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().contains("|")) {
                    rows.add(splitTableRow(lines[i])); i++
                }
                out.add(MdBlock.Table(
                    headers.map { parseInline(it, mentionNames) },
                    rows.map { row ->
                        headers.indices.map { idx ->
                            parseInline(row.getOrElse(idx) { "" }, mentionNames)
                        }
                    }))
                continue
            }

            val heading = Regex("^(#{1,6})\\s+(.+)$").matchEntire(trimmed)
            if (heading != null) {
                flushAll()
                out.add(MdBlock.Heading(
                    heading.groupValues[1].length,
                    parseInline(heading.groupValues[2], mentionNames)))
                i++; continue
            }
            if (Regex("^(-{3,}|\\*{3,}|_{3,})$").matches(trimmed)) {
                flushAll(); out.add(MdBlock.Rule); i++; continue
            }
            if (trimmed.startsWith(">")) {
                flushParagraph(); flushList()
                quote.add(trimmed.replace(Regex("^>\\s?"), ""))
                i++; continue
            }
            flushQuote()

            val unordered = Regex("^[-*+]\\s+(.+)$").matchEntire(trimmed)
            val ordered = Regex("^\\d+[.)]\\s+(.+)$").matchEntire(trimmed)
            if (unordered != null || ordered != null) {
                flushParagraph()
                val isOrdered = ordered != null
                if (listOrdered != isOrdered) {
                    flushList(); listOrdered = isOrdered
                }
                var item = (unordered ?: ordered)!!.groupValues[1]
                val task = Regex("^\\[( |x|X)\\]\\s+(.+)$").matchEntire(item)
                if (task != null) {
                    listChecks.add(task.groupValues[1].lowercase() == "x")
                    item = task.groupValues[2]
                } else {
                    listChecks.add(null)
                }
                listItems.add(parseInline(item, mentionNames))
                i++; continue
            }
            flushList()
            paragraph.add(line)
            i++
        }
        flushAll()
        return out
    }

    private fun splitTableRow(line: String): List<String> =
        line.trim().removePrefix("|").removeSuffix("|")
            .split("|").map { it.trim() }

    /**
     * Inline spans. Code spans are literal; links/images need a safe
     * URL or degrade to their label; mentions match whole names.
     */
    fun parseInline(raw: String, mentionNames: List<String> = emptyList()): List<MdSpan> {
        val spans = mutableListOf<MdSpan>()
        val mentions = mentionNames.filter { it.isNotBlank() }
            .sortedByDescending { it.length }
        var i = 0
        val text = StringBuilder()
        fun flushText() {
            if (text.isNotEmpty()) {
                spans.add(MdSpan.Text(text.toString())); text.clear()
            }
        }
        while (i < raw.length) {
            val rest = raw.substring(i)
            val code = Regex("^`([^`\\n]+)`").find(rest)
            if (code != null) {
                flushText(); spans.add(MdSpan.Code(code.groupValues[1]))
                i += code.value.length; continue
            }
            val image = Regex("^!\\[([^\\]]*)\\]\\(([^)\\s]+)\\)").find(rest)
            if (image != null) {
                flushText()
                val url = safeUrl(image.groupValues[2])
                val alt = image.groupValues[1]
                if (url != null) {
                    spans.add(MdSpan.Link(
                        listOf(MdSpan.Text(alt.ifEmpty { url })), url))
                } else if (alt.isNotEmpty()) {
                    spans.add(MdSpan.Text(alt))
                }
                i += image.value.length; continue
            }
            val link = Regex("^\\[([^\\]]+)\\]\\(([^)\\s]+)\\)").find(rest)
            if (link != null) {
                flushText()
                val url = safeUrl(link.groupValues[2])
                val label = parseInline(link.groupValues[1], mentions)
                if (url != null) spans.add(MdSpan.Link(label, url))
                else spans.addAll(label)
                i += link.value.length; continue
            }
            val bold = Regex("^(\\*\\*|__)([^*_\\n]+)\\1").find(rest)
            if (bold != null) {
                flushText()
                spans.add(MdSpan.Bold(
                    parseInline(bold.groupValues[2], mentions)))
                i += bold.value.length; continue
            }
            val strike = Regex("^~~([^~\\n]+)~~").find(rest)
            if (strike != null) {
                flushText()
                spans.add(MdSpan.Strike(
                    parseInline(strike.groupValues[1], mentions)))
                i += strike.value.length; continue
            }
            if (raw[i] == '@' && mentions.isNotEmpty()) {
                val hit = mentions.firstOrNull { name ->
                    rest.startsWith("@$name") && run {
                        val after = rest.getOrNull(name.length + 1)
                        after == null ||
                            !(after.isLetterOrDigit() || after == '_' || after == '-')
                    }
                }
                if (hit != null) {
                    flushText(); spans.add(MdSpan.Mention(hit))
                    i += hit.length + 1; continue
                }
            }
            val italic = Regex("^([*_])([^*_\\n]+)\\1").find(rest)
            if (italic != null && (i == 0 || !raw[i - 1].isLetterOrDigit())) {
                flushText()
                spans.add(MdSpan.Italic(
                    parseInline(italic.groupValues[2], mentions)))
                i += italic.value.length; continue
            }
            text.append(raw[i]); i++
        }
        flushText()
        return spans
    }

    /** Escaping HTML serializer (desktop renderMarkdown shape). */
    fun renderHtml(raw: String, mentionNames: List<String> = emptyList()): String {
        val out = StringBuilder()
        for (block in parse(raw, mentionNames)) {
            when (block) {
                is MdBlock.Heading -> {
                    val level = minOf(6, block.level + 2)
                    out.append("<h$level>").append(spansHtml(block.spans))
                        .append("</h$level>")
                }
                is MdBlock.Paragraph -> out.append("<p>")
                    .append(block.lines.joinToString("<br />") { spansHtml(it) })
                    .append("</p>")
                is MdBlock.Quote -> out.append("<blockquote>")
                    .append(block.lines.joinToString("<br />") { spansHtml(it) })
                    .append("</blockquote>")
                is MdBlock.CodeBlock -> out.append("<div class=\"md-code\">")
                    .append("<div class=\"md-code-head\"><span>")
                    .append(escapeHtml(block.language)).append("</span></div>")
                    .append("<pre><code>").append(escapeHtml(block.text))
                    .append("</code></pre></div>")
                is MdBlock.ListBlock -> {
                    val tag = if (block.ordered) "ol" else "ul"
                    out.append("<$tag>")
                    block.items.forEachIndexed { index, item ->
                        out.append("<li>")
                        block.checks.getOrNull(index)?.let { done ->
                            out.append("<span class=\"md-task-check")
                                .append(if (done) " done" else "")
                                .append("\"></span>")
                        }
                        out.append(spansHtml(item)).append("</li>")
                    }
                    out.append("</$tag>")
                }
                is MdBlock.Table -> {
                    out.append("<div class=\"md-table-wrap\"><table><thead><tr>")
                    block.headers.forEach {
                        out.append("<th>").append(spansHtml(it)).append("</th>")
                    }
                    out.append("</tr></thead><tbody>")
                    block.rows.forEach { row ->
                        out.append("<tr>")
                        row.forEach {
                            out.append("<td>").append(spansHtml(it)).append("</td>")
                        }
                        out.append("</tr>")
                    }
                    out.append("</tbody></table></div>")
                }
                MdBlock.Rule -> out.append("<hr />")
            }
        }
        return out.toString()
    }

    private fun spansHtml(spans: List<MdSpan>): String =
        spans.joinToString("") { span ->
            when (span) {
                is MdSpan.Text -> escapeHtml(span.text)
                is MdSpan.Bold -> "<strong>${spansHtml(span.children)}</strong>"
                is MdSpan.Italic -> "<em>${spansHtml(span.children)}</em>"
                is MdSpan.Strike -> "<del>${spansHtml(span.children)}</del>"
                is MdSpan.Code -> "<code>${escapeHtml(span.text)}</code>"
                is MdSpan.Link ->
                    "<a href=\"#\" data-open-url=\"${escapeHtml(span.url)}\">" +
                        spansHtml(span.label) + "</a>"
                is MdSpan.Mention ->
                    "<span class=\"md-mention\">@${escapeHtml(span.name)}</span>"
            }
        }

    /** Plain text of a markdown reply, for quotes and previews. */
    fun plainText(raw: String): String {
        fun spansText(spans: List<MdSpan>): String = spans.joinToString("") {
            when (it) {
                is MdSpan.Text -> it.text
                is MdSpan.Bold -> spansText(it.children)
                is MdSpan.Italic -> spansText(it.children)
                is MdSpan.Strike -> spansText(it.children)
                is MdSpan.Code -> it.text
                is MdSpan.Link -> spansText(it.label)
                is MdSpan.Mention -> "@${it.name}"
            }
        }
        return parse(raw).map { block ->
            when (block) {
                is MdBlock.Heading -> spansText(block.spans)
                is MdBlock.Paragraph ->
                    block.lines.joinToString("\n") { spansText(it) }
                is MdBlock.Quote ->
                    block.lines.joinToString("\n") { spansText(it) }
                is MdBlock.CodeBlock -> block.text
                is MdBlock.ListBlock ->
                    block.items.joinToString("\n") { spansText(it) }
                is MdBlock.Table ->
                    (listOf(block.headers) + block.rows).joinToString("\n") { row ->
                        row.joinToString(" | ") { spansText(it) }
                    }
                MdBlock.Rule -> ""
            }
        }.filter { it.isNotBlank() }.joinToString("\n\n").trim()
    }
}
