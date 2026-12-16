import SwiftUI
import UIKit

/// One team bubble. Agent: avatar, name bold in the member color,
/// role + orchestrator badges, tinted bubble with a colored edge.
/// User: accent bubble on the right. Actions are icon-only 44pt
/// buttons — agent Reply/React/More(copy), user Reply/Copy/More
/// (delete, the one text action, inside the menu).
struct TeamMessageRow: View {
    let group: GroupChatGroup
    let message: GroupChatMessage
    let progress: String?
    @ObservedObject var groupStore: GroupChatStore
    let isEngineRunning: Bool
    let onReply: () -> Void
    let onReact: () -> Void
    let onCopy: () -> Void
    let onTogglePin: () -> Void
    let onEdit: () -> Void
    let onDelete: () -> Void
    let onRetry: () -> Void
    let onContinue: () -> Void
    let onToggleReaction: (String) -> Void
    let onQuoteTap: (UUID) -> Void
    let onAttachmentTap: (TeamAttachment) -> Void

    @EnvironmentObject private var store: AccountStore

    private var isUser: Bool { message.isUser }
    private var color: Color {
        isUser ? .accentColor : teamColor(group, message.accountID)
    }
    private var profile: TeamMemberProfile? {
        group.profile(for: message.accountID)
    }

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            if !isUser {
                TeamAvatarView(
                    group: group, accountID: message.accountID,
                    name: message.senderName, size: 36, groupStore: groupStore)
            }
            VStack(alignment: isUser ? .trailing : .leading, spacing: 4) {
                header
                bubble
                reactionsRow
                actionsRow
            }
            .frame(maxWidth: .infinity, alignment: isUser ? .trailing : .leading)
            if isUser {
                Spacer(minLength: 32)
            }
        }
        .frame(maxWidth: .infinity, alignment: isUser ? .trailing : .leading)
    }

    private var header: some View {
        HStack(spacing: 6) {
            Text(isUser ? "You" : message.senderName)
                .font(.subheadline.weight(.bold))
                .foregroundStyle(color)
                .lineLimit(1)
            if !isUser, let role = profile?.role, !role.isEmpty {
                badge(role, color: color)
            }
            if !isUser, group.orchestratorID == message.accountID {
                badge(tr("Orchestrator"), color: .accentColor)
            }
            if message.pinned {
                Image(systemName: "pin.fill")
                    .font(.caption2)
                    .foregroundStyle(Color.accentColor)
                    .accessibilityLabel(tr("Pinned"))
            }
            Text(timeText + (message.editedAt != nil ? " · edited" : ""))
                .font(.caption2)
                .foregroundStyle(.secondary)
                .lineLimit(1)
            if !isUser, message.status != .done {
                Text(message.status.label)
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(statusColor)
                    .lineLimit(1)
            }
        }
    }

    private func badge(_ text: String, color: Color) -> some View {
        Text(text)
            .font(.caption2.weight(.bold))
            .foregroundStyle(color)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(Capsule().fill(color.opacity(0.13)))
            .lineLimit(1)
    }

    private var statusColor: Color {
        switch message.status {
        case .failed, .needsLogin, .timedOut: return .red
        case .cancelled, .queued: return .secondary
        default: return .blue
        }
    }

    private var bubble: some View {
        VStack(alignment: .leading, spacing: 8) {
            quote
            content
            ForEach(message.attachments) { attachment in
                attachmentView(attachment)
            }
            if let error = message.error?.trimmingCharacters(in: .whitespacesAndNewlines),
               !error.isEmpty {
                Text(error)
                    .font(.caption)
                    .foregroundStyle(isUser ? Color.white : Color.red)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(isUser ? Color.accentColor : color.opacity(0.12)))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(isUser ? Color.clear : color.opacity(0.45), lineWidth: 1))
        .frame(maxWidth: .infinity, alignment: isUser ? .trailing : .leading)
    }

    @ViewBuilder
    private var quote: some View {
        if let replyToID = message.replyToID, replyToID != message.id,
           let reply = group.messages.first(where: { $0.id == replyToID }) {
            Button {
                onQuoteTap(reply.id)
            } label: {
                VStack(alignment: .leading, spacing: 1) {
                    Text(reply.isUser ? "You" : reply.senderName)
                        .font(.caption.weight(.bold))
                        .foregroundStyle(isUser
                            ? Color.white
                            : teamColor(group, reply.accountID))
                    Text(quoteText(reply))
                        .font(.caption)
                        .foregroundStyle(isUser ? Color.white.opacity(0.9) : .secondary)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(
                    RoundedRectangle(cornerRadius: 10)
                        .fill(isUser
                            ? Color.white.opacity(0.18)
                            : Color(uiColor: .secondarySystemGroupedBackground)))
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Replied message from \(reply.isUser ? "you" : reply.senderName)")
        }
    }

    private func quoteText(_ reply: GroupChatMessage) -> String {
        let text = Markdown.plainText(reply.content)
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespaces)
        return text.isEmpty ? "Attachment" : String(text.prefix(180))
    }

    @ViewBuilder
    private var content: some View {
        if !message.content.isEmpty {
            MarkdownView(
                text: message.content,
                mentionColors: mentionColors,
                baseColor: isUser ? .white : .primary,
                linkColor: isUser ? .white : .accentColor)
                .font(.body)
                .textSelection(.enabled)
        } else if !isUser, !message.status.isTerminal {
            HStack(spacing: 8) {
                ProgressView().controlSize(.small)
                Text(progressText ?? (message.status == .queued
                    ? "Queued — starts when a slot frees up."
                    : "Working…"))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private var progressText: String? {
        guard let progress else { return nil }
        let trimmed = progress.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    private var mentionColors: [String: Color] {
        Dictionary(
            teamMembers(group, store: store).map {
                ($0.name, teamColor(group, $0.id))
            },
            uniquingKeysWith: { first, _ in first })
    }

    @ViewBuilder
    private func attachmentView(_ attachment: TeamAttachment) -> some View {
        let url = groupStore.attachmentFile(groupID: group.id, attachment: attachment)
        Button {
            onAttachmentTap(attachment)
        } label: {
            VStack(alignment: .leading, spacing: 4) {
                if attachment.mimeType.hasPrefix("image/"),
                   let image = UIImage(contentsOfFile: url.path) {
                    Image(uiImage: image)
                        .resizable()
                        .scaledToFit()
                        .frame(maxWidth: 260, maxHeight: 260)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                    Text(attachment.name)
                        .font(.caption)
                        .foregroundStyle(isUser ? Color.white.opacity(0.9) : .secondary)
                        .lineLimit(1)
                } else {
                    HStack(spacing: 10) {
                        Image(systemName: "paperclip")
                            .foregroundStyle(isUser ? Color.white : Color.accentColor)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(attachment.name)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(isUser ? Color.white : .primary)
                                .lineLimit(1)
                            Text(formatSize(attachment.sizeBytes))
                                .font(.caption2)
                                .foregroundStyle(isUser ? Color.white.opacity(0.85) : .secondary)
                        }
                        Spacer(minLength: 0)
                    }
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Attachment \(attachment.name)")
    }

    private func formatSize(_ bytes: Int64) -> String {
        if bytes < 1024 { return "\(bytes) B" }
        if bytes < 1024 * 1024 { return "\(bytes / 1024) KB" }
        return String(format: "%.1f MB", Double(bytes) / 1_048_576)
    }

    @ViewBuilder
    private var reactionsRow: some View {
        if !message.reactions.isEmpty {
            let grouped = Dictionary(grouping: message.reactions, by: { $0.emoji })
            HStack(spacing: 6) {
                ForEach(grouped.keys.sorted(), id: \.self) { emoji in
                    let list = grouped[emoji] ?? []
                    let mine = list.contains { $0.actorID == nil }
                    Button {
                        onToggleReaction(emoji)
                    } label: {
                        Text(list.count > 1 ? "\(emoji) \(list.count)" : emoji)
                            .font(.caption)
                            .padding(.horizontal, 10)
                            .frame(minHeight: 36)
                            .background(Capsule().fill(
                                mine ? Color.accentColor.opacity(0.2)
                                    : Color(uiColor: .secondarySystemFill)))
                            .overlay(Capsule().stroke(
                                mine ? Color.accentColor : Color.clear, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(
                        "\(emoji) from \(list.map { $0.actorName }.joined(separator: ", "))")
                }
            }
        }
    }

    private var actionsRow: some View {
        HStack(spacing: 4) {
            iconButton("arrowshape.turn.up.left", label: "Reply", action: onReply)
            if isUser {
                iconButton("doc.on.doc", label: "Copy", action: onCopy)
            } else {
                iconButton("face.smiling", label: "React", action: onReact)
            }
            Menu {
                Button(action: onReply) {
                    Label(tr("Reply"), systemImage: "arrowshape.turn.up.left")
                }
                if !isUser {
                    Button(action: onReact) {
                        Label(tr("React"), systemImage: "face.smiling")
                    }
                }
                Button(action: onCopy) {
                    Label(tr("Copy"), systemImage: "doc.on.doc")
                }
                Button(action: onTogglePin) {
                    Label(message.pinned ? "Unpin" : "Pin",
                          systemImage: message.pinned ? "pin.slash" : "pin")
                }
                if isUser {
                    Button(action: onEdit) {
                        Label(tr("Edit"), systemImage: "pencil")
                    }
                    Button(role: .destructive, action: onDelete) {
                        Label(tr("Delete"), systemImage: "trash")
                    }
                } else {
                    if message.accountID != nil,
                       store.account(id: message.accountID!) != nil {
                        Button(action: onContinue) {
                            Label(tr("Continue in account"), systemImage: "arrow.up.forward.app")
                        }
                        .disabled(isEngineRunning)
                    }
                    if [.failed, .needsLogin, .timedOut].contains(message.status) {
                        Button(action: onRetry) {
                            Label(tr("Retry"), systemImage: "arrow.clockwise")
                        }
                        .disabled(isEngineRunning)
                    }
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(.secondary)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel(tr("More actions"))
            if !isUser, [.failed, .needsLogin, .timedOut].contains(message.status) {
                iconButton("arrow.clockwise", label: "Retry", action: onRetry)
                    .disabled(isEngineRunning)
            }
        }
    }

    private func iconButton(
        _ systemImage: String, label: String, action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.body)
                .foregroundStyle(.secondary)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    private var timeText: String {
        if Calendar.current.isDateInToday(message.date) {
            return message.date.formatted(date: .omitted, time: .shortened)
        }
        return message.date.formatted(date: .abbreviated, time: .shortened)
    }
}
