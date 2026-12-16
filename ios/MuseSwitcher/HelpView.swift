import SwiftUI

/// Help page, adapted from Android HelpContent.kt for iOS facts:
/// 44pt targets, keep-awake instead of a background service, and
/// sideloaded unsigned IPA updates. Every string ships in English,
/// Indonesian, and Simplified Chinese; English is the fallback.

private struct HelpSection: Identifiable {
    let id: String
    let title: (String, String, String)
    let summary: (String, String, String)
    let body: ([String], [String], [String])
    var bullets: ([String], [String], [String])? = nil

    var titleText: String { L(title.0, title.1, title.2) }
    var summaryText: String { L(summary.0, summary.1, summary.2) }
    var bodyText: [String] {
        switch Lang.code {
        case "id": return body.1.isEmpty ? body.0 : body.1
        case "zh": return body.2.isEmpty ? body.0 : body.2
        default: return body.0
        }
    }
    var bulletText: [String] {
        guard let bullets else { return [] }
        switch Lang.code {
        case "id": return bullets.1.isEmpty ? bullets.0 : bullets.1
        case "zh": return bullets.2.isEmpty ? bullets.0 : bullets.2
        default: return bullets.0
        }
    }
}

private let helpSections: [HelpSection] = [
    HelpSection(
        id: "getting-started",
        title: ("Getting started", "Mulai dari sini", "快速上手"),
        summary: ("Add your first Muse account and find your way around.",
                  "Tambahkan akun Muse pertama dan kenali tampilannya.",
                  "添加第一个 Muse 账号，并熟悉界面。"),
        body: ([
            "Tap + at the top right, sign in to Muse in the page that opens, or import an existing session from a cookies backup. Every account gets its own isolated session, so accounts never share cookies or login state.",
            "The dashboard cards lead everywhere: Team Chat for coordinating agents in one room, Group Chats for one prompt to several accounts, Backup for moving accounts between devices, and Auto-approve for tool permission cards. Tap an account card to open its Muse page."
        ], [
            "Ketuk + di kanan atas, masuk ke Muse di halaman yang terbuka, atau impor sesi yang sudah ada dari cadangan cookie. Setiap akun punya sesi sendiri, jadi cookie dan status login tidak pernah tercampur.",
            "Card di dashboard mengarah ke semua fitur: Chat tim buat mengoordinasikan agent di satu ruang, Chat grup buat satu prompt ke beberapa akun, Cadangan buat memindahkan akun antar-perangkat, dan Auto-approve buat kartu izin tool. Ketuk card akun buat membuka halaman Muse-nya."
        ], [
            "点右上角的 +，在打开的页面里登录 Muse，或者从 Cookie 备份导入已有会话。每个账号都有独立会话，账号之间不会共享 Cookie 或登录状态。",
            "Dashboard 的卡片通向所有功能：团队聊天在一个房间里协调 Agent，群聊把一个提示词发给多个账号，备份用来在设备间迁移账号，自动批准处理工具权限卡片。点账号卡片即可打开它的 Muse 页面。"
        ])),
    HelpSection(
        id: "dashboard-accounts",
        title: ("Dashboard and accounts", "Dashboard dan akun", "Dashboard 与账号"),
        summary: ("Account cards, quota, search, proxy, and switching.",
                  "Card akun, kuota, pencarian, proxy, dan ganti akun.",
                  "账号卡片、额度、搜索、代理与切换。"),
        body: ([
            "Account cards swipe sideways and show plan quota, how much is left, and whether the account is signed in. Search filters by name or email. Manage renames, reorders, configures a per-account proxy, toggles auto-approve, and deletes accounts.",
            "Opening an account shows the real desktop muse.ai in that account's own session."
        ], [
            "Card akun bisa digeser menyamping dan menampilkan kuota paket, sisa kuota, dan status login. Pencarian menyaring berdasarkan nama atau email. Kelola bisa mengganti nama, mengurutkan, mengatur proxy per akun, menyalakan auto-approve, dan menghapus akun.",
            "Membuka akun menampilkan muse.ai desktop asli di sesi akun itu sendiri."
        ], [
            "账号卡片可以横向滑动，显示套餐额度、剩余额度和登录状态。搜索按名称或邮箱筛选。管理里可以改名、排序、设置单账号代理、开关自动批准和删除账号。",
            "打开账号会在该账号自己的会话里显示真正的桌面版 muse.ai。"
        ])),
    HelpSection(
        id: "team-chat",
        title: ("Team chat", "Chat tim", "团队聊天"),
        summary: ("One room to coordinate several agents through an orchestrator.",
                  "Satu ruang buat mengoordinasikan beberapa agent lewat orkestrator.",
                  "一个房间，通过协调者统筹多个 Agent。"),
        body: ([
            "Create a team, pick the member accounts, and choose one as orchestrator. A message without a mention goes to the orchestrator, who answers you and can delegate by mentioning a teammate with @Name. @all wakes everyone. Mentioned teammates take their turn in the same room, and the conversation stays readable as one thread.",
            "Each member has a display name, role, description, color and photo under Manage team. Bubbles carry the member's color, role and an orchestrator badge. Reply quotes a message, React adds an emoji, and the ⋯ menu copies, pins, edits or deletes your own messages. Attach files or photos with the attach button, or paste an image from the clipboard.",
            "The orchestrator keeps the task board current from the room. When a task is waiting for you, answer it from the board and the owner picks it back up in the room."
        ], [
            "Buat tim, pilih akun anggotanya, dan tentukan satu sebagai orkestrator. Pesan tanpa mention pergi ke orkestrator, yang membalas kamu dan bisa mendelegasikan dengan mention @Nama. @all membangunkan semua. Anggota yang di-mention mengambil gilirannya di ruang yang sama, dan percakapannya tetap terbaca sebagai satu thread.",
            "Tiap anggota punya nama tampilan, peran, deskripsi, warna, dan foto di Kelola tim. Bubble membawa warna anggota, peran, dan badge orkestrator. Balas mengutip pesan, Reaksi menambah emoji, dan menu ⋯ bisa menyalin, menyematkan, mengedit, atau menghapus pesan kamu sendiri. Lampirkan file atau foto dengan tombol lampiran, atau tempel gambar dari clipboard.",
            "Orkestrator menjaga papan tugas tetap mutakhir dari ruang. Pas ada tugas yang nunggu kamu, jawab dari papan dan pemiliknya melanjutkannya lagi di ruang."
        ], [
            "创建团队、选择成员账号，并指定一位协调者。不提及任何人的消息会交给协调者，它会回复你，并可以用 @名字 把工作派给队友。@all 唤醒所有人。被提及的成员在同一个房间里轮流发言，整个对话保持为一条可读的线索。",
            "每位成员在“管理团队”里都有显示名、角色、描述、颜色和照片。气泡带成员颜色、角色和协调者徽章。回复会引用消息，回应添加表情，⋯ 菜单可以复制、置顶、编辑或删除你自己的消息。用附件按钮添加文件或照片，或从剪贴板粘贴图片。",
            "协调者会在房间里保持任务板更新。当有任务在等你时，在任务板上回复，负责人就会在房间里继续处理。"
        ])),
    HelpSection(
        id: "team-vs-group",
        title: ("Team chat vs Group chat: what is the difference?",
                "Chat tim vs Chat grup: bedanya apa?",
                "团队聊天和群聊有什么区别？"),
        summary: ("Team chat coordinates ongoing work; Group chat runs one round to everyone.",
                  "Chat tim mengoordinasikan kerja yang berjalan; Chat grup menjalankan satu ronde ke semua anggota.",
                  "团队聊天协调持续进行的工作；群聊把一轮问题发给所有成员。"),
        body: ([
            "Use Team chat when work continues over time: one room, an orchestrator who briefs and delegates, mentions that hand over turns, and a task board that tracks who owns what. The room transcript is shared, so every member sees the same conversation.",
            "Use Group chat when you want several answers to the same prompt side by side: Parallel asks everyone at once, Review drafts then cross-reviews then synthesizes, and A2A relay lets members hand off to each other. A group round ends when the answers land; there is no orchestrator and no task board."
        ], [
            "Pakai Chat tim pas kerjaannya berjalan terus: satu ruang, orkestrator yang memberi brief dan mendelegasikan, mention yang menyerahkan giliran, dan papan tugas yang mencatat siapa memegang apa. Transkrip ruangnya bersama, jadi tiap anggota melihat percakapan yang sama.",
            "Pakai Chat grup pas kamu mau beberapa jawaban buat prompt yang sama secara berdampingan: Parallel bertanya ke semua sekaligus, Review membuat draft lalu cross-review lalu sintesis, dan A2A relay membiarkan anggota saling menyerahkan. Ronde grup selesai pas jawabannya masuk; tidak ada orkestrator dan tidak ada papan tugas."
        ], [
            "工作持续进行时用团队聊天：一个房间、负责派活的协调者、交接回合的提及，以及记录分工的任务板。房间记录是共享的，每位成员看到的对话相同。",
            "想并排看同一个提示词的多个回答时用群聊：Parallel 同时问所有人，Review 先起草再交叉评审最后综合，A2A relay 让成员互相交接。群聊回合在回答到达后结束；没有协调者，也没有任务板。"
        ]),
        bullets: ([
            "Team chat: ongoing coordination, orchestrator, task board.",
            "Group chat: one prompt, several answers, three workflow modes."
        ], [
            "Chat tim: koordinasi berkelanjutan, orkestrator, papan tugas.",
            "Chat grup: satu prompt, beberapa jawaban, tiga mode workflow."
        ], [
            "团队聊天：持续协调、协调者、任务板。",
            "群聊：一个提示词、多个回答、三种工作模式。"
        ])),
    HelpSection(
        id: "tasks",
        title: ("Tasks board", "Papan tugas", "任务板"),
        summary: ("Team work in columns, from backlog to done.",
                  "Kerjaan tim dalam kolom, dari antrean sampai selesai.",
                  "团队工作按列排列，从待办到已完成。"),
        body: ([
            "Tasks move through Backlog, In progress, Waiting for you, In review and Done, with priority and an owner. The orchestrator creates and assigns tasks from the room; members can only update their own or unassigned tasks, so nobody quietly rewrites someone else's work.",
            "You can also add, edit, move and delete tasks by hand. Open a task for its description and activity history. A task in Waiting for you can be answered right from the board."
        ], [
            "Tugas bergerak lewat Antrean, Jalan, Nunggu kamu, Diperiksa, dan Selesai, lengkap dengan prioritas dan pemilik. Orkestrator membuat dan menugaskan dari ruang; anggota hanya bisa mengubah tugasnya sendiri atau yang belum ada pemiliknya, jadi tidak ada yang diam-diam mengubah kerjaan orang lain.",
            "Kamu juga bisa menambah, mengedit, memindahkan, dan menghapus tugas manual. Buka tugas buat melihat deskripsi dan riwayat aktivitasnya. Tugas di Nunggu kamu bisa dijawab langsung dari papan."
        ], [
            "任务依次经过待办、进行中、等待你、待检查和已完成，带优先级和负责人。协调者在房间里创建和分配任务；成员只能更新自己或未分配的任务，没人能悄悄改掉别人的工作。",
            "你也可以手动添加、编辑、移动和删除任务。打开任务可看描述和动态记录。处于“等待你”的任务可以直接在任务板上回复。"
        ])),
    HelpSection(
        id: "group-chat",
        title: ("Group Chat", "Chat grup", "群聊"),
        summary: ("One prompt, several members, three collaboration modes.",
                  "Satu prompt, beberapa anggota, tiga mode kolaborasi.",
                  "一个提示词、多个成员、三种协作模式。"),
        body: ([
            "Parallel sends the same prompt to everyone and shows the answers side by side. Review has the first member draft, the others cross-review, and the last synthesize. A2A relay lets a member hand off by mentioning another member, up to the hop limit you set.",
            "No mention sends to everyone; @name picks members and @Muse picks the account with the healthiest quota. At most three accounts run at once on the phone and the rest queue. Shared context and group skills are sent with a member's first turn and again when they change."
        ], [
            "Parallel mengirim prompt yang sama ke semua dan menampilkan jawabannya berdampingan. Review membuat anggota pertama menyusun draft, yang lain cross-review, dan yang terakhir mensintesis. A2A relay membiarkan anggota menyerahkan dengan mention anggota lain, sampai batas hop yang kamu atur.",
            "Tanpa mention terkirim ke semua; @nama memilih anggota dan @Muse memilih akun dengan kuota paling sehat. Di HP maksimal tiga akun jalan bersamaan dan sisanya antre. Konteks bersama dan skill grup dikirim pas giliran pertama anggota dan lagi pas berubah."
        ], [
            "Parallel 把同一提示词发给所有人并并排显示回答。Review 由第一位成员起草、其他人交叉评审、最后一位综合。A2A relay 让成员通过提及另一位成员交接，直到你设定的跳数上限。",
            "不提及时发给所有人；@名字 选择成员，@Muse 选择额度最健康的账号。手机上最多三个账号同时运行，其余排队。共享上下文和群组 Skill 会在成员第一次发言时发送，变更后再次发送。"
        ])),
    HelpSection(
        id: "toolbar-mobile",
        title: ("The top bar on the phone", "Bar atas di HP", "手机上的顶部栏"),
        summary: ("Why there is no collapsing toolbar here, and where those actions live.",
                  "Kenapa tidak ada toolbar yang bisa dilipat di sini, dan di mana aksi-aksinya.",
                  "为什么这里没有可折叠工具栏，以及那些操作在哪里。"),
        body: ([
            "On desktop the top bar can collapse to give the window more room. On the phone the bar is already compact — back, title, Tasks and the ⋯ overflow menu — so there is nothing to collapse. Everything the desktop toolbar holds lives in that overflow menu or on the dashboard cards instead.",
            "Buttons are at least 44pt tall so they stay easy to tap, and the composer never resets while a round streams in: your draft, reply target and staged attachments stay put."
        ], [
            "Di desktop bar atas bisa dilipat buat memberi ruang lebih ke jendela. Di HP bar-nya sudah ringkas — kembali, judul, Tugas, dan menu ⋯ — jadi tidak ada yang perlu dilipat. Semua isi toolbar desktop ada di menu overflow itu atau di card dashboard.",
            "Tombol tingginya minimal 44pt biar gampang diketuk, dan composer tidak pernah ter-reset pas ronde lagi streaming: draft, target balasan, dan lampiran yang disiapkan tetap di tempatnya."
        ], [
            "桌面版顶部栏可以折叠，给窗口腾出空间。手机上顶部栏已经很紧凑——返回、标题、任务和 ⋯ 溢出菜单——没什么可折叠的。桌面工具栏里的功能都放在溢出菜单或 Dashboard 卡片里。",
            "按钮高度至少 44pt，方便点按；回合流式输出时输入框不会重置：草稿、回复目标和已添加的附件都会保留。"
        ])),
    HelpSection(
        id: "backup",
        title: ("Backup", "Cadangan", "备份"),
        summary: ("Move accounts between devices with a cookies backup.",
                  "Pindahkan akun antar-perangkat dengan cadangan cookie.",
                  "用 Cookie 备份在设备间迁移账号。"),
        body: ([
            "Export writes a plain cookies backup in the same format as the desktop app, so accounts move between phone and computer. The file is unprotected — treat it like a password and delete copies you do not need.",
            "Proxy settings and passwords, auto-approve modes, teams and tasks are not in the backup; they stay on this iPhone."
        ], [
            "Ekspor menulis cadangan cookie polos dengan format yang sama seperti aplikasi desktop, jadi akun bisa pindah antara HP dan komputer. File-nya tidak terproteksi — perlakukan seperti password dan hapus salinan yang tidak perlu.",
            "Pengaturan dan password proxy, mode auto-approve, tim, dan tugas tidak masuk cadangan; semuanya tetap di iPhone ini."
        ], [
            "导出会写入与桌面应用格式相同的明文 Cookie 备份，账号可在手机和电脑之间迁移。文件没有保护——请像密码一样对待它，并删除不需要的副本。",
            "代理设置和密码、自动批准模式、团队和任务不在备份里；它们只留在这台 iPhone 上。"
        ])),
    HelpSection(
        id: "auto-approve",
        title: ("Auto-approve tool permissions", "Auto-approve izin tool", "自动批准工具权限"),
        summary: ("Off, Filtered, or Full, chosen per account. Read this before turning it on.",
                  "Mati, Terfilter, atau Penuh, dipilih per akun. Baca ini sebelum menyalakannya.",
                  "关闭、过滤或全部，按账号选择。开启前请先读这一节。"),
        body: ([
            "Filtered clicks one-time Allow buttons but keeps payment, sending messages to people, delete-purpose, password/security and Always allow cards manual. Full clicks every standard one-time Allow/Approve card whatever the task; only Always allow is never clicked.",
            "iOS cannot run auto-approve in the background. While the app is in front, up to four auto-approve accounts are watched in hidden pages, and keep-awake can stop the screen from locking. Every automatic click is written to the audit log on the dashboard."
        ], [
            "Terfilter mengklik tombol Allow sekali pakai tapi menjaga kartu pembayaran, kirim pesan ke orang, tujuan hapus, password/keamanan, dan Always allow tetap manual. Penuh mengklik semua kartu Allow/Approve sekali pakai standar apa pun tugasnya; hanya Always allow yang tidak pernah diklik.",
            "iOS tidak bisa menjalankan auto-approve di latar belakang. Pas aplikasi di depan, sampai empat akun auto-approve diawasi di halaman tersembunyi, dan keep-awake bisa mencegah layar terkunci. Setiap klik otomatis dicatat di log audit di dashboard."
        ], [
            "过滤模式会点击一次性 Allow 按钮，但付款、给人发消息、删除类、密码/安全和 Always allow 卡片仍需手动。全部模式会点击所有标准的一次性 Allow/Approve 卡片，无论任务是什么；只有 Always allow 永不点击。",
            "iOS 不能在后台运行自动批准。应用在前台时，最多四个开启自动批准的账号会在隐藏页面中被监视，保持唤醒可以防止锁屏。每次自动点击都会写入 Dashboard 的审计日志。"
        ])),
    HelpSection(
        id: "language",
        title: ("Language", "Bahasa", "语言"),
        summary: ("English, Bahasa Indonesia, and Simplified Chinese.",
                  "English, Bahasa Indonesia, dan 简体中文。",
                  "English、Bahasa Indonesia 和简体中文。"),
        body: ([
            "The language follows your system by default and can be pinned on the dashboard. Done is Selesai in Indonesian and 已完成 in Chinese, everywhere including the task board.",
            "Team prompts follow the language of your latest message, so the room answers in the language you write in."
        ], [
            "Bahasa mengikuti sistem secara bawaan dan bisa dikunci di dashboard. Selesai dipakai di mana-mana termasuk papan tugas, bukan istilah lain.",
            "Prompt tim mengikuti bahasa pesan terakhirmu, jadi ruang membalas dengan bahasa yang kamu pakai."
        ], [
            "语言默认跟随系统，也可以在 Dashboard 固定。已完成 在任务板等所有地方都这样显示。",
            "团队提示词会跟随你最新消息的语言，房间会用你写作的语言回复。"
        ])),
    HelpSection(
        id: "privacy",
        title: ("Privacy and your data", "Privasi dan datamu", "隐私与你的数据"),
        summary: ("What stays local, and what leaves the app when you ask it to.",
                  "Apa yang tetap lokal, dan apa yang keluar dari aplikasi pas kamu memintanya.",
                  "什么留在本地，什么会在你要求时离开应用。"),
        body: ([
            "Accounts, teams, tasks, attachments and settings are stored only on this iPhone. Prompts go to muse.ai inside each account's own session, exactly as if you typed them there. Attachments you send in a team room are attached to that prompt for the member taking the turn.",
            "Store files keep a .bak copy; a file that can no longer be read is quarantined as .unreadable instead of being silently dropped, and the backup is restored."
        ], [
            "Akun, tim, tugas, lampiran, dan pengaturan hanya disimpan di iPhone ini. Prompt pergi ke muse.ai di dalam sesi akun itu sendiri, persis seperti kamu mengetiknya di sana. Lampiran yang kamu kirim di ruang tim dilampirkan ke prompt itu buat anggota yang mengambil giliran.",
            "File penyimpanan menyimpan salinan .bak; file yang tidak bisa dibaca lagi dikarantina sebagai .unreadable, bukan dibuang diam-diam, dan cadangannya dipulihkan."
        ], [
            "账号、团队、任务、附件和设置只存储在这台 iPhone 上。提示词会进入各账号自己会话里的 muse.ai，就像你亲自在那里输入一样。你在团队房间发送的附件会附到该提示词上，交给轮到的成员。",
            "存储文件保留 .bak 副本；无法读取的文件会被隔离为 .unreadable，而不是被悄悄丢弃，并会恢复备份。"
        ])),
    HelpSection(
        id: "troubleshooting",
        title: ("Troubleshooting", "Pemecahan masalah", "故障排查"),
        summary: ("Stuck rounds, sign-in prompts, quota, and updates.",
                  "Ronde macet, permintaan masuk, kuota, dan pembaruan.",
                  "回合卡住、登录提示、额度和更新。"),
        body: ([
            "A member marked Needs sign-in has to be opened once and signed in on its own page, then the reply can be retried. A turn that timed out may still finish inside that account's chat — open the account to check before resending, so nothing is sent twice.",
            "If an account has an unsent draft in its muse.ai chat box, group and team turns refuse to send rather than replace it. Send or clear the draft in the account first.",
            "Updates are checked once a day and can be checked by hand on the dashboard. This build is an unsigned IPA: a new version installs the same sideload way as this copy (Sideloadly, AltStore, or Xcode), and signing it with a different identity can make iOS treat it as a different app — export a cookies backup before replacing it."
        ], [
            "Anggota bertanda Perlu masuk harus dibuka sekali dan masuk di halamannya sendiri, lalu balasannya bisa dicoba lagi. Giliran yang kedaluwarsa mungkin tetap selesai di chat akun itu — buka akunnya buat mengecek sebelum kirim ulang, biar tidak terkirim dua kali.",
            "Kalau akun punya draft belum terkirim di kotak chat muse.ai-nya, giliran grup dan tim menolak mengirim daripada menimpanya. Kirim atau bersihkan draft di akun itu dulu.",
            "Pembaruan dicek sekali sehari dan bisa dicek manual di dashboard. Build ini IPA unsigned: versi baru dipasang dengan cara sideload yang sama seperti salinan ini (Sideloadly, AltStore, atau Xcode), dan menandatanganinya dengan identitas lain bisa membuat iOS menganggapnya aplikasi berbeda — ekspor cadangan cookie sebelum menggantinya."
        ], [
            "标记为“需要登录”的成员需要打开一次并在其页面登录，然后可以重试回复。超时的回合可能仍会在该账号的聊天里完成——重发前先打开账号确认，避免发送两次。",
            "如果账号的 muse.ai 输入框里有未发送的草稿，群聊和团队回合会拒绝发送，而不是覆盖它。请先在该账号里发送或清空草稿。",
            "更新每天检查一次，也可以在 Dashboard 手动检查。此构建是未签名 IPA：新版本用与此副本相同的侧载方式安装（Sideloadly、AltStore 或 Xcode），用不同身份签名可能让 iOS 把它当作不同应用——替换前请先导出 Cookie 备份。"
        ]))
]

