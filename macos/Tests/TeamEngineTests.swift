import Foundation

// Standalone checks for the team engine + store migration. CI compiles
// this with Models/GroupEngine/TeamEngine and runs it; no XCTest bundle
// exists for the swiftc-built app.

var failures = 0
func check(_ condition: Bool, _ label: String) {
  if condition {
    print("ok - \(label)")
  } else {
    failures += 1
    print("FAIL - \(label)")
  }
}

func member(_ id: String) -> MemberKey { MemberKey(kind: "muse", id: id) }

func makeTeam() -> GroupChatRecord {
  GroupChatRecord(
    id: "team", name: "Team", members: [member("a"), member("b")], createdAtMs: 1,
    messages: [GroupChatMessage(
      id: "message-123", role: "user", sender: nil, senderName: "You",
      content: "Please build it", createdAtMs: 1, status: "done", targets: [],
      error: nil, stageLabel: nil, hopDepth: 0, autoRoutedChannel: nil
    )],
    sharedContext: "", sharedSkills: [], memberRoles: [],
    workflowMode: "room", maxRelayHops: 8, threadBindings: [],
    orchestrator: member("a")
  )
}

let eligible = [
  EligibleMember(key: member("a"), alias: "Roxxane"),
  EligibleMember(key: member("b"), alias: "Lava"),
]

