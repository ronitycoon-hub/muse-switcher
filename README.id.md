# Muse Switcher

Muse Switcher adalah aplikasi buat memakai beberapa akun Meta Muse tanpa
harus bolak-balik keluar-masuk akun di browser. Setiap akun punya sesi
sendiri, jadi login, cookie, dan datanya tidak tercampur.

Repo ini adalah fork dari
[fallahibagaskara/muse-switcher](https://github.com/fallahibagaskara/muse-switcher),
yang juga merupakan fork dari
[lucaisgrowing/muse-switcher](https://github.com/lucaisgrowing/muse-switcher).
Dua repo sumber itu tetap dicantumkan apa adanya. Lisensinya MIT, lihat
[`LICENSE`](./LICENSE).

[English](./README.md) | **Bahasa Indonesia** | [简体中文](./README.zh-CN.md)

<p align="center">
  <img src="./docs/assets/feature-chat-tim.png" alt="Chat Tim Muse Switcher v2.0.0: mode Room dengan orkestrator, bubble berwarna per anggota, mention, reaksi, dan lampiran file (data demo)" width="100%" />
</p>

## Yang bisa dilakukan

- Memakai banyak akun Muse dalam satu aplikasi, masing-masing terpisah.
- Melihat sisa kuota dan pindah ke akun yang kuotanya paling lega.
- Chat grup lama dengan mode paralel, review, dan serah terima A2A.
- Chat tim lokal dengan satu orkestrator. Kalau pesan tidak menyebut siapa
  pun, orkestrator yang membalas. Kalau ada anggota yang disebut, anggota
  itu yang mendapat giliran.
- Papan tugas lokal dengan status Antrean, Jalan, Nunggu kamu, Diperiksa,
  Selesai, dan Batal. Orkestrator biasanya mengurus papan ini, tapi kamu
  tetap bisa mengubahnya manual.
- Lampiran file di chat tim lewat tombol, seret-tempel, atau paste.
- Skill `SKILL.md`, plugin, Phone Link / Muse Relay, cadangan terenkripsi,
  sinkronisasi WebDAV, proxy per akun, dan pembaruan otomatis.
- Kantor 3D: kantor 3D buat tim yang lagi aktif. Baru ada di Linux,
  Windows, dan macOS; Android dan iOS menyusul.
- Toolbar yang bisa dilipat, dan tampilan yang responsif dari layar
  sempit sampai lebar.
- Bahasa aplikasi English, Bahasa Indonesia, dan 简体中文. Secara bawaan,
  aplikasi mengikuti bahasa sistem. Status tugas yang beres namanya
  Selesai.
- Halaman Bantuan di dalam aplikasi buat panduan singkat.

Data chat tim dan papan tugas disimpan lokal. Data itu tidak dikirim ke
Mission Control Web atau Neon.

## Tangkapan layar (v2.0.0)

Tampilan asli v2.0.0 dengan data demo generik.

| Papan tugas lokal | Kantor 3D (desktop) |
| --- | --- |
| <img src="./docs/assets/feature-task-board.png" alt="Papan tugas lokal: Antrean, Jalan, Nunggu kamu, Diperiksa, Selesai, dengan badge prioritas, tag proyek, dan pemilik" width="100%" /> | <img src="./docs/assets/feature-kantor-3d.png" alt="Kantor 3D: enam anggota tim berlabel nama dan role di meja masing-masing, ruang server, dan area santai" width="100%" /> |

<p align="center">
  <img src="./docs/assets/feature-help.png" alt="Halaman Bantuan di dalam aplikasi dengan kartu panduan accordion" width="100%" />
</p>

## Unduh

Paket rilis ada di
[GitHub Releases repo ini](https://github.com/wisnurafi/muse-switcher/releases/latest).

Buat Linux, pilih paket yang cocok:

- Arch Linux / Omarchy: `Muse-Switcher-*-Linux-x64.pkg.tar.zst`
- AppImage: `Muse-Switcher-*-Linux-x64.AppImage`
- Debian / Ubuntu: `Muse-Switcher-*-Linux-x64.deb`
- Fedora: `Muse-Switcher-*-Linux-x64.rpm`

Platform lain juga tersedia di rilis yang sama: macOS `.zip` universal
(Apple Silicon + Intel, `.dmg` kalau build-nya menghasilkan), Windows
`.exe`, iOS `.ipa`, dan Android `.apk`. Semua unduhan dan pembaruan
berasal dari repo ini, wisnurafi/muse-switcher. APK Android ditandatangani
kunci permanen, jadi update bisa langsung menimpa versi sebelumnya.

## Versi 2.0.0

Ini rilis pertama fork ini. Linux sudah FINAL dari ujung ke ujung, lalu
fitur dan perbaikannya dibawa ke Windows, Android, macOS, dan iOS: chat
tim mode Room dengan orkestrator, papan tugas, Kantor 3D (Linux, Windows,
macOS saja), tiga bahasa, toolbar lipat, Bantuan lengkap, dan tampilan
responsif.

Catatan jujur: Linux, Windows, dan Android sudah di-QA di perangkat asli.
macOS dan iOS baru shadow QA (build CI dan cek kode, belum QA perangkat
asli). Build macOS belum notarized, dan `.ipa` iOS unsigned, harus
ditandatangani pakai Apple ID sendiri.

Contoh pasang di Arch atau Omarchy:

```bash
sudo pacman -U Muse-Switcher-*-Linux-x64.pkg.tar.zst
```

Contoh pasang di Debian atau Ubuntu:

```bash
sudo apt install ./Muse-Switcher-*-Linux-x64.deb
```

Contoh pasang di Fedora:

```bash
sudo dnf install ./Muse-Switcher-*-Linux-x64.rpm
```

Buat AppImage:

```bash
chmod +x Muse-Switcher-*-Linux-x64.AppImage
./Muse-Switcher-*-Linux-x64.AppImage
```

## Bangun dari source

Linux butuh Rust, Node.js 20 atau lebih baru, WebKitGTK 4.1, dan GTK 3.

```bash
npm install
npm run build:linux
```

Panduan paket Arch ada di [`linux/README.md`](./linux/README.md).

Buat memeriksa kode:

```bash
npm run typecheck
npm test
```

## Catatan jujur soal fork

Fitur desktop awal, kuota, chat grup, Phone Link, skill, plugin, sinkronisasi,
proxy, dan auto-update berasal dari repo upstream. Dashboard, cadangan cookie
biasa, serta aplikasi iOS dan Android berasal dari fork perantara. Di repo
ini ditambahkan Linux, chat tim lokal, papan tugas lokal, Kantor 3D,
Bahasa Indonesia, dan halaman Bantuan. Fitur lama tidak dihilangkan.
