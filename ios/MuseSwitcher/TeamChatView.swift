import SwiftUI
import UIKit
import PhotosUI
import UniformTypeIdentifiers

/// Team chat room UI: one shared Room per team, an orchestrator,
/// colored bubbles with profile photo (or colored initial), reply
/// quotes, reactions, pin/edit/delete, attachments, and the task
/// board. Ported from Android Fase 10; buttons are icon-only with
/// 44pt targets, delete is the one text action (desktop brief).
///
/// The composer draft, reply target and staged attachments are view
/// state the streaming feed never resets: store updates re-render
/// messages only, and the draft clears only after a successful send.

// MARK: - Avatar

struct TeamAvatarView: View {
    let group: GroupChatGroup
    let accountID: UUID?
    let name: String
    var size: CGFloat = 36
    @ObservedObject var groupStore: GroupChatStore

    var body: some View {
        Group {
            if let profile = group.profile(for: accountID),
               let url = groupStore.avatarFile(profile: profile),
               let image = UIImage(contentsOfFile: url.path) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
                    .frame(width: size, height: size)
                    .clipShape(Circle())
            } else {
                SnapshotAvatar(
                    name: name,
                    colorHex: group.profile(for: accountID)?.colorHex,
                    size: size)
            }
        }
        .accessibilityHidden(true)
    }
}

@MainActor
func teamMemberName(_ group: GroupChatGroup, _ accountID: UUID?, store: AccountStore) -> String {
    guard let accountID else { return "" }
    let profileName = group.profile(for: accountID)?.displayName
        .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    if !profileName.isEmpty { return profileName }
    return store.account(id: accountID)?.name ?? ""
}

@MainActor
func teamMembers(_ group: GroupChatGroup, store: AccountStore) -> [(id: UUID, name: String)] {
    var seen = Set<UUID>()
    return group.members.compactMap { member in
        guard seen.insert(member.accountID).inserted,
              store.account(id: member.accountID) != nil else { return nil }
        return (member.accountID, teamMemberName(group, member.accountID, store: store))
    }
}

func teamColor(_ group: GroupChatGroup, _ accountID: UUID?) -> Color {
    if let hex = group.profile(for: accountID)?.colorHex, TeamLogic.validColor(hex) {
        return Color(hex: hex)
    }
    return .accentColor
}

// MARK: - Room

struct TeamRoomView: View {
    let groupID: UUID
    @ObservedObject var engine: GroupChatEngine
    @ObservedObject var groupStore: GroupChatStore
    let onContinue: (UUID) -> Void
    let onDeleted: () -> Void

    @EnvironmentObject private var store: AccountStore
    @State private var draft = ""
    @State private var draftLoaded = false
    @State private var replyToID: UUID?
    @State private var pending: [TeamAttachment] = []
    @State private var pinnedToBottom = true
    @State private var showFileImporter = false
    @State private var showPhotoPicker = false
    @State private var photoItems: [PhotosPickerItem] = []
    @State private var showTasks = false
    @State private var showManage = false
    @State private var showPinned = false
    @State private var editingMessage: GroupChatMessage?
    @State private var deletingMessage: GroupChatMessage?
    @State private var reactionTarget: GroupChatMessage?
    @State private var shareURL: URL?
    @State private var alertTitle = ""
    @State private var alertText = ""
    @State private var showAlert = false
    @State private var confirmClear = false
    @State private var confirmDeleteTeam = false
    @FocusState private var composerFocused: Bool

    private static let bottomID = "team-room-bottom"

    private var isRunningThis: Bool {
        engine.isRunning && engine.runningGroupID == groupID
    }

