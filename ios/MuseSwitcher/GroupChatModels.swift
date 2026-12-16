import Foundation

/// Models and pure logic for persistent Group Chats, ported from the
/// desktop fork (macos/Sources/GroupEngine.swift + the group records in
/// macos/Sources/Models.swift, v1.7.3).
///
/// Desktop identifies a member with a `MemberKey` string because a member
/// there can be a Muse account, an external API agent or a CLI agent. On
/// iPhone every member is a Muse account, so the key is simply the
/// account's UUID. Everything else — the mention parser, the routing
/// strip, the prompt sections, the review / A2A / summary templates and
/// their truncation limits — is the desktop logic copied as-is, so a
/// group behaves the same on both. The one deliberate fix is in
/// `stripRoutingMentions` (see there).
///
/// Nothing in this file touches the disk, a web view or the UI:
/// GroupChatStore owns persistence, the engine owns sending.

/// One message's lifecycle. Desktop stores these as strings ("queued",
/// "sending", "streaming", "done", "needs_auth", "error"); iOS keeps the
/// richer set the first group-chat build already shipped, plus `queued`
/// for messages created up front and sent one stage at a time.
enum GroupChatStatus: String, Codable {
    case queued
    case preparing
    case sending
    case waiting
    case done
    case failed
    case needsLogin
    case timedOut
    case cancelled

    var isTerminal: Bool {
        switch self {
        case .queued, .preparing, .sending, .waiting: return false
        case .done, .failed, .needsLogin, .timedOut, .cancelled: return true
        }
    }

    var label: String {
        switch self {
        case .queued: return L("Queued", "Antre", "排队中")
        case .preparing: return L("Preparing", "Menyiapkan", "准备中")
        case .sending: return L("Sending", "Mengirim", "发送中")
        case .waiting: return L("Waiting for reply", "Menunggu balasan", "等待回复")
        case .done: return L("Done", "Selesai", "已完成")
        case .failed: return L("Failed", "Gagal", "失败")
        case .needsLogin: return L("Needs sign-in", "Perlu masuk", "需要登录")
        case .timedOut: return L("Timed out", "Kedaluwarsa", "已超时")
        case .cancelled: return L("Cancelled", "Batal", "已取消")
        }
    }
}

/// Desktop's `workflowMode` strings, raw values unchanged.
enum GroupWorkflowMode: String, Codable, CaseIterable {
    case parallel
    case review
    case a2aRelay = "a2a_relay"
    /// Team chat room (desktop workflowMode "room"): one shared room,
    /// an orchestrator, mention routing, and a task board. A room is a
    /// GroupChatGroup with this mode, exactly like the desktop store.
    /// Room is fixed for teams; it is not a group workflow choice.
    case room

    var label: String {
        switch self {
        case .parallel: return L("Parallel", "Parallel", "Parallel")
        case .review: return L("Review", "Review", "Review")
        case .a2aRelay: return L("A2A relay", "Relay A2A", "A2A 中继")
        case .room: return L("Room", "Room", "房间")
        }
    }
}

/// One account in a group. Desktop keeps roles in a separate
/// `memberRoles` list keyed by member; with UUID members the role just
/// lives on the member. The account's name and color are NOT copied
/// here — they are read live from AccountStore, so a rename shows up
/// everywhere. (Messages do snapshot them; see below.)
struct GroupChatMember: Codable, Equatable, Identifiable {
    var accountID: UUID
    /// Free-text perspective for this group ("skeptical reviewer", …),
    /// injected into the prompt when knowledge is included. Nil or
    /// blank means no role.
    var role: String?

    var id: UUID { accountID }

    init(accountID: UUID, role: String? = nil) {
        self.accountID = accountID
        self.role = role
    }
}

/// A skill snippet shared with the whole group. Desktop's
/// `GroupSharedSkill` minus `globalSkillId` (iOS has no global skill
/// library to link back to).
struct GroupSharedSkill: Codable, Equatable, Identifiable {
    var id: UUID
    var name: String
    var description: String
    var content: String
    var enabled: Bool

    init(
        id: UUID = UUID(),
        name: String = "",
        description: String = "",
        content: String = "",
        enabled: Bool = true
    ) {
        self.id = id
        self.name = name
        self.description = description
        self.content = content
        self.enabled = enabled
    }
}

