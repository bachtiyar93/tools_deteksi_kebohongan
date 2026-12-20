# 🔍 Sinyal Perilaku (Behavioral Signals Analysis)

**Sinyal Perilaku** adalah aplikasi Android berbasis *on-device Machine Learning* dan *Digital Signal Processing (DSP)* untuk menganalisis respons sinyal mikro perilaku manusia (gestur wajah, frekuensi kedipan, arah tatapan, karakteristik suara, jeda respons, serta transkripsi ucapan) secara lokal dan 100% *offline*.

> ⚠️ **Catatan Penting / Disclaimer**: Perubahan pola sinyal perilaku dipengaruhi oleh banyak faktor emosional dan lingkungan, serta **bukan bukti mutlak kebohongan**. Aplikasi ini dirancang sebagai alat bantu analisis pola perilaku non-verbal secara mandiri di perangkat.

---

## 🚀 Fitur-Fitur Utama

### 1. 👁️ Analisis Sinyal Wajah Real-Time (MediaPipe Vision)
- **Deteksi 52 Facial Blendshapes**: Menganalisis gerakan halus elemen wajah menggunakan MediaPipe Face Landmarker.
- **Frekuensi Kedipan (*Blink Rate*)**: Menghitung jumlah kedipan per menit yang dinormalisasi secara dinamis.
- **Arah Tatapan (*Gaze Direction*)**: Mengestimasi pergerakan bola mata (Tengah, Kiri, Kanan, Atas, Bawah).
- **Deteksi Gerak Bibir (*Lip Activity*)**: Mengidentifikasi pergerakan bibir untuk memverifikasi aktivitas bicara.

### 2. 🎙️ Analisis Audio & DSP Suara (*Voice Metrics*)
- **Deteksi Pitch (Algoritma YIN)**: Menghitung frekuensi dasar suara (*Pitch Hz*) untuk mendeteksi perubahan ketegangan vokal.
- **Zero Crossing Rate (ZCR)**: Mengukur tingkat kejelasan vokal dan dinamika suara.
- **Intensitas Suara (RMS Energy)**: Mengukur tingkat volume dan pola desibel vokal.
- **Jeda Respons (*Response Latency*)**: Menghitung waktu jeda dalam detik antara akhir keheningan dan dimulainya respon ucapan (dengan batas cerdas maksimal 15 detik).

### 3. 📝 Speech-to-Text Offline (Whisper.cpp Native JNI)
- Transkripsi otomatis berbasis AI secara lokal tanpa koneksi internet menggunakan model kuantisasi `ggml-tiny-q5_1.bin` (Optimasi Bahasa Indonesia).
- Pemrosesan multithreading native C++ dengan konsumsi daya dan latensi rendah.

### 4. 🎯 Kalibrasi Baseline Pribadi (*Personal Baseline*)
- **Kalibrasi 20 Detik**: Mengukur pola sinyal netral pengguna (kedipan, pitch, desibel, latensi) selama 20 detik.
- **Perbandingan Adaptif**: Membandingkan sinyal saat sesi berlangsung dengan baseline pribadi pengguna untuk mengurangi *false positive*.
- Tersimpan aman secara lokal menggunakan `SharedPreferences`.

### 5. ⚙️ Mode Pengoperasian Ganda
- **Mode Otomatis**: Secara cerdas mendeteksi *Voice Activity (VAD)*. Rekaman dan pemrosesan sinyal berjalan otomatis saat suara terdeteksi.
- **Mode Manual**: Kontrol penuh untuk mulai (*Start*) dan berhenti (*Stop*) merekam sinyal menggunakan tombol perekaman.

### 6. 🎧 Manajemen Sumber Mikrofon & Kamera
- **Selektor Mikrofon**: Mendukung pemfungsian Mikrofon Ponsel, Headset Bluetooth (SCO/BLE), Headset Kabel, dan Mikrofon USB dengan fitur *automatic fallback*.
- **Sakelar Kamera**: Peralihan cepat antara kamera depan dan belakang dilengkapi *Face Guide Oval Overlay*.

### 7. 💾 Ekspor Data Sesi (JSON Export)
- Menyimpan hasil ringkasan analisis sinyal, matriks respons, dan transkripsi ucapan ke dalam format dokumen `.json` menggunakan Android Storage Access Framework (SAF).

---

## 📐 Tata Letak & Antarmuka Pengguna (UI Layout & Components)

