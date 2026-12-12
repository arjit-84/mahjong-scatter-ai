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
- Hunter live discovery: mengambil lowongan terbaru dari Jobicy public Jobs API (maksimal 100 listing dalam jendela 7 hari), menyaring kecocokan jenis tugas dan lokasi, lalu memberi skor penjelasan awal.
- Hunter menampilkan sumber, lokasi, tanggal, gaji jika tersedia, petunjuk perangkat, dan tautan lowongan. Hasil worldwide/Asia tetap memerlukan verifikasi apakah Indonesia diterima.
- Hasil tidak otomatis disimpan; pengguna dapat memilih Catat peluang untuk menyimpannya sebagai kandidat. Jobicy wajib disebut dan ditautkan sebagai sumber; cache 15 menit dan permintaan tidak lebih dari batas API.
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
- `GET /hunter/v2/live-search?role=ai&device=phone&limit=30` — live public jobs with initial match ranking.
- `POST /hunter/v2/candidates`, `GET /hunter/v2/candidates`.
- `GET /hunter/v2/candidates/{id}`, `PATCH /hunter/v2/candidates/{id}/status`.
- `POST /hunter/v2/candidates/{id}/feedback`, `GET /hunter/v2/learning`.
- `POST /hunter/v2/payments`, `GET /hunter/v2/payments?status=pending`.
- `PATCH /hunter/v2/payments/{id}/verify` — status verified memerlukan `manual_confirmation: true`.
- `GET /hunter/v2/audit`.

## Batasan penting

- Skor adalah kelengkapan informasi, bukan prediksi laba atau probabilitas sukses.
- Feedback saat ini dihitung sebagai ringkasan; belum ada pelatihan model AI.
- Live discovery saat ini memakai satu sumber API publik (Jobicy); cakupan belum menyeluruh dan kegagalan sumber akan ditampilkan.
- Belum ada auto-apply, auto-claim, atau pelaksanaan tugas otomatis. Aplikasi, verifikasi identitas, CAPTCHA/OTP, dan pengiriman hasil tetap di bawah kendali pengguna.
- Pembayaran harus diperiksa manusia melalui bukti yang dapat dibuka.
- Local-first dengan SQLite. Data tersimpan di `data/tiex_money_ai.db`.
- Jangan memasukkan API key atau rahasia ke GitHub.
- GitHub Actions menjalankan tes, bukan server permanen.


## BCA payout and wallet ledger

- `GET /wallet/bca` — official BCA inward-remittance fields and safety notes.
- `POST /wallet/entries` — record a platform reward as pending.
- `GET /wallet/entries` — view reward and payout ledger.
- `PATCH /wallet/entries/{id}/received` — manually confirm after checking actual BCA account credit; enter actual net IDR amount.
- `GET /wallet/summary` — totals only entries manually confirmed received.

BCA inward remittance instructions: beneficiary name must match the BCA account name, 10-digit BCA account number, SWIFT CENAIDJA and transaction purpose. Check the platform's supported payout routes, intermediary fees, conversion and BCA receiving charges before selecting direct bank payout. TIEX stores no full bank account number, PIN, password or OTP. It does not initiate transfers or verify bank balances automatically.
