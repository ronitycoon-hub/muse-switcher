import Foundation
import Combine

/// Persistent groups on disk: Application Support/group-chats-v2.json,
/// `{ "version": 2, "groups": [...] }`, written atomically with the
/// default JSON coder (dates as numbers, same as accounts.json and the
/// old history). A separate file from accounts.json on purpose — a
/// transcript problem must never be able to take the logins with it.
/// Prompts, replies, names and times only; never cookies or tokens.
///
/// The first group-chat build kept a flat list of finished sessions in
/// group-chats.json. The first time this store runs without a v2 file,
/// that history becomes one archived group, "Previous sessions", so
/// nothing the user already had disappears in the upgrade. The old file
/// is left exactly where it is.
///
/// Limits are desktop's (AppController.swift createGroupChat /
/// updateGroupChat / updateGroupKnowledge): names trimmed and cut to 32
/// characters, relay hops clamped to 1-3, shared context capped at 8000
/// characters. They are enforced in `createGroup` and `updateGroup`
/// only — `mutateGroup` is the engine's hot path while replies stream
/// in, and it must not second-guess what the engine writes (desktop's
/// append-a-summary path, for one, keeps the LAST 8000 characters of
/// the context, not the first).
@MainActor
final class GroupChatStore: ObservableObject {
    @Published private(set) var groups: [GroupChatGroup] = []

    private let fileURL: URL
    private let legacyURL: URL
    private let supportURL: URL

    init() {
        let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
        try? FileManager.default.createDirectory(at: support, withIntermediateDirectories: true)
        self.supportURL = support
        self.fileURL = support.appendingPathComponent("group-chats-v2.json")
        self.legacyURL = support.appendingPathComponent("group-chats.json")
        load()
    }

    func group(id: UUID) -> GroupChatGroup? {
        groups.first { $0.id == id }
    }

    /// A new group at the end of the list, desktop's defaults (parallel,
    /// 2 relay hops, no knowledge yet). Desktop throws on an empty name;
    /// this cannot, so a blank name becomes "Group chat" — the UI is
    /// expected to ask properly, this is only the floor. Duplicate
    /// member IDs collapse, order kept.
    @discardableResult
    func createGroup(name: String, memberIDs: [UUID]) -> GroupChatGroup {
        var seen = Set<UUID>()
        let unique = memberIDs.filter { seen.insert($0).inserted }
        let group = GroupChatGroup(
            name: Self.cleanedName(name) ?? "Group chat",
            members: unique.map { GroupChatMember(accountID: $0) }
        )
        groups.append(group)
        save()
        return group
    }

    /// A new team room: workflowMode .room (fixed, not a choice),
    /// member profiles with palette colors, one orchestrator.
    @discardableResult
    func createTeam(
        name: String,
        members: [(id: UUID, name: String)],
        orchestratorID: UUID?
    ) -> GroupChatGroup {
        var seen = Set<UUID>()
        let unique = members.filter { seen.insert($0.id).inserted }
        let group = GroupChatGroup(
            name: Self.cleanedName(name) ?? "Team chat",
            members: unique.map { GroupChatMember(accountID: $0.id) },
            workflowMode: .room,
            orchestratorID: unique.contains { $0.id == orchestratorID }
                ? orchestratorID : unique.first?.id,
            profiles: TeamLogic.defaultProfiles(members: unique)
        )
        groups.append(group)
        save()
        return group
    }

    // MARK: - Team files (attachment bytes + avatar photos)

    func attachmentFile(groupID: UUID, attachment: TeamAttachment) -> URL {
        // fileName is app-generated; keep only its last component so a
        // hand-edited store can never point outside the attachments dir.
        let safe = URL(fileURLWithPath: attachment.fileName).lastPathComponent
        return supportURL
            .appendingPathComponent("team-attachments", isDirectory: true)
            .appendingPathComponent(groupID.uuidString, isDirectory: true)
            .appendingPathComponent(safe)
    }

    func avatarFile(profile: TeamMemberProfile) -> URL? {
        guard let avatarFile = profile.avatarFile, !avatarFile.isEmpty else { return nil }
        let safe = URL(fileURLWithPath: avatarFile).lastPathComponent
        return supportURL
            .appendingPathComponent("team-avatars", isDirectory: true)
            .appendingPathComponent(safe)
    }