struct HelpView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var expanded: Set<String> = ["team-vs-group"]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    ForEach(helpSections) { section in
                        sectionCard(section)
                    }
                }
                .padding(16)
            }
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle(tr("Help"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(tr("Close")) { dismiss() }
                        .frame(minHeight: 44)
                }
            }
        }
    }

    private func sectionCard(_ section: HelpSection) -> some View {
        let isOpen = expanded.contains(section.id)
        return VStack(alignment: .leading, spacing: 0) {
            Button {
                if isOpen {
                    expanded.remove(section.id)
                } else {
                    expanded.insert(section.id)
                }
            } label: {
                HStack(alignment: .top, spacing: 12) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(section.titleText)
                            .font(.headline)
                            .foregroundStyle(.primary)
                            .multilineTextAlignment(.leading)
                        Text(section.summaryText)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.leading)
                    }
                    Spacer(minLength: 8)
                    Image(systemName: isOpen ? "chevron.up" : "chevron.down")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(.secondary)
                        .frame(width: 44, height: 44)
                }
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(isOpen ? .isSelected : [])
            if isOpen {
                VStack(alignment: .leading, spacing: 10) {
                    ForEach(Array(section.bodyText.enumerated()), id: \.offset) { _, paragraph in
                        Text(paragraph)
                            .font(.body)
                            .foregroundStyle(.primary)
                    }
                    ForEach(Array(section.bulletText.enumerated()), id: \.offset) { _, bullet in
                        HStack(alignment: .top, spacing: 8) {
                            Text("•")
                                .foregroundStyle(Color.accentColor)
                            Text(bullet)
                                .font(.body)
                        }
                    }
                }
                .padding(.top, 4)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .appCard()
    }
}
