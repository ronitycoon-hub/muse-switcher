import Foundation

// Pure-logic tests, run in CI with swiftc (no test target needed):
//   swiftc ios/MuseSwitcher/GroupChatModels.swift \
//          ios/MuseSwitcher/TeamLogic.swift \
//          ios/MuseSwitcher/Markdown.swift \
//          ios/MuseSwitcher/StoreFiles.swift \
//          ios/Tests/main.swift -o /tmp/ios-tests && /tmp/ios-tests
// Ported from the Android JVM tests (TeamLogicTest, MarkdownTest,
// StoreFilesTest). Any failure exits non-zero.

var failures = 0
func check(_ condition: Bool, _ name: String) {
    if condition {
        print("ok - \(name)")
    } else {
        failures += 1
        print("FAIL - \(name)")
    }
}

let a = UUID(), b = UUID(), c = UUID()
let members: [(id: UUID, name: String)] = [(a, "Roxxane"), (b, "Lava"), (c, "Milo")]

func makeTeam() -> GroupChatGroup {
    GroupChatGroup(
        name: "Team",
        members: members.map { GroupChatMember(accountID: $0.id) },
        workflowMode: .room,
        orchestratorID: a,
        profiles: TeamLogic.defaultProfiles(members: members)
    )
}

// Room routing
check(TeamLogic.routeTargets(text: "please build it", members: members, orchestratorID: a) == [a],
      "routing defaults to orchestrator")
check(TeamLogic.routeTargets(text: "@Lava cek UI", members: members, orchestratorID: a) == [b],
      "routing mention")
check(TeamLogic.routeTargets(text: "@all standup", members: members, orchestratorID: a) == [a, b, c],
      "routing @all")
check(TeamLogic.routeTargets(text: "hi", members: members, orchestratorID: UUID()) == [a],
      "routing missing orchestrator falls back to first")

// Team mentions ignore code/quotes/transcripts
let leaked = "Assistant message: hi\n> @Lava quoted\n```\n@Roxxane code\n```\n@all semua"
let leakedParsed = TeamLogic.parseTeamMentions(text: leaked, members: members)
check(leakedParsed.memberIDs.isEmpty && leakedParsed.mentionAll,
      "mentions ignore code, quotes, transcripts")
let realParsed = TeamLogic.parseTeamMentions(text: "Siap. @Lava tolong cek.", members: members)
check(realParsed.memberIDs == [b] && !realParsed.mentionAll, "mentions real handoff")

// Protocol blocks stripped
let parsedReply = TeamLogic.parseTeamReply(
    "Done @Lava\n<team-actions>[{\"type\":\"create_task\",\"title\":\"X\"}]</team-actions>\n"
        + "<team-reactions>[{\"messageId\":\"message-\",\"emoji\":\"👍\"}]</team-reactions>")
check(parsedReply.visible == "Done @Lava", "protocol blocks stripped from visible")
check(parsedReply.actions.count == 1 && parsedReply.reactions.count == 1,
      "protocol blocks parsed")

// Orchestrator creates + assigns
var team1 = makeTeam()
let created = TeamLogic.applyTeamActions(
    team: &team1, members: members, actorID: a, actorName: "Roxxane",
    actions: TeamLogic.parseTeamReply(
        "<team-actions>[{\"type\":\"create_task\",\"title\":\"Build\",\"owner\":\"@Lava\",\"status\":\"in_progress\"}]</team-actions>").actions,
    now: Date())
check(created == 1 && team1.tasks.first?.ownerID == b
        && team1.tasks.first?.status == "in_progress",
      "orchestrator creates and assigns")

// Member cannot create or touch someone else's task
var team2 = makeTeam()
let deniedCreate = TeamLogic.applyTeamActions(
    team: &team2, members: members, actorID: b, actorName: "Lava",
    actions: [TeamLogic.TeamAction(type: "create_task", title: "Nope")], now: Date())
check(deniedCreate == 0 && team2.tasks.isEmpty, "member cannot create task")
let taskID = UUID()
team2.tasks.append(TeamTask(id: taskID, title: "Build", ownerID: a,
                            createdByID: a, createdByName: "Roxxane"))
