import Foundation

/// Pure team-room logic, ported from Android TeamLogic.kt (itself the
/// desktop team_engine.rs): room routing, the team prompt,
/// <team-actions> / <team-reactions> parsing, and the task ownership
/// guard. No UI or disk access, so the CI unit tests cover it directly.
enum TeamLogic {

    static let teamColors = [
        "#2563eb", "#db2777", "#059669", "#d97706",
        "#7c3aed", "#0891b2", "#dc2626", "#4f46e5"
    ]

    static let taskStatuses = [
        "backlog", "in_progress", "waiting_user", "review", "done", "cancelled"
    ]
    static let taskPriorities = ["low", "normal", "high"]

    static func cleanStatus(_ value: String?) -> String? {
        guard let value, taskStatuses.contains(value) else { return nil }
        return value
    }

    static func cleanPriority(_ value: String?) -> String? {
        guard let value, taskPriorities.contains(value) else { return nil }
        return value
    }

    static func validColor(_ value: String) -> Bool {
        value.count == 7 && value.hasPrefix("#")
            && value.dropFirst().allSatisfy { $0.isHexDigit }
    }

    static func defaultProfiles(members: [(id: UUID, name: String)]) -> [TeamMemberProfile] {
        members.enumerated().map { index, member in
            TeamMemberProfile(
                accountID: member.id,
                displayName: member.name,
                colorHex: teamColors[index % teamColors.count]
            )
        }
    }

    static func cleanProfile(_ profile: inout TeamMemberProfile, fallbackName: String) {
        let name = String(profile.displayName.trimmingCharacters(in: .whitespacesAndNewlines).prefix(60))
        profile.displayName = name.isEmpty ? (fallbackName.isEmpty ? "Agent" : fallbackName) : name
        profile.role = String(profile.role.trimmingCharacters(in: .whitespacesAndNewlines).prefix(120))
        profile.description = String(profile.description.trimmingCharacters(in: .whitespacesAndNewlines).prefix(1000))
        let color = profile.colorHex.trimmingCharacters(in: .whitespacesAndNewlines)
        profile.colorHex = validColor(color) ? color : "#2563eb"
    }

    /// Room routing: @all wakes everyone, explicit @mentions wake those
    /// members, otherwise the orchestrator (or first member) replies.
    static func routeTargets(
        text: String,
        members: [(id: UUID, name: String)],
        orchestratorID: UUID?
    ) -> [UUID] {
        guard !members.isEmpty else { return [] }
        let parsed = GroupChatLogic.parseMentions(text, members: members)
        if parsed.mentionAll { return members.map { $0.id } }
        let explicit = parsed.memberIDs.filter { id in members.contains { $0.id == id } }
        if !explicit.isEmpty { return explicit }
        let orchestrator = members.first { $0.id == orchestratorID } ?? members[0]
        return [orchestrator.id]
    }

    struct TeamMentionParse {
        var memberIDs: [UUID]
        var mentionAll: Bool
    }

    /// Mentions in an agent reply that hand a teammate the next turn.
    /// Code blocks, quotes and transcript lines never count.
    static func parseTeamMentions(text: String, members: [(id: UUID, name: String)]) -> TeamMentionParse {
        var kept: [String] = []
        var inFence = false
        for line in text.components(separatedBy: "\n") {
            let trimmed = line.drop(while: { $0 == " " || $0 == "\t" })
            if trimmed.hasPrefix("```") { inFence.toggle(); continue }
            if inFence || trimmed.hasPrefix(">") { continue }
            if trimmed.hasPrefix("Assistant message:") || trimmed.hasPrefix("User message:") { continue }
            kept.append(line)
        }
        let body = kept.joined(separator: "\n")
        let lower = body.lowercased()
        let mentionAll = kept.contains { line in
            let t = line.trimmingCharacters(in: .whitespaces).lowercased()
            return t.hasPrefix("@all") || t.hasPrefix("@全体") || t.hasPrefix("@所有人")
        }
        var ids: [UUID] = []
        for member in members {
            let alias = member.name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            if alias.isEmpty { continue }
            let needle = "@" + alias
            var searchFrom = lower.startIndex
            while let range = lower.range(of: needle, range: searchFrom..<lower.endIndex) {
                let after = range.upperBound < lower.endIndex ? lower[range.upperBound] : nil
                let boundary = after == nil || !(after!.isLetter || after!.isNumber || after == "_")
                if boundary {
                    if !ids.contains(member.id) { ids.append(member.id) }
                    break
                }
                searchFrom = range.upperBound
            }
        }
        return TeamMentionParse(memberIDs: ids, mentionAll: mentionAll)
    }

