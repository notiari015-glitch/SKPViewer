# SKP Viewer (starter)

Viewer 3D Android: Kotlin + Jetpack Compose + Google Filament.

## Cara menjalankan
1. Buka folder ini dengan Android Studio (Koala atau lebih baru), tunggu Gradle sync.
2. Jalankan di perangkat/emulator (Android 10+, minSdk 29).
3. Ekspor model dari SketchUp: File > Export > 3D Model > glTF Binary (.glb).
4. Buka file .glb lewat ikon folder.

## Gestur
- 1 jari: putar (orbit)
- 2 jari: zoom (pinch) dan geser (pan)

## Status fitur
- [x] Open file (Storage Access Framework)
- [x] Rotate / Zoom / Pan
- [x] Dimensi bounding box, info file, info model, screenshot
- [ ] Measure tool (ray casting), tahap 3
- [ ] Konversi .skp langsung, tahap 4 (server + SketchUp C API)

## Membuat APK yang bisa diinstal
**Opsi 1, Android Studio:** Build > Build Bundle(s) / APK(s) > Build APK(s).
APK ada di `app/build/outputs/apk/debug/app-debug.apk`. Salin ke HP lalu instal
(aktifkan "Install unknown apps").

**Opsi 2, GitHub Actions (tanpa instal apa pun):** unggah isi folder ini ke repo GitHub
(branch `main`), buka tab Actions > Build APK > Run workflow. Unduh artifact
`SKPViewer-debug-apk`.

## File .skp
SKP 2021+ adalah kontainer ZIP. Aplikasi menampilkan thumbnail, versi, dan jumlah material.
Geometri 3D (model.dat) berformat tertutup, jadi perlu diekspor ke .glb atau dikonversi server.
