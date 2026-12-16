package com.fallahibagaskara.museswitcher

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class I18nTest {

    @Test
    fun fixedPreferencesResolve() {
        assertEquals(Lang.EN, Lang.resolve("en-US"))
        assertEquals(Lang.ID, Lang.resolve("id-ID"))
        assertEquals(Lang.ZH, Lang.resolve("zh-CN"))
    }

    @Test
    fun doneLabelIsSelesai() {
        // The task board done label in Indonesian is Selesai, locked.
        val done = helpSections.first { it.id == "tasks" }
        assertEquals(true, done.body.second.any { it.contains("Selesai") })
    }

    @Test
    fun helpCoversTeamVsGroup() {
        val ids = helpSections.map { it.id }
        assertEquals(true, "team-vs-group" in ids)
        assertEquals(true, "team-chat" in ids)
        assertEquals(true, "tasks" in ids)
        // No desktop-only office section on the phone.
        assertEquals(false, "office" in ids)
    }

    @Test
    fun helpIsCompleteInThreeLanguages() {
        for (section in helpSections) {
            for (text in listOf(section.title, section.summary)) {
                assertTrue(section.id, text.first.isNotBlank())
                assertTrue(section.id, text.second.isNotBlank())
                assertTrue(section.id, text.third.isNotBlank())
            }
            val body = section.body
            assertEquals(section.id, body.first.size, body.second.size)
            assertEquals(section.id, body.first.size, body.third.size)
            for (lines in listOf(body.first, body.second, body.third)) {
                assertTrue(section.id, lines.isNotEmpty())
                assertTrue(section.id, lines.all { it.isNotBlank() })
            }
            section.bullets?.let { bullets ->
                assertEquals(section.id, bullets.first.size, bullets.second.size)
                assertEquals(section.id, bullets.first.size, bullets.third.size)
                for (lines in listOf(bullets.first, bullets.second, bullets.third)) {
                    assertTrue(section.id, lines.all { it.isNotBlank() })
                }
            }
        }
    }

    @Test
    fun enumAndTaskLabelsArePresent() {
        // English is the default before Lang.init, so labels read in
        // English here; the source scan below proves the other two
        // languages are filled in at every L(...) call site.
        for (status in GroupChatStatus.values()) {
            assertTrue(status.name, status.label.isNotBlank())
        }
        for (mode in GroupWorkflowMode.values()) {
            assertTrue(mode.name, mode.label.isNotBlank())
        }
        for (status in TeamLogic.taskStatuses) {
            assertTrue(status, TeamLogic.statusLabel(status).isNotBlank())
        }
        assertEquals("Done", TeamLogic.statusLabel("done"))
    }

    /**
     * Every L("en", "id", "zh") call in the main sources carries
     * three non-blank strings. This is the regression net for the
     * old English-only Android strings: a new user-facing string
     * added through L(...) cannot silently ship untranslated.
     */
    @Test
    fun everyLocalizedCallHasThreeLanguages() {
        var calls = 0
        for (file in mainSources()) {
            val src = file.readText()
            var i = 0
            while (i < src.length) {
                val at = src.indexOf("L(\"", i)
                if (at < 0) break
                i = at + 3
                // Word boundary: skip calls like fooL("...").
                if (at > 0 && (src[at - 1].isLetterOrDigit() || src[at - 1] == '_')) {
                    continue
                }
                val args = parseStringArgs(src, at + 2)
                if (args == null) {
                    fail("${file.name}:${lineOf(src, at)}: L(...) must take " +
                        "three string literals (en, id, zh)")
                }
                calls++
                val where = "${file.name}:${lineOf(src, at)}"
                assertEquals(where, 3, args!!.size)
                for (arg in args) assertTrue(where, arg.isNotBlank())
            }
        }
        assertTrue("expected hundreds of L(...) calls, found $calls", calls > 100)
    }

    /**
     * No UI sink takes a bare English literal. Product names,
     * protocol names, symbols, and format examples are allowlisted;
     * everything else must go through L(...).
     */
    @Test
    fun noHardcodedUiStrings() {
        val sinks = Regex(
            """\b(toast|toastOnMain|alert|confirm|button|textButton|label|""" +
                """mutedLabel|whiteLabel|input|passwordInput|chip|check|badge|""" +
                """header|section|step|bullet|note|title|ghostPillButton|""" +
                """whitePillButton|setTitle|setMessage|setPositiveButton|""" +
                """setNegativeButton|setNeutralButton|setContentTitle|""" +
                """setContentText)\((\d+,\s*)?"((?:\\.|[^"\\])*)"""")
        val allowed = setOf(
            "", "OK", "Muse Switcher", "HTTP", "SOCKS5",
            "http://user:pass@gate.example.com:8080",
            "socks5://user:pass@gate.example.com:1080",
            "gate.example.com:8080:user:pass",
            "  \${acc.name}", "•  \$bullet")
        val offenders = mutableListOf<String>()
        for (file in mainSources()) {
            val src = file.readText()
            for (match in sinks.findAll(src)) {
                val text = match.groupValues[3]
                if (text in allowed) continue
                // Symbols, emoji, and pure templates carry no words.
                if (!text.contains(Regex("[A-Za-z]{2,}"))) continue
                if (text.startsWith("$")) continue
                offenders.add(
                    "${file.name}:${lineOf(src, match.range.first)}: \"$text\"")
            }
        }
        assertTrue(
            "hardcoded UI strings (wrap in L(en, id, zh)):\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty())
    }

    private fun mainSources(): List<File> {
        val rel = "java/com/fallahibagaskara/museswitcher"
        val roots = listOf(
            File("src/main/$rel"),
            File("app/src/main/$rel"),
            File("android/app/src/main/$rel"))
        val dir = roots.firstOrNull { it.isDirectory }
            ?: throw AssertionError(
                "main sources not found from ${File(".").absolutePath}")
        return dir.listFiles { f -> f.extension == "kt" }!!.sortedBy { it.name }
    }

    private fun lineOf(src: String, at: Int): Int =
        src.substring(0, at).count { it == '\n' } + 1

    /**
     * Parses the string-literal arguments of a call whose opening
     * paren is just before [from]. Handles escapes and ${...}
     * templates with nested strings. Returns null when an argument
     * is not a plain string literal.
     */
    private fun parseStringArgs(src: String, from: Int): List<String>? {
        val args = mutableListOf<String>()
        var i = from
        while (true) {
            while (i < src.length && src[i].isWhitespace()) i++
            if (i >= src.length || src[i] != '"') return null
            val (value, next) = parseString(src, i) ?: return null
            args.add(value)
            i = next
            while (i < src.length && src[i].isWhitespace()) i++
            if (i < src.length && src[i] == ',') {
                i++
                continue
            }
            return if (i < src.length && src[i] == ')') args else null
        }
    }

    /** Returns the literal text and the index just past its closing quote. */
    private fun parseString(src: String, from: Int): Pair<String, Int>? {
        val out = StringBuilder()
        var i = from + 1
        while (i < src.length) {
            val c = src[i]
            when {
                c == '\\' -> {
                    if (i + 1 >= src.length) return null
                    out.append(src[i + 1])
                    i += 2
                }
                c == '"' -> return out.toString() to i + 1
                c == '$' && i + 1 < src.length && src[i + 1] == '{' -> {
                    // Template: copy verbatim, tracking nested strings.
                    var depth = 0
                    var j = i + 1
                    while (j < src.length) {
                        when (src[j]) {
                            '"' -> {
                                val nested = parseString(src, j) ?: return null
                                j = nested.second
                                continue
                            }
                            '{' -> depth++
                            '}' -> {
                                depth--
                                if (depth == 0) break
                            }
                        }
                        j++
                    }
                    if (j >= src.length) return null
                    out.append(src.substring(i, j + 1))
                    i = j + 1
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return null
    }
}
