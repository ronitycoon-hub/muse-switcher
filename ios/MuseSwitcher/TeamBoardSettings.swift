import SwiftUI
import UIKit
import PhotosUI

/// Task board and team settings for the Room. The board is normally
/// managed by the orchestrator through structured actions; these
/// screens are the manual fallback, so every write re-reads the team
/// fresh through the store instead of saving a stale snapshot.

func teamTaskStatusLabel(_ status: String) -> String {
    switch status {
    case "backlog": return L("Backlog", "Antrean", "待办")
    case "in_progress": return L("In progress", "Jalan", "进行中")
    case "waiting_user": return L("Waiting for you", "Nunggu kamu", "等待你")
    case "review": return L("In review", "Diperiksa", "待检查")
    case "done": return L("Done", "Selesai", "已完成")
    case "cancelled": return L("Cancelled", "Batal", "已取消")
    default: return status
    }
}

func teamTaskPriorityLabel(_ priority: String) -> String {
    switch priority {
    case "low": return L("Low", "Rendah", "低")
    case "high": return L("High", "Tinggi", "高")
    default: return L("Normal", "Normal", "普通")
    }
}

private func teamTaskPriorityColor(_ priority: String) -> Color {
    switch priority {
    case "high": return .red
    case "low": return .secondary
    default: return .orange
    }
}

private func teamTaskStatusColor(_ status: String) -> Color {
    switch status {
    case "in_progress": return .blue
    case "waiting_user": return .orange
    case "review": return .purple
    case "done": return .green
    case "cancelled": return .secondary
    default: return Color(uiColor: .systemGray)
    }
}

private struct TaskRef: Identifiable {
    let id: UUID
}

private struct TaskFormRequest: Identifiable {
    let id = UUID()
    let taskID: UUID?
}

// MARK: - Task board

struct TaskBoardView: View {
    let groupID: UUID
    @ObservedObject var engine: GroupChatEngine
    @ObservedObject var groupStore: GroupChatStore

    @EnvironmentObject private var store: AccountStore
    @Environment(\.dismiss) private var dismiss
    @State private var filter = "all"
    @State private var selected: TaskRef?
    @State private var formRequest: TaskFormRequest?
    @State private var deleting: TeamTask?

    private var group: GroupChatGroup? {
        guard let group = groupStore.group(id: groupID), group.isTeam else { return nil }
        return group
    }

    var body: some View {
        NavigationStack {
            Group {
                if let group {
                    board(group)
                } else {
                    ContentUnavailableView(tr("Team no longer exists"),
                        systemImage: "person.3.slash",
                        description: Text(tr("It may have been deleted.")))
                }
            }
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle(tr("Task board"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(tr("Close")) { dismiss() }
                        .frame(minHeight: 44)
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button {
                        formRequest = TaskFormRequest(taskID: nil)
                    } label: {
                        Label(tr("New task"), systemImage: "plus")
                    }
                    .frame(minHeight: 44)
                    .disabled(group == nil)
                }
            }
            .sheet(item: $selected) { ref in
                TaskDetailView(
                    groupID: groupID, taskID: ref.id,
                    engine: engine, groupStore: groupStore,
                    onEdit: { formRequest = TaskFormRequest(taskID: ref.id) },
                    onDelete: {
                        if let task = group?.tasks.first(where: { $0.id == ref.id }) {
                            deleting = task
                        }
                    })
            }
            .sheet(item: $formRequest) { request in
                TaskFormView(
                    groupID: groupID, taskID: request.taskID,
                    groupStore: groupStore)
            }
            .confirmationDialog(tr("Delete this task?"),
                isPresented: Binding(
                    get: { deleting != nil },
                    set: { if !$0 { deleting = nil } }),
                titleVisibility: .visible
            ) {
                Button(tr("Delete"), role: .destructive) {
                    if let task = deleting {
                        groupStore.mutateGroup(id: groupID) { team in
                            TeamLogic.deleteTask(team: &team, taskID: task.id)
                        }
                        selected = nil
                    }
                    deleting = nil
                }
                Button(tr("Cancel"), role: .cancel) { deleting = nil }
            } message: {
                Text(tr("The task and its activity history are removed. This cannot be undone."))
            }
        }
    }

