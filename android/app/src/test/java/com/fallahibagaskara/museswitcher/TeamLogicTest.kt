package com.fallahibagaskara.museswitcher

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamLogicTest {

    private val members = listOf("a" to "Roxxane", "b" to "Lava", "c" to "Milo")

    private fun team(): GroupChatGroup = GroupChatGroup(
        id = "team1", name = "Team",
        members = members.map { GroupChatMember(it.first) }.toMutableList(),
        workflowMode = GroupWorkflowMode.ROOM,
        orchestratorId = "a",
        profiles = TeamLogic.defaultProfiles(members)
    )

    @Test
    fun roomRoutingDefaultsToOrchestrator() {
        assertEquals(listOf("a"),
            TeamLogic.routeTargets("please build it", members, "a"))
        assertEquals(listOf("b"),
            TeamLogic.routeTargets("@Lava cek UI", members, "a"))
        assertEquals(listOf("a", "b", "c"),
            TeamLogic.routeTargets("@all standup", members, "a"))
        // Orchestrator gone: first member takes the turn.
        assertEquals(listOf("a"),
            TeamLogic.routeTargets("hi", members, "missing"))
    }

    @Test
    fun teamMentionsIgnoreCodeQuotesAndTranscripts() {
        val leaked = "Assistant message: hi\n> @Lava quoted\n```\n@Roxxane code\n```\n@all semua"
        val parsed = TeamLogic.parseTeamMentions(leaked, members)
        assertTrue(parsed.memberIds.isEmpty())
        assertTrue(parsed.mentionAll)

        val real = TeamLogic.parseTeamMentions("Siap. @Lava tolong cek.", members)
        assertEquals(listOf("b"), real.memberIds)
        assertFalse(real.mentionAll)
    }

    @Test
    fun stripsProtocolBlocks() {
        val parsed = TeamLogic.parseTeamReply(
            "Done @Lava\n<team-actions>[{\"type\":\"create_task\",\"title\":\"X\"}]</team-actions>\n" +
                "<team-reactions>[{\"messageId\":\"message-\",\"emoji\":\"👍\"}]</team-reactions>")
        assertEquals("Done @Lava", parsed.visible)
        assertEquals(1, parsed.actions?.length())
        assertEquals(1, parsed.reactions.size)
    }

    @Test
    fun orchestratorCanCreateAndAssignTask() {
        val team = team()
        val actions = JSONArray(
            "[{\"type\":\"create_task\",\"title\":\"Build\",\"owner\":\"@Lava\",\"status\":\"in_progress\"}]")
        assertEquals(1, TeamLogic.applyTeamActions(
            team, members, "a", "Roxxane", actions, 10L))
        assertEquals("b", team.tasks[0].ownerId)
        assertEquals("in_progress", team.tasks[0].status)
    }

    @Test
    fun memberCannotCreateOrTouchSomeoneElsesTask() {
        val team = team()
        val create = JSONArray("[{\"type\":\"create_task\",\"title\":\"Nope\"}]")
        assertEquals(0, TeamLogic.applyTeamActions(
            team, members, "b", "Lava", create, 10L))
        assertTrue(team.tasks.isEmpty())

        team.tasks.add(TeamTask(
            id = "task-123", title = "Build", ownerId = "a",
            createdById = "a", createdByName = "Roxxane"))
        val steal = JSONArray(
            "[{\"type\":\"set_status\",\"taskId\":\"task-123\",\"status\":\"done\"}]")
        assertEquals(0, TeamLogic.applyTeamActions(
            team, members, "b", "Lava", steal, 10L))
        assertEquals("backlog", team.tasks[0].status)

        // The owner can move their own task; short ids resolve.
        assertEquals(1, TeamLogic.applyTeamActions(
            team, members, "a", "Roxxane", steal, 11L))
        assertEquals("done", team.tasks[0].status)
        assertEquals(11L, team.tasks[0].completedAt)
    }

    @Test
    fun memberCanTakeUnassignedTaskButNotAssignOthers() {
        val team = team()
        team.tasks.add(TeamTask(id = "task-9", title = "Free"))
        val take = JSONArray(
            "[{\"type\":\"set_status\",\"taskId\":\"task-9\",\"status\":\"in_progress\"}]")
        assertEquals(1, TeamLogic.applyTeamActions(
            team, members, "b", "Lava", take, 10L))
        assertEquals("b", team.tasks[0].ownerId)

        val assignOther = JSONArray(
            "[{\"type\":\"assign_task\",\"taskId\":\"task-9\",\"owner\":\"@Milo\"}]")
        assertEquals(0, TeamLogic.applyTeamActions(
            team, members, "b", "Lava", assignOther, 11L))
        assertEquals("b", team.tasks[0].ownerId)
    }

    @Test
    fun reactionsSkipOwnMessageAndDuplicates() {
        val team = team()
        team.messages.add(GroupChatMessage(
            id = "message-123", accountId = "b", senderName = "Lava",
            content = "hi", status = GroupChatStatus.DONE))
        val reactions = listOf("message-" to "👍")
        assertEquals(0, TeamLogic.applyTeamReactions(
            team, "b", "Lava", reactions, 10L))
        assertEquals(1, TeamLogic.applyTeamReactions(
            team, "a", "Roxxane", reactions, 10L))
        assertEquals(0, TeamLogic.applyTeamReactions(
            team, "a", "Roxxane", reactions, 11L))

        assertTrue(TeamLogic.toggleUserReaction(team, "message-123", "🎉", 12L))
        assertTrue(TeamLogic.toggleUserReaction(team, "message-123", "🎉", 13L))
        assertEquals(1, team.messages[0].reactions.size)
    }

    @Test
    fun promptCarriesRosterBoardAndGuardRule() {
        val team = team()
        team.profiles[0].role = "CTO"
        val prompt = TeamLogic.buildTeamPrompt(team, "b", members, "trigger-1")
        assertTrue(prompt.contains("[Team room: Team]"))
        assertTrue(prompt.contains("- @Roxxane [orchestrator] — CTO"))
        assertTrue(prompt.contains("You may update only tasks assigned to you"))
        assertTrue(prompt.contains("<team-actions>"))
    }
}
