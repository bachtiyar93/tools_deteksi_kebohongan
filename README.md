# Sinyal Perilaku (Behavioral Signals Analysis)

Aplikasi Android untuk menganalisis respons sinyal perilaku non-verbal (gerakan wajah, frekuensi kedipan, arah tatapan, karakteristik vokal, jeda respons, dan transkripsi ucapan) secara lokal di perangkat tanpa koneksi internet.

> **Catatan**: Perubahan pola sinyal perilaku dipengaruhi oleh kondisi emosional serta lingkungan, dan bukan merupakan bukti mutlak kebohongan. Aplikasi ini dibuat sebagai alat bantu analisis pola sinyal secara mandiri di perangkat.

---

## Fitur Utama

### 1. Analisis Sinyal Wajah Real-Time (MediaPipe Vision)
- **52 Facial Blendshapes**: Mendeteksi gerakan halus elemen wajah memakai MediaPipe Face Landmarker.
- **Frekuensi Kedipan (Blink Rate)**: Menghitung estimasi jumlah kedipan per menit yang dinormalisasi.
- **Arah Tatapan (Gaze Direction)**: Mengestimasi arah pandangan mata (Tengah, Kiri, Kanan, Atas, Bawah).
- **Deteksi Gerak Bibir (Lip Activity)**: Mengidentifikasi pergerakan bibir saat pengguna berbicara.

### 2. Analisis Audio & DSP Suara (Voice Metrics)
- **Deteksi Pitch (Algoritma YIN)**: Menghitung frekuensi dasar suara (Pitch Hz) untuk melihat variasi nada vokal.
- **Zero Crossing Rate (ZCR)**: Mengukur dinamika dan kejelasan vokal.
- **Intensitas Suara (RMS Energy)**: Mengukur tingkat desibel dan volume audio.
- **Jeda Respons (Response Latency)**: Menghitung jeda waktu dalam detik antara keheningan dan awal ucapan (maksimal 15 detik).

### 3. Transkripsi Ucapan Offline (Whisper.cpp JNI)
- Transkripsi ucapan otomatis menggunakan model `ggml-tiny-q5_1.bin` (optimasi Bahasa Indonesia) berbasis C++ native JNI tanpa koneksi internet.

### 4. Kalibrasi Baseline Pribadi
- **Kalibrasi 20 Detik**: Merekam sinyal acuan netral pengguna (kedipan, pitch, volume, latensi) selama 20 detik.
- **Perbandingan Adaptif**: Membandingkan sinyal sesi aktif dengan baseline pengguna untuk mengurangi false positive.
- Data tersimpan lokal via `SharedPreferences`.

### 5. Mode Otomatis & Manual
- **Mode Otomatis**: Memulai perekaman dan pemrosesan sinyal secara otomatis saat suara terdeteksi (VAD).
- **Mode Manual**: Perekaman dikontrol manual lewat tombol Record.

### 6. Pengaturan Mikrofon & Kamera
- **Pilihan Mikrofon**: Mendukung mikrofon bawaan HP, headset Bluetooth, headset kabel, dan mikrofon USB (dengan fallback otomatis).
- **Ganti Kamera**: Peralihan kamera depan dan belakang lengkap dengan panduan oval posisi wajah.

### 7. Simpan Hasil (JSON Export)
- Menyimpan ringkasan sinyal dan transkrip ucapan ke file `.json` memakai Storage Access Framework (SAF).

---

## Gambaran Antarmuka (UI Layout)

```
+-------------------------------------------------------------+
|  Sinyal Perilaku                                            |
|  Analisis lokal · data tetap di perangkat                   |
+-------------------------------------------------------------+
|  [ Otomatis ]   [ Manual ]                                  |
|  Deteksi suara dan rekam segmen bicara otomatis             |
+-------------------------------------------------------------+
| +---------------------------------------------------------+ |
| |                        REC 00:15                 [🎤]   | |
| |                                                         | |
| |                    ( - - - - - - )                      | |
| |                   /               \   (Face Guide)      | |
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
|  RINGKASAN SESI                                             |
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
|  | [ Simpan Rekaman ]                                     |  |
+-------------------------------------------------------------+
```

---

## Persyaratan Sistem

- **OS Android**: Android 7.0 (API Level 24) atau lebih baru.
- **Target SDK**: API 37.
- **Arsitektur CPU**: `arm64-v8a`, `x86_64`.
- **Komponen Utama**: Kotlin, MediaPipe Tasks Vision, Whisper.cpp (C++ JNI), CameraX.

---

## Cara Menjalankan Project

1. Kloning repositori:
   ```bash
   git clone https://github.com/username/deteksi_kebohongan.git
   cd deteksi_kebohongan
   ```
2. Buka project di Android Studio dan tunggu Gradle Sync selesai.
3. Pastikan file model berikut ada di folder `app/src/main/assets/`:
   - `face_landmarker.task`
   - `ggml-tiny-q5_1.bin`
4. Jalankan project di HP Android atau emulator (`Shift + F10`).

---

## Panduan Kolaborasi

### Alur Git
1. Fork repositori dan buat branch baru:
   ```bash
   git checkout -b feature/nama-fitur
   ```
2. Commit perubahan dengan pesan yang jelas:
   ```bash
   git commit -m "fitur: tambah analisis ekspresi wajah"
   ```
3. Push ke branch dan buat Pull Request.

### Ketentuan Kode
- Gunakan standar penulisan Kotlin.
- Pastikan pemrosesan audio/video yang berat berjalan di background thread agar UI tetap lancar.
- Hindari alokasi objek berulang di loop audio (gunakan array primitif).
- Gunakan `strings_id.json` dan `strings_en.json` di `assets` untuk teks UI.
