# Panduan Kontribusi & Alur Kerja (Workspace Flow)

Dokumen ini berisi aturan penulisan kode, penanganan API *deprecated*, serta alur kerja yang wajib diikuti oleh setiap kontributor proyek **Sinyal Perilaku**.

---

## 1. Aturan Penulisan Kode (Code Style & Quality Rules)

### Standardisasi Kode (Ktlint & EditorConfig)
Proyek ini menggunakan **Ktlint** dan **EditorConfig** untuk menjaga kerapihan dan konsistensi kode:
- Indentasi Kotlin: 4 spasi (bukan tab).
- Batas Panjang Baris: Maksimal 120 karakter.
- Format file harus UTF-8 dengan *newline* LF (`\n`).

### Larangan Kode *Deprecated* & API Tidak Didukung
- **Dilarang keras** menggunakan fungsi, kelas, atau komponen yang sudah bertanda `@Deprecated` oleh Android SDK atau Kotlin Standard Library.
- Selalu gunakan alternatif API modern (misal: CameraX dibanding Camera1/Camera2 manual, ActivityResultContracts dibanding `onActivityResult`).
- Pastikan semua API kompatibel dengan **Min SDK 24** (Android 7.0) dan **Target SDK 37**.

---

## 2. Alur Kerja Git (Git & Workspace Flow)

```
[ main ] -----------------------------------------> (Release Ready)
   \                                                 ^
    \---> [ feature/nama-fitur ] --(PR + CI Pass)----/
    \---> [ fix/deskripsi-bug ]  --(PR + CI Pass)----/
```

1. **Buat Branch Baru**:
   Jangan melakukan *commit* langsung di branch `main`. Buat branch baru dari `main`:
   ```bash
   git checkout main
   git pull origin main
   git checkout -b feature/fitur-baru
   # atau
   git checkout -b fix/perbaikan-bug
   ```

2. **Format Kode Otomatis Sebelum Commit**:
   Jalankan perintah ini untuk merapikan format kode sesuai aturan Ktlint:
   ```bash
   ./gradlew ktlintFormat
   ```

3. **Verifikasi Lokal Sebelum Pull Request**:
   Setiap kontributor **wajib** menjalankan 3 perintah verifikasi ini secara lokal:
   ```bash
   # 1. Cek kerapihan format kode
   ./gradlew ktlintCheck

   # 2. Cek Android Lint (API deprecated & error)
   ./gradlew lintDebug

   # 3. Jalankan unit test & build proyek
   ./gradlew testDebugUnitTest assembleDebug
   ```

4. **Buat Pull Request (PR)**:
   - Push branch ke repositori dan buat Pull Request ke `main`.
   - Pastikan seluruh checklist pada *Pull Request Template* sudah diisi.
   - **GitHub Actions CI** akan secara otomatis menjalankan pengecekan Ktlint, Android Lint, dan build. PR hanya bisa di-merge jika CI dinyatakan **Lulus (PASS)**.

---

## 3. Konfigurasi Sistem Linter pada Proyek

1. **Android Lint Config** (`app/build.gradle.kts`):
   ```kotlin
   lint {
       abortOnError = true
       warningsAsErrors = true
       checkDependencies = true
       enable += setOf("Deprecation", "UnusedResources", "ObsoleteSdkInt")
       fatal += setOf("Deprecation", "NewApi")
   }
   ```
2. **Ktlint Plugin**: Diintegrasikan langsung via Gradle (`org.jlleitschuh.gradle.ktlint`).

---

Terima kasih atas kontribusi Anda dalam menjaga kualitas basis kode proyek ini!