    var body: some View {
        Group {
            if let group = groupStore.group(id: groupID), group.isTeam {
                room(group)
            } else {
                ContentUnavailableView(tr("Team no longer exists"),
                    systemImage: "person.3.slash",
                    description: Text(tr("It may have been deleted. Go back to see your other teams.")))
            }
        }
        .alert(alertTitle, isPresented: $showAlert) {
            Button(tr("OK"), role: .cancel) {}
        } message: {
            Text(alertText)
        }
        .sheet(isPresented: $showTasks) {
            TaskBoardView(groupID: groupID, engine: engine, groupStore: groupStore)
        }
        .sheet(isPresented: $showManage) {
            TeamSettingsView(
                existingID: groupID, engine: engine, groupStore: groupStore,
                onSaved: { _ in showManage = false })
        }
        .sheet(item: $editingMessage) { message in
            EditTeamMessageView(message: message) { text in
                groupStore.mutateGroup(id: groupID) { group in
                    guard let i = group.messages.firstIndex(where: { $0.id == message.id })
                    else { return }
                    group.messages[i].content = text
                    group.messages[i].editedAt = Date()
                }
                editingMessage = nil
            }
        }
        .sheet(isPresented: $showPinned) {
            pinnedSheet
        }
        .sheet(item: shareBinding) { item in
            ShareSheet(items: [item.url])
        }
        .confirmationDialog(tr("Delete this message?"),
            isPresented: Binding(
                get: { deletingMessage != nil },
                set: { if !$0 { deletingMessage = nil } }),
            titleVisibility: .visible
        ) {
            Button(tr("Delete"), role: .destructive) {
                if let message = deletingMessage { deleteMessage(message) }
                deletingMessage = nil
            }
            Button(tr("Cancel"), role: .cancel) { deletingMessage = nil }
        } message: {
            Text(tr("Only your own messages can be deleted. Attachments on it are removed too."))
        }
        .confirmationDialog(tr("Clear this team's messages?"),
            isPresented: $confirmClear, titleVisibility: .visible
        ) {
            Button(tr("Clear"), role: .destructive) {
                groupStore.mutateGroup(id: groupID) { $0.messages = [] }
                engine.invalidateKnowledge(groupID: groupID)
                replyToID = nil
            }
            Button(tr("Cancel"), role: .cancel) {}
        } message: {
            Text(tr("Messages here are cleared and every member is re-briefed on the next send. Members, profiles and tasks stay. Nothing is deleted inside the accounts' own muse.ai chats."))
        }
        .confirmationDialog(tr("Delete this team?"),
            isPresented: $confirmDeleteTeam, titleVisibility: .visible
        ) {
            Button(tr("Delete"), role: .destructive) {
                cleanupPending()
                groupStore.deleteGroup(id: groupID)
                onDeleted()
            }
            Button(tr("Cancel"), role: .cancel) {}
        } message: {
            Text(tr("The team, its message history, tasks and attachments are removed from this iPhone. The accounts themselves are untouched. This cannot be undone."))
        }
        .fileImporter(
            isPresented: $showFileImporter,
            allowedContentTypes: [.item],
            allowsMultipleSelection: true
        ) { result in
            importFiles(result)
        }
        .photosPicker(
            isPresented: $showPhotoPicker,
            selection: $photoItems,
            maxSelectionCount: 10,
            matching: .images
        )
        .onChange(of: photoItems) { _, items in
            guard !items.isEmpty else { return }
            Task { await importPhotos(items) }
            photoItems = []
        }
    }

    private struct ShareItem: Identifiable {
        let url: URL
        var id: String { url.path }
    }

    private var shareBinding: Binding<ShareItem?> {
        Binding(
            get: { shareURL.map { ShareItem(url: $0) } },
            set: { shareURL = $0?.url })
    }

