// Help page copy. Every string ships in English, Indonesian, and
// Simplified Chinese; English is the fallback when a language is missing.

export type HelpLang = "en-US" | "id-ID" | "zh-CN";

export interface HelpText {
  en: string;
  id: string;
  zh: string;
}

export interface HelpSection {
  id: string;
  title: HelpText;
  summary: HelpText;
  body: { en: string[]; id: string[]; zh: string[] };
  bullets?: { en: string[]; id: string[]; zh: string[] };
}

export function helpText(text: HelpText, lang: HelpLang): string {
  if (lang === "id-ID") return text.id || text.en;
  if (lang === "zh-CN") return text.zh || text.en;
  return text.en;
}

export function helpList(
  list: { en: string[]; id: string[]; zh: string[] },
  lang: HelpLang
): string[] {
  if (lang === "id-ID") return list.id.length ? list.id : list.en;
  if (lang === "zh-CN") return list.zh.length ? list.zh : list.en;
  return list.en;
}

export const HELP_SECTIONS: HelpSection[] = [
  {
    id: "getting-started",
    title: { en: "Getting started", id: "Mulai dari sini", zh: "快速上手" },
    summary: {
      en: "Add your first Muse account and find your way around.",
      id: "Tambahkan akun Muse pertama dan kenali tampilannya.",
      zh: "添加第一个 Muse 账号，并熟悉界面。",
    },
    body: {
      en: [
        "Click Add Account at the top right, sign in to Muse in the window that opens, or import an existing session by pasting cookies in the same dialog. Every account gets its own isolated session, so accounts never share cookies or login state with each other.",
        "The pills in the middle of the top bar switch pages: Dashboard, Workspace (your accounts), Team chat, Tasks, 3D Office, Group Chat, and Skills & Plugins. The icon row on the right holds the smaller tools, and the list on the left changes with the page you are on. Press Ctrl+K (⌘K on macOS) anywhere to open the command palette and jump to an account or action by typing.",
      ],
      id: [
        "Klik Tambah akun di kanan atas, masuk ke Muse di jendela yang terbuka, atau impor sesi yang sudah ada dengan menempel cookie di dialog yang sama. Setiap akun punya sesi sendiri, jadi cookie dan status login tidak pernah tercampur antar-akun.",
        "Pill di tengah bar atas buat pindah halaman: Dashboard, Ruang kerja (daftar akun), Chat tim, Tugas, Kantor 3D, Chat grup, dan Skill & plugin. Baris ikon di kanan isinya alat-alat kecil, dan daftar di kiri berubah mengikuti halaman yang dibuka. Tekan Ctrl+K (⌘K di macOS) di mana saja buat membuka palet perintah dan lompat ke akun atau aksi dengan mengetik.",
      ],
      zh: [
        "点击右上角的添加账号，在打开的窗口里登录 Muse，或者在同一个对话框里粘贴 Cookie 导入已有会话。每个账号都有独立会话，账号之间不会共享 Cookie 或登录状态。",
        "顶部中间的标签用来切换页面：Dashboard、工作台（账号列表）、团队聊天、任务、3D 办公室、群聊、技能插件。右侧的图标行是小工具，左侧列表会随当前页面变化。在任何地方按 Ctrl+K（macOS 上是 ⌘K）可以打开命令面板，输入文字就能跳到某个账号或操作。",
      ],
    },
  },
  {
    id: "dashboard",
    title: { en: "Dashboard", id: "Dashboard", zh: "Dashboard" },
    summary: {
      en: "All accounts at a glance: quota, status, and quick open.",
      id: "Semua akun sekilas: kuota, status, dan buka cepat.",
      zh: "一眼看清所有账号：额度、状态和快速打开。",
    },
    body: {
      en: [
        "Dashboard shows one card per account with its plan, how much quota is used, when the limit resets, and whether the account is signed in, prewarmed in the background, or waiting for your confirmation. It is the fastest way to see which account still has room before you start a long job.",
        "Open account jumps straight into that account's Muse page. View usage opens the account so you can check its usage in Muse itself. The same page is also reachable from the Dashboard item at the top of the account sidebar.",
      ],
      id: [
        "Dashboard menampilkan satu card per akun: paketnya, kuota yang sudah terpakai, kapan batasnya reset, dan apakah akun sedang masuk, disiapkan di latar belakang, atau lagi nunggu konfirmasi kamu. Ini cara tercepat buat lihat akun mana yang masih longgar sebelum mulai kerjaan panjang.",
        "Open account langsung masuk ke halaman Muse akun itu. View usage membuka akunnya supaya kamu bisa cek pemakaian di Muse langsung. Halaman ini juga bisa dibuka dari menu Dashboard di bagian atas sidebar akun.",
      ],
      zh: [
        "Dashboard 为每个账号显示一张卡片：套餐、已用额度、限额重置时间，以及账号是已登录、后台预热中，还是在等你确认。开始长任务前，这里最快能看出哪个账号还有余量。",
        "Open account 直接进入该账号的 Muse 页面，View usage 打开账号以便在 Muse 里查看用量。账号侧边栏顶部的 Dashboard 入口也能打开同一页。",
      ],
    },
  },
  {
    id: "accounts",
    title: { en: "Accounts and the workspace", id: "Akun dan ruang kerja", zh: "账号与工作台" },
    summary: {
      en: "Account cards, quota, pinning, tags, proxy, and switching.",
      id: "Card akun, kuota, pin, tag, proxy, dan ganti akun.",
      zh: "账号卡片、额度、置顶、标签、代理与切换。",
    },
    body: {
      en: [
        "The Workspace page is where you actually talk to Muse. The active account's card is expanded with quota bars, expiry, and actions; the other accounts stay as compact cards showing plan usage and expiry. Click a card to switch. Hovering a compact card reveals quick actions: open in Split View, pin, configure, and delete. You can also drag cards to reorder them, filter with the search box, and filter by tag chips when tags exist.",
        "Configure opens the account dialog: name, email, note, tags, a dedicated proxy, timezone, cookie import, and the per-account auto-approve mode. The expanded card also lets you copy cookies in Netscape format, open Meta Account Center to identify the email, or clear the container and sign in again. The dot on the avatar shows status, and a pulsing amber state means that account is waiting for a confirmation or approval card.",
        "Above the Muse page, the sub-bar has back/forward/home, Fullest account (switch to the account with the most quota left), Continue chat (carry the current conversation context to that fuller account), Spaces, Export (save the current chat as Markdown), and a quota refresh. Under it, the prompt bar inserts quick prompts and skills into the composer; click inserts, Shift+click sends right away.",
      ],
      id: [
        "Halaman Ruang kerja adalah tempat kamu benar-benar ngobrol dengan Muse. Card akun aktif terbuka lebar dengan bar kuota, masa berlaku, dan tombol aksi; akun lain tampil ringkas dengan pemakaian paket dan masa berlakunya. Klik card buat ganti akun. Arahkan cursor ke card ringkas buat memunculkan aksi cepat: buka di Split View, pin, konfigurasi, dan hapus. Card juga bisa diseret buat mengubah urutan, disaring lewat kotak pencarian, dan disaring per tag kalau ada tag.",
        "Configure membuka dialog akun: nama, email, catatan, tag, proxy khusus, zona waktu, impor cookie, dan mode auto-approve per akun. Card yang terbuka juga bisa menyalin cookie format Netscape, membuka Meta Account Center buat memastikan email, atau membersihkan container dan masuk lagi. Titik di avatar menunjukkan status, dan warna kuning berdenyut artinya akun itu lagi nunggu kartu konfirmasi atau persetujuan.",
        "Di atas halaman Muse ada sub-bar: kembali/maju/beranda, Fullest account (pindah ke akun dengan kuota terbanyak), Continue chat (bawa konteks chat sekarang ke akun yang lebih longgar itu), Spaces, Export (simpan chat sekarang sebagai Markdown), dan refresh kuota. Di bawahnya, prompt bar menyisipkan prompt cepat dan skill ke kotak pesan; klik buat menyisipkan, Shift+klik buat langsung mengirim.",
      ],
      zh: [
        "工作台是你真正和 Muse 对话的页面。当前账号的卡片会展开，显示额度条、有效期和操作按钮；其他账号是紧凑卡片，显示套餐用量和有效期。点击卡片即可切换。把鼠标停在紧凑卡片上会出现快捷操作：分屏打开、置顶、配置、删除。卡片可以拖动排序，也可以用搜索框和标签筛选。",
        "Configure 打开账号对话框：名称、邮箱、备注、标签、专用代理、时区、Cookie 导入，以及该账号的自动批准模式。展开的卡片还能复制 Netscape 格式 Cookie、打开 Meta 账号中心确认邮箱，或清空容器重新登录。头像上的圆点表示状态，琥珀色闪烁表示该账号正在等待确认或批准卡片。",
        "Muse 页面上方的子栏有后退/前进/主页、Fullest account（切到额度最充裕的账号）、Continue chat（把当前对话上下文带到那个账号继续）、Spaces、Export（把当前聊天导出为 Markdown）和额度刷新。下方是提示词栏，可以把常用指令和 Skill 插入输入框；单击插入，Shift+单击直接发送。",
      ],
    },
  },
  {
    id: "split-mini",
    title: { en: "Split View and Mini window", id: "Split View dan jendela mini", zh: "分屏与迷你窗口" },
    summary: {
      en: "Two accounts side by side, or a small companion window.",
      id: "Dua akun berdampingan, atau jendela pendamping kecil.",
      zh: "两个账号并排显示，或一个小巧的伴侣窗口。",
    },
    body: {
      en: [
        "Split View puts two Muse accounts side by side so you can compare answers or work in parallel. Open it from the columns icon in the top bar, from a compact card's hover actions, or with Ctrl+Shift+\\ (⌘⇧\\ on macOS). Drag the divider to change the ratio, double-click it to reset to 50/50, swap the two sides, or pick a different right-hand account from the selector. The prompt bar can send prompts and skills to the left pane only or to both panes at once.",
        "The Mini window shrinks the app to a small companion strip with account chips, handy while you work in another app. Toggle it with the mini-window icon or Ctrl+M (⌘M on macOS), and use the same shortcut or the expand icon to restore the full window. Split View is not available while Mini mode is on.",
      ],
      id: [
        "Split View menaruh dua akun Muse berdampingan buat membandingkan jawaban atau kerja paralel. Buka dari ikon kolom di bar atas, dari aksi hover card ringkas, atau dengan Ctrl+Shift+\\ (⌘⇧\\ di macOS). Seret pembatasnya buat mengubah rasio, klik dua kali buat kembali 50/50, tukar kedua sisi, atau pilih akun kanan lain dari pemilihnya. Prompt bar bisa mengirim prompt dan skill ke panel kiri saja atau ke kedua panel sekaligus.",
        "Jendela mini mengecilkan aplikasi jadi strip pendamping kecil berisi chip akun, enak dipakai sambil kerja di aplikasi lain. Buka/tutup dengan ikon jendela mini atau Ctrl+M (⌘M di macOS), dan pakai shortcut yang sama atau ikon expand buat mengembalikan jendela penuh. Split View tidak bisa dipakai selama mode mini aktif.",
      ],
      zh: [
        "分屏把两个 Muse 账号并排显示，方便对比回答或并行工作。可以从顶部栏的双栏图标、紧凑卡片的悬停操作，或 Ctrl+Shift+\\（macOS 上 ⌘⇧\\）打开。拖动分隔线调整比例，双击恢复 50/50，也可以交换左右或更换右侧账号。提示词栏可以只发到左屏，或同时发到两边。",
        "迷你窗口把应用缩小成一条带账号小标签的伴侣条，适合一边用其他应用一边切换。用迷你窗口图标或 Ctrl+M（macOS 上 ⌘M）开关，再按一次或点展开图标恢复完整窗口。迷你模式下不能使用分屏。",
      ],
    },
  },
  {
    id: "team-chat",
    title: { en: "Team chat", id: "Chat tim", zh: "团队聊天" },
    summary: {
      en: "One room where you coordinate several agents through an orchestrator.",
      id: "Satu ruang buat mengoordinasikan beberapa agent lewat orkestrator.",
      zh: "在一个房间里，通过协调者调度多个 Agent。",
    },
    body: {
      en: [
        "A team is a persistent room. Create one from Team chat, add Muse accounts and/or external agents, give members a role, color, and profile photo if you like, and choose one Muse account as the orchestrator. The team list on the left shows member count, who the orchestrator is, message count, and how many tasks are still open.",
        "A message without a mention goes to the orchestrator. Type @ to mention a specific member and give them the turn directly; the orchestrator can also brief teammates by mentioning them, then report back to you. Each member keeps their own bubble color, name, and role so you can follow who said what. You can reply to a message, react to it, copy it, and delete your own messages from the message actions.",
        "Attachments work three ways: the paperclip button, dragging files into the composer, or pasting them. They are stored locally with the team history and sent to the member who gets the turn. Enter sends, Shift+Enter starts a new line. Manage team lets you rename the team, change members, and change the orchestrator at any time.",
      ],
      id: [
        "Tim adalah ruang yang menetap. Buat dari Chat tim, tambahkan akun Muse dan/atau agent eksternal, beri anggota peran, warna, dan foto profil kalau mau, lalu pilih satu akun Muse sebagai orkestrator. Daftar tim di kiri menunjukkan jumlah anggota, siapa orkestratornya, jumlah pesan, dan berapa tugas yang masih terbuka.",
        "Pesan tanpa mention masuk ke orkestrator. Ketik @ buat menyebut anggota tertentu dan memberi giliran langsung ke dia; orkestrator juga bisa memberi brief ke anggota lain dengan menyebut mereka, lalu melapor balik ke kamu. Tiap anggota punya warna bubble, nama, dan peran sendiri biar gampang mengikuti siapa bilang apa. Pesan bisa dibalas, diberi reaksi, disalin, dan pesanmu sendiri bisa dihapus dari aksi pesan.",
        "Lampiran bisa tiga cara: tombol klip, menyeret file ke kotak pesan, atau paste langsung. Lampiran disimpan lokal bersama riwayat tim dan dikirim ke anggota yang mendapat giliran. Enter buat mengirim, Shift+Enter buat baris baru. Kelola tim buat mengganti nama tim, mengubah anggota, dan mengganti orkestrator kapan saja.",
      ],
      zh: [
        "团队是一个长期存在的房间。在团队聊天里创建，加入 Muse 账号和/或外部 Agent，可以给成员设置角色、颜色和头像，并选择一个 Muse 账号作为协调者。左侧团队列表显示成员数、协调者是谁、消息数和未完成任务数。",
        "没有提及任何人的消息会交给协调者。输入 @ 可以提及指定成员，把发言机会直接给他；协调者也可以通过提及队友来分派工作，再向你汇报。每个成员有自己的气泡颜色、名字和角色，方便跟上谁说了什么。消息可以回复、加反应、复制，你自己的消息可以从消息操作里删除。",
        "附件有三种方式：回形针按钮、把文件拖进输入框，或直接粘贴。附件会和团队记录一起保存在本地，并发送给获得发言机会的成员。Enter 发送，Shift+Enter 换行。管理团队可以随时改名、增减成员和更换协调者。",
      ],
    },
  },
  {
    id: "team-vs-group",
    title: {
      en: "Team chat vs Group Chat: what is the difference?",
      id: "Chat tim vs Chat grup: bedanya apa?",
      zh: "团队聊天和群聊有什么区别？",
    },
    summary: {
      en: "Team chat coordinates ongoing work; Group Chat runs one round across members.",
      id: "Chat tim mengoordinasikan kerja yang berjalan; Chat grup menjalankan satu ronde ke semua anggota.",
      zh: "团队聊天协调持续的工作；群聊是让成员跑一轮讨论。",
    },
    body: {
      en: [
        "They look similar but they are built for different jobs. Team chat is a room with a chain of command: one orchestrator reads everything, decides who does what, briefs members by mentioning them, keeps the task board updated, and reports back to you. It fits ongoing work where tasks, history, and responsibility matter, like running a small team over days.",
        "Group Chat has no orchestrator. You send one prompt and the members answer according to the collaboration mode you picked: everyone in parallel, one after another in a review flow, or handing off to each other in A2A mode. It fits comparing answers, getting a second opinion, or letting agents critique and build on each other's reply in a single round.",
        "Rule of thumb: if you want someone in charge who keeps working and tracks tasks, use Team chat. If you want several answers to the same question right now, use Group Chat. Both can include Muse accounts and external agents, and both keep their history locally.",
      ],
      id: [
        "Kelihatannya mirip, tapi tugasnya beda. Chat tim adalah ruang dengan rantai komando: satu orkestrator membaca semuanya, memutuskan siapa mengerjakan apa, memberi brief ke anggota dengan menyebut mereka, menjaga papan tugas tetap rapi, dan melapor balik ke kamu. Cocok buat kerja yang berjalan terus, yang tugas, riwayat, dan tanggung jawabnya penting, seperti menjalankan tim kecil berhari-hari.",
        "Chat grup tidak punya orkestrator. Kamu mengirim satu prompt dan anggota menjawab sesuai mode kolaborasi yang dipilih: semua paralel, bergantian dalam alur review, atau serah terima satu sama lain di mode A2A. Cocok buat membandingkan jawaban, minta pendapat kedua, atau membiarkan agent saling mengkritik dan menyambung jawaban dalam satu ronde.",
        "Patokannya gampang: kalau kamu mau ada yang memegang kendali, terus bekerja, dan melacak tugas, pakai Chat tim. Kalau kamu mau beberapa jawaban untuk pertanyaan yang sama sekarang juga, pakai Chat grup. Keduanya bisa berisi akun Muse dan agent eksternal, dan riwayatnya sama-sama disimpan lokal.",
      ],
      zh: [
        "两者看起来像，但用途不同。团队聊天是有指挥链的房间：一个协调者阅读全部内容，决定谁做什么，通过提及成员来分派，更新任务板，再向你汇报。它适合持续进行的工作，比如带一个小团队干好几天，任务、历史和责任都很重要。",
        "群聊没有协调者。你发一个提示，成员按你选的协作模式回答：全部并行、按评审流程依次回答，或在 A2A 模式里互相交接。它适合对比答案、听第二意见，或让 Agent 在一轮里互相点评和接续。",
        "简单判断：想要有人负责、持续推进并跟踪任务，用团队聊天；想要现在就拿到同一个问题的多个答案，用群聊。两者都可以包含 Muse 账号和外部 Agent，记录都保存在本地。",
      ],
    },
    bullets: {
      en: [
        "Team chat: orchestrator in charge, @mention gives the turn, task board, attachments, replies and reactions, best for ongoing coordination.",
        "Group Chat: no orchestrator, one prompt to many members, Parallel / Review flow / A2A handoff modes, shared knowledge and skills, best for one-round comparisons.",
      ],
      id: [
        "Chat tim: orkestrator yang memegang kendali, @mention memberi giliran, ada papan tugas, lampiran, balas dan reaksi, paling cocok buat koordinasi yang berjalan terus.",
        "Chat grup: tanpa orkestrator, satu prompt ke banyak anggota, mode Paralel / Alur review / Serah terima A2A, ada pengetahuan dan skill bersama, paling cocok buat perbandingan satu ronde.",
      ],
      zh: [
        "团队聊天：协调者负责，@提及决定谁发言，有任务板、附件、回复和反应，适合持续协调。",
        "群聊：没有协调者，一个提示发给多个成员，有并行 / 评审流程 / A2A 交接模式和共享知识与技能，适合一轮对比。",
      ],
    },
  },
  {
    id: "tasks",
    title: { en: "Tasks board", id: "Papan tugas", zh: "任务板" },
    summary: {
      en: "The team's work in columns, from backlog to done.",
      id: "Kerjaan tim dalam kolom, dari antrean sampai selesai.",
      zh: "团队工作按列排布，从待办到已完成。",
    },
    body: {
      en: [
        "Tasks belong to the selected team. The board has five columns: Backlog, In progress, Waiting for you, In review, and Done, plus cancelled tasks listed below. Each card shows priority (High, Normal, Low), the owner, and a short description. The orchestrator normally creates tasks and moves them as work progresses; manual editing is there as a fallback, not the main path.",
        "Open Details on a card to read the full description and history, change status, or answer a task that is waiting for you. New task and Edit let you fix things by hand when the orchestrator got something wrong. Only a task's owner or the orchestrator should change it during normal team work, so the board stays trustworthy.",
        "Do not confuse this board with the calendar icon in the top bar: that opens the Scheduled Tasks Board, which scans your warm Muse accounts for scheduled or recurring tasks inside Muse itself. Team tasks live in this app; scheduled tasks live in Muse.",
      ],
      id: [
        "Tugas milik tim yang sedang dipilih. Papannya punya lima kolom: Antrean, Jalan, Nunggu kamu, Diperiksa, dan Selesai, plus tugas batal di bawahnya. Tiap card menunjukkan prioritas (Tinggi, Normal, Rendah), pemiliknya, dan deskripsi singkat. Biasanya orkestrator yang membuat dan memindahkan tugas seiring kerja berjalan; ubah manual itu cadangan, bukan jalur utama.",
        "Buka Detail di card buat membaca deskripsi dan riwayat lengkap, mengganti status, atau menjawab tugas yang lagi nunggu kamu. Tugas baru dan Edit buat membetulkan manual kalau orkestrator keliru. Selama kerja tim normal, yang mengubah tugas sebaiknya pemiliknya atau orkestrator, biar papannya tetap bisa dipercaya.",
        "Jangan tertukar dengan ikon kalender di bar atas: itu membuka Papan tugas terjadwal, yang memindai akun Muse aktifmu untuk tugas terjadwal atau berulang di dalam Muse sendiri. Tugas tim hidup di aplikasi ini; tugas terjadwal hidup di Muse.",
      ],
      zh: [
        "任务属于当前选中的团队。任务板有五列：待办、进行中、等待你、待检查、已完成，取消的任务列在下方。每张卡片显示优先级（高、普通、低）、负责人和简短描述。通常由协调者创建和移动任务，手动编辑只是备用。",
        "打开卡片的详情可以看完整描述和历史、更改状态，或回复正在等待你的任务。新建任务和编辑可以在协调者出错时手动修正。正常团队工作中，任务应由负责人或协调者更改，任务板才可信。",
        "不要和顶部栏的日历图标混淆：那打开的是定时任务看板，扫描已预热的 Muse 账号里 Muse 自带的定时/周期任务。团队任务在本应用里，定时任务在 Muse 里。",
      ],
    },
  },
  {
    id: "office",
    title: { en: "3D Office", id: "Kantor 3D", zh: "3D 办公室" },
    summary: {
      en: "See your team as people in a small 3D office.",
      id: "Lihat timmu sebagai orang-orang di kantor 3D kecil.",
      zh: "在小小的 3D 办公室里看到你的团队。",
    },
    body: {
      en: [
        "The 3D Office shows the selected team's members at their desks. Status tells you who is idle, working, needs attention, or not signed in, and each member shows their active task when they have one. It is a visual overview of the same team data, not a separate system.",
        "Click a member to open their panel: you can read recent messages and send a private message to that member's workspace without posting in the team room. Free look lets you move the camera around. If no team exists yet, create one in Team chat first and the office will populate itself.",
      ],
      id: [
        "Kantor 3D menampilkan anggota tim terpilih di meja mereka. Status menunjukkan siapa yang santai, lagi bekerja, butuh perhatian, atau belum masuk, dan tiap anggota menampilkan tugas aktifnya kalau ada. Ini gambaran visual dari data tim yang sama, bukan sistem terpisah.",
        "Klik anggota buat membuka panelnya: kamu bisa membaca pesan terakhir dan mengirim pesan pribadi ke workspace anggota itu tanpa posting di ruang tim. Lihat bebas buat menggerakkan kamera. Kalau belum ada tim, buat dulu di Chat tim dan kantornya akan terisi sendiri.",
      ],
      zh: [
        "3D 办公室把选中团队的成员显示在各自的工位上。状态能看出谁空闲、谁在工作、谁需要关注、谁未登录，有进行中任务的成员还会显示任务。它是同一份团队数据的可视化，不是另一套系统。",
        "点击成员打开他的面板：可以看最近消息，也可以给他发私聊消息到他的工作区，不用发到团队房间。自由视角可以移动相机。还没有团队的话，先在团队聊天里创建一个，办公室会自动填满。",
      ],
    },
  },
  {
    id: "group-chat",
    title: { en: "Group Chat", id: "Chat grup", zh: "群聊" },
    summary: {
      en: "One prompt, several members, three collaboration modes.",
      id: "Satu prompt, beberapa anggota, tiga mode kolaborasi.",
      zh: "一个提示、多个成员、三种协作模式。",
    },
    body: {
      en: [
        "Create a group chat, add Muse accounts and/or external agents, and send one prompt to the members you select. Parallel mode asks everyone at once and shows the answers side by side. Review flow sends members one after another so later members can critique earlier answers. A2A handoff lets members pass the work along a chain, with a hop limit you choose so it cannot loop forever.",
        "Knowledge & skills attaches shared skills and context to the group. Save context on a message, or Save this round, keeps the useful parts for later rounds; New topic starts fresh without deleting the group. Isolate main memory adds a notice to group prompts so group discussion does not pollute each account's main chat memory. Failed replies can be retried from the message itself.",
      ],
      id: [
        "Buat chat grup, tambahkan akun Muse dan/atau agent eksternal, lalu kirim satu prompt ke anggota yang dipilih. Mode Paralel bertanya ke semua sekaligus dan menampilkan jawaban berdampingan. Alur review mengirim anggota bergantian supaya anggota berikutnya bisa mengkritik jawaban sebelumnya. Serah terima A2A membiarkan anggota meneruskan kerjaan berantai, dengan batas hop yang kamu pilih biar tidak muter selamanya.",
        "Knowledge & skills memasang skill dan konteks bersama ke grup. Save context di pesan, atau Save this round, menyimpan bagian yang berguna buat ronde berikutnya; New topic mulai segar tanpa menghapus grup. Pisahkan memori utama menambah catatan ke prompt grup agar diskusi grup tidak mengganggu memori chat utama tiap akun. Balasan yang gagal bisa dicoba lagi dari pesannya langsung.",
      ],
      zh: [
        "创建群聊，加入 Muse 账号和/或外部 Agent，把一个提示发给选中的成员。并行模式同时问所有人，答案并排显示。评审流程依次发送，后面的成员可以点评前面的回答。A2A 交接让成员接力传递工作，你可以设置跳数上限，避免无限循环。",
        "Knowledge & skills 给群聊附加共享技能和上下文。对消息用 Save context，或 Save this round，可以把有用的部分留给后续轮次；New topic 不删群就重新开始。隔离主聊记忆会给群聊提示加声明，避免群聊讨论污染各账号的主聊记忆。失败的回复可以直接在消息上重试。",
      ],
    },
  },
  {
    id: "skills-plugins",
    title: { en: "Skills & Plugins", id: "Skill & plugin", zh: "技能与插件" },
    summary: {
      en: "Reusable skills, plugin manifests, and importing your own.",
      id: "Skill yang bisa dipakai ulang, manifest plugin, dan impor punyamu.",
      zh: "可复用的 Skill、插件清单，以及导入你自己的。",
    },
    body: {
      en: [
        "The Skills Library holds reusable instructions you can trigger in Muse by typing /slug in the composer. Create a custom skill, import a SKILL.md file, or scan a local folder; the app watches the skills directory shown on the page. Enable or disable skills per the toggles, and search when the list grows.",
        "Plugins are installed from a JSON manifest, either pasted or imported from a file, and configured from their own dialog. Only install manifests you trust: a plugin describes prompts and behavior that will run inside your accounts. The sidebar counts show how many skills and plugins are currently enabled.",
      ],
      id: [
        "Skill Library berisi instruksi yang bisa dipakai ulang dan dipanggil di Muse dengan mengetik /slug di kotak pesan. Buat skill kustom, impor file SKILL.md, atau pindai folder lokal; aplikasi memantau direktori skill yang ditampilkan di halaman. Aktif/nonaktifkan skill lewat toggle-nya, dan pakai pencarian kalau daftarnya panjang.",
        "Plugin dipasang dari manifest JSON, ditempel atau diimpor dari file, dan dikonfigurasi dari dialognya sendiri. Pasang hanya manifest yang kamu percaya: plugin menjelaskan prompt dan perilaku yang akan berjalan di akunmu. Angka di sidebar menunjukkan berapa skill dan plugin yang sedang aktif.",
      ],
      zh: [
        "技能库存放可复用的指令，在 Muse 输入框输入 /slug 即可调用。可以新建自定义 Skill、导入 SKILL.md 文件，或扫描本地文件夹；应用会监视页面上显示的技能目录。用开关启用或停用，列表长了就用搜索。",
        "插件通过 JSON 清单安装，可以粘贴或从文件导入，并在自己的对话框里配置。只安装你信任的清单：插件描述的提示和行为会在你的账号里运行。侧边栏数字显示当前启用的技能和插件数量。",
      ],
    },
  },
  {
    id: "skill-sync",
    title: { en: "Skill & MCP Sync", id: "Sinkron Skill & MCP", zh: "技能与 MCP 同步" },
    summary: {
      en: "Audit one account's skills and connectors, then copy them to others.",
      id: "Periksa skill dan connector satu akun, lalu salin ke akun lain.",
      zh: "盘点一个账号的技能和连接器，再同步到其他账号。",
    },
    body: {
      en: [
        "The sync hub inventories the custom Skills and MCP/Connectors installed in the active Muse account. Step 1 sends an audit prompt to that account; when Muse replies, step 2 reads the reply into the shared library. If reading fails, paste the JSON reply manually instead. The audit never reads secrets or tokens, only names and descriptions of capabilities.",
        "Pick a target account and batch-sync the capabilities it is missing. Items already present are marked as synced so you do not duplicate them. Remove entries from the shared library when they are outdated; removing here does not uninstall anything from the accounts themselves.",
      ],
      id: [
        "Hub sinkron memeriksa Skill kustom dan MCP/Connector yang terpasang di akun Muse aktif. Langkah 1 mengirim prompt audit ke akun itu; setelah Muse membalas, langkah 2 membaca balasannya ke perpustakaan bersama. Kalau gagal dibaca, tempel balasan JSON-nya manual. Audit ini tidak pernah membaca kunci atau token, hanya nama dan deskripsi kemampuannya.",
        "Pilih akun tujuan lalu sinkronkan sekaligus kemampuan yang belum dia punya. Item yang sudah ada ditandai tersinkron biar tidak dobel. Hapus entri dari perpustakaan bersama kalau sudah usang; menghapus di sini tidak mencopot apa pun dari akunnya sendiri.",
      ],
      zh: [
        "同步中心盘点当前 Muse 账号已安装的自定义 Skill 与 MCP/Connector。第一步给该账号发盘点指令；Muse 回复后，第二步把回复读入共享库。读取失败时可以手动粘贴 JSON 回复。盘点绝不读取密钥或令牌，只记录能力名称和描述。",
        "选择目标账号，把它缺少的能力一键批量同步。已有的条目会标记为已同步，避免重复。过时的条目可以从共享库移除；在这里移除不会卸载账号里的任何东西。",
      ],
    },
  },
  {
    id: "external-agents",
    title: { en: "External agents (API / CLI)", id: "Agent eksternal (API / CLI)", zh: "外部 Agent（API / CLI）" },
    summary: {
      en: "Bring non-Muse agents into teams and group chats.",
      id: "Bawa agent non-Muse masuk ke tim dan chat grup.",
      zh: "把非 Muse 的 Agent 带进团队和群聊。",
    },
    body: {
      en: [
        "External agents are members that are not Muse accounts: API endpoints or local CLI tools you configure yourself. Manage them from the API/CLI button in the Group Chat sidebar, then add them to a team or group chat like any other member. They get turns, mentions, and prompts the same way Muse accounts do.",
        "Treat their credentials like passwords. They are stored locally with the app data, and anything you send to an external agent leaves this app for that provider or tool, so only add endpoints you trust with the content you plan to share.",
      ],
      id: [
        "Agent eksternal adalah anggota yang bukan akun Muse: endpoint API atau alat CLI lokal yang kamu konfigurasi sendiri. Kelola dari tombol API/CLI di sidebar Chat grup, lalu tambahkan ke tim atau chat grup seperti anggota lain. Mereka dapat giliran, mention, dan prompt sama seperti akun Muse.",
        "Perlakukan kredensial mereka seperti kata sandi. Kredensial disimpan lokal bersama data aplikasi, dan apa pun yang kamu kirim ke agent eksternal keluar dari aplikasi ini ke provider atau alat itu, jadi tambahkan hanya endpoint yang kamu percaya dengan isi yang akan dibagikan.",
      ],
      zh: [
        "外部 Agent 不是 Muse 账号，而是你自己配置的 API 接口或本地 CLI 工具。在群聊侧边栏的 API/CLI 按钮里管理，然后像其他成员一样加入团队或群聊。他们获得发言机会、提及和提示的方式与 Muse 账号相同。",
        "把他们的凭据当密码对待。凭据随应用数据保存在本地，而你发给外部 Agent 的任何内容都会离开本应用、到达那个服务或工具，所以只添加你信任其处理所分享内容的接口。",
      ],
    },
  },
  {
    id: "sync-backup",
    title: { en: "Backup & sync", id: "Cadangan & sinkronisasi", zh: "备份与同步" },
    summary: {
      en: "Encrypted backup file, WebDAV sync, and legacy migration.",
      id: "File cadangan terenkripsi, sinkron WebDAV, dan migrasi lama.",
      zh: "加密备份文件、WebDAV 同步与旧版迁移。",
    },
    body: {
      en: [
        "The Sync page (cloud icon) exports an encrypted .musebackup file protected by a passphrase you set. Account cookies, proxy settings, group chat history, and skills/plugins are encrypted with AES-256-GCM before they leave the app. Keep the passphrase somewhere safe: without it the backup cannot be opened, by design.",
        "WebDAV sync uploads the same encrypted package to your own WebDAV server so another machine can pull it down. The plain cookies JSON export is different: it is not encrypted, so treat that file like a password and delete it when you are done. There is also a migration path for backups from the legacy Chrome extension.",
      ],
      id: [
        "Halaman Sinkronisasi (ikon awan) mengekspor file .musebackup terenkripsi yang dilindungi passphrase buatanmu. Cookie akun, pengaturan proxy, riwayat chat grup, dan skill/plugin dienkripsi AES-256-GCM sebelum keluar dari aplikasi. Simpan passphrase-nya di tempat aman: tanpa itu cadangan tidak bisa dibuka, memang begitu desainnya.",
        "Sinkron WebDAV mengunggah paket terenkripsi yang sama ke server WebDAV milikmu sendiri supaya mesin lain bisa menariknya. Ekspor cookie JSON polos itu beda: tidak terenkripsi, jadi perlakukan file itu seperti kata sandi dan hapus setelah selesai. Ada juga jalur migrasi buat cadangan dari ekstensi Chrome lama.",
      ],
      zh: [
        "同步页面（云图标）导出受你设置的口令保护的加密 .musebackup 文件。账号 Cookie、代理设置、群聊记录和技能/插件在离开应用前用 AES-256-GCM 加密。把口令放在安全的地方：没有它备份就打不开，这是设计如此。",
        "WebDAV 同步把同样的加密包上传到你自己的 WebDAV 服务器，另一台机器可以拉下来。纯 Cookie JSON 导出不同：它没有加密，把那个文件当密码对待，用完就删。还有从旧版 Chrome 扩展备份迁移的路径。",
      ],
    },
  },
  {
    id: "phone-link",
    title: { en: "Phone Link (Muse Relay)", id: "Phone Link (Muse Relay)", zh: "手机互联（Muse Relay）" },
    summary: {
      en: "Reach your accounts from your phone by scanning a QR code.",
      id: "Jangkau akunmu dari HP dengan memindai kode QR.",
      zh: "扫码用手机访问你的账号。",
    },
    body: {
      en: [
        "The phone icon opens Phone Link. When the relay is running, scan the QR code with your phone to pair it and reach your Muse accounts from the mobile web app. A green dot on the icon means the relay is currently running.",
        "The dialog also holds the relay settings and diagnostics. If pairing fails, run the diagnostics there first and read what it reports before changing anything; the troubleshooting section in the dialog can take pasted terminal output and point at the likely cause.",
      ],
      id: [
        "Ikon HP membuka Phone Link. Saat relay berjalan, pindai kode QR dengan HP buat memasangkannya dan menjangkau akun Muse dari aplikasi web mobile. Titik hijau di ikon artinya relay sedang berjalan.",
        "Dialognya juga berisi pengaturan relay dan diagnostik. Kalau pemasangan gagal, jalankan diagnostik di sana dulu dan baca laporannya sebelum mengubah apa pun; bagian pemecahan masalah di dialog bisa menerima tempelan output terminal dan menunjuk penyebab yang paling mungkin.",
      ],
      zh: [
        "手机图标打开手机互联。Relay 运行时，用手机扫二维码配对，就能在移动网页应用里访问你的 Muse 账号。图标上的绿点表示 Relay 正在运行。",
        "对话框里还有 Relay 设置和诊断。配对失败时，先在那里运行诊断并读报告，再改任何东西；对话框里的故障排查区可以粘贴终端输出，指出最可能的原因。",
      ],
    },
  },
  {
    id: "toolbar",
    title: { en: "Top bar icons and collapsing the toolbar", id: "Ikon bar atas dan melipat toolbar", zh: "顶部栏图标与折叠工具栏" },
    summary: {
      en: "What each icon does, and how to hide the row for a cleaner window.",
      id: "Fungsi tiap ikon, dan cara menyembunyikan barisnya biar jendela lebih bersih.",
      zh: "每个图标的作用，以及如何收起这一行让窗口更干净。",
    },
    body: {
      en: [
        "From left to right, the icon row holds: Split View (two accounts side by side, shown when you have more than one account), Scheduled Tasks Board, Mini window, Lock now (only when a privacy PIN is set), Phone Link, Help, Backup & sync, Settings, and the light/dark theme switch. The button after the divider is the main action for the current page, like Add Account or New team, and update notices appear as a pill before the icons.",
        "The chevron at the start of the row collapses the whole icon row so the top bar stays clean. Click it again to bring the icons back. The choice is remembered on this device, the toggle itself always stays visible, and an update pill or the main action button never disappears. If the page you are on lives inside the collapsed row, a small dot on the chevron reminds you where you are.",
      ],
      id: [
        "Dari kiri ke kanan, baris ikon berisi: Split View (dua akun berdampingan, tampil kalau akunmu lebih dari satu), Papan tugas terjadwal, Jendela mini, Kunci sekarang (hanya kalau PIN privasi diatur), Phone Link, Bantuan, Cadangan & sinkronisasi, Pengaturan, dan saklar tema terang/gelap. Tombol sesudah pembatas adalah aksi utama halaman sekarang, seperti Tambah akun atau Tim baru, dan pemberitahuan pembaruan muncul sebagai pill sebelum ikon-ikon itu.",
        "Chevron di awal baris melipat seluruh baris ikon biar bar atas tetap bersih. Klik lagi buat memunculkan ikonnya kembali. Pilihan ini diingat di perangkat ini, tombol lipatnya sendiri selalu terlihat, dan pill pembaruan atau tombol aksi utama tidak pernah hilang. Kalau halaman yang sedang dibuka ada di dalam baris yang terlipat, titik kecil di chevron mengingatkan posisimu.",
      ],
      zh: [
        "从左到右，图标行依次是：分屏（两个账号并排，有多个账号时显示）、定时任务看板、迷你窗口、立即锁定（设置了隐私 PIN 时才出现）、手机互联、帮助、备份与同步、设置，以及浅色/深色主题切换。分隔线后的按钮是当前页面的主要操作，比如添加账号或新建团队；更新提醒会以小标签出现在图标之前。",
        "行首的箭头可以把整行图标收起，让顶部栏保持干净。再点一次即可恢复。这个选择会记在本机，折叠按钮本身始终可见，更新标签和主要操作按钮也不会消失。如果你当前所在的页面藏在收起的行里，箭头上的小圆点会提醒你位置。",
      ],
    },
  },
  {
    id: "settings",
    title: { en: "Settings", id: "Pengaturan", zh: "设置" },
    summary: {
      en: "Language, theme, PIN lock, keep-alive, and updates.",
      id: "Bahasa, tema, kunci PIN, keep-alive, dan pembaruan.",
      zh: "语言、主题、PIN 锁、保活与更新。",
    },
    body: {
      en: [
        "Settings (gear icon) covers interface language (English, Indonesian, Simplified Chinese, or follow the system), light/dark theme, an optional accent color taken from the active account's avatar, and the privacy PIN lock. The PIN locks the workspace on this device; it is a screen lock, not encryption of the data on disk.",
        "Keep-alive settings control how many accounts stay prewarmed on the same network, whether background accounts hibernate to save memory and reduce same-IP risk, the silent quota-check interval, background notifications, and minimizing to the tray on close. Free RAM unloads hidden account windows right away without signing anyone out. Auto-approve is deliberately not a global switch here: it is set per account in that account's Configure dialog.",
        "The same page checks for updates, shows the local data directory, and holds advanced Muse site selector overrides for when Muse changes its page layout. Only touch the overrides if a feature that reads the Muse page stops working and you know the new selector.",
      ],
      id: [
        "Pengaturan (ikon gerigi) mencakup bahasa aplikasi (English, Bahasa Indonesia, 简体中文, atau ikuti sistem), tema terang/gelap, warna aksen opsional dari avatar akun aktif, dan kunci PIN privasi. PIN mengunci ruang kerja di perangkat ini; ini kunci layar, bukan enkripsi data di disk.",
        "Pengaturan keep-alive mengatur berapa akun yang disiapkan di jaringan yang sama, apakah akun latar belakang tidur buat menghemat memori dan mengurangi risiko IP yang sama, interval cek kuota diam-diam, notifikasi latar belakang, dan meminimalkan ke tray saat ditutup. Free RAM membongkar jendela akun tersembunyi saat itu juga tanpa mengeluarkan siapa pun. Auto-approve sengaja bukan saklar global di sini: diatur per akun di dialog Configure akun itu.",
        "Halaman yang sama juga memeriksa pembaruan, menunjukkan direktori data lokal, dan berisi override selector situs Muse tingkat lanjut buat saat Muse mengubah tata letak halamannya. Sentuh override itu hanya kalau fitur yang membaca halaman Muse berhenti bekerja dan kamu tahu selector barunya.",
      ],
      zh: [
        "设置（齿轮图标）包括界面语言（English、Bahasa Indonesia、简体中文，或跟随系统）、浅色/深色主题、可选的头像动态强调色，以及隐私 PIN 锁。PIN 锁定本机的工作台；它是屏幕锁，不是磁盘数据加密。",
        "保活设置控制同一网络下预热多少账号、后台账号是否休眠以省内存并降低同 IP 风险、静默额度检查间隔、后台通知，以及关闭时最小化到托盘。Free RAM 立即卸载隐藏的账号窗口，不会让任何账号退出登录。自动批准故意不在这里做全局开关：它在每个账号的 Configure 对话框里单独设置。",
        "同一页还能检查更新、显示本地数据目录，并提供 Muse 站点选择器高级覆盖，用于 Muse 改版时。只有当读取 Muse 页面的功能失效且你知道新选择器时，才去改它。",
      ],
    },
  },
  {
    id: "auto-approve",
    title: { en: "Auto-approve tool permissions", id: "Auto-approve izin tool", zh: "自动批准工具权限" },
    summary: {
      en: "Off, Filtered, or Full, chosen per account. Read this before enabling.",
      id: "Mati, Terfilter, atau Penuh, dipilih per akun. Baca ini sebelum mengaktifkan.",
      zh: "关闭、过滤或完全，按账号选择。启用前请先读完。",
    },
    body: {
      en: [
        "Auto-approve clicks standard one-time Allow/Approve cards in an account for you, so background work does not stall waiting for a click. It is off by default and set per account in Configure; the account card shows the mode badge, and the account stays loaded in the background so the watcher keeps running. Always allow is never clicked in any mode.",
        "Filtered mode approves ordinary tool cards but keeps payment or purchase, sending email or messages to people, pure deletes, password and security changes, and anything ambiguous manual. Full mode approves every standard one-time card, including payment, deletes, and passwords. Full is genuinely risky: only use it on an account and task you fully trust. Recent auto-approvals are listed in Settings, and the setting is local to this device and not included in backups or sync.",
      ],
      id: [
        "Auto-approve mengklik kartu Allow/Approve sekali pakai standar di sebuah akun buat kamu, biar kerja latar belakang tidak berhenti nunggu klik. Bawaannya mati dan diatur per akun di Configure; card akun menampilkan badge modenya, dan akun tetap dimuat di latar belakang supaya pengawasnya terus jalan. Always allow tidak pernah diklik di mode mana pun.",
        "Mode Terfilter menyetujui kartu tool biasa tapi tetap manual untuk pembayaran atau pembelian, mengirim email atau pesan ke orang, hapus murni, perubahan kata sandi dan keamanan, dan apa pun yang ambigu. Mode Penuh menyetujui semua kartu sekali pakai standar, termasuk pembayaran, hapus, dan kata sandi. Mode Penuh benar-benar berisiko: pakai hanya di akun dan tugas yang sepenuhnya kamu percaya. Auto-approve terakhir tercatat di Pengaturan, dan pengaturan ini lokal di perangkat ini, tidak ikut cadangan atau sinkronisasi.",
      ],
      zh: [
        "自动批准会替你点击账号里标准的一次性 Allow/Approve 卡片，让后台工作不用停下来等点击。它默认关闭，在 Configure 里按账号设置；账号卡片会显示模式徽章，账号会保持后台加载以便监视器持续运行。任何模式下都不会点击 Always allow。",
        "过滤模式批准普通工具卡片，但付款或购买、给人发邮件或消息、纯删除、密码与安全变更，以及任何含糊的情况都保留手动。完全模式批准所有标准一次性卡片，包括付款、删除和密码。完全模式真的有风险：只在你完全信任的账号和任务上使用。最近的自动批准记录在设置里，该设置只保存在本机，不包含在备份或同步中。",
      ],
    },
  },
  {
    id: "shortcuts",
    title: { en: "Keyboard shortcuts", id: "Shortcut keyboard", zh: "键盘快捷键" },
    summary: {
      en: "The handful of shortcuts that cover daily use.",
      id: "Segelintir shortcut buat pemakaian harian.",
      zh: "日常使用够用的几个快捷键。",
    },
    body: {
      en: [
        "On Windows and Linux the modifier is Ctrl; on macOS it is ⌘. The command palette is the one to remember: it switches accounts and runs actions from the keyboard, including opening Phone Link, toggling the theme, locking the app, and zooming the Muse page.",
      ],
      id: [
        "Di Windows dan Linux modifier-nya Ctrl; di macOS ⌘. Yang paling perlu diingat adalah palet perintah: dari sana kamu bisa ganti akun dan menjalankan aksi lewat keyboard, termasuk membuka Phone Link, mengganti tema, mengunci aplikasi, dan zoom halaman Muse.",
      ],
      zh: [
        "在 Windows 和 Linux 上修饰键是 Ctrl，macOS 上是 ⌘。最值得记住的是命令面板：用键盘切换账号和执行操作，包括打开手机互联、切换主题、锁定应用和缩放 Muse 页面。",
      ],
    },
    bullets: {
      en: [
        "Ctrl+K / ⌘K: command palette. Esc closes dialogs and menus.",
        "Ctrl+M / ⌘M: Mini window on or off.",
        "Ctrl+\\ / ⌘\\: collapse or expand the sidebar. Add Shift for Split View.",
        "Ctrl+1 to Ctrl+9 (Windows): switch to that account. Ctrl+[ and Ctrl+] move to the previous or next account.",
        "Ctrl+Plus, Ctrl+Minus, Ctrl+0: zoom the active Muse page in, out, or reset.",
        "In Team chat: Enter sends, Shift+Enter is a new line, @ mentions a member.",
      ],
      id: [
        "Ctrl+K / ⌘K: palet perintah. Esc menutup dialog dan menu.",
        "Ctrl+M / ⌘M: jendela mini nyala atau mati.",
        "Ctrl+\\ / ⌘\\: melipat atau membuka sidebar. Tambah Shift buat Split View.",
        "Ctrl+1 sampai Ctrl+9 (Windows): pindah ke akun itu. Ctrl+[ dan Ctrl+] pindah ke akun sebelum atau sesudahnya.",
        "Ctrl+Plus, Ctrl+Minus, Ctrl+0: memperbesar, memperkecil, atau mengatur ulang zoom halaman Muse aktif.",
        "Di Chat tim: Enter mengirim, Shift+Enter baris baru, @ menyebut anggota.",
      ],
      zh: [
        "Ctrl+K / ⌘K：命令面板。Esc 关闭对话框和菜单。",
        "Ctrl+M / ⌘M：开关迷你窗口。",
        "Ctrl+\\ / ⌘\\：折叠或展开侧边栏。加 Shift 是分屏。",
        "Ctrl+1 到 Ctrl+9（Windows）：切换到对应账号。Ctrl+[ 和 Ctrl+] 切换到上一个或下一个账号。",
        "Ctrl+Plus、Ctrl+Minus、Ctrl+0：放大、缩小或重置当前 Muse 页面缩放。",
        "团队聊天里：Enter 发送，Shift+Enter 换行，@ 提及成员。",
      ],
    },
  },
  {
    id: "privacy",
    title: { en: "Privacy and your data", id: "Privasi dan datamu", zh: "隐私与你的数据" },
    summary: {
      en: "What stays local, and what leaves the app when you ask it to.",
      id: "Apa yang tetap lokal, dan apa yang keluar dari aplikasi saat kamu memintanya.",
      zh: "什么留在本地，什么会在你要求时离开应用。",
    },
    body: {
      en: [
        "Accounts, team chat, tasks, and group history are stored locally on this device. Each Muse account keeps its own isolated session, and the app talks to Muse the same way a browser would for that account. Nothing is uploaded anywhere unless you use a feature that does it on purpose: WebDAV sync, Phone Link, an external agent, or exporting a file.",
        "Two things deserve care. The plain cookies JSON export is unencrypted and anyone holding it can use those sessions. And the privacy PIN only locks the screen; it does not encrypt data on disk, so disk encryption and a locked OS account still matter. For moving machines, prefer the encrypted backup with a strong passphrase.",
      ],
      id: [
        "Akun, chat tim, tugas, dan riwayat grup disimpan lokal di perangkat ini. Setiap akun Muse punya sesi sendiri, dan aplikasi berbicara ke Muse seperti browser untuk akun itu. Tidak ada yang diunggah ke mana pun kecuali kamu memakai fitur yang memang melakukannya: sinkron WebDAV, Phone Link, agent eksternal, atau mengekspor file.",
        "Dua hal perlu hati-hati. Ekspor cookie JSON polos tidak terenkripsi dan siapa pun yang memegangnya bisa memakai sesi itu. Dan PIN privasi hanya mengunci layar; dia tidak mengenkripsi data di disk, jadi enkripsi disk dan akun OS yang terkunci tetap penting. Buat pindah mesin, utamakan cadangan terenkripsi dengan passphrase yang kuat.",
      ],
      zh: [
        "账号、团队聊天、任务和群聊记录都保存在本机。每个 Muse 账号有独立会话，应用以浏览器的方式为该账号与 Muse 通信。除非你使用明确会上传的功能——WebDAV 同步、手机互联、外部 Agent 或导出文件——否则什么都不会上传。",
        "两件事要小心。纯 Cookie JSON 导出没有加密，拿到它的人就能使用那些会话。隐私 PIN 只锁屏幕，不加密磁盘数据，所以磁盘加密和锁定的系统账号仍然重要。换机器时优先用强口令的加密备份。",
      ],
    },
  },
  {
    id: "troubleshooting",
    title: { en: "Troubleshooting", id: "Pemecahan masalah", zh: "故障排查" },
    summary: {
      en: "Blank window, stuck confirmations, quota, and updates.",
      id: "Jendela kosong, konfirmasi macet, kuota, dan pembaruan.",
      zh: "窗口空白、确认卡住、额度与更新问题。",
    },
    body: {
      en: [
        "If the window stays blank on Linux, check that WebKitGTK is installed and up to date; Arch and Omarchy users can install the native package, other distributions can use AppImage, deb, or rpm. On Windows the app uses WebView2, and on macOS WKWebView, both provided by the system.",
        "If an account shows an amber awaiting-confirmation state, open that account and answer the card in its Muse page; the banner and the badge on the Workspace pill point at the account that needs you. If quota looks stale, use the refresh button in the sidebar or the Quota button above the Muse page. If an update is offered, the pill in the top bar and the Settings page both lead to the same updater.",
        "If Phone Link pairing fails, open the phone dialog and run its diagnostics before changing settings. If a feature that reads the Muse page stops working after a Muse redesign, the selector overrides in Settings are the escape hatch, but only change them when you know the correct new selector.",
      ],
      id: [
        "Kalau jendela tetap kosong di Linux, cek WebKitGTK sudah terpasang dan mutakhir; pengguna Arch dan Omarchy bisa pasang paket native, distro lain bisa pakai AppImage, deb, atau rpm. Di Windows aplikasi memakai WebView2, dan di macOS WKWebView, keduanya disediakan sistem.",
        "Kalau akun menunjukkan status kuning nunggu konfirmasi, buka akun itu dan jawab kartunya di halaman Muse-nya; banner dan badge di pill Ruang kerja menunjuk akun yang butuh kamu. Kalau kuota terasa basi, pakai tombol refresh di sidebar atau tombol Quota di atas halaman Muse. Kalau ada pembaruan ditawarkan, pill di bar atas dan halaman Pengaturan sama-sama menuju pembaru yang sama.",
        "Kalau pemasangan Phone Link gagal, buka dialog HP dan jalankan diagnostiknya sebelum mengubah pengaturan. Kalau fitur yang membaca halaman Muse berhenti bekerja sesudah Muse berganti tampilan, override selector di Pengaturan adalah jalan keluarnya, tapi ubah hanya kalau kamu tahu selector baru yang benar.",
      ],
      zh: [
        "如果 Linux 上窗口一直空白，检查 WebKitGTK 是否已安装并更新；Arch 和 Omarchy 用户可以装原生包，其他发行版用 AppImage、deb 或 rpm。Windows 上应用使用 WebView2，macOS 上使用 WKWebView，都是系统提供的。",
        "如果账号显示琥珀色的等待确认状态，打开该账号，在它的 Muse 页面里回答卡片；横幅和工作台标签上的徽章会指出需要你的账号。额度看起来过期时，用侧边栏刷新按钮或 Muse 页面上方的 Quota 按钮。有更新时，顶部栏标签和设置页都通向同一个更新器。",
        "手机互联配对失败时，先打开手机对话框运行诊断，再改设置。如果 Muse 改版后读取其页面的功能失效，设置里的选择器覆盖是逃生通道，但只有知道正确的新选择器时才改。",
      ],
    },
  },
];
