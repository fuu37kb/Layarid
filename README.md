# LayarID — Translator Layar Game Android Offline (EN → ID)

Proyek Android Kotlin minimalis untuk menerjemahkan teks layar game **Bahasa Inggris ke Bahasa Indonesia** secara **offline**, **hemat baterai**, dan **kontekstual untuk bahasa game**.

## Keunggulan Arsitektur
- **Hanya Inggris → Indonesia**: Tidak membawa paket bahasa lain sehingga ukuran tetap ramping (~14–18 MB untuk `arm64-v8a`).
- **Hemat Baterai (Zero Polling)**: Layanan `FloatingTranslatorService` tidur total saat tidak diklik. Layar hanya diambil 1 frame ketika tombol melayang diketuk, lalu `VirtualDisplay` dan `Bitmap` langsung dibersihkan.
- **Anti-Terjemahan Ngawur (`SmartGameTranslator.kt`)**:
  1. Menggabungkan baris dialog OCR yang terpecah.
  2. Melindungi stat & kontrol game (`+25% Crit DMG`, `[L1]`, `HP`, `Mana`).
  3. Menerjemahkan idiom & istilah RPG dari `assets/game_glossary.json` sebelum mesin NMT bekerja.
  4. Memoles hasil Bahasa Indonesia agar alami untuk dialog game.

## Cara Mengubah Menjadi File .APK
### Opsi 1: Tanpa PC (Via GitHub Actions Gratis)
1. Buat repository baru di GitHub.
2. Upload seluruh isi folder ini ke repository tersebut.
3. Buka tab **Actions** → jalankan **Build LayarID APK**.
4. Unduh file `LayarID-Offline-APK` lalu pasang di HP Android kamu.

### Opsi 2: Menggunakan Android Studio di PC
1. Ekstrak file ZIP ini.
2. Buka folder di Android Studio.
3. Tunggu Gradle sync selesai, lalu klik **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