let shortRef = String(taskID.uuidString.prefix(8)).lowercased()
let steal = [TeamLogic.TeamAction(type: "set_status", status: "done", taskID: shortRef)]
check(TeamLogic.applyTeamActions(team: &team2, members: members, actorID: b,
                                 actorName: "Lava", actions: steal, now: Date()) == 0
        && team2.tasks[0].status == "backlog",
      "member cannot touch someone else's task")
check(TeamLogic.applyTeamActions(team: &team2, members: members, actorID: a,
                                 actorName: "Roxxane", actions: steal, now: Date()) == 1
        && team2.tasks[0].status == "done" && team2.tasks[0].completedAt != nil,
      "owner moves own task, short id resolves")

// Member takes unassigned, cannot assign others
var team3 = makeTeam()
let freeID = UUID()
team3.tasks.append(TeamTask(id: freeID, title: "Free"))
let freeRef = String(freeID.uuidString.prefix(8)).lowercased()
check(TeamLogic.applyTeamActions(
        team: &team3, members: members, actorID: b, actorName: "Lava",
        actions: [TeamLogic.TeamAction(type: "set_status", status: "in_progress", taskID: freeRef)],
        now: Date()) == 1 && team3.tasks[0].ownerID == b,
      "member takes unassigned task")
check(TeamLogic.applyTeamActions(
        team: &team3, members: members, actorID: b, actorName: "Lava",
        actions: [TeamLogic.TeamAction(type: "assign_task", owner: "@Milo", taskID: freeRef)],
        now: Date()) == 0 && team3.tasks[0].ownerID == b,
      "member cannot assign to someone else")

// Reactions skip own message and duplicates; user toggle
var team4 = makeTeam()
let messageID = UUID()
team4.messages.append(GroupChatMessage(
    id: messageID, accountID: b, senderName: "Lava", content: "hi", status: .done))
let msgRef = String(messageID.uuidString.prefix(8)).lowercased()
check(TeamLogic.applyTeamReactions(team: &team4, actorID: b, actorName: "Lava",
                                   reactions: [(msgRef, "👍")], now: Date()) == 0,
      "reaction on own message skipped")
check(TeamLogic.applyTeamReactions(team: &team4, actorID: a, actorName: "Roxxane",
                                   reactions: [(msgRef, "👍")], now: Date()) == 1,
      "reaction applied")
check(TeamLogic.applyTeamReactions(team: &team4, actorID: a, actorName: "Roxxane",
                                   reactions: [(msgRef, "👍")], now: Date()) == 0,
      "duplicate reaction skipped")
check(TeamLogic.toggleUserReaction(team: &team4, messageID: messageID, emoji: "🎉", now: Date())
        && TeamLogic.toggleUserReaction(team: &team4, messageID: messageID, emoji: "🎉", now: Date())
        && team4.messages[0].reactions.count == 1,
      "user reaction toggles")

// Prompt carries roster, board, guard rule
var team5 = makeTeam()
team5.profiles[0].role = "CTO"
let prompt = TeamLogic.buildTeamPrompt(
    team: team5, memberID: b, members: members, triggerMessageID: UUID())
check(prompt.contains("[Team room: Team]")
        && prompt.contains("- @Roxxane [orchestrator] — CTO")
        && prompt.contains("You may update only tasks assigned to you")
        && prompt.contains("<team-actions>"),
      "prompt carries roster, board, guard")

// Old group JSON (no team fields) still decodes
let oldJSON = """
{"version":2,"groups":[{"id":"\(UUID().uuidString)","name":"Old","members":[],
"sharedContext":"","skills":[],"workflowMode":"parallel","maxRelayHops":2,
"messages":[{"id":"\(UUID().uuidString)","isUser":true,"senderName":"Me",
"content":"hi","date":0,"status":"done","targets":[],"autoRouted":false}],
"createdAt":0,"isArchive":false}]}
"""
struct Stored: Decodable { var version: Int; var groups: [GroupChatGroup] }
let decodedOld = try? JSONDecoder().decode(Stored.self, from: Data(oldJSON.utf8))
check(decodedOld?.groups.first?.isTeam == false
        && decodedOld?.groups.first?.messages.first?.reactions.isEmpty == true
        && decodedOld?.groups.first?.tasks.isEmpty == true,
      "pre-room store JSON decodes with defaults")

// Team group round-trips through Codable
var team6 = makeTeam()
team6.tasks.append(TeamTask(title: "Ship", status: "done", ownerID: b, completedAt: Date()))
team6.messages.append(GroupChatMessage(
    isUser: true, senderName: "You", content: "go", pinned: true))
