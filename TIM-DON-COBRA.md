# Tim Don Cobra (fork khusus)

Fork dari wisnurafi/muse-switcher (MIT, kredit penuh ke pembuat asli dan repo sumbernya). Tambahan di fork ini (Android):

- Tombol **⚡ Tim Blog Don Cobra (1 tap)** di menu Tim: membuat tim 9 anggota (Tom Hagen, Clemenza, Tessio, Sonny, Luca Brasi, Rocco, Al Neri, Fredo, Paulie) lengkap dengan peran, brief pribadi tiap anggota, dan Tom Hagen sebagai orkestrator.
- Akun dicocokkan dari nama akun (namai akun Muse sesuai nama anggota). Kalau tidak cocok, diisi berurutan.
- **Aturan tim** (bisa diedit di Kelola tim) dikirim ke semua anggota di tiap giliran. Brief pribadi hanya dikirim ke anggota itu sendiri.
- Nama aplikasi "Tim Don Cobra", package `com.ronitycoon.doncobra` (bisa dipasang berdampingan dengan Muse Switcher asli).
- Update otomatis dari rilis repo ini. Rilis dibuat otomatis oleh workflow `doncobra-android.yml` tiap ada perubahan di `android/`.

Cara pakai: pasang APK → tambah akun Muse dan login (namai sesuai anggota) → Tim → ⚡ Tim Blog Don Cobra → Kelola tim → isi URL blog dan tanggal mulai di Aturan tim.

## v2.2.0
- Tampilan mengikuti blog www.doncobra.com: latar krem bergaris kotak, bingkai hitam dengan bayangan tegas, warna ungu/teal/koral/kuning, font Architects Daughter (SIL OFL, lisensi di `android/app/src/main/assets/fonts/`).
- Anggota baru Fredo (pencari Threads); Clemenza menulis ulang bahan dengan gaya Don Cobra.
- Aturan tim: blog www.doncobra.com, artikel wajib ada praktik + tautan resmi alat, FAQ dan Baca Juga. Tim lama berisi placeholder diperbarui saat tombol ⚡ ditekan lagi.
- Tambah akun: tombol nama anggota sekali tap.

## v2.3.0
- Ikon aplikasi baru: foto profil Don Cobra dengan cincin ungu/putih/teal di latar kuning (sama dengan blog).
- Ikon menu jadi kotak pastel berbingkai hitam dengan emoji (gaya kartu pilar di blog).
- Teks lebih besar; teks panjang dilipat dengan "Baca selengkapnya ▾".
- Keterangan Chat tim vs Chat grup diperjelas.

## v2.4.0
- Chat tim gaya Telegram: judul satu baris, tombol ikon kecil (‹, 📋 Tugas, ⋯), pesan saya di kanan (mint), anggota di kiri (putih), tombol Kirim ➤ di samping kotak pesan, Balas/Reaksi/Salin lewat tekan lama pesan.
- Tombol tidak lagi melebar paksa (minWidth 0) di seluruh aplikasi.

## v2.5.0
- Jawaban anggota memakai font yang sama dengan aplikasi (Architects Daughter).
- Aturan tim: anggota saling serah terima dan menanggapi dengan @Nama (Tom Hagen -> Clemenza -> Tessio -> Sonny -> Tom Hagen), tanya Bos hanya untuk keputusan penting. Tim yang memakai aturan bawaan diperbarui saat tombol ⚡ ditekan lagi.

## v2.5.1
- Perbaikan: status pesan (Menunggu balasan, dll.) pindah ke baris sendiri di bawah nama, tidak lagi turun per huruf.

## v2.6.0
- Font kembali ke font sistem (lebih mudah dibaca); gaya kotak, warna, dan ikon blog tetap.
- Di bawah judul dasbor: "Aset internal RW Management".
- Waktu tunggu jawaban Muse 95 detik -> 4 menit.
- Aturan tim: hanya Tom Hagen yang membuka/mengisi Google Sheets (konektor di akunnya); anggota lain setor lewat chat. Kalau Muse minta konektor/izin, anggota melapor di ruang.

## v2.6.1
- Perbaikan: foto profil anggota di chat tetap bulat kecil (36dp), tidak lagi membesar sampai mendorong teks jadi satu kata per baris.

## v2.7.0 (lebih cepat)
- Halaman Muse tiap anggota tetap hangat setelah gilirannya (cache 6 halaman), tidak dibuang lalu dimuat ulang.
- Jeda setelah Muse berhenti mengetik dipersingkat (2,5–5,5 detik, sebelumnya 4,5–9 detik).
- Anggota yang jalan bersamaan 3 -> 4; jeda antar mulai 0,8 -> 0,4 detik.
- Anggota baru: **Corleone** (strategi produk, internal: olah riset Paulie jadi 2-3 ide produk digital per minggu) dan **Mancini** (pemeriksa mutu artikel sebelum gambar/pasang). Tim jadi 11 anggota. Alur: Clemenza -> Mancini -> Tessio -> Sonny.
- Aturan "Permintaan khusus Bos": konten di luar jadwal (teaser produk, pengumuman, promo) jadi prioritas, dikerjakan Clemenza/Tessio/Mancini, diserahkan ke Bos untuk disetujui dulu.
- **Dua tim terpisah:** tombol ⚡ Tim Blog Don Cobra (9 anggota: Tom Hagen, Clemenza, Mancini, Tessio, Sonny, Luca Brasi, Rocco, Al Neri, Fredo) dan tombol 💡 Tim Produk Digital (Corleone pemimpin, Paulie riset, Clemenza teaser/copy, Tessio visual). Akun Paulie dan Corleone tidak dipinjam tim blog.

## v2.7.1
- Foto profil berlaku per akun di semua tempat (kartu akun, Kelola, Chat tim, Chat grup, pengaturan tim, tim lain). Cukup pasang sekali di salah satu tim.