    private static func shortID(_ id: UUID) -> String {
        String(id.uuidString.prefix(8)).lowercased()
    }

    static func displayName(team: GroupChatGroup, accountID: UUID, fallback: String) -> String {
        let name = team.profile(for: accountID)?.displayName
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return name.isEmpty ? fallback : name
    }

    static func buildTeamPrompt(
        team: GroupChatGroup,
        memberID: UUID,
        members: [(id: UUID, name: String)],
        triggerMessageID: UUID
    ) -> String {
        func nameOf(_ id: UUID) -> String {
            members.first { $0.id == id }?.name ?? "the orchestrator"
        }
        let myName = nameOf(memberID)
        let orchestratorID = team.orchestratorID
        let isOrchestrator = orchestratorID == memberID
        let orchestratorName = orchestratorID.map(nameOf) ?? "the orchestrator"

        let roster = members.map { member -> String in
            let profile = team.profile(for: member.id)
            let role = profile?.role.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            let description = profile?.description.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            var line = "- @\(member.name)"
            if orchestratorID == member.id { line += " [orchestrator]" }
            if !role.isEmpty { line += " — \(role)" }
            if !description.isEmpty { line += ". \(description)" }
            return line
        }.joined(separator: "\n")

        let transcript = team.messages
            .filter { ![GroupChatStatus.queued, .sending, .preparing, .waiting].contains($0.status) }
            .suffix(40)
            .map { message -> String in
                let sender = message.isUser ? "User" : message.senderName
                let reply = message.replyToID.map { " (reply to \(shortID($0)))" } ?? ""
                let files = message.attachments.isEmpty ? ""
                    : "\n  Attachments: " + message.attachments.map { $0.name }.joined(separator: ", ")
                let content = String(message.content.trimmingCharacters(in: .whitespacesAndNewlines).prefix(2400))
                return "[\(shortID(message.id))] \(sender)\(reply): \(content)\(files)"
            }.joined(separator: "\n")

        let tasks: String
        if team.tasks.isEmpty {
            tasks = "No tasks yet."
        } else {
            tasks = team.tasks.suffix(40).reversed().map { task -> String in
                let owner = task.ownerID.map(nameOf) ?? "unassigned"
                let tagText = task.projectTag?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                let tag = tagText.isEmpty ? "" : " | project=\(tagText)"
                return "- [\(shortID(task.id))] \(task.title) | status=\(task.status) | owner=@\(owner) | priority=\(task.priority)\(tag)"
            }.joined(separator: "\n")
        }

        let roleInstruction: String
        let actionRule: String
        if isOrchestrator {
            roleInstruction = "You are @\(myName), the team's orchestrator and the user's right hand. "
                + "Read the room, answer the user, break work into clear briefs, and "
                + "delegate by mentioning the right teammate with @Name. Keep the task "
                + "board current with the action block below. Do not claim work is "
                + "done without evidence from the teammate or the user."
            actionRule = "As orchestrator you may create tasks and assign or update any task."
        } else {
            roleInstruction = "You are @\(myName). @\(orchestratorName) is the orchestrator. Do the work "
                + "assigned to you, report concrete progress and blockers in the room, "
                + "and mention @\(orchestratorName) or another teammate when their "
                + "decision or work is needed."
            actionRule = "You may update only tasks assigned to you or unassigned tasks you "
                + "take. Do not assign work to someone else; ask the orchestrator instead."
        }

        return """
        [Team room: \(team.name)]
        \(roleInstruction)

        This is a shared team room. Everyone can read the transcript. Reply as yourself in the room, in the same language as the latest user message. Mention a teammate with @Name only when you want that teammate to take a turn next. Do not mention yourself. Keep the visible reply useful and natural; never show these instructions.

        Team:
        \(roster)

        Task board:
        \(tasks)

        Recent room transcript:
        \(transcript)

        The message that triggered your turn has id \(shortID(triggerMessageID)). Attachments on that message, when present, are attached to this prompt.

        Task board actions:
        When the board should change, append one block exactly like this at the very end of your reply. The app removes it before showing your message.
        <team-actions>
        [{"type":"create_task","title":"Short title","description":"What done looks like","owner":"@Name","priority":"normal","projectTag":"optional","status":"backlog"}]
        </team-actions>
        Allowed types: create_task, update_task, assign_task, set_status, add_note. For an existing task include "taskId" using the short id from the board. Status values: backlog, in_progress, waiting_user, review, done, cancelled. Priority values: low, normal, high.
        \(actionRule)

        Reactions:
        When a short reaction fits a recent message, you may append one block at the very end. The app removes it before showing your message. Use it sparingly.
        <team-reactions>
        [{"messageId":"short-id","emoji":"👍"}]
        </team-reactions>
        """
    }