/// One line in a group's transcript: the user's prompt or one account's
/// reply. `senderName` and `colorHex` are snapshotted at send time (as
/// desktop snapshots `senderName`), so the transcript still reads
/// sensibly after an account is renamed or deleted. Prompt and reply
/// text only — never cookies or tokens.
struct GroupChatMessage: Equatable, Identifiable {
    var id: UUID
    var isUser: Bool
    /// The replying account; nil for the user, and nil for a migrated
    /// reply whose account was not recorded.
    var accountID: UUID?
    var senderName: String
    var colorHex: String?
    /// The prompt as typed (mentions included) for the user; the reply
    /// so far for an account. Kept on timeout/failure/cancel — a partial
    /// answer is worth more than a clean error.
    var content: String
    var date: Date
    var status: GroupChatStatus
    /// On a user message: the accounts this round was routed to.
    var targets: [UUID]
    var error: String?
    /// Review pipeline stage ("Draft proposal", …), when there is one.
    var stageLabel: String?
    /// A2A relay depth: 0 for a direct reply, 1+ for handed-off ones.
    var hopDepth: Int?
    /// True when nobody was @mentioned and the router picked the account.
    var autoRouted: Bool
    // Team room fields (desktop GroupChatMessage). Absent in group
    // chats written before rooms existed; defaults keep them readable.
    var replyToID: UUID?
    var mentions: [UUID]
    var reactions: [TeamReaction]
    var attachments: [TeamAttachment]
    var pinned: Bool
    var editedAt: Date?

    init(
        id: UUID = UUID(),
        isUser: Bool = false,
        accountID: UUID? = nil,
        senderName: String = "",
        colorHex: String? = nil,
        content: String = "",
        date: Date = Date(),
        status: GroupChatStatus = .done,
        targets: [UUID] = [],
        error: String? = nil,
        stageLabel: String? = nil,
        hopDepth: Int? = nil,
        autoRouted: Bool = false,
        replyToID: UUID? = nil,
        mentions: [UUID] = [],
        reactions: [TeamReaction] = [],
        attachments: [TeamAttachment] = [],
        pinned: Bool = false,
        editedAt: Date? = nil
    ) {
        self.id = id
        self.isUser = isUser
        self.accountID = accountID
        self.senderName = senderName
        self.colorHex = colorHex
        self.content = content
        self.date = date
        self.status = status
        self.targets = targets
        self.error = error
        self.stageLabel = stageLabel
        self.hopDepth = hopDepth
        self.autoRouted = autoRouted
        self.replyToID = replyToID
        self.mentions = mentions
        self.reactions = reactions
        self.attachments = attachments
        self.pinned = pinned
        self.editedAt = editedAt
    }
}

extension GroupChatMessage: Codable {
    enum CodingKeys: String, CodingKey {
        case id, isUser, accountID, senderName, colorHex, content, date
        case status, targets, error, stageLabel, hopDepth, autoRouted
        case replyToID, mentions, reactions, attachments, pinned, editedAt
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(UUID.self, forKey: .id)
        isUser = try c.decodeIfPresent(Bool.self, forKey: .isUser) ?? false
        accountID = try c.decodeIfPresent(UUID.self, forKey: .accountID)
        senderName = try c.decodeIfPresent(String.self, forKey: .senderName) ?? ""
        colorHex = try c.decodeIfPresent(String.self, forKey: .colorHex)
        content = try c.decodeIfPresent(String.self, forKey: .content) ?? ""
        date = try c.decodeIfPresent(Date.self, forKey: .date) ?? Date()
        let rawStatus = try c.decodeIfPresent(String.self, forKey: .status) ?? "done"
        status = GroupChatStatus(rawValue: rawStatus) ?? .done
        targets = try c.decodeIfPresent([UUID].self, forKey: .targets) ?? []
        error = try c.decodeIfPresent(String.self, forKey: .error)
        stageLabel = try c.decodeIfPresent(String.self, forKey: .stageLabel)
        hopDepth = try c.decodeIfPresent(Int.self, forKey: .hopDepth)
        autoRouted = try c.decodeIfPresent(Bool.self, forKey: .autoRouted) ?? false
        replyToID = try c.decodeIfPresent(UUID.self, forKey: .replyToID)
        mentions = try c.decodeIfPresent([UUID].self, forKey: .mentions) ?? []
        reactions = try c.decodeIfPresent([TeamReaction].self, forKey: .reactions) ?? []
        attachments = try c.decodeIfPresent([TeamAttachment].self, forKey: .attachments) ?? []
        pinned = try c.decodeIfPresent(Bool.self, forKey: .pinned) ?? false
        editedAt = try c.decodeIfPresent(Date.self, forKey: .editedAt)
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id)
        try c.encode(isUser, forKey: .isUser)
        try c.encodeIfPresent(accountID, forKey: .accountID)
        try c.encode(senderName, forKey: .senderName)
        try c.encodeIfPresent(colorHex, forKey: .colorHex)
        try c.encode(content, forKey: .content)
        try c.encode(date, forKey: .date)
        try c.encode(status, forKey: .status)
        try c.encode(targets, forKey: .targets)
        try c.encodeIfPresent(error, forKey: .error)
        try c.encodeIfPresent(stageLabel, forKey: .stageLabel)
        try c.encodeIfPresent(hopDepth, forKey: .hopDepth)
        try c.encode(autoRouted, forKey: .autoRouted)
        try c.encodeIfPresent(replyToID, forKey: .replyToID)
        try c.encode(mentions, forKey: .mentions)
        try c.encode(reactions, forKey: .reactions)
        try c.encode(attachments, forKey: .attachments)
        try c.encode(pinned, forKey: .pinned)
        try c.encodeIfPresent(editedAt, forKey: .editedAt)
    }
}