    private func room(_ group: GroupChatGroup) -> some View {
        ScrollViewReader { proxy in
            VStack(spacing: 0) {
                pinnedBar(group)
                feed(group, proxy: proxy)
                composerArea(group)
            }
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle(group.name.isEmpty ? "Team" : group.name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    VStack(spacing: 0) {
                        Text(group.name.isEmpty ? "Team" : group.name)
                            .font(.headline)
                            .lineLimit(1)
                        Text(roomSubtitle(group))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    Button {
                        showTasks = true
                    } label: {
                        Label(tr("Tasks"), systemImage: "checklist")
                    }
                    .frame(minWidth: 44, minHeight: 44)
                    .accessibilityLabel(tr("Task board"))
                    Menu {
                        Button {
                            showManage = true
                        } label: {
                            Label(tr("Manage team"), systemImage: "person.3")
                        }
                        .disabled(isRunningThis)
                        Button {
                            showTasks = true
                        } label: {
                            Label(tr("Task board"), systemImage: "checklist")
                        }
                        Button {
                            showPinned = true
                        } label: {
                            Label(tr("Pinned messages"), systemImage: "pin")
                        }
                        Divider()
                        Button(role: .destructive) {
                            confirmClear = true
                        } label: {
                            Label(tr("Clear messages"), systemImage: "eraser")
                        }
                        .disabled(isRunningThis)
                        Button(role: .destructive) {
                            confirmDeleteTeam = true
                        } label: {
                            Label(tr("Delete team"), systemImage: "trash")
                        }
                        .disabled(isRunningThis)
                    } label: {
                        Label(tr("More"), systemImage: "ellipsis.circle")
                    }
                    .frame(minWidth: 44, minHeight: 44)
                }
            }
            .onAppear {
                if !draftLoaded {
                    draft = UserDefaults.standard.string(forKey: draftKey) ?? ""
                    draftLoaded = true
                }
                scrollToBottom(proxy, animated: false)
            }
            .onChange(of: draft) { _, value in
                UserDefaults.standard.set(value, forKey: draftKey)
            }
            .onChange(of: group.messages.count) { _, _ in
                let lastIsMine = groupStore.group(id: groupID)?.messages.last?.isUser ?? false
                if pinnedToBottom || lastIsMine {
                    pinnedToBottom = true
                    scrollToBottom(proxy, animated: true)
                }
            }
            .onChange(of: streamFingerprint(group)) { _, _ in
                if pinnedToBottom { scrollToBottom(proxy, animated: false) }
            }
            .onDisappear {
                // Staged files belong to this room visit; leaving
                // discards them and their bytes (draft text stays).
                cleanupPending()
            }
        }
    }

    private var draftKey: String { "team-draft-\(groupID.uuidString)" }

    private func roomSubtitle(_ group: GroupChatGroup) -> String {
        let members = teamMembers(group, store: store)
        let orchestrator = members.first { $0.id == group.orchestratorID }?.name
        var text = "Room · \(members.count) members"
        if let orchestrator { text += " · @\(orchestrator)" }
        return text
    }

    private func streamFingerprint(_ group: GroupChatGroup) -> Int {
        group.messages.reduce(0) { $0 + $1.content.utf8.count + $1.status.label.utf8.count }
            + engine.progressByMessage.values.reduce(0) { $0 + $1.utf8.count }
    }

