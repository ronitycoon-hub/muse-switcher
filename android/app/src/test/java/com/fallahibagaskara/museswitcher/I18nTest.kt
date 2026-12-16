package com.fallahibagaskara.museswitcher

import org.junit.Assert.assertEquals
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
}