/// One team member's room identity: display name, role, color, photo.
struct TeamMemberProfile: Codable, Equatable, Identifiable {
    var accountID: UUID
    var displayName: String
    var role: String
    var description: String
    var colorHex: String
    /// Local photo file name under Application Support/team-avatars,
    /// if the user picked one. Falls back to a colored initial.
    var avatarFile: String?

    var id: UUID { accountID }

    init(
        accountID: UUID,
        displayName: String = "",
        role: String = "",
        description: String = "",
        colorHex: String = "#2563eb",
        avatarFile: String? = nil
    ) {
        self.accountID = accountID
        self.displayName = displayName
        self.role = role
        self.description = description
        self.colorHex = colorHex
        self.avatarFile = avatarFile
    }
}

/// actorID nil = the user (desktop TeamReaction actor None = "You").
struct TeamReaction: Codable, Equatable {
    var emoji: String
    var actorID: UUID?
    var actorName: String
    var createdAt: Date

    init(emoji: String, actorID: UUID? = nil, actorName: String = "", createdAt: Date = Date()) {
        self.emoji = emoji
        self.actorID = actorID
        self.actorName = actorName
        self.createdAt = createdAt
    }
}

/// A file attached to a team message; bytes live on disk, not in JSON.
struct TeamAttachment: Codable, Equatable, Identifiable {
    var id: UUID
    var name: String
    var mimeType: String
    var sizeBytes: Int64
    /// File name under Application Support/team-attachments/<group>/.
    var fileName: String

    init(
        id: UUID = UUID(),
        name: String = "attachment",
        mimeType: String = "application/octet-stream",
        sizeBytes: Int64 = 0,
        fileName: String = ""
    ) {
        self.id = id
        self.name = name
        self.mimeType = mimeType
        self.sizeBytes = sizeBytes
        self.fileName = fileName
    }
}

struct TeamTask: Codable, Equatable, Identifiable {
    var id: UUID
    var title: String
    var description: String
    var status: String
    var ownerID: UUID?
    var createdByID: UUID?
    var createdByName: String
    var priority: String
    var projectTag: String?
    var createdAt: Date
    var updatedAt: Date
    var completedAt: Date?

    init(
        id: UUID = UUID(),
        title: String = "",
        description: String = "",
        status: String = "backlog",
        ownerID: UUID? = nil,
        createdByID: UUID? = nil,
        createdByName: String = "",
        priority: String = "normal",
        projectTag: String? = nil,
        createdAt: Date = Date(),
        updatedAt: Date = Date(),
        completedAt: Date? = nil
    ) {
        self.id = id
        self.title = title
        self.description = description
        self.status = status
        self.ownerID = ownerID
        self.createdByID = createdByID
        self.createdByName = createdByName
        self.priority = priority
        self.projectTag = projectTag
        self.createdAt = createdAt
        self.updatedAt = updatedAt
        self.completedAt = completedAt
    }
}