    private func scrollToBottom(_ proxy: ScrollViewProxy, animated: Bool) {
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 60_000_000)
            if animated {
                withAnimation(.easeOut(duration: 0.25)) {
                    proxy.scrollTo(Self.bottomID, anchor: .bottom)
                }
            } else {
                proxy.scrollTo(Self.bottomID, anchor: .bottom)
            }
        }
    }

    // MARK: Pinned

    @ViewBuilder
    private func pinnedBar(_ group: GroupChatGroup) -> some View {
        let pinned = group.messages.filter { $0.pinned }
        if let latest = pinned.last {
            Button {
                showPinned = true
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: "pin.fill")
                        .font(.caption)
                        .foregroundStyle(Color.accentColor)
                    Text(pinnedPreview(group, latest)
                        + (pinned.count > 1 ? "  (+\(pinned.count - 1))" : ""))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 16)
                .frame(minHeight: 44)
                .background(Color(uiColor: .secondarySystemGroupedBackground))
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(tr("Pinned messages"))
        }
    }

    private func pinnedPreview(_ group: GroupChatGroup, _ message: GroupChatMessage) -> String {
        let who = message.isUser ? "You" : message.senderName
        let text = Markdown.plainText(message.content)
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
        return "\(who): \(String(text.prefix(90)))"
    }

    private var pinnedSheet: some View {
        NavigationStack {
            List {
                if let group = groupStore.group(id: groupID) {
                    let pinned = group.messages.filter { $0.pinned }
                    if pinned.isEmpty {
                        Text(tr("No pinned messages yet."))
                            .foregroundStyle(.secondary)
                    }
                    ForEach(pinned) { message in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(message.isUser ? "You" : message.senderName)
                                .font(.subheadline.weight(.bold))
                                .foregroundStyle(message.isUser
                                    ? Color.accentColor
                                    : teamColor(group, message.accountID))
                            Text(Markdown.plainText(message.content))
                                .font(.subheadline)
                                .lineLimit(3)
                        }
                        .padding(.vertical, 4)
                    }
                }
            }
            .navigationTitle(tr("Pinned messages"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(tr("Close")) { showPinned = false }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    // MARK: Feed

    private func feed(_ group: GroupChatGroup, proxy: ScrollViewProxy) -> some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if group.messages.isEmpty {
                    emptyState(group)
                }
                ForEach(group.messages) { message in
                    TeamMessageRow(
                        group: group,
                        message: message,
                        progress: engine.progressByMessage[message.id],
                        groupStore: groupStore,
                        isEngineRunning: engine.isRunning,
                        onReply: {
                            replyToID = message.id
                            composerFocused = true
                        },
                        onReact: { reactionTarget = message },
                        onCopy: { UIPasteboard.general.string = message.content },
                        onTogglePin: {
                            groupStore.mutateGroup(id: groupID) { team in
                                guard let i = team.messages.firstIndex(
                                    where: { $0.id == message.id }) else { return }
                                team.messages[i].pinned.toggle()
                            }
                        },
                        onEdit: { editingMessage = message },
                        onDelete: { deletingMessage = message },
                        onRetry: {
                            if let refusal = engine.retry(
                                groupID: groupID, messageID: message.id,
                                accounts: store, groups: groupStore) {
                                showAlert(title: "Not retried", text: refusal)
                            }
                        },
                        onContinue: {
                            if let accountID = message.accountID {
                                onContinue(accountID)
                            }
                        },
                        onToggleReaction: { emoji in
                            groupStore.mutateGroup(id: groupID) { team in
                                TeamLogic.toggleUserReaction(
                                    team: &team, messageID: message.id,
                                    emoji: emoji, now: Date())
                            }
                        },
                        onQuoteTap: { targetID in
                            pinnedToBottom = false
                            withAnimation(.easeOut(duration: 0.25)) {
                                proxy.scrollTo(targetID, anchor: .center)
                            }
                        },
                        onAttachmentTap: { attachment in
                            shareURL = groupStore.attachmentFile(
                                groupID: groupID, attachment: attachment)
                        }
                    )
                    .id(message.id)
                }
                Color.clear.frame(height: 1).id(Self.bottomID)
            }
            .padding(16)
        }
        .scrollDismissesKeyboard(.interactively)
        .confirmationDialog(tr("React"),
            isPresented: Binding(
                get: { reactionTarget != nil },
                set: { if !$0 { reactionTarget = nil } }),
            titleVisibility: .visible
        ) {
            ForEach(["👍", "❤️", "😂", "🎉", "👀", "✅", "🙏", "🔥"], id: \.self) { emoji in
                Button(emoji) {
                    if let target = reactionTarget {
                        groupStore.mutateGroup(id: groupID) { team in
                            TeamLogic.toggleUserReaction(
                                team: &team, messageID: target.id, emoji: emoji, now: Date())
                        }
                    }
                    reactionTarget = nil
                }
            }
            Button(tr("Cancel"), role: .cancel) { reactionTarget = nil }
        }
    }

    private func emptyState(_ group: GroupChatGroup) -> some View {
        let orchestrator = teamMembers(group, store: store)
            .first { $0.id == group.orchestratorID }?.name ?? "the orchestrator"
        return VStack(spacing: 10) {
            Image(systemName: "person.3.fill")
                .font(.largeTitle)
                .foregroundStyle(Color.accentColor)
            Text("Send a message to start. Without a mention, \(orchestrator) replies and can brief the team. Type @ to mention someone.")
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 32)
    }

    // MARK: Composer

    private func composerArea(_ group: GroupChatGroup) -> some View {
        VStack(spacing: 8) {
            mentionSuggestions(group)
            replyBar(group)
            pendingBar
            HStack(alignment: .bottom, spacing: 8) {
                Menu {
                    Button {
                        showFileImporter = true
                    } label: {
                        Label(tr("Attach files"), systemImage: "paperclip")
                    }
                    Button {
                        showPhotoPicker = true
                    } label: {
                        Label(tr("Attach photo"), systemImage: "photo")
                    }
                    Button {
                        pasteImage()
                    } label: {
                        Label(tr("Paste image from clipboard"), systemImage: "doc.on.clipboard")
                    }
                } label: {
                    Image(systemName: "plus")
                        .font(.body.weight(.semibold))
                        .frame(width: 44, height: 44)
                        .background(Circle().fill(Color(uiColor: .secondarySystemFill)))
                }
                .accessibilityLabel(tr("Attach"))

                TextField(tr("Message the team…  @ to mention"), text: $draft, axis: .vertical)
                    .lineLimit(1...6)
                    .focused($composerFocused)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 11)
                    .background(
                        RoundedRectangle(cornerRadius: 22, style: .continuous)
                            .fill(Color(uiColor: .secondarySystemGroupedBackground)))
                    .overlay(
                        RoundedRectangle(cornerRadius: 22, style: .continuous)
                            .stroke(Color.primary.opacity(0.08), lineWidth: 1))

                if isRunningThis {
                    Button(role: .destructive) {
                        engine.cancel()
                    } label: {
                        Image(systemName: "stop.fill")
                            .frame(width: 44, height: 44)
                            .background(Circle().fill(Color.red.opacity(0.15)))
                            .foregroundStyle(Color.red)
                    }
                    .accessibilityLabel(tr("Cancel round"))
                } else {
                    Button {
                        send(group)
                    } label: {
                        Image(systemName: "arrow.up")
                            .font(.body.weight(.bold))
                            .foregroundStyle(.white)
                            .frame(width: 44, height: 44)
                            .background(Circle().fill(
                                canSend ? Color.accentColor : Color(uiColor: .systemGray3)))
                    }
                    .disabled(!canSend)
                    .accessibilityLabel(tr("Send"))
                }
            }
            if engine.isRunning && !isRunningThis {
                Text(tr("Another round is running. Sending here waits until it finishes."))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(.horizontal, 12)
        .padding(.top, 8)
        .padding(.bottom, 10)
        .background(.regularMaterial)
    }

    private var canSend: Bool {
        !engine.isRunning
            && (!draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                || !pending.isEmpty)
    }

    private func send(_ group: GroupChatGroup) {
        let refusal = engine.sendTeam(
            groupID: groupID, text: draft, replyToID: replyToID,
            attachments: pending, accounts: store, groups: groupStore)
        if let refusal {
            // Draft, reply target and staged files stay put.
            showAlert(title: "Not sent", text: refusal)
        } else {
            draft = ""
            replyToID = nil
            pending = []
            pinnedToBottom = true
        }
    }

    @ViewBuilder
    private func replyBar(_ group: GroupChatGroup) -> some View {
        if let replyToID,
           let reply = group.messages.first(where: { $0.id == replyToID }) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 1) {
                    Text("Replying to \(reply.isUser ? "You" : reply.senderName)")
                        .font(.caption.weight(.bold))
                    Text(quoteText(reply))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer(minLength: 0)
                Button {
                    self.replyToID = nil
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(.secondary)
                        .frame(width: 44, height: 44)
                }
                .accessibilityLabel(tr("Cancel reply"))
            }
            .padding(.leading, 12)
            .background(
                RoundedRectangle(cornerRadius: 12)
                    .fill(Color(uiColor: .secondarySystemGroupedBackground)))
        }
    }

    private func quoteText(_ message: GroupChatMessage) -> String {
        let text = Markdown.plainText(message.content)
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespaces)
        return text.isEmpty ? "Attachment" : String(text.prefix(120))
    }

    @ViewBuilder
    private var pendingBar: some View {
        if !pending.isEmpty {
            VStack(spacing: 6) {
                ForEach(pending) { attachment in
                    HStack(spacing: 10) {
                        Image(systemName: attachment.mimeType.hasPrefix("image/")
                            ? "photo" : "paperclip")
                            .foregroundStyle(Color.accentColor)
                        Text("\(attachment.name) · \(formatSize(attachment.sizeBytes))")
                            .font(.caption)
                            .lineLimit(1)
                        Spacer(minLength: 0)
                        Button {
                            pending.removeAll { $0.id == attachment.id }
                            groupStore.removeAttachmentFile(
                                groupID: groupID, attachment: attachment)
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(.secondary)
                                .frame(width: 44, height: 44)
                        }
                        .accessibilityLabel("Remove \(attachment.name)")
                    }
                    .padding(.leading, 12)
                    .background(
                        RoundedRectangle(cornerRadius: 12)
                            .fill(Color(uiColor: .secondarySystemGroupedBackground)))
                }
            }
        }
    }

    private func formatSize(_ bytes: Int64) -> String {
        if bytes < 1024 { return "\(bytes) B" }
        if bytes < 1024 * 1024 { return "\(bytes / 1024) KB" }
        return String(format: "%.1f MB", Double(bytes) / 1_048_576)
    }

    // MARK: Mentions

    private var mentionQuery: String? {
        guard let at = draft.lastIndex(of: "@") else { return nil }
        if at > draft.startIndex {
            let before = draft[draft.index(before: at)]
            if before.isLetter || before.isNumber { return nil }
        }
        let query = String(draft[draft.index(after: at)...])
        if query.contains(" ") || query.contains("\n") || query.count > 40 { return nil }
        return query
    }

    @ViewBuilder
    private func mentionSuggestions(_ group: GroupChatGroup) -> some View {
        if let query = mentionQuery {
            let matches = teamMembers(group, store: store)
                .filter { $0.name.lowercased().contains(query.lowercased()) }
                .prefix(6)
            let showAll = !query.isEmpty && "all".hasPrefix(query.lowercased())
            if showAll || !matches.isEmpty {
                VStack(spacing: 0) {
                    if showAll {
                        mentionRow(group, accountID: nil, label: "@all — everyone") {
                            insertMention("@all ")
                        }
                    }
                    ForEach(Array(matches), id: \.id) { member in
                        let role = group.profile(for: member.id)?.role ?? ""
                        mentionRow(
                            group, accountID: member.id,
                            label: "@\(member.name) · \(role.isEmpty ? "Team member" : role)"
                        ) {
                            insertMention("@\(member.name) ")
                        }
                    }
                }
                .padding(6)
                .appCard()
            }
        }
    }

    private func mentionRow(
        _ group: GroupChatGroup, accountID: UUID?, label: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 10) {
                if let accountID {
                    TeamAvatarView(
                        group: group, accountID: accountID,
                        name: teamMemberName(group, accountID, store: store),
                        size: 28, groupStore: groupStore)
                }
                Text(label)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(accountID.map { teamColor(group, $0) } ?? .primary)
                    .lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 8)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func insertMention(_ token: String) {
        guard let at = draft.lastIndex(of: "@") else { return }
        draft = String(draft[..<at]) + token
        composerFocused = true
    }

    // MARK: Attachments

    /// Desktop limits: 10 files, 20 MB each, 50 MB total.
    private func stage(data: Data, name: String, mimeType: String) {
        guard pending.count < 10 else {
            showAlert(title: "Attach", text: "Attach at most 10 files at once.")
            return
        }
        guard data.count <= 20 * 1024 * 1024 else {
            showAlert(title: "Attach", text: "\(name) is larger than 20 MB.")
            return
        }
        let total = pending.reduce(0) { $0 + $1.sizeBytes } + Int64(data.count)
        guard total <= 50 * 1024 * 1024 else {
            showAlert(title: "Attach", text: "Attachments are larger than 50 MB in total.")
            return
        }
        let safeName = String(name.map { "/\\:*?\"<>|".contains($0) ? "_" : $0 }
            .prefix(140))
        guard let attachment = groupStore.stageAttachment(
            groupID: groupID, data: data,
            name: safeName.isEmpty ? "attachment" : safeName,
            mimeType: mimeType) else {
            showAlert(title: "Attach", text: "That file could not be read.")
            return
        }
        pending.append(attachment)
    }

    private func importFiles(_ result: Result<[URL], Error>) {
        guard case .success(let urls) = result else { return }
        for url in urls {
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            guard let data = try? Data(contentsOf: url) else {
                showAlert(title: "Attach", text: "That file could not be read.")
                continue
            }
            let mime = UTType(filenameExtension: url.pathExtension)?
                .preferredMIMEType ?? "application/octet-stream"
            stage(data: data, name: url.lastPathComponent, mimeType: mime)
        }
    }

    private func importPhotos(_ items: [PhotosPickerItem]) async {
        for item in items {
            if let data = try? await item.loadTransferable(type: Data.self) {
                let isPNG = data.starts(with: [0x89, 0x50, 0x4E, 0x47])
                stage(
                    data: data,
                    name: isPNG ? "photo.png" : "photo.jpg",
                    mimeType: isPNG ? "image/png" : "image/jpeg")
            }
        }
    }

    private func pasteImage() {
        guard let image = UIPasteboard.general.image,
              let data = image.jpegData(compressionQuality: 0.9) else {
            showAlert(
                title: "Paste image",
                text: "No image in the clipboard. Copy an image first, or attach a file.")
            return
        }
        stage(data: data, name: "pasted-image.jpg", mimeType: "image/jpeg")
    }

    private func cleanupPending() {
        for attachment in pending {
            groupStore.removeAttachmentFile(groupID: groupID, attachment: attachment)
        }
        pending = []
    }

    private func deleteMessage(_ message: GroupChatMessage) {
        for attachment in message.attachments {
            groupStore.removeAttachmentFile(groupID: groupID, attachment: attachment)
        }
        if replyToID == message.id { replyToID = nil }
        groupStore.mutateGroup(id: groupID) { $0.messages.removeAll { $0.id == message.id } }
    }

    private func showAlert(title: String, text: String) {
        alertTitle = title
        alertText = text
        showAlert = true
    }
}

// MARK: - Edit own message (own form, Save green / Cancel red)

struct EditTeamMessageView: View {
    let message: GroupChatMessage
    let onSave: (String) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var text: String

    init(message: GroupChatMessage, onSave: @escaping (String) -> Void) {
        self.message = message
        self.onSave = onSave
        _text = State(initialValue: message.content)
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                TextEditor(text: $text)
                    .frame(minHeight: 140)
                    .padding(8)
                    .background(
                        RoundedRectangle(cornerRadius: 12)
                            .fill(Color(uiColor: .secondarySystemGroupedBackground)))
                HStack(spacing: 12) {
                    Button(tr("Cancel")) { dismiss() }
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(RoundedRectangle(cornerRadius: 12).fill(Color.red))
                    Button(tr("Save")) {
                        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !trimmed.isEmpty || !message.attachments.isEmpty {
                            onSave(trimmed)
                        }
                    }
                    .font(.body.weight(.semibold))
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .background(RoundedRectangle(cornerRadius: 12).fill(Color.green))
                }
                Spacer()
            }
            .padding(16)
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle(tr("Edit message"))
            .navigationBarTitleDisplayMode(.inline)
        }
        .presentationDetents([.medium, .large])
    }
}
