# R2SyncLite Pro 1.1.3

Upgrade dari source R2SyncLite 1.0.3. Build fix 1.1.3.1: memperbaiki interpolasi Kotlin Dashboard dan menghapus minify dari debug build. Kotlin native, tanpa dependency runtime eksternal.

## Fitur
- Login kompatibel dengan `POST /api/verify`.
- File browser kompatibel dengan `GET /list?prefix=...`.
- Upload, download, buat folder, dan hapus kompatibel dengan endpoint lama.
- Dashboard menghitung item, file, folder, dan ukuran dari daftar folder aktif yang dikembalikan Worker. Search dan sortir nama/ukuran tersedia.
- Search file/folder dan sortir nama/ukuran melalui kode UI.
- Transfer queue serial dengan status antrean, retry manual melalui pengulangan operasi, dan pencegahan dua transfer serentak.
- Multiple Worker profiles disimpan lokal.
- Smart Auto Sync mendukung beberapa pasangan folder lokal → prefix R2, berjalan via foreground service dan hidup lagi setelah reboot.
- Backup folder lokal rekursif ke prefix R2.
- HTTP streaming upload memakai buffer 64 KB; tidak menambahkan library besar.

## Build GitHub Actions
1. Upload seluruh isi ZIP ke repository GitHub.
2. Push ke branch `main` atau `master`.
3. Buka tab Actions → workflow **Build R2SyncLite Pro APK**.
4. Unduh artifact `R2SyncLite-Pro-1.1.3`.
5. APK debug tersedia untuk instalasi langsung. APK release dari workflow ini belum ditandatangani dengan key pribadi; untuk distribusi permanen, konfigurasi signing key milik sendiri.

## Endpoint Worker yang dibutuhkan
| Fitur | Endpoint |
|---|---|
| Login | `POST /api/verify` |
| Daftar | `GET /list?prefix=...` |
| Upload / folder | `PUT /file/<key>` |
| Download | `GET /file/<key>` |
| Delete | `DELETE /file/<key>` |

## Batasan yang perlu diketahui
- Worker yang dipakai harus menyediakan endpoint yang sama seperti versi 1.0.3.
- Dashboard menghitung data halaman/folder aktif; bukan total bucket global kecuali Worker mengembalikan seluruh objek.
- Smart Sync satu arah (HP → R2), memakai signature ukuran + waktu modifikasi. File lokal yang dihapus tidak otomatis dihapus di R2.
- Multi-profile menyimpan URL/password secara lokal di SharedPreferences; lindungi perangkat dengan screen lock.
- Transfer serial untuk tiap batch, dengan retry otomatis satu kali per file; indikator status menampilkan item yang sedang diproses, bukan persentase byte real-time. Belum ada tombol cancel atau antrean persisten setelah aplikasi ditutup.
- Backup melakukan upload salinan; tidak menghapus data sumber atau objek R2.
- Android dapat membatasi background service karena battery optimization. Izinkan aktivitas latar belakang untuk sinkronisasi berkelanjutan.

## Upgrade data
SharedPreferences lama (`server`, `pass`, `tree`, `syncPrefix`, `rec`) tetap dibaca untuk menjaga konfigurasi dasar 1.0.3. Saat menambahkan folder baru, aplikasi memakai daftar `syncPairs`.