struct TeamTaskActivity: Codable, Equatable, Identifiable {
    var id: UUID
    var taskID: UUID
    var type: String
    var actorID: UUID?
    var actorName: String
    var summary: String
    var createdAt: Date

    init(
        id: UUID = UUID(),
        taskID: UUID = UUID(),
        type: String = "",
        actorID: UUID? = nil,
        actorName: String = "",
        summary: String = "",
        createdAt: Date = Date()
    ) {
        self.id = id
        self.taskID = taskID
        self.type = type
        self.actorID = actorID
        self.actorName = actorName
        self.summary = summary
        self.createdAt = createdAt
    }
}

/// One persistent group: members, shared knowledge, workflow settings
/// and the whole transcript. Desktop's `GroupChatRecord` minus
/// `threadBindings` (iOS sends into whatever chat is already open, it
/// does not bind a group to a thread URL).
struct GroupChatGroup: Equatable, Identifiable {
    var id: UUID
    var name: String
    var members: [GroupChatMember]
    /// Free-text context injected into every member's prompt, and where
    /// round summaries land. Capped at 8000 characters by the store.
    var sharedContext: String
    var skills: [GroupSharedSkill]
    var workflowMode: GroupWorkflowMode
    /// A2A hand-off ceiling, clamped to 1-3 by the store (desktop does
    /// the same); desktop's default is 2.
    var maxRelayHops: Int
    var messages: [GroupChatMessage]
    var createdAt: Date
    /// The one read-only group migrated from the first build's flat
    /// session history. False for every group the user creates.
    var isArchive: Bool
    // Team room only (workflowMode == .room).
    var orchestratorID: UUID?
    var profiles: [TeamMemberProfile]
    var tasks: [TeamTask]
    var taskActivity: [TeamTaskActivity]

    var isTeam: Bool { workflowMode == .room }

    func profile(for accountID: UUID?) -> TeamMemberProfile? {
        guard let accountID else { return nil }
        return profiles.first { $0.accountID == accountID }
    }

    init(
        id: UUID = UUID(),
        name: String = "",
        members: [GroupChatMember] = [],
        sharedContext: String = "",
        skills: [GroupSharedSkill] = [],
        workflowMode: GroupWorkflowMode = .parallel,
        maxRelayHops: Int = 2,
        messages: [GroupChatMessage] = [],
        createdAt: Date = Date(),
        isArchive: Bool = false,
        orchestratorID: UUID? = nil,
        profiles: [TeamMemberProfile] = [],
        tasks: [TeamTask] = [],
        taskActivity: [TeamTaskActivity] = []
    ) {
        self.id = id
        self.name = name
        self.members = members
        self.sharedContext = sharedContext
        self.skills = skills
        self.workflowMode = workflowMode
        self.maxRelayHops = maxRelayHops
        self.messages = messages
        self.createdAt = createdAt
        self.isArchive = isArchive
        self.orchestratorID = orchestratorID
        self.profiles = profiles
        self.tasks = tasks
        self.taskActivity = taskActivity
    }
}

