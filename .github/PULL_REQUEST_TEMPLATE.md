## Ringkasan Perubahan
Jelaskan secara singkat perubahan atau fitur baru yang ditambahkan dalam Pull Request ini.

## Jenis Perubahan
- [ ] Fitur Baru (Feature)
- [ ] Perbaikan Bug (Bugfix)
- [ ] Refactoring Kode
- [ ] Perbaruan Dokumentasi / Konfigurasi

## Cek Mandiri Kontributor (Self-Checklist)
Sebelum mengirimkan Pull Request ini, pastikan Anda telah menyelesaikan hal-hal berikut:
- [ ] Kode sudah diformat dengan Ktlint (`./gradlew ktlintFormat` & `./gradlew ktlintCheck`).
- [ ] Android Lint lulus tanpa peringatan API *deprecated* (`./gradlew lintDebug`).
- [ ] Unit test berjalan tanpa error (`./gradlew testDebugUnitTest`).
- [ ] Aplikasi berhasil di-build tanpa error (`./gradlew assembleDebug`).
- [ ] Tidak memasukkan API yang *deprecated* atau tidak didukung di Min SDK 24 / Target SDK 37.