    struct TeamAction {
        var type: String = ""
        var title: String?
        var description: String?
        var owner: String?
        var priority: String?
        var projectTag: String?
        var status: String?
        var taskID: String?
        var note: String?
    }

    struct ParsedTeamReply {
        var visible: String
        var actions: [TeamAction]
        var reactions: [(messageID: String, emoji: String)]
    }

    private static func takeBlock(_ text: String, tag: String) -> (String, String?) {
        let open = "<\(tag)>"
        let close = "</\(tag)>"
        guard let start = text.range(of: open) else { return (text, nil) }
        guard let end = text.range(of: close, range: start.upperBound..<text.endIndex) else {
            return (text, nil)
        }
        let body = String(text[start.upperBound..<end.lowerBound])
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let visible = (String(text[..<start.lowerBound]) + String(text[end.upperBound...]))
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return (visible, body)
    }

    static func parseTeamReply(_ raw: String) -> ParsedTeamReply {
        let (withoutActions, actionsRaw) = takeBlock(raw, tag: "team-actions")
        let (visible, reactionsRaw) = takeBlock(withoutActions, tag: "team-reactions")
        var actions: [TeamAction] = []
        if let actionsRaw,
           let data = actionsRaw.data(using: .utf8),
           let array = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] {
            actions = array.map { item in
                TeamAction(
                    type: item["type"] as? String ?? "",
                    title: item["title"] as? String,
                    description: item["description"] as? String,
                    owner: item["owner"] as? String,
                    priority: item["priority"] as? String,
                    projectTag: item["projectTag"] as? String,
                    status: item["status"] as? String,
                    taskID: item["taskId"] as? String,
                    note: item["note"] as? String
                )
            }
        }
        var reactions: [(messageID: String, emoji: String)] = []
        if let reactionsRaw,
           let data = reactionsRaw.data(using: .utf8),
           let array = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] {
            for item in array {
                let messageID = (item["messageId"] as? String ?? "")
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                let emoji = (item["emoji"] as? String ?? "")
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                if !messageID.isEmpty && !emoji.isEmpty && emoji.unicodeScalars.count <= 8 {
                    reactions.append((messageID, emoji))
                }
            }
        }
        return ParsedTeamReply(visible: visible, actions: actions, reactions: reactions)
    }

    private static func findMember(members: [(id: UUID, name: String)], raw: String?) -> UUID? {
        guard var name = raw?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() else { return nil }
        while name.hasPrefix("@") { name.removeFirst() }
        if name.isEmpty || name == "unassigned" || name == "none" { return nil }
        return members.first { $0.name.lowercased() == name }?.id
    }

    private static func activity(
        taskID: UUID, actorID: UUID?, actorName: String,
        kind: String, summary: String, now: Date
    ) -> TeamTaskActivity {
        TeamTaskActivity(
            taskID: taskID, type: kind, actorID: actorID,
            actorName: actorName, summary: summary, createdAt: now
        )
    }

    /// Ownership guard: only the orchestrator creates tasks or touches
    /// other people's tasks; a member touches their own or unassigned
    /// tasks, and can only assign to themselves.
    @discardableResult
    static func applyTeamActions(
        team: inout GroupChatGroup,
        members: [(id: UUID, name: String)],
        actorID: UUID,
        actorName: String,
        actions: [TeamAction],
        now: Date
    ) -> Int {
        let isOrchestrator = team.orchestratorID == actorID
        var applied = 0
        for action in actions.prefix(12) {
            if action.type == "create_task" {
                guard isOrchestrator else { continue }
                let title = String((action.title ?? "")
                    .trimmingCharacters(in: .whitespacesAndNewlines).prefix(180))
                guard !title.isEmpty else { continue }
                let status = cleanStatus(action.status) ?? "backlog"
                let tag = (action.projectTag ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                let task = TeamTask(
                    title: title,
                    description: String((action.description ?? "")
                        .trimmingCharacters(in: .whitespacesAndNewlines).prefix(4000)),
                    status: status,
                    ownerID: findMember(members: members, raw: action.owner),
                    createdByID: actorID,
                    createdByName: actorName,
                    priority: cleanPriority(action.priority) ?? "normal",
                    projectTag: tag.isEmpty ? nil : String(tag.prefix(80)),
                    createdAt: now, updatedAt: now,
                    completedAt: status == "done" ? now : nil
                )
                team.tasks.append(task)
                team.taskActivity.append(activity(
                    taskID: task.id, actorID: actorID, actorName: actorName,
                    kind: "created", summary: "Created task \"\(title)\"", now: now))
                applied += 1
                continue
            }

            let taskRef = (action.taskID ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
            guard !taskRef.isEmpty,
                  let index = team.tasks.firstIndex(where: {
                      $0.id.uuidString.lowercased() == taskRef
                          || $0.id.uuidString.lowercased().hasPrefix(taskRef)
                  }) else { continue }
            let canTouch = isOrchestrator || team.tasks[index].ownerID == actorID
                || team.tasks[index].ownerID == nil
            guard canTouch else { continue }

            var summary = ""
            switch action.type {
            case "update_task":
                let title = (action.title ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                if !title.isEmpty { team.tasks[index].title = String(title.prefix(180)) }
                if let description = action.description {
                    team.tasks[index].description = String(
                        description.trimmingCharacters(in: .whitespacesAndNewlines).prefix(4000))
                }
                if let priority = cleanPriority(action.priority) {
                    team.tasks[index].priority = priority
                }
                if let projectTag = action.projectTag {
                    let tag = projectTag.trimmingCharacters(in: .whitespacesAndNewlines)
                    team.tasks[index].projectTag = tag.isEmpty ? nil : String(tag.prefix(80))
                }
                summary = "Updated task \"\(team.tasks[index].title)\""
            case "assign_task":
                let owner = findMember(members: members, raw: action.owner)
                if !isOrchestrator && owner != actorID { continue }
                team.tasks[index].ownerID = owner
                summary = "Changed owner of \"\(team.tasks[index].title)\""
            case "set_status":
                guard let status = cleanStatus(action.status) else { continue }
                if team.tasks[index].ownerID == nil && !isOrchestrator {
                    team.tasks[index].ownerID = actorID
                }
                team.tasks[index].completedAt = status == "done" ? now : nil
                team.tasks[index].status = status
                summary = "Moved \"\(team.tasks[index].title)\" to \(status)"
            case "add_note":
                let note = (action.note ?? action.description ?? "")
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                guard !note.isEmpty else { continue }
                summary = String(note.prefix(1000))
            default:
                continue
            }
            team.tasks[index].updatedAt = now
            team.taskActivity.append(activity(
                taskID: team.tasks[index].id, actorID: actorID, actorName: actorName,
                kind: action.type, summary: summary, now: now))
            applied += 1
        }
        if team.taskActivity.count > 1000 {
            team.taskActivity.removeFirst(team.taskActivity.count - 1000)
        }
        return applied
    }

    /// Never on your own message, no duplicates.
    @discardableResult
    static func applyTeamReactions(
        team: inout GroupChatGroup,
        actorID: UUID,
        actorName: String,
        reactions: [(messageID: String, emoji: String)],
        now: Date
    ) -> Int {
        var applied = 0
        for reaction in reactions.prefix(6) {
            let ref = reaction.messageID.lowercased()
            guard let index = team.messages.firstIndex(where: {
                $0.id.uuidString.lowercased() == ref
                    || $0.id.uuidString.lowercased().hasPrefix(ref)
            }) else { continue }
            if team.messages[index].accountID == actorID && !team.messages[index].isUser { continue }
            if team.messages[index].reactions.contains(where: {
                $0.actorID == actorID && $0.emoji == reaction.emoji
            }) { continue }
            team.messages[index].reactions.append(TeamReaction(
                emoji: reaction.emoji, actorID: actorID, actorName: actorName, createdAt: now))
            applied += 1
        }
        return applied
    }

    @discardableResult
    static func toggleUserReaction(
        team: inout GroupChatGroup, messageID: UUID, emoji: String, now: Date
    ) -> Bool {
        let clean = emoji.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty, clean.unicodeScalars.count <= 8,
              let index = team.messages.firstIndex(where: { $0.id == messageID })
        else { return false }
        if let existing = team.messages[index].reactions.firstIndex(where: {
            $0.actorID == nil && $0.emoji == clean
        }) {
            team.messages[index].reactions.remove(at: existing)
        } else {
            team.messages[index].reactions.append(TeamReaction(
                emoji: clean, actorID: nil, actorName: "You", createdAt: now))
        }
        return true
    }

    // MARK: - Manual task board (the user is not guard-limited)

    @discardableResult
    static func createTask(
        team: inout GroupChatGroup, title: String, description: String,
        ownerID: UUID?, status: String, priority: String,
        projectTag: String?, now: Date
    ) -> TeamTask? {
        let cleanTitle = String(title.trimmingCharacters(in: .whitespacesAndNewlines).prefix(180))
        guard !cleanTitle.isEmpty else { return nil }
        if let ownerID, !team.members.contains(where: { $0.accountID == ownerID }) { return nil }
        let cleanStatus = cleanStatus(status) ?? "backlog"
        let tag = (projectTag ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let task = TeamTask(
            title: cleanTitle,
            description: String(description.trimmingCharacters(in: .whitespacesAndNewlines).prefix(4000)),
            status: cleanStatus,
            ownerID: ownerID,
            createdByID: nil,
            createdByName: "You",
            priority: cleanPriority(priority) ?? "normal",
            projectTag: tag.isEmpty ? nil : String(tag.prefix(80)),
            createdAt: now, updatedAt: now,
            completedAt: cleanStatus == "done" ? now : nil
        )
        team.tasks.append(task)
        team.taskActivity.append(activity(
            taskID: task.id, actorID: nil, actorName: "You",
            kind: "created", summary: "Created task \"\(cleanTitle)\"", now: now))
        return task
    }

    @discardableResult
    static func updateTask(
        team: inout GroupChatGroup, taskID: UUID, title: String,
        description: String, ownerID: UUID?, status: String,
        priority: String, projectTag: String?, now: Date
    ) -> Bool {
        guard let index = team.tasks.firstIndex(where: { $0.id == taskID }) else { return false }
        let cleanTitle = String(title.trimmingCharacters(in: .whitespacesAndNewlines).prefix(180))
        guard !cleanTitle.isEmpty else { return false }
        if let ownerID, !team.members.contains(where: { $0.accountID == ownerID }) { return false }
        team.tasks[index].title = cleanTitle
        team.tasks[index].description = String(
            description.trimmingCharacters(in: .whitespacesAndNewlines).prefix(4000))
        team.tasks[index].ownerID = ownerID
        if let clean = cleanStatus(status) {
            team.tasks[index].completedAt = clean == "done" ? now : nil
            team.tasks[index].status = clean
        }
        if let clean = cleanPriority(priority) { team.tasks[index].priority = clean }
        let tag = (projectTag ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        team.tasks[index].projectTag = tag.isEmpty ? nil : String(tag.prefix(80))
        team.tasks[index].updatedAt = now
        team.taskActivity.append(activity(
            taskID: taskID, actorID: nil, actorName: "You",
            kind: "updated", summary: "Updated task \"\(cleanTitle)\"", now: now))
        return true
    }

    @discardableResult
    static func deleteTask(team: inout GroupChatGroup, taskID: UUID) -> Bool {
        let before = team.tasks.count
        team.tasks.removeAll { $0.id == taskID }
        if team.tasks.count != before {
            team.taskActivity.removeAll { $0.taskID == taskID }
            return true
        }
        return false
    }
}