    /// Stages attachment bytes on disk; nil when the write fails.
    func stageAttachment(
        groupID: UUID, data: Data, name: String, mimeType: String
    ) -> TeamAttachment? {
        let id = UUID()
        let ext = URL(fileURLWithPath: name).pathExtension
        let fileName = ext.isEmpty ? id.uuidString : "\(id.uuidString).\(ext)"
        let attachment = TeamAttachment(
            id: id, name: name, mimeType: mimeType,
            sizeBytes: Int64(data.count), fileName: fileName)
        let url = attachmentFile(groupID: groupID, attachment: attachment)
        do {
            try FileManager.default.createDirectory(
                at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try data.write(to: url, options: .atomic)
            return attachment
        } catch {
            return nil
        }
    }

    func removeAttachmentFile(groupID: UUID, attachment: TeamAttachment) {
        try? FileManager.default.removeItem(
            at: attachmentFile(groupID: groupID, attachment: attachment))
    }

    /// Saves a picked avatar photo; returns the stored file name.
    func saveAvatar(data: Data, accountID: UUID) -> String? {
        let fileName = "\(accountID.uuidString).jpg"
        let url = supportURL
            .appendingPathComponent("team-avatars", isDirectory: true)
            .appendingPathComponent(fileName)
        do {
            try FileManager.default.createDirectory(
                at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try data.write(to: url, options: .atomic)
            return fileName
        } catch {
            return nil
        }
    }

    /// Replaces the group with the same ID, limits enforced. A blank
    /// name keeps the name already stored rather than wiping it.
    /// Unknown ID: nothing happens — creating is `createGroup`'s job,
    /// and silently resurrecting a deleted group would be worse.
    func updateGroup(_ group: GroupChatGroup) {
        guard let index = groups.firstIndex(where: { $0.id == group.id }) else { return }
        var cleaned = group
        cleaned.name = Self.cleanedName(group.name) ?? groups[index].name
        cleaned.maxRelayHops = max(1, min(3, group.maxRelayHops))
        cleaned.sharedContext = String(group.sharedContext.prefix(8000))
        if cleaned.isTeam {
            // Profiles only for current members, cleaned; the
            // orchestrator must be a member (first member fallback).
            let memberIDs = Set(cleaned.members.map { $0.accountID })
            cleaned.profiles = cleaned.profiles.filter { memberIDs.contains($0.accountID) }
            for index in cleaned.profiles.indices {
                TeamLogic.cleanProfile(&cleaned.profiles[index], fallbackName: "")
            }
            if let orchestrator = cleaned.orchestratorID, !memberIDs.contains(orchestrator) {
                cleaned.orchestratorID = cleaned.members.first?.accountID
            }
            for index in cleaned.tasks.indices {
                cleaned.tasks[index].status =
                    TeamLogic.cleanStatus(cleaned.tasks[index].status) ?? "backlog"
                cleaned.tasks[index].priority =
                    TeamLogic.cleanPriority(cleaned.tasks[index].priority) ?? "normal"
            }
        }
        groups[index] = cleaned
        save()
    }

    func deleteGroup(id: UUID) {
        groups.removeAll { $0.id == id }
        let dir = supportURL
            .appendingPathComponent("team-attachments", isDirectory: true)
            .appendingPathComponent(id.uuidString, isDirectory: true)
        try? FileManager.default.removeItem(at: dir)
        save()
    }

    /// In-place change, for the engine: appending messages, streaming a
    /// reply into one, flipping a status. `persist: false` updates the
    /// published state without touching the disk — a reply that changes
    /// every poll must not rewrite the whole file every poll; the engine
    /// persists when a message reaches a terminal state. Unknown ID
    /// (the group was deleted mid-round): nothing happens.
    func mutateGroup(id: UUID, persist: Bool = true, _ change: (inout GroupChatGroup) -> Void) {
        guard let index = groups.firstIndex(where: { $0.id == id }) else { return }
        change(&groups[index])
        if persist { save() }
    }

    /// Writes the whole file now, atomically, keeping the previous
    /// good file as .bak (StoreFiles).
    func save() {
        guard let data = try? JSONEncoder().encode(StoredGroups(version: 2, groups: groups)) else { return }
        StoreFiles.write(data, to: fileURL) { candidate in
            (try? JSONDecoder().decode(StoredGroups.self, from: candidate)) != nil
        }
    }

    private static func cleanedName(_ name: String) -> String? {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : String(trimmed.prefix(32))
    }

    // MARK: - Loading and the one-time migration

    private struct StoredGroups: Codable {
        var version: Int
        var groups: [GroupChatGroup]
    }

    private func load() {
        // StoreFiles quarantines an unreadable file as .unreadable-*
        // and restores the .bak; starting empty over a corrupt file
        // would destroy whatever might still be recoverable. The
        // legacy migration below only runs when neither file exists.
        let hadFile = FileManager.default.fileExists(atPath: fileURL.path)
            || FileManager.default.fileExists(atPath: StoreFiles.backupURL(fileURL).path)
        if hadFile {
            if let data = StoreFiles.read(fileURL, validate: { candidate in
                (try? JSONDecoder().decode(StoredGroups.self, from: candidate)) != nil
            }), let decoded = try? JSONDecoder().decode(StoredGroups.self, from: data) {
                groups = decoded.groups
            } else {
                groups = []
            }
            return
        }
        // No v2 file yet: first run of this build. Bring the old flat
        // session history across if there is any, and write v2 straight
        // away so the migration can never run twice (deleting the
        // archive group later must stay deleted).
        if let archive = Self.migratedArchive(from: legacyURL) {
            groups = [archive]
            save()
        }
    }

    /// The old build's history entry, decoded with deliberately loose
    /// types of our own: status as a plain string and IDs as strings, so
    /// one value this build does not recognise cannot fail the whole
    /// file and lose every session with it.
    private struct LegacyEntry: Decodable {
        struct Result: Decodable {
            var accountID: String?
            var accountName: String
            var status: String
            var text: String
            var error: String?
        }

        var id: String?
        var date: Date
        var prompt: String
        var results: [Result]
    }

    /// One archived group holding every old session, oldest first (the
    /// old file is newest-first): each session becomes the user's prompt
    /// plus one message per account that was asked, partial replies and
    /// errors included. Members are the accounts that appear, in order
    /// of first appearance — some may since have been deleted, which is
    /// fine, the messages carry their own names. Nil when there is no
    /// old file, it cannot be read, or it holds no sessions.
    private static func migratedArchive(from url: URL) -> GroupChatGroup? {
        guard let data = try? Data(contentsOf: url),
              let entries = try? JSONDecoder().decode([LegacyEntry].self, from: data),
              !entries.isEmpty else { return nil }

        let ordered = entries.sorted { $0.date < $1.date }
        var members: [GroupChatMember] = []
        var messages: [GroupChatMessage] = []

        for entry in ordered {
            var targets: [UUID] = []
            for result in entry.results {
                guard let raw = result.accountID, let accountID = UUID(uuidString: raw) else { continue }
                if !targets.contains(accountID) { targets.append(accountID) }
                if !members.contains(where: { $0.accountID == accountID }) {
                    members.append(GroupChatMember(accountID: accountID))
                }
            }
            messages.append(GroupChatMessage(
                isUser: true,
                senderName: "Me",
                content: entry.prompt,
                date: entry.date,
                status: .done,
                targets: targets
            ))
            for result in entry.results {
                messages.append(GroupChatMessage(
                    isUser: false,
                    accountID: result.accountID.flatMap { UUID(uuidString: $0) },
                    senderName: result.accountName,
                    content: result.text,
                    date: entry.date,
                    status: migratedStatus(result.status, text: result.text),
                    error: result.error
                ))
            }
        }

        return GroupChatGroup(
            name: "Previous sessions",
            members: members,
            messages: messages,
            createdAt: ordered[0].date,
            isArchive: true
        )
    }

    /// Old status strings are this enum's raw values minus `queued`, so
    /// most map straight across. A session still marked preparing /
    /// sending / waiting in a history file ended long ago whatever it
    /// says, so it lands as cancelled instead of spinning forever in an
    /// archive. Anything unrecognised is done if a reply survived,
    /// failed if not.
    private static func migratedStatus(_ raw: String, text: String) -> GroupChatStatus {
        guard let status = GroupChatStatus(rawValue: raw) else {
            return text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? .failed : .done
        }
        return status.isTerminal ? status : .cancelled
    }
}