if let data = try? JSONEncoder().encode(team6),
   let back = try? JSONDecoder().decode(GroupChatGroup.self, from: data) {
    check(back.isTeam && back.orchestratorID == a && back.tasks.count == 1
            && back.messages.first?.pinned == true && back.profiles.count == 3,
          "team group codable round-trip")
} else {
    check(false, "team group codable round-trip")
}

// Markdown: safe links, raw HTML inert, blocks
let mdHtml = Markdown.renderHtml(
    "# Title\n\nHello **bold** [ok](https://example.com) [bad](javascript:alert(1)) <script>x</script>\n\n- [x] done\n- todo\n\n```swift\nlet a = 1\n```",
    mentionNames: ["Lava"])
check(mdHtml.contains("<strong>bold</strong>"), "markdown bold")
check(mdHtml.contains("data-open-url=\"https://example.com\""), "markdown https link")
check(!mdHtml.contains("javascript:"), "markdown javascript link dropped")
check(mdHtml.contains("&lt;script&gt;"), "markdown raw html escaped")
check(mdHtml.contains("md-task-check done"), "markdown task check")
check(mdHtml.contains("language") || mdHtml.contains("swift"), "markdown code block")
check(Markdown.plainText("**Hi** @Lava") == "Hi @Lava", "markdown plain text")
let mentionSpans = Markdown.parseInline("ping @Lava now", mentionNames: ["Lava"])
check(mentionSpans.contains(.mention("Lava")), "markdown mention span")
check(Markdown.safeUrl("https://example.com") != nil
        && Markdown.safeUrl("javascript:alert(1)") == nil
        && Markdown.safeUrl("data:text/html,x") == nil,
      "markdown safe url")

// StoreFiles: .bak rotation + quarantine + restore
let dir = FileManager.default.temporaryDirectory
    .appendingPathComponent("ios-store-tests-\(UUID().uuidString)", isDirectory: true)
try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
let storeURL = dir.appendingPathComponent("store.json")
func validJSON(_ data: Data) -> Bool {
    (try? JSONSerialization.jsonObject(with: data)) != nil
}
StoreFiles.write(Data("{\"v\":1}".utf8), to: storeURL, validate: validJSON)
StoreFiles.write(Data("{\"v\":2}".utf8), to: storeURL, validate: validJSON)
let bak = try? String(contentsOf: StoreFiles.backupURL(storeURL), encoding: .utf8)
check(bak == "{\"v\":1}", "store keeps previous good file as .bak")
try? Data("not json".utf8).write(to: storeURL)
let restored = StoreFiles.read(storeURL, validate: validJSON)
check(restored.flatMap { String(data: $0, encoding: .utf8) } == "{\"v\":1}",
      "unreadable store restores .bak")
let quarantined = (try? FileManager.default.contentsOfDirectory(atPath: dir.path))?
    .contains { $0.contains(".unreadable-") } ?? false
check(quarantined, "unreadable store quarantined, not dropped")
try? FileManager.default.removeItem(at: dir)

// Language resolve + fallback + Done label
check(Lang.resolve(preference: "auto", preferredLanguages: ["id-ID"]) == "id",
      "lang auto indonesian")
check(Lang.resolve(preference: "auto", preferredLanguages: ["zh-Hans-CN"]) == "zh",
      "lang auto chinese")
check(Lang.resolve(preference: "auto", preferredLanguages: ["fr-FR"]) == "en",
      "lang auto english fallback")
check(Lang.resolve(preference: "id-ID", preferredLanguages: ["en-US"]) == "id",
      "lang pinned indonesian")
UserDefaults.standard.set("id-ID", forKey: Lang.preferenceKey)
check(L("Done", "Selesai", "已完成") == "Selesai", "done is Selesai")
check(tr("Done") == "Selesai", "dictionary done is Selesai")
check(tr("No such string anywhere") == "No such string anywhere",
      "dictionary english fallback")
UserDefaults.standard.set("zh-CN", forKey: Lang.preferenceKey)
check(L("Done", "Selesai", "已完成") == "已完成", "done is chinese")
UserDefaults.standard.removeObject(forKey: Lang.preferenceKey)

if failures > 0 {
    print("\(failures) failure(s)")
    exit(1)
}
print("all tests passed")