@main
struct TeamEngineTests {
  static func main() {
    // Protocol blocks are stripped from the visible reply.
    let parsed = parseTeamReply(
      "Done @Lava\n<team-actions>[{\"type\":\"create_task\",\"title\":\"X\"}]</team-actions>\n<team-reactions>[{\"messageId\":\"message-\",\"emoji\":\"👍\"}]</team-reactions>"
    )
    check(parsed.visible == "Done @Lava", "parseTeamReply strips blocks")
    check(parsed.actions.count == 1, "parseTeamReply reads actions")
    check(parsed.reactions.count == 1, "parseTeamReply reads reactions")

    // Orchestrator can create and assign; a member cannot create.
    var team = makeTeam()
    let created = applyTeamActions(
      team: &team, eligible: eligible, actor: member("a"), actorName: "Roxxane",
      actions: [["type": "create_task", "title": "Build", "owner": "@Lava", "status": "in_progress"]],
      now: 10
    )
    check(created == 1 && team.tasks.first?.owner == member("b"), "orchestrator creates + assigns task")
    let memberCreate = applyTeamActions(
      team: &team, eligible: eligible, actor: member("b"), actorName: "Lava",
      actions: [["type": "create_task", "title": "Nope"]], now: 11
    )
    check(memberCreate == 0 && team.tasks.count == 1, "member cannot create task")

    // A member cannot touch someone else's task, but can take an
    // unassigned one by moving it.
    var guarded = makeTeam()
    guarded.tasks = [TeamTask(
      id: "task-123", title: "Build", status: "backlog", owner: member("a"),
      createdBy: member("a"), createdByName: "Roxxane",
      createdAtMs: 1, updatedAtMs: 1
    )]
    let blocked = applyTeamActions(
      team: &guarded, eligible: eligible, actor: member("b"), actorName: "Lava",
      actions: [["type": "set_status", "taskId": "task-123", "status": "done"]], now: 10
    )
    check(blocked == 0 && guarded.tasks[0].status == "backlog", "member cannot touch other's task")
    guarded.tasks[0].owner = nil
    let taken = applyTeamActions(
      team: &guarded, eligible: eligible, actor: member("b"), actorName: "Lava",
      actions: [["type": "set_status", "taskId": "task-123", "status": "in_progress"]], now: 12
    )
    check(taken == 1 && guarded.tasks[0].owner == member("b"), "member takes unassigned task")

    // Reactions: never on your own message, never twice.
    var reacted = makeTeam()
    reacted.messages.append(GroupChatMessage(
      id: "reply-1", role: "assistant", sender: member("a"), senderName: "Roxxane",
      content: "hi", createdAtMs: 2, status: "done", targets: [],
      error: nil, stageLabel: nil, hopDepth: 0, autoRoutedChannel: nil
    ))
    let own = applyTeamReactions(
      team: &reacted, actor: member("a"), actorName: "Roxxane",
      reactions: [("reply-1", "👍")], now: 10
    )
    let other = applyTeamReactions(
      team: &reacted, actor: member("b"), actorName: "Lava",
      reactions: [("reply-1", "👍"), ("reply-1", "👍")], now: 11
    )
    check(own == 0 && other == 1 && reacted.messages[1].reactions.count == 1, "reaction guards")

    // Mentions ignore code, quotes and leaked transcript lines.
    let leaked = "Assistant message: hi\n> @Lava quoted\n```\n@Roxxane code\n```\n@all semua"
    let leakedParsed = parseTeamMentions(leaked, eligible: eligible)
    check(leakedParsed.keys.isEmpty && leakedParsed.mentionAll, "mentions ignore code/quotes/transcript")
    let real = parseTeamMentions("Siap. @Lava tolong cek UI-nya.", eligible: eligible)
    check(real.keys == [member("b")] && !real.mentionAll, "real mention routes")

    // Routing: no mention -> orchestrator, explicit wins, @all -> all.
    let room = makeTeam()
    check(
      routeTeamTargets(team: room, eligible: eligible, content: "halo", explicitMentions: [])
        .map(\.key) == [member("a")],
      "no mention goes to orchestrator"
    )
    check(
      routeTeamTargets(team: room, eligible: eligible, content: "halo", explicitMentions: [member("b")])
        .map(\.key) == [member("b")],
      "explicit mention wins"
    )
    check(
      routeTeamTargets(team: room, eligible: eligible, content: "@all halo", explicitMentions: [])
        .count == 2,
      "@all goes to everyone"
    )
    check(
      routeTeamTargets(team: room, eligible: eligible, content: "halo", explicitMentions: [member("ghost")])
        .map(\.key) == [member("a")],
      "unknown mention falls back to orchestrator"
    )

    // Prompt carries roster, board and transcript; queued rows stay out.
    var prompted = makeTeam()
    prompted.memberProfiles = defaultTeamProfiles(members: prompted.members) {
      $0.id == "a" ? "Roxxane" : "Lava"
    }
    prompted.tasks = [TeamTask(id: "task-999", title: "Ship it", owner: member("b"))]
    prompted.messages.append(GroupChatMessage(
      id: "queued-1", role: "assistant", sender: member("b"), senderName: "Lava",
      content: "secret draft", createdAtMs: 3, status: "queued", targets: [],
      error: nil, stageLabel: nil, hopDepth: 0, autoRoutedChannel: nil
    ))
    let prompt = buildTeamPrompt(
      team: prompted, member: eligible[0], eligible: eligible, triggerMessageId: "message-123"
    )
    check(prompt.contains("[Team room: Team]"), "prompt has room header")
    check(prompt.contains("@Roxxane [orchestrator]"), "prompt marks orchestrator")
    check(prompt.contains("Ship it") && prompt.contains("owner=@Lava"), "prompt has task board")
    check(prompt.contains("Please build it") && !prompt.contains("secret draft"), "prompt transcript skips queued")

    // Profile cleaning: drop strangers, add missing, fix colours.
    let cleaned = cleanTeamProfiles(
      [
        TeamMemberProfile(member: member("a"), displayName: "  Rox  ", role: " CTO ", color: "red"),
        TeamMemberProfile(member: member("ghost"), displayName: "Ghost", color: "#123456"),
      ],
      members: [member("a"), member("b")],
      baseNames: ["muse:a": "Roxxane", "muse:b": "Lava"]
    )
    check(cleaned.count == 2, "profiles drop non-members and add missing")
    check(cleaned[0].displayName == "Rox" && cleaned[0].color == "#2563eb", "profiles trimmed, colour fixed")
    check(cleaned[1].displayName == "Lava", "missing profile gets base name")

    // Old macOS store (no team fields) still decodes.
    let oldStore = """
    {"version":3,"accounts":[],"groupChats":[{"id":"g1","name":"Old","members":[],
    "createdAtMs":1,"messages":[{"id":"m1","role":"user","senderName":"Me","content":"hi",
    "createdAtMs":1,"status":"done","targets":[]}],"sharedContext":"","sharedSkills":[],
    "memberRoles":[],"workflowMode":"parallel","maxRelayHops":2,"threadBindings":[]}],
    "settings":{}}
    """
    let oldDecoded = try? JSONDecoder().decode(MuseStoreFile.self, from: Data(oldStore.utf8))
    check(oldDecoded?.groupChats.first?.tasks.isEmpty == true, "old store decodes with empty team fields")
    check(oldDecoded?.groupChats.first?.messages.first?.reactions.isEmpty == true, "old message decodes")
    check(oldDecoded?.settings.uiLanguage == "", "old settings decode without uiLanguage")

    // Tauri (Linux/Windows) store shape decodes too, team data intact.
    let rustStore = """
    {"version":3,"accounts":[],"groupChats":[{"id":"t1","name":"Tim","members":[{"kind":"muse","id":"a"}],
    "createdAtMs":1,"messages":[{"id":"m1","role":"assistant","sender":{"kind":"muse","id":"a"},
    "senderName":"Roxxane","content":"siap","createdAtMs":2,"status":"done","targets":[],
    "error":null,"stageLabel":null,"hopDepth":1,"autoRoutedChannel":null,"replyToId":"m0",
    "mentions":[{"kind":"muse","id":"b"}],
    "reactions":[{"emoji":"👍","actor":null,"actorName":"You","createdAtMs":3}],
    "attachments":[{"id":"f1","name":"a.png","mimeType":"image/png","sizeBytes":10,"path":"/tmp/a.png"}]}],
    "sharedContext":"","sharedSkills":[],"memberRoles":[],"workflowMode":"room","maxRelayHops":8,
    "threadBindings":{"muse:a":"https://muse.ai/chat/1"},
    "orchestrator":{"kind":"muse","id":"a"},
    "memberProfiles":[{"member":{"kind":"muse","id":"a"},"displayName":"Roxxane","role":"CTO","description":"","color":"#2563eb"}],
    "tasks":[{"id":"task-1","title":"Build","description":"","status":"in_progress",
    "owner":{"kind":"muse","id":"a"},"createdBy":null,"createdByName":"You","priority":"high",
    "projectTag":null,"createdAtMs":1,"updatedAtMs":2,"completedAtMs":null}],
    "taskActivity":[{"id":"act-1","taskId":"task-1","type":"created","actor":null,
    "actorName":"You","summary":"Created","createdAtMs":1}]}],
    "settings":{"uiLanguage":"id-ID"}}
    """
    let rustDecoded = try? JSONDecoder().decode(MuseStoreFile.self, from: Data(rustStore.utf8))
    let rustTeam = rustDecoded?.groupChats.first
    check(rustTeam?.orchestrator == member("a"), "rust store orchestrator decodes")
    check(rustTeam?.tasks.first?.priority == "high", "rust store tasks decode")
    check(rustTeam?.messages.first?.attachments.first?.name == "a.png", "rust store attachments decode")
    check(rustTeam?.threadBindings.first?.threadUrl == "https://muse.ai/chat/1", "rust threadBindings map decodes")
    check(rustDecoded?.settings.uiLanguage == "id-ID", "rust uiLanguage decodes")

    // Store persistence: .bak keeps the previous save, an unreadable
    // store is copied aside instead of silently reset.
    let dir = FileManager.default.temporaryDirectory
      .appendingPathComponent("muse-team-tests-\(UUID().uuidString)", isDirectory: true)
    try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    let storeUrl = dir.appendingPathComponent("muse-switcher-store.json")
    var store = StorePersistence.createDefaultStore()
    store.groupChats = [makeTeam()]
    StorePersistence.saveAtomic(store, to: storeUrl)
    store.groupChats[0].name = "Renamed"
    StorePersistence.saveAtomic(store, to: storeUrl)
    let bak = dir.appendingPathComponent("muse-switcher-store.bak")
    let bakText = (try? String(contentsOf: bak, encoding: .utf8)) ?? ""
    check(bakText.contains("\"Team\"") && !bakText.contains("Renamed"), "save keeps previous store as .bak")
    check(StorePersistence.load(from: storeUrl).groupChats.first?.name == "Renamed", "store round-trips")

    try? "not json".write(to: storeUrl, atomically: true, encoding: .utf8)
    _ = StorePersistence.load(from: storeUrl)
    let aside = (try? FileManager.default.contentsOfDirectory(atPath: dir.path)) ?? []
    check(aside.contains(where: { $0.hasPrefix("muse-switcher-store.unreadable.") }), "unreadable store copied aside")
    try? FileManager.default.removeItem(at: dir)

    if failures > 0 {
      print("\(failures) failure(s)")
      exit(1)
    }
    print("all team engine checks passed")
  }
}
