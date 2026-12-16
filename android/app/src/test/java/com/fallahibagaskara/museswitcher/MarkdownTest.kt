package com.fallahibagaskara.museswitcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {

    @Test
    fun rawHtmlIsInert() {
        val html = Markdown.renderHtml("<script>alert(1)</script> **bold**")
        assertFalse(html.contains("<script>"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertTrue(html.contains("<strong>bold</strong>"))
    }

    @Test
    fun onlyHttpLinksLinkify() {
        val html = Markdown.renderHtml(
            "[ok](https://example.com) [bad](javascript:alert(1)) [mail](mailto:a@b.c)")
        assertTrue(html.contains("data-open-url=\"https://example.com\""))
        assertFalse(html.contains("javascript:"))
        assertFalse(html.contains("mailto:"))
    }

    @Test
    fun codeFenceAndTableAndListParse() {
        val blocks = Markdown.parse(
            "# Title\n\n```kotlin\nval x = \"<b>\"\n```\n\n- [x] done\n- open\n\n" +
                "| A | B |\n| --- | --- |\n| 1 | 2 |")
        assertTrue(blocks[0] is MdBlock.Heading)
        val code = blocks[1] as MdBlock.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("val x = \"<b>\"", code.text)
        val list = blocks[2] as MdBlock.ListBlock
        assertEquals(listOf(true, null), list.checks)
        val table = blocks[3] as MdBlock.Table
        assertEquals(1, table.rows.size)
        val html = Markdown.renderHtml("```\n<b>\n```")
        assertTrue(html.contains("&lt;b&gt;"))
    }

    @Test
    fun mentionsMatchWholeNamesOnly() {
        val spans = Markdown.parseInline("@Lava cek, @Lavanya jangan", listOf("Lava"))
        assertTrue(spans.any { it is MdSpan.Mention && it.name == "Lava" })
        assertEquals(1, spans.count { it is MdSpan.Mention })
    }

    @Test
    fun plainTextStripsMarkup() {
        assertEquals("Title\n\nbold link",
            Markdown.plainText("# Title\n\n**bold** [link](https://x.dev)"))
    }
}