```
+-------------------------------------------------------------+
|  Sinyal Perilaku (Behavioral Signals)                       |
|  Analisis lokal · data tetap di perangkat                   |
+-------------------------------------------------------------+
|  [ Otomatis ]   [ Manual ]   (Tab Pilihan Mode Perekaman)    |
|  * Deteksi suara dan rekam segmen bicara otomatis           |
+-------------------------------------------------------------+
| +---------------------------------------------------------+ |
| |                        REC 00:15                 [🎤]   | |
| |                                                         | |
| |                    ( - - - - - - )                      | |
| |                   /               \  (Face Guide Oval)  | |
| |                  (     PREVIEW     )                    | |
| |                   \               /                     | |
| |                    ( - - - - - - )                      | |
| |                                                         | |
| |                    [×]    [●]    [🔄]                    | |
| |                  Clear   Record Switch                  | |
| |                    Kamera Belakang                      | |
| +---------------------------------------------------------+ |
|  Status: Siap mendengar · rekaman dimulai saat Anda bicara  |
+-------------------------------------------------------------+
|  📊 RINGKASAN SESI                                          |
|  +-------------------------------------------------------+  |
|  | Baseline Pribadi: Baseline personal aktif              |  |
|  | [ Atur Baseline / Kalibrasi Ulang ]                   |  |
|  +-------------------------------------------------------+  |
|  | Durasi      | Kedipan/Menit | Arah Tatapan             |  |
|  | 00:15       | 18            | Tengah                   |  |
|  +-------------------------------------------------------+  |
|  | Jeda Respons: 1.2 dtk       | Pitch|ZCR|RMS: 185|0.12|0.05|  |
|  +-------------------------------------------------------+  |
|  | Transkrip Bicara:                                     |  |
|  | "Saya berada di rumah saat kejadian tersebut..."       |  |
|  +-------------------------------------------------------+  |
|  | Perubahan Pola Sinyal: [ Rendah / Perlu Tinjauan ]    |  |
|  | Skor Sinyal: 15% (Jeda 0 · Kedipan 0 · Tatapan 0)      |  |
|  +-------------------------------------------------------+  |
|  | [ 💾 Simpan Rekaman ]                                  |  |
+-------------------------------------------------------------+
```

---

## 🛠️ Persyaratan Sistem & Arsitektur

### Persyaratan Minimum
- **OS Android**: Android 7.0 (API Level 24) atau lebih baru.
- **Target SDK**: API Level 37 / Android 15.
- **Arsitektur CPU**: `arm64-v8a`, `x86_64`.
- **Perangkat Keras**: Kamera Depan/Belakang dan Mikrofon.

### Bahasa & Pustaka Utama
- **Bahasa Utama**: Kotlin & C++ (JNI Native).
- **UI Framework**: Android View System (Material Design 3 Components, Custom Canvas/Views).
- **Kamera**: CameraX (`androidx.camera:camera-core`, `camera2`, `lifecycle`, `view`).
- **Vision AI**: MediaPipe Tasks Vision (`com.google.mediapipe:tasks-vision`).
- **Audio & Speech**: `AudioRecord`, DSP Custom YIN Pitch Estimator, `whisper.cpp` (C++ Engine).
- **Build System**: Gradle dengan CMake (`CMake 3.22.1+`).

---

## 💻 Cara Menjalankan Project (How to Run)

### 1. Prasyarat Pembangunan
1. Install **Android Studio** (Ladybug / Jellyfish / 2026.1+).
2. Pastikan **Android NDK** (Side-by-side) dan **CMake** terinstall via SDK Manager Android Studio.
3. Git client untuk mengkloning repositori.

### 2. Langkah-Langkah Build & Run
1. **Kloning Repositori**:
   ```bash
   git clone https://github.com/username/deteksi_kebohongan.git
   cd deteksi_kebohongan
   ```
2. **Buka Project di Android Studio**:
   - Pilih `File` -> `Open...` -> pilih direktori `deteksi_kebohongan`.
   - Tunggu proses **Gradle Sync** selesai.

3. **Verifikasi Asset Model**:
   Pastikan file model AI berikut sudah tersedia di direktori `app/src/main/assets/`:
   - `face_landmarker.task` (MediaPipe Face Landmark Model).
   - `ggml-tiny-q5_1.bin` (Model Whisper Speech-to-Text).

4. **Jalankan di Device / Emulator**:
   - Hubungkan perangkat Android fisik via USB Debugging (disarankan untuk performa audio/kamera terbaik).
   - Pilih modul `app` dan tekan tombol **Run** (`Shift + F10`) atau pilih `Run 'app'`.

---

## 🤝 Panduan Kolaborasi (Contribution & Collaboration)

Kami menyambut baik kontribusi dari komunitas! Berikut alur kerja standar untuk berkolaborasi dalam project ini:

### Alur Kerja Git Branching
1. **Fork** repositori ini ke akun GitHub Anda.
2. **Clone** hasil fork ke komputer lokal Anda:
   ```bash
   git clone https://github.com/username-anda/deteksi_kebohongan.git
   ```
3. Buat **Feature Branch** baru:
   ```bash
   git checkout -b feature/nama-fitur-baru
   # atau untuk bugfix:
   git checkout -b fix/deskripsi-perbaikan
   ```
4. **Komit Perubahan**:
   Gunakan pesan komit yang jelas dan deskriptif:
   ```bash
   git commit -m "feat: tambahkan fitur analisis mikro ekspresi tambahan"
   ```
5. **Push ke Branch Anda**:
   ```bash
   git push origin feature/nama-fitur-baru
   ```
6. Buat **Pull Request (PR)** ke branch `main` pada repositori utama.

### Aturan & Standar Kode
- **Kotlin Style Guide**: Ikuti konvensi standar Kotlin.
- **Pemanfaatan Thread**: Pastikan pemrosesan audio/video yang berat berjalan di *background thread* (`ExecutorService` / `Coroutines` / `Thread`) agar UI thread tetap responsif di 60 FPS.
- **Keamanan Memori**: Hindari alokasi objek secara berulang di dalam *loop processing* sampel audio (gunakan array primitif atau *buffer reuse*).
- **Multi-Bahasa**: Gunakan pustaka lokalisasi `LanguageAssets` (`assets/strings_id.json` & `assets/strings_en.json`) untuk teks UI.

---

## 📄 Lisensi

Project ini dikembangkan untuk tujuan riset dan analisis sinyal perilaku lokal. 

---
*Dibuat dengan ❤️ menggunakan Kotlin, MediaPipe, dan Whisper.cpp.*
