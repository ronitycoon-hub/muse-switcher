package com.fallahibagaskara.museswitcher

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoreFilesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun corruptMainRestoresBackupAndQuarantines() {
        val dir = tmp.newFolder()
        StoreFiles.writeJson(dir, "groups.json", JSONObject().put("v", 1))
        StoreFiles.writeJson(dir, "groups.json", JSONObject().put("v", 2))
        // .bak now holds v1; corrupt the live file.
        File(dir, "groups.json").writeText("{not json")
        val read = StoreFiles.readJson(dir, "groups.json")
        assertNotNull(read)
        assertEquals(1, read!!.optInt("v"))
        // Live file restored from backup, corrupt copy quarantined.
        assertEquals(1, JSONObject(File(dir, "groups.json").readText()).optInt("v"))
        assertTrue(dir.listFiles()!!.any { it.name.contains(".unreadable-") })
    }

    @Test
    fun corruptMainAndBackupReturnsNull() {
        val dir = tmp.newFolder()
        File(dir, "accounts.json").writeText("nope")
        File(dir, "accounts.json.bak").writeText("also nope")
        assertNull(StoreFiles.readJson(dir, "accounts.json"))
        assertTrue(dir.listFiles()!!.count { it.name.contains(".unreadable-") } == 2)
    }

    @Test
    fun missingFileReturnsNull() {
        assertNull(StoreFiles.readJson(tmp.newFolder(), "groups.json"))
    }

    @Test
    fun oldGroupJsonMigratesWithTeamDefaults() {
        // groups.json written before rooms existed: no team fields.
        val old = JSONObject(
            """{"id":"g1","name":"Old","members":[{"accountId":"a","role":"critic"}],
               "sharedContext":"ctx","workflowMode":"parallel","maxRelayHops":2,
               "messages":[{"id":"m1","isUser":true,"senderName":"Me",
                 "content":"hi","date":1,"status":"DONE","targets":["a"]}],
               "createdAt":1}""")
        val group = GroupChatGroup.fromJson(old)
        assertEquals(GroupWorkflowMode.PARALLEL, group.workflowMode)
        assertFalse(group.isTeam)
        assertNull(group.orchestratorId)
        assertTrue(group.profiles.isEmpty())
        assertTrue(group.tasks.isEmpty())
        assertEquals(1, group.messages.size)
        assertNull(group.messages[0].replyToId)
        assertTrue(group.messages[0].reactions.isEmpty())

        // Round-trip keeps the new fields.
        group.workflowMode = GroupWorkflowMode.ROOM
        group.orchestratorId = "a"
        group.profiles = TeamLogic.defaultProfiles(listOf("a" to "Roxxane"))
        group.tasks.add(TeamTask(id = "t1", title = "Build", ownerId = "a"))
        group.messages[0].pinned = true
        val back = GroupChatGroup.fromJson(group.toJson())
        assertTrue(back.isTeam)
        assertEquals("a", back.orchestratorId)
        assertEquals("Roxxane", back.profiles[0].displayName)
        assertEquals("Build", back.tasks[0].title)
        assertTrue(back.messages[0].pinned)
    }

    private fun assertFalse(value: Boolean) =
        org.junit.Assert.assertFalse(value)
}
