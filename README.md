# TradeMate AI Android — AI Scanner v1.2

## Fitur
- Harga last, mark price, dan perubahan 24 jam melalui Binance USDⓈ-M Futures public WebSocket.
- Candle 15m dan 1H realtime; 100 candle historis awal dari REST publik.
- EMA 7/25/50, RSI 14, volume terakhir vs rata-rata 20 candle.
- Support/resistance sederhana dari high/low 20 candle terakhir.
- Sinyal rule-based POTENSI LONG / POTENSI SHORT / WAIT dengan konfirmasi tren 1H, EMA 15m, RSI, dan volume.
- Kandidat breakout/breakdown dan pullback ke EMA25.
- Eksekusi tetap manual; tidak ada order API dan tidak perlu API key.

## Default
Modal 54 USDT, leverage 10x, risiko 3%, intraday, maksimal 5 transaksi/hari, jurnal aktif.

## Build
Ekstrak ZIP, buka folder `TradeMateAI` di Android Studio, tunggu Gradle Sync, lalu Run ke perangkat/emulator.

## Batasan
"AI scanner" versi ini adalah algoritma aturan teknikal, bukan model AI/ML dan bukan prediksi. Retest perlu validasi visual/candle dan belum dideteksi sebagai sinyal terkonfirmasi otomatis. Koneksi hanya selama aplikasi aktif; belum ada notifikasi background, auto-reconnect terjadwal, atau penyimpanan jurnal permanen. Tidak ada eksekusi order. Kalkulasi tidak memasukkan fee, funding, slippage, maintenance margin, tick size, atau minimum notional. Verifikasi level dan order di Binance sebelum transaksi.

Referensi resmi: https://developers.binance.com/docs/derivatives/usds-margined-futures/websocket-market-streams

## Build APK otomatis melalui GitHub (tanpa Android Studio)

Proyek ini menyertakan workflow GitHub Actions di `.github/workflows/build-apk.yml`.

1. Buat repository baru di GitHub (misalnya `TradeMateAI`).
2. Upload/commit **isi folder `TradeMateAI`** ke root repository. Pastikan folder `.github/workflows` ikut ter-upload.
3. Buka tab **Actions** pada repository. Jika diminta, aktifkan GitHub Actions.
4. Pilih workflow **Build TradeMate AI APK**, lalu tekan **Run workflow**. Workflow juga berjalan otomatis saat perubahan di-push ke branch `main`.
5. Tunggu sampai job berstatus hijau. Buka hasil run, bagian **Artifacts**, lalu unduh `TradeMateAI-debug-apk`.
6. Ekstrak ZIP artifact dan ambil `app-debug.apk`. Pindahkan APK ke HP Android dan buka untuk instalasi. Izinkan instalasi dari sumber tersebut bila Android memintanya.

Catatan:
- Hasilnya adalah **debug APK** untuk instalasi/pengujian, bukan APK release bertanda tangan untuk publikasi Play Store.
- Jika build gagal, buka log job `Build debug APK` dan kirimkan pesan error-nya agar bisa diperbaiki.
- Tidak perlu Binance API key. Aplikasi hanya membaca data pasar publik dan tidak mengirim order.
