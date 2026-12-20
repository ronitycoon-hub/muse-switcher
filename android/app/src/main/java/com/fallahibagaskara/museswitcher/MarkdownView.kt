package com.fallahibagaskara.museswitcher

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Native rendering of Markdown blocks for chat bubbles. Links open in
 * the browser and only ever carry the http/https URLs the parser
 * already vetted; mentions take the member's color.
 */
class MarkdownView(private val ui: Ui) {

    private var linkColor: Int = ui.accent

    fun render(
        raw: String,
        mentionColors: Map<String, Int> = emptyMap(),
        textColor: Int = ui.text,
        linkColor: Int = ui.accent
    ): View {
        this.linkColor = linkColor
        val col = ui.column()
        val blocks = Markdown.parse(raw, mentionColors.keys.toList())
        blocks.forEachIndexed { index, block ->
            if (index > 0) col.addView(ui.spacer(8))
            col.addView(blockView(block, mentionColors, textColor))
        }
        if (blocks.isEmpty()) col.addView(ui.label("", 14f, textColor))
        return col
    }

    private fun blockView(
        block: MdBlock, mentionColors: Map<String, Int>, textColor: Int
    ): View = when (block) {
        is MdBlock.Heading -> spanText(
            listOf(block.spans), mentionColors,
            if (block.level <= 2) 17f else 15f, textColor, bold = true)
        is MdBlock.Paragraph -> spanText(
            block.lines, mentionColors, 14f, textColor)
        is MdBlock.Quote -> {
            val row = ui.row()
            row.addView(View(ui.activity).apply {
                setBackgroundColor(ui.muted)
                layoutParams = LinearLayout.LayoutParams(ui.dp(3), ui.match)
            })
            val body = spanText(block.lines, mentionColors, 14f, ui.muted)
            row.addView(body, ui.lp(0, weight = 1f, start = 10))
            row
        }
        is MdBlock.CodeBlock -> codeView(block)
        is MdBlock.ListBlock -> listView(block, mentionColors, textColor)
        is MdBlock.Table -> tableView(block, mentionColors, textColor)
        MdBlock.Rule -> ui.hairline(ui.line)
    }

    private fun codeView(block: MdBlock.CodeBlock): View {
        val col = ui.column()
        col.background = ui.rounded(ui.mint, 12, ui.ink)
        col.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(10))
        val head = ui.row()
        head.addView(ui.mutedLabel(block.language, 11f), ui.lp(0, weight = 1f))
        val copy = ui.textButton(L("Copy", "Salin", "复制")) {
            val cm = ui.activity.getSystemService(Context.CLIPBOARD_SERVICE)
                as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Muse Switcher", block.text))
            Toast.makeText(ui.activity,
                L("Copied.", "Tersalin.", "已复制。"), Toast.LENGTH_SHORT).show()
        }
        head.addView(copy)
        col.addView(head)
        val code = TextView(ui.activity).apply {
            text = block.text
            textSize = 13f
            setTextColor(ui.text)
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setLineSpacing(0f, 1.15f)
        }
        col.addView(HorizontalScrollView(ui.activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(code)
        })
        return col
    }

    private fun listView(
        block: MdBlock.ListBlock,
        mentionColors: Map<String, Int>, textColor: Int
    ): View {
        val col = ui.column()
        block.items.forEachIndexed { index, item ->
            val row = ui.row()
            row.gravity = Gravity.TOP
            val check = block.checks.getOrNull(index)
            val marker = when {
                check == true -> "☑"
                check == false -> "☐"
                block.ordered -> "${index + 1}."
                else -> "•"
            }
            row.addView(ui.label(marker, 14f, textColor),
                ui.lp(ui.dp(28)))
            row.addView(spanText(listOf(item), mentionColors, 14f, textColor),
                ui.lp(0, weight = 1f))
            col.addView(row)
            if (index < block.items.size - 1) col.addView(ui.spacer(4))
        }
        return col
    }

    private fun tableView(
        block: MdBlock.Table,
        mentionColors: Map<String, Int>, textColor: Int
    ): View {
        val col = ui.column()
        col.background = ui.rounded(ui.card, 12, ui.line)
        col.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
        fun rowView(cells: List<List<MdSpan>>, bold: Boolean): View {
            val row = ui.row()
            row.gravity = Gravity.TOP
            cells.forEach { cell ->
                row.addView(
                    spanText(listOf(cell), mentionColors, 13f, textColor, bold),
                    ui.lp(ui.dp(120), end = 10))
            }
            return row
        }
        col.addView(rowView(block.headers, bold = true))
        col.addView(ui.spacer(6))
        col.addView(ui.hairline(ui.line))
        block.rows.forEach { row ->
            col.addView(ui.spacer(6))
            col.addView(rowView(row, bold = false))
        }
        return HorizontalScrollView(ui.activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(col)
        }
    }

    private fun spanText(
        lines: List<List<MdSpan>>,
        mentionColors: Map<String, Int>,
        size: Float, textColor: Int, bold: Boolean = false
    ): TextView {
        val builder = SpannableStringBuilder()
        lines.forEachIndexed { index, spans ->
            if (index > 0) builder.append("\n")
            appendSpans(builder, spans, mentionColors)
        }
        return TextView(ui.activity).apply {
            text = builder
            textSize = size * ui.textScale
            setTextColor(textColor)
            // Same handwriting font as the rest of the app (and the blog).
            typeface = ui.hand
            if (bold) paint.isFakeBoldText = true
            setLineSpacing(ui.dp(2).toFloat(), 1.2f)
            setTextIsSelectable(true)
            movementMethod = android.text.method.LinkMovementMethod.getInstance()
            highlightColor = Color.TRANSPARENT
        }
    }

    private fun appendSpans(
        builder: SpannableStringBuilder,
        spans: List<MdSpan>,
        mentionColors: Map<String, Int>
    ) {
        for (span in spans) {
            val start = builder.length
            when (span) {
                is MdSpan.Text -> builder.append(span.text)
                is MdSpan.Bold -> {
                    appendSpans(builder, span.children, mentionColors)
                    builder.setSpan(StyleSpan(Typeface.BOLD), start,
                        builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                is MdSpan.Italic -> {
                    appendSpans(builder, span.children, mentionColors)
                    builder.setSpan(StyleSpan(Typeface.ITALIC), start,
                        builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                is MdSpan.Strike -> {
                    appendSpans(builder, span.children, mentionColors)
                    builder.setSpan(StrikethroughSpan(), start,
                        builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                is MdSpan.Code -> {
                    builder.append(span.text)
                    builder.setSpan(TypefaceSpan("monospace"), start,
                        builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(BackgroundColorSpan(ui.yellow), start,
                        builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                is MdSpan.Link -> {
                    appendSpans(builder, span.label, mentionColors)
                    val url = span.url
                    builder.setSpan(object : ClickableSpan() {
                        override fun onClick(widget: View) {
                            try {
                                ui.activity.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            } catch (e: Exception) { /* no browser */ }
                        }
                        override fun updateDrawState(ds: android.text.TextPaint) {
                            ds.color = linkColor
                            ds.isUnderlineText = true
                        }
                    }, start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(UnderlineSpan(), start, builder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                is MdSpan.Mention -> {
                    builder.append("@").append(span.name)
                    val color = mentionColors[span.name] ?: ui.accent
                    builder.setSpan(ForegroundColorSpan(color), start,
                        builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    builder.setSpan(StyleSpan(Typeface.BOLD), start,
                        builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
    }
}