extension GroupChatGroup: Codable {
    enum CodingKeys: String, CodingKey {
        case id, name, members, sharedContext, skills, workflowMode
        case maxRelayHops, messages, createdAt, isArchive
        case orchestratorID, profiles, tasks, taskActivity
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(UUID.self, forKey: .id)
        name = try c.decodeIfPresent(String.self, forKey: .name) ?? ""
        members = try c.decodeIfPresent([GroupChatMember].self, forKey: .members) ?? []
        sharedContext = try c.decodeIfPresent(String.self, forKey: .sharedContext) ?? ""
        skills = try c.decodeIfPresent([GroupSharedSkill].self, forKey: .skills) ?? []
        let rawMode = try c.decodeIfPresent(String.self, forKey: .workflowMode) ?? "parallel"
        workflowMode = GroupWorkflowMode(rawValue: rawMode) ?? .parallel
        maxRelayHops = try c.decodeIfPresent(Int.self, forKey: .maxRelayHops) ?? 2
        messages = try c.decodeIfPresent([GroupChatMessage].self, forKey: .messages) ?? []
        createdAt = try c.decodeIfPresent(Date.self, forKey: .createdAt) ?? Date()
        isArchive = try c.decodeIfPresent(Bool.self, forKey: .isArchive) ?? false
        orchestratorID = try c.decodeIfPresent(UUID.self, forKey: .orchestratorID)
        profiles = try c.decodeIfPresent([TeamMemberProfile].self, forKey: .profiles) ?? []
        tasks = try c.decodeIfPresent([TeamTask].self, forKey: .tasks) ?? []
        taskActivity = try c.decodeIfPresent([TeamTaskActivity].self, forKey: .taskActivity) ?? []
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id)
        try c.encode(name, forKey: .name)
        try c.encode(members, forKey: .members)
        try c.encode(sharedContext, forKey: .sharedContext)
        try c.encode(skills, forKey: .skills)
        try c.encode(workflowMode, forKey: .workflowMode)
        try c.encode(maxRelayHops, forKey: .maxRelayHops)
        try c.encode(messages, forKey: .messages)
        try c.encode(createdAt, forKey: .createdAt)
        try c.encode(isArchive, forKey: .isArchive)
        try c.encodeIfPresent(orchestratorID, forKey: .orchestratorID)
        try c.encode(profiles, forKey: .profiles)
        try c.encode(tasks, forKey: .tasks)
        try c.encode(taskActivity, forKey: .taskActivity)
    }
}

/// What `parseMentions` found. `memberIDs` is in order of first
/// appearance, deduplicated; `channels` holds any of "muse" / "api" /
/// "cli" that were mentioned (desktop routes those to its external
/// agents — iOS has none, but the parse stays identical so the tokens
/// are still recognised and stripped the same way).
struct GroupMentionParse {
    var mentionAll: Bool
    var memberIDs: [UUID]
    var channels: [String]

    init(mentionAll: Bool = false, memberIDs: [UUID] = [], channels: [String] = []) {
        self.mentionAll = mentionAll
        self.memberIDs = memberIDs
        self.channels = channels
    }
}

/// The desktop GroupEngine, as pure functions.
enum GroupChatLogic {

    // MARK: - @mentions

    /// Desktop `parseAtMentions`, MemberKey swapped for UUID.
    ///
    /// A mention starts with `@` or the full-width `＠`, and only counts
    /// when the character before it is not an ASCII letter or digit —
    /// that is what keeps `a@all.com` an email address instead of a
    /// broadcast. `@全体成员` / `@全体` / `@所有人` / `@all` (any case, and
    /// `all` only when not followed by an ASCII letter or digit, so
    /// `@alloy` is just a word) mean everyone. Members match by exact
    /// name, case-insensitively, longest name first — so names with
    /// spaces work, and `@Gregory` never resolves to Greg. There is
    /// deliberately no boundary check AFTER a member name (desktop has
    /// none): `@Greg!` and `@Greg,look` both reach Greg. Channel tokens
    /// are tried only after members, so an account actually named
    /// "muse" wins over the channel. Unknown mentions are ignored here
    /// and left in the text.
    static func parseMentions(_ text: String, members: [(id: UUID, name: String)]) -> GroupMentionParse {
        // Empty names are dropped: every string has the empty prefix,
        // so one blank account name would swallow every mention.
        // Desktop never has to care (its aliases are never blank).
        let sorted = members.filter { !$0.name.isEmpty }.sorted { $0.name.count > $1.name.count }
        var memberIDs: [UUID] = []
        var channels: [String] = []
        var mentionAll = false
        let chars = Array(text)
        var i = 0

        func isAlnum(_ c: Character?) -> Bool {
            guard let c else { return false }
            return c.isASCII && (c.isLetter || c.isNumber)
        }

        while i < chars.count {
            let ch = chars[i]
            if ch != "@" && ch != "＠" { i += 1; continue }
            if i > 0 && isAlnum(chars[i - 1]) { i += 1; continue }
            let after = String(chars.dropFirst(i + 1))
            let lowerAfter = after.lowercased()
            if after.hasPrefix("全体成员") || after.hasPrefix("全体") || after.hasPrefix("所有人") ||
                (lowerAfter.hasPrefix("all") && !isAlnum(after.dropFirst(3).first)) {
                mentionAll = true
                i += 1
                continue
            }
            var matched = false
            for member in sorted {
                if lowerAfter.hasPrefix(member.name.lowercased()) {
                    if !memberIDs.contains(member.id) { memberIDs.append(member.id) }
                    i += 1 + member.name.count
                    matched = true
                    break
                }
            }
            if matched { continue }
            for channel in ["muse", "api", "cli"] {
                if lowerAfter.hasPrefix(channel) && !isAlnum(after.dropFirst(channel.count).first) {
                    if !channels.contains(channel) { channels.append(channel) }
                    i += 1 + channel.count
                    matched = true
                    break
                }
            }
            if !matched { i += 1 }
        }
        return GroupMentionParse(mentionAll: mentionAll, memberIDs: memberIDs, channels: channels)
    }

