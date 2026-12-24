# RAGANTARA 0.1 (irisan vertikal)

Bangun APK:
- GitHub: unggah isi folder ini ke repositori baru (termasuk folder .github). Tab Actions > APK > unduh artefak `ragantara-debug`.
- Android Studio: buka folder ini, lalu Run.

Uji di ponsel asli: daftar, Rekam, izinkan lokasi presisi, berjalan beberapa menit dengan layar mati, Jeda, Selesai, Simpan.

## Akun dan server
Tanpa SUPABASE_KEY aplikasi berjalan dalam mode lokal. Untuk memakai server, ambil kunci publishable di dashboard Supabase,
lalu simpan sebagai variabel repositori GitHub bernama SUPABASE_KEY (Settings > Secrets and variables > Actions > Variables).
Pasang dulu migrasi di supabase/migrations.