    private func board(_ group: GroupChatGroup) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                filterChips(group)
                if group.tasks.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(tr("No tasks yet"))
                            .font(.headline)
                        Text(tr("The orchestrator creates and moves tasks from the room. You can also add one yourself with the + button."))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .appCard()
                } else {
                    ForEach(TeamLogic.taskStatuses, id: \.self) { status in
                        let tasks = visibleTasks(group, status: status)
                        if !tasks.isEmpty {
                            VStack(alignment: .leading, spacing: 10) {
                                HStack(spacing: 8) {
                                    Circle()
                                        .fill(teamTaskStatusColor(status))
                                        .frame(width: 9, height: 9)
                                    Text(teamTaskStatusLabel(status))
                                        .font(.headline)
                                    Text("\(tasks.count)")
                                        .font(.caption.weight(.bold))
                                        .foregroundStyle(.secondary)
                                }
                                ForEach(tasks) { task in
                                    taskCard(group, task)
                                }
                            }
                        }
                    }
                    if filter != "all",
                       group.tasks.allSatisfy({ $0.status != filter }) {
                        Text(tr("No tasks with this status."))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(16)
                            .appCard()
                    }
                }
            }
            .padding(16)
        }
    }

    private func visibleTasks(_ group: GroupChatGroup, status: String) -> [TeamTask] {
        guard filter == "all" || filter == status else { return [] }
        return group.tasks
            .filter { $0.status == status }
            .sorted { $0.updatedAt > $1.updatedAt }
    }

    private func filterChips(_ group: GroupChatGroup) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                chip("all", label: "All", count: group.tasks.count)
                ForEach(TeamLogic.taskStatuses, id: \.self) { status in
                    chip(status,
                         label: teamTaskStatusLabel(status),
                         count: group.tasks.filter { $0.status == status }.count)
                }
            }
            .padding(.vertical, 2)
        }
    }

    private func chip(_ value: String, label: String, count: Int) -> some View {
        Button {
            filter = value
        } label: {
            Text("\(label) · \(count)")
                .font(.subheadline.weight(filter == value ? .bold : .regular))
                .foregroundStyle(filter == value ? Color.white : Color.primary)
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .background(
                    Capsule().fill(
                        filter == value
                            ? Color.accentColor
                            : Color(uiColor: .secondarySystemGroupedBackground)))
                .overlay(
                    Capsule().stroke(Color.primary.opacity(0.08), lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(filter == value ? .isSelected : [])
    }

    private func taskCard(_ group: GroupChatGroup, _ task: TeamTask) -> some View {
        Button {
            selected = TaskRef(id: task.id)
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top, spacing: 8) {
                    Text(task.title)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.primary)
                        .multilineTextAlignment(.leading)
                    Spacer(minLength: 8)
                    Text(teamTaskPriorityLabel(task.priority))
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(teamTaskPriorityColor(task.priority))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Capsule().fill(
                            teamTaskPriorityColor(task.priority).opacity(0.13)))
                }
                if !task.description.isEmpty {
                    Text(task.description)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                }
                HStack(spacing: 8) {
                    if let ownerID = task.ownerID {
                        TeamAvatarView(
                            group: group, accountID: ownerID,
                            name: teamMemberName(group, ownerID, store: store),
                            size: 24, groupStore: groupStore)
                        Text(teamMemberName(group, ownerID, store: store))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    } else {
                        Text(tr("Unassigned"))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    if let tag = task.projectTag, !tag.isEmpty {
                        Text(tag)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(Color.accentColor)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(Capsule().fill(Color.accentColor.opacity(0.12)))
                            .lineLimit(1)
                    }
                    Spacer(minLength: 4)
                    Text(AppTheme.relativeText(for: task.updatedAt))
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .appCard()
        .accessibilityLabel(
            "\(task.title), \(teamTaskStatusLabel(task.status)), \(teamTaskPriorityLabel(task.priority)) priority")
    }
}

// MARK: - Task detail

private struct TaskDetailView: View {
    let groupID: UUID
    let taskID: UUID
    @ObservedObject var engine: GroupChatEngine
    @ObservedObject var groupStore: GroupChatStore
    let onEdit: () -> Void
    let onDelete: () -> Void

    @EnvironmentObject private var store: AccountStore
    @Environment(\.dismiss) private var dismiss
    @State private var answer = ""
    @State private var alertText: String?
    @State private var showAlert = false

    private var group: GroupChatGroup? { groupStore.group(id: groupID) }
    private var task: TeamTask? { group?.tasks.first { $0.id == taskID } }

    var body: some View {
        NavigationStack {
            Group {
                if let group, let task {
                    detail(group, task)
                } else {
                    ContentUnavailableView(tr("Task no longer exists"),
                        systemImage: "checklist",
                        description: Text(tr("It may have been deleted.")))
                }
            }
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle(tr("Task"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(tr("Close")) { dismiss() }
                        .frame(minHeight: 44)
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Menu {
                        Button {
                            onEdit()
                        } label: {
                            Label(tr("Edit task"), systemImage: "pencil")
                        }
                        Button(role: .destructive) {
                            onDelete()
                        } label: {
                            Label(tr("Delete task"), systemImage: "trash")
                        }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel(tr("Task options"))
                    .disabled(task == nil)
                }
            }
            .alert(tr("Could not send"), isPresented: $showAlert) {
                Button(tr("OK"), role: .cancel) {}
            } message: {
                Text(alertText ?? "")
            }
        }
    }

    private func detail(_ group: GroupChatGroup, _ task: TeamTask) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 10) {
                    Text(task.title)
                        .font(.title3.weight(.bold))
                    HStack(spacing: 8) {
                        pill(teamTaskStatusLabel(task.status),
                             color: teamTaskStatusColor(task.status))
                        pill("\(teamTaskPriorityLabel(task.priority)) priority",
                             color: teamTaskPriorityColor(task.priority))
                        if let tag = task.projectTag, !tag.isEmpty {
                            pill(tag, color: .accentColor)
                        }
                    }
                    if !task.description.isEmpty {
                        MarkdownView(text: task.description)
                    }
                    Divider()
                    detailRow(tr("Owner"), ownerText(group, task))
                    detailRow(tr("Created by"),
                              task.createdByName.isEmpty ? "You" : task.createdByName)
                    detailRow(tr("Updated"), AppTheme.relativeText(for: task.updatedAt))
                    if let completedAt = task.completedAt {
                        detailRow(tr("Completed"), AppTheme.relativeText(for: completedAt))
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .appCard()

                if task.status == "waiting_user" {
                    VStack(alignment: .leading, spacing: 10) {
                        Text(tr("Answer the team"))
                            .font(.headline)
                        Text(tr("Your answer goes to the room and wakes the member who owns this task, or the orchestrator if nobody owns it."))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        TextField(tr("Write your answer…"), text: $answer, axis: .vertical)
                            .lineLimit(3...8)
                            .textFieldStyle(.roundedBorder)
                            .frame(minHeight: 44)
                        Button {
                            sendAnswer(group, task)
                        } label: {
                            Label(tr("Send answer"), systemImage: "paperplane.fill")
                                .font(.body.weight(.semibold))
                                .frame(maxWidth: .infinity, minHeight: 44)
                        }
                        .buttonStyle(.borderedProminent)
                        .disabled(
                            engine.isRunning
                                || answer.trimmingCharacters(
                                    in: .whitespacesAndNewlines).isEmpty)
                        if engine.isRunning {
                            Text(tr("A round is running. Sending waits until it finishes."))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .appCard()
                }

                let activity = group.taskActivity
                    .filter { $0.taskID == task.id }
                    .sorted { $0.createdAt > $1.createdAt }
                VStack(alignment: .leading, spacing: 10) {
                    Text(tr("Activity"))
                        .font(.headline)
                    if activity.isEmpty {
                        Text(tr("No activity yet."))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(activity) { entry in
                            HStack(alignment: .top, spacing: 10) {
                                TeamAvatarView(
                                    group: group, accountID: entry.actorID,
                                    name: entry.actorName.isEmpty ? "You" : entry.actorName,
                                    size: 28, groupStore: groupStore)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(entry.summary)
                                        .font(.subheadline)
                                    Text("\(entry.actorName.isEmpty ? "You" : entry.actorName) · \(AppTheme.relativeText(for: entry.createdAt))")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .appCard()
            }
            .padding(16)
        }
    }

    private func pill(_ text: String, color: Color) -> some View {
        Text(text)
            .font(.caption.weight(.bold))
            .foregroundStyle(color)
            .padding(.horizontal, 9)
            .padding(.vertical, 4)
            .background(Capsule().fill(color.opacity(0.13)))
    }

    private func detailRow(_ label: String, _ value: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(label)
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .frame(width: 96, alignment: .leading)
            Text(value)
                .font(.subheadline.weight(.semibold))
            Spacer(minLength: 0)
        }
    }

    private func ownerText(_ group: GroupChatGroup, _ task: TeamTask) -> String {
        guard let ownerID = task.ownerID else { return "Unassigned" }
        let name = teamMemberName(group, ownerID, store: store)
        return name.isEmpty ? "Removed member" : name
    }

    private func sendAnswer(_ group: GroupChatGroup, _ task: TeamTask) {
        let trimmed = answer.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let targetID = task.ownerID ?? group.orchestratorID
        let name = teamMemberName(group, targetID, store: store)
        let text = name.isEmpty
            ? "About task \"\(task.title)\": \(trimmed)"
            : "@\(name) about task \"\(task.title)\": \(trimmed)"
        if let refusal = engine.sendTeam(
            groupID: groupID, text: text, replyToID: nil,
            attachments: [], accounts: store, groups: groupStore) {
            alertText = refusal
            showAlert = true
        } else {
            answer = ""
            dismiss()
        }
    }
}

// MARK: - Task form

private struct TaskFormView: View {
    let groupID: UUID
    let taskID: UUID?
    @ObservedObject var groupStore: GroupChatStore

    @EnvironmentObject private var store: AccountStore
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var taskDescription = ""
    @State private var ownerID: UUID?
    @State private var status = "backlog"
    @State private var priority = "normal"
    @State private var projectTag = ""
    @State private var loaded = false

    private var group: GroupChatGroup? { groupStore.group(id: groupID) }
    private var canSave: Bool {
        !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && group != nil
    }

    var body: some View {
        NavigationStack {
            Form {
                Section(tr("Task")) {
                    TextField(tr("Title"), text: $title)
                        .frame(minHeight: 44)
                    TextField(tr("Description"), text: $taskDescription, axis: .vertical)
                        .lineLimit(3...8)
                        .frame(minHeight: 44)
                    TextField(tr("Project tag (optional)"), text: $projectTag)
                        .frame(minHeight: 44)
                        .autocorrectionDisabled()
                }
                Section(tr("Assignment")) {
                    Picker(tr("Owner"), selection: $ownerID) {
                        Text(tr("Unassigned")).tag(UUID?.none)
                        if let group {
                            ForEach(teamMembers(group, store: store), id: \.id) { member in
                                Text(member.name).tag(UUID?.some(member.id))
                            }
                        }
                    }
                    .frame(minHeight: 44)
                    Picker(tr("Status"), selection: $status) {
                        ForEach(TeamLogic.taskStatuses, id: \.self) { value in
                            Text(teamTaskStatusLabel(value)).tag(value)
                        }
                    }
                    .frame(minHeight: 44)
                    Picker(tr("Priority"), selection: $priority) {
                        ForEach(TeamLogic.taskPriorities, id: \.self) { value in
                            Text(teamTaskPriorityLabel(value)).tag(value)
                        }
                    }
                    .frame(minHeight: 44)
                }
            }
            .navigationTitle(taskID == nil ? "New task" : "Edit task")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(tr("Cancel")) { dismiss() }
                        .foregroundStyle(.red)
                        .frame(minHeight: 44)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(tr("Save")) { save() }
                        .foregroundStyle(.green)
                        .fontWeight(.semibold)
                        .frame(minHeight: 44)
                        .disabled(!canSave)
                }
            }
            .onAppear {
                guard !loaded else { return }
                loaded = true
                if let taskID,
                   let task = group?.tasks.first(where: { $0.id == taskID }) {
                    title = task.title
                    taskDescription = task.description
                    ownerID = task.ownerID
                    status = task.status
                    priority = task.priority
                    projectTag = task.projectTag ?? ""
                }
            }
        }
    }

    private func save() {
        guard canSave else { return }
        let now = Date()
        var saved = false
        groupStore.mutateGroup(id: groupID) { team in
            if let taskID {
                saved = TeamLogic.updateTask(
                    team: &team, taskID: taskID, title: title,
                    description: taskDescription, ownerID: ownerID,
                    status: status, priority: priority,
                    projectTag: projectTag, now: now)
            } else {
                saved = TeamLogic.createTask(
                    team: &team, title: title,
                    description: taskDescription, ownerID: ownerID,
                    status: status, priority: priority,
                    projectTag: projectTag, now: now) != nil
            }
        }
        if saved { dismiss() }
    }
}

// MARK: - Team settings

struct TeamSettingsView: View {
    let existingID: UUID?
    @ObservedObject var engine: GroupChatEngine
    @ObservedObject var groupStore: GroupChatStore
    let onSaved: (UUID) -> Void

    @EnvironmentObject private var store: AccountStore
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var selected: [UUID] = []
    @State private var profiles: [UUID: TeamMemberProfile] = [:]
    @State private var orchestratorID: UUID?
    @State private var loaded = false
    @State private var photoTarget: UUID?
    @State private var photoItem: PhotosPickerItem?
    @State private var showPhotoPicker = false
    @State private var alertText: String?
    @State private var showAlert = false

    private var existing: GroupChatGroup? {
        existingID.flatMap { groupStore.group(id: $0) }
    }

    private var isRunningThis: Bool {
        guard let existingID else { return false }
        return engine.isRunning && engine.runningGroupID == existingID
    }

    private var canSave: Bool {
        !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && !selected.isEmpty
            && !isRunningThis
    }

    var body: some View {
        NavigationStack {
            Form {
                Section(tr("Team")) {
                    TextField(tr("Team name"), text: $name)
                        .frame(minHeight: 44)
                    Text(tr("Room mode is fixed for a team: everyone reads the same room, and the orchestrator coordinates. It cannot be changed to another mode."))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Section(tr("Members")) {
                    if store.accounts.isEmpty {
                        Text(tr("Add an account on the dashboard first. A team is made of your Muse accounts."))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                    ForEach(store.accounts) { account in
                        memberToggle(account)
                    }
                }
                if !selected.isEmpty {
                    Section(tr("Orchestrator")) {
                        Picker(tr("Orchestrator"), selection: $orchestratorID) {
                            ForEach(selected, id: \.self) { id in
                                Text(profileName(id)).tag(UUID?.some(id))
                            }
                        }
                        .frame(minHeight: 44)
                        Text(tr("Messages without an @mention go to the orchestrator, who can delegate to teammates."))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    ForEach(selected, id: \.self) { id in
                        profileSection(id)
                    }
                }
                if isRunningThis {
                    Section {
                        Text(tr("This team is running. Wait for the round to finish before changing members or profiles."))
                            .font(.subheadline)
                            .foregroundStyle(.orange)
                    }
                }
            }
            .navigationTitle(existingID == nil ? "New team" : "Manage team")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(tr("Cancel")) { dismiss() }
                        .foregroundStyle(.red)
                        .frame(minHeight: 44)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(existingID == nil ? "Create" : "Save") { save() }
                        .foregroundStyle(.green)
                        .fontWeight(.semibold)
                        .frame(minHeight: 44)
                        .disabled(!canSave)
                }
            }
            .photosPicker(
                isPresented: $showPhotoPicker, selection: $photoItem,
                matching: .images)
            .onChange(of: photoItem) { _, item in
                guard let item, let target = photoTarget else { return }
                Task { await importPhoto(item, accountID: target) }
            }
            .alert(tr("Could not save photo"), isPresented: $showAlert) {
                Button(tr("OK"), role: .cancel) {}
            } message: {
                Text(alertText ?? "")
            }
            .onAppear {
                guard !loaded else { return }
                loaded = true
                load()
            }
        }
    }

    private func memberToggle(_ account: MuseAccount) -> some View {
        Button {
            toggle(account)
        } label: {
            HStack(spacing: 12) {
                AccountAvatar(account: account, size: 36, showsStatus: false)
                VStack(alignment: .leading, spacing: 2) {
                    Text(account.name)
                        .foregroundStyle(.primary)
                    if let email = account.email, !email.isEmpty {
                        Text(email)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                Spacer()
                Image(systemName: selected.contains(account.id)
                      ? "checkmark.circle.fill" : "circle")
                    .font(.title3)
                    .foregroundStyle(selected.contains(account.id)
                                     ? Color.accentColor : Color.secondary)
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(account.name)
        .accessibilityAddTraits(selected.contains(account.id) ? .isSelected : [])
    }

    @ViewBuilder
    private func profileSection(_ accountID: UUID) -> some View {
        if let account = store.account(id: accountID) {
            Section(profileName(accountID)) {
                HStack(spacing: 12) {
                    profileAvatar(accountID, account: account)
                    VStack(alignment: .leading, spacing: 6) {
                        Button {
                            photoTarget = accountID
                            photoItem = nil
                            showPhotoPicker = true
                        } label: {
                            Label(tr("Choose photo"), systemImage: "photo")
                                .frame(minHeight: 44)
                        }
                        if profiles[accountID]?.avatarFile != nil {
                            Button(role: .destructive) {
                                profiles[accountID]?.avatarFile = nil
                            } label: {
                                Label(tr("Remove photo"), systemImage: "trash")
                                    .frame(minHeight: 44)
                            }
                        }
                    }
                    Spacer()
                }
                TextField(tr("Display name"), text: profileBinding(accountID, \.displayName))
                    .frame(minHeight: 44)
                TextField(tr("Role"), text: profileBinding(accountID, \.role))
                    .frame(minHeight: 44)
                TextField(tr("Description"), text: profileBinding(accountID, \.description),
                          axis: .vertical)
                    .lineLimit(2...5)
                    .frame(minHeight: 44)
                VStack(alignment: .leading, spacing: 8) {
                    Text(tr("Bubble color"))
                        .font(.subheadline)
                    LazyVGrid(
                        columns: [GridItem(.adaptive(minimum: 44), spacing: 10)],
                        spacing: 10
                    ) {
                        ForEach(TeamLogic.teamColors, id: \.self) { hex in
                            Button {
                                ensureProfile(accountID, account: account)
                                profiles[accountID]?.colorHex = hex
                            } label: {
                                Circle()
                                    .fill(Color(hex: hex))
                                    .frame(width: 36, height: 36)
                                    .overlay(
                                        Circle().stroke(
                                            profiles[accountID]?.colorHex == hex
                                                ? Color.primary : Color.clear,
                                            lineWidth: 3))
                                    .frame(width: 44, height: 44)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("Bubble color \(hex)")
                            .accessibilityAddTraits(
                                profiles[accountID]?.colorHex == hex ? .isSelected : [])
                        }
                    }
                }
                .padding(.vertical, 4)
            }
        }
    }

    @ViewBuilder
    private func profileAvatar(_ accountID: UUID, account: MuseAccount) -> some View {
        if let profile = profiles[accountID],
           let url = groupStore.avatarFile(profile: profile),
           let image = UIImage(contentsOfFile: url.path) {
            Image(uiImage: image)
                .resizable()
                .scaledToFill()
                .frame(width: 52, height: 52)
                .clipShape(Circle())
                .accessibilityHidden(true)
        } else {
            SnapshotAvatar(
                name: profileName(accountID),
                colorHex: profiles[accountID]?.colorHex ?? account.colorHex,
                size: 52)
        }
    }

    private func profileName(_ accountID: UUID) -> String {
        let profile = profiles[accountID]?.displayName
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !profile.isEmpty { return profile }
        return store.account(id: accountID)?.name ?? "Agent"
    }

    private func profileBinding(
        _ accountID: UUID, _ keyPath: WritableKeyPath<TeamMemberProfile, String>
    ) -> Binding<String> {
        Binding(
            get: { profiles[accountID]?[keyPath: keyPath] ?? "" },
            set: { value in
                if profiles[accountID] == nil,
                   let account = store.account(id: accountID) {
                    ensureProfile(accountID, account: account)
                }
                profiles[accountID]?[keyPath: keyPath] = value
            })
    }

    private func ensureProfile(_ accountID: UUID, account: MuseAccount) {
        guard profiles[accountID] == nil else { return }
        let index = selected.firstIndex(of: accountID) ?? 0
        profiles[accountID] = TeamMemberProfile(
            accountID: accountID,
            displayName: account.name,
            colorHex: TeamLogic.teamColors[index % TeamLogic.teamColors.count])
    }

    private func toggle(_ account: MuseAccount) {
        if let index = selected.firstIndex(of: account.id) {
            selected.remove(at: index)
            if orchestratorID == account.id {
                orchestratorID = selected.first
            }
        } else {
            selected.append(account.id)
            ensureProfile(account.id, account: account)
            if orchestratorID == nil { orchestratorID = account.id }
        }
    }

    private func load() {
        if let existing {
            name = existing.name
            selected = existing.members
                .map(\.accountID)
                .filter { store.account(id: $0) != nil }
            for profile in existing.profiles {
                profiles[profile.accountID] = profile
            }
            for id in selected {
                if let account = store.account(id: id) {
                    ensureProfile(id, account: account)
                }
            }
            orchestratorID = selected.contains(existing.orchestratorID ?? UUID())
                ? existing.orchestratorID : selected.first
        } else {
            name = ""
            selected = []
            orchestratorID = nil
        }
    }

    private func importPhoto(_ item: PhotosPickerItem, accountID: UUID) async {
        defer {
            photoItem = nil
            photoTarget = nil
        }
        guard let data = try? await item.loadTransferable(type: Data.self),
              let image = UIImage(data: data),
              let jpeg = resizedJPEG(image),
              let fileName = groupStore.saveAvatar(data: jpeg, accountID: accountID)
        else {
            alertText = "That photo could not be read. Try another one."
            showAlert = true
            return
        }
        if profiles[accountID] == nil,
           let account = store.account(id: accountID) {
            ensureProfile(accountID, account: account)
        }
        profiles[accountID]?.avatarFile = fileName
    }

    private func resizedJPEG(_ image: UIImage) -> Data? {
        let maxSide: CGFloat = 512
        let size = image.size
        guard size.width > 0, size.height > 0 else { return nil }
        let scale = min(1, maxSide / max(size.width, size.height))
        let target = CGSize(
            width: max(1, size.width * scale),
            height: max(1, size.height * scale))
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let resized = UIGraphicsImageRenderer(size: target, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: target))
        }
        return resized.jpegData(compressionQuality: 0.85)
    }

    private func save() {
        guard canSave else { return }
        let members: [(id: UUID, name: String)] = selected.compactMap { id in
            guard let account = store.account(id: id) else { return nil }
            return (id: id, name: profileName(id).isEmpty ? account.name : profileName(id))
        }
        guard !members.isEmpty else { return }
        let orchestrator = orchestratorID.flatMap { id in
            selected.contains(id) ? id : nil
        } ?? selected.first
        let savedProfiles = selected.compactMap { profiles[$0] }

        if let existingID {
            guard var fresh = groupStore.group(id: existingID), fresh.isTeam else { return }
            fresh.name = name
            fresh.members = selected.map { GroupChatMember(accountID: $0) }
            fresh.orchestratorID = orchestrator
            fresh.profiles = savedProfiles
            groupStore.updateGroup(fresh)
            engine.invalidateKnowledge(groupID: existingID)
            onSaved(existingID)
        } else {
            let created = groupStore.createTeam(
                name: name, members: members, orchestratorID: orchestrator)
            if var fresh = groupStore.group(id: created.id) {
                fresh.profiles = savedProfiles
                fresh.orchestratorID = orchestrator
                groupStore.updateGroup(fresh)
            }
            engine.invalidateKnowledge(groupID: created.id)
            onSaved(created.id)
        }
    }
}