    /// Desktop `stripRoutingMentions`: removes every known routing token
    /// (member names, the everyone-words, the channels — longest first,
    /// case-insensitive) plus any spaces, tabs or `、` right after it,
    /// then trims separator punctuation off both ends. If nothing is
    /// left ("@all" on its own), the original text comes back trimmed
    /// rather than sending an empty prompt.
    ///
    /// One fix over desktop: desktop strips with no boundary check at
    /// all, so "mail a@all.com" loses its "@all" and arrives as
    /// "mail a.com". Here a token only strips when the character before
    /// the `@` is not an ASCII letter or digit — the same rule the
    /// parser already uses, so what was not parsed as a mention is not
    /// eaten either. Everything else is desktop's, quirks included:
    /// there is still no boundary after the token, so "@alloy" (not a
    /// mention) strips to "oy", exactly as on the Mac.
    static func stripRoutingMentions(_ text: String, memberNames: [String]) -> String {
        let aliases = (memberNames.filter { !$0.isEmpty } + ["全体成员", "全体", "所有人", "all", "muse", "api", "cli"])
            .sorted { $0.count > $1.count }
        let chars = Array(text)
        var out = ""
        var i = 0

        func isAlnum(_ c: Character) -> Bool {
            c.isASCII && (c.isLetter || c.isNumber)
        }

        while i < chars.count {
            let ch = chars[i]
            if (ch == "@" || ch == "＠") && !(i > 0 && isAlnum(chars[i - 1])) {
                let after = String(chars.dropFirst(i + 1))
                let lowerAfter = after.lowercased()
                if let hit = aliases.first(where: { lowerAfter.hasPrefix($0.lowercased()) }) {
                    i += 1 + hit.count
                    while i < chars.count && (chars[i] == " " || chars[i] == "\t" || chars[i] == "、") { i += 1 }
                    continue
                }
            }
            out.append(ch)
            i += 1
        }
        let cleaned = out.trimmingCharacters(in: CharacterSet(charactersIn: " \t\n\r，,、：:"))
        return cleaned.isEmpty ? text.trimmingCharacters(in: .whitespacesAndNewlines) : cleaned
    }

    // MARK: - Prompt building

