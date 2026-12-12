# TIEX Money AI V1.6 — reconstructed baseline

Folder ini terpisah dari aplikasi Fish Hunter yang dipertahankan. Source/ZIP V1.6 asli belum ditemukan; implementasi ini adalah baseline yang direkonstruksi dari interface yang diketahui, bukan pemulihan byte-for-byte.

## Instalasi Android (Termux)

1. Clone repository dan masuk ke folder `TIEX_MONEY_AI`.
2. Instal sekali: `bash termux-install.sh`.
3. Jalankan: `bash termux-start.sh`.
4. Buka browser HP: `http://127.0.0.1:8000/`.
5. Hentikan server dengan `CTRL+C` di Termux.

## Fitur backend

- Opportunity Hunter: catat dan kelola kandidat peluang.
- Bukti: simpan tautan sumber pada kandidat.
- Skor transparan untuk kelengkapan bukti, biaya, calon pembeli, dan status legal awal.
- Status kandidat: new, researching, verified, rejected, archived.
- Feedback hasil: success, failed, pending.
- Payment queue: catat nominal/reward dan tautan bukti pembayaran.
- Verifikasi pembayaran harus dikonfirmasi manual; sistem tidak mengklaim pembayaran otomatis.
- Audit log mencatat perubahan penting.

## API

- `GET /` — dashboard web.
- `GET /health`, `GET /capabilities`.
- `POST /hunter/v2/candidates`, `GET /hunter/v2/candidates`.
- `GET /hunter/v2/candidates/{id}`, `PATCH /hunter/v2/candidates/{id}/status`.
- `POST /hunter/v2/candidates/{id}/feedback`, `GET /hunter/v2/learning`.
- `POST /hunter/v2/payments`, `GET /hunter/v2/payments?status=pending`.
- `PATCH /hunter/v2/payments/{id}/verify` — status verified memerlukan `manual_confirmation: true`.
- `GET /hunter/v2/audit`.

## Batasan penting

- Skor adalah kelengkapan informasi, bukan prediksi laba atau probabilitas sukses.
- Feedback saat ini dihitung sebagai ringkasan; belum ada pelatihan model AI.
- Belum ada pengambilan peluang dari internet secara otomatis atau auto-claim tugas.
- Pembayaran harus diperiksa manusia melalui bukti yang dapat dibuka.
- Local-first dengan SQLite. Data tersimpan di `data/tiex_money_ai.db`.
- Jangan memasukkan API key atau rahasia ke GitHub.
- GitHub Actions menjalankan tes, bukan server permanen.