    /// The combined web prompt from desktop `buildGroupMemberPrompt`.
    /// Desktop strips the mentions itself; here `question` must already
    /// be the stripped text (the engine parses and strips once per
    /// round, not once per member), and it is used exactly as passed.
    ///
    /// Sections in desktop's order: role, `[Shared context]` (3200
    /// characters), `[Enabled skills]` (4200 for all of them together),
    /// the A2A rules, `[Stage requirements]`. Role, context and skills
    /// only go in when `includeKnowledge` — desktop sends them on a
    /// member's first turn in a thread and skips them after, so a long
    /// group chat does not re-pay for the same context every round.
    /// With no sections at all the question comes back bare, which is
    /// what a plain parallel group sends.
    static func buildPrompt(
        question: String,
        role: String?,
        sharedContext: String,
        skills: [GroupSharedSkill],
        includeKnowledge: Bool,
        stageInstruction: String?,
        a2aInstruction: String?
    ) -> String {
        let myRole = role?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let enabledSkills = skills.filter { $0.enabled && !$0.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

        var sys: [String] = []
        if includeKnowledge {
            if !myRole.isEmpty { sys.append("Your group chat role: \(myRole) (please answer mainly from this perspective).") }
            let ctx = sharedContext.trimmingCharacters(in: .whitespacesAndNewlines)
            if !ctx.isEmpty { sys.append("[Shared context]\n\(ctx.prefix(3200))") }
            if !enabledSkills.isEmpty {
                let lines = enabledSkills.map { "- \"\($0.name)\": \($0.content)" }.joined(separator: "\n")
                sys.append("[Enabled skills]\n\(lines.prefix(4200))")
            }
        }
        if let a2a = a2aInstruction?.trimmingCharacters(in: .whitespacesAndNewlines), !a2a.isEmpty {
            sys.append(a2a)
        }
        if let stage = stageInstruction?.trimmingCharacters(in: .whitespacesAndNewlines), !stage.isEmpty {
            sys.append("[Stage requirements]\n\(stage)")
        }
        let sysPrompt = sys.joined(separator: "\n\n")
        if sysPrompt.isEmpty { return question }
        return [sysPrompt, "[Current question]\n\(question)", "(Please answer the \"Current question\" directly; do not repeat the bracketed headings above.)"]
            .joined(separator: "\n\n")
    }

    // MARK: - Review stages (desktop buildReviewStageInstruction)

    static func reviewDraftInstruction() -> String {
        "You are responsible for the \"Draft proposal\" stage: please first provide a clear, actionable first draft or core answer for later cross-review by other members."
    }

    static func reviewCritiqueInstruction(draftAuthor: String, draft: String) -> String {
        "You are responsible for the \"Cross-review\" stage. Here is the draft proposal submitted by \"\(draftAuthor)\":\n---\n\(draft.prefix(3500))\n---\nPlease focus on gaps, edge-case risks, or areas for improvement, and suggest concrete improvements."
    }

    static func reviewSynthesisInstruction(draftAuthor: String, draft: String, critiques: [(author: String, text: String)]) -> String {
        let summary = critiques.map { "[Review feedback from \($0.author)]\n\($0.text.prefix(1800))" }.joined(separator: "\n\n")
        return "You are responsible for the \"Final draft\" stage. Here is the draft by \"\(draftAuthor)\" and the review feedback:\n--- Draft ---\n\(draft.prefix(2500))\n--- Review feedback ---\n\(summary.prefix(4000))\n---\nPlease incorporate the reasonable suggestions and produce the final version."
    }

    // MARK: - A2A relay

    /// Desktop's `[A2A relay rules]` section. `peers` are the other
    /// members' plain names (the `@` is added here; a name that already
    /// carries one is left alone), and `hopsRemaining` is what desktop
    /// prints as `maxRelayHops - hopDepth`. Callers only ask for this
    /// when the mode is A2A, hops remain and there is somebody to hand
    /// off to — with no peers this returns an empty string, which
    /// `buildPrompt` then skips.
    static func a2aRules(alias: String, peers: [String], hopsRemaining: Int) -> String {
        let mentions = peers
            .filter { !$0.isEmpty }
            .map { $0.hasPrefix("@") || $0.hasPrefix("＠") ? $0 : "@\($0)" }
        guard !mentions.isEmpty else { return "" }
        return "[A2A relay rules] You are \"\(alias)\". If you need another member to add to or verify your answer, name them at the end of your reply with \(mentions.joined(separator: " / ")) to hand off (\(hopsRemaining) hops remaining)."
    }

    // MARK: - Round summary

    /// Desktop `summarizeLatestRound`: the last user prompt (42
    /// characters of it, whitespace collapsed) and one line per finished
    /// reply after it (320 characters each), ready to append to the
    /// group's shared context. Nil when there is no user message yet or
    /// nobody has actually answered the last one — a round of failures
    /// is not worth remembering.
    static func summarizeLatestRound(messages: [GroupChatMessage]) -> String? {
        guard let lastUserIdx = messages.lastIndex(where: { $0.isUser }) else { return nil }
        let userMsg = messages[lastUserIdx]
        let replies = messages.dropFirst(lastUserIdx + 1).filter {
            !$0.isUser && $0.status == .done && !$0.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        }
        guard !replies.isEmpty else { return nil }
        let topic = userMsg.content.replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression).prefix(42)
        var lines = ["[Round summary · \(topic)]"]
        for reply in replies {
            let snip = reply.content.replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression).prefix(320)
            let stage = reply.stageLabel.map { "(\($0))" } ?? ""
            lines.append("- \(reply.senderName)\(stage): \(snip)")
        }
        return lines.joined(separator: "\n")
    }
}
