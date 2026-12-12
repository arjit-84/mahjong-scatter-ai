# TIEX Money AI V1.6 — reconstructed baseline

Folder ini terpisah dari aplikasi Fish Hunter yang dipertahankan. Source/ZIP V1.6 asli belum ditemukan; implementasi ini adalah baseline yang direkonstruksi dari interface yang diketahui, bukan pemulihan byte-for-byte.

## Instalasi cepat di Android (Termux)

1. Clone repository, lalu masuk ke folder proyek:
   `git clone https://github.com/arjit-84/mahjong-scatter-ai.git`
   `cd mahjong-scatter-ai/TIEX_MONEY_AI`
2. Instal kebutuhan (cukup sekali):
   `bash termux-install.sh`
3. Jalankan server:
   `bash termux-start.sh`
4. Saat server menampilkan alamat, buka browser HP ke `http://127.0.0.1:8000/`.
5. Untuk mematikan server, kembali ke Termux lalu tekan `CTRL+C`.

Jika Termux belum terpasang, instal Termux dari sumber resmi F-Droid atau GitHub Termux. Jangan mengunduh APK Termux dari situs tidak dikenal.

## Dashboard HP

Dashboard responsif dapat dipakai untuk menambah peluang, melihat daftar dan detail, mengubah status, serta menyimpan evaluasi/feedback. Tidak membutuhkan CDN atau API key eksternal. Data tersimpan lokal di `data/tiex_money_ai.db` pada perangkat.

## Jalankan manual (Termux/Linux)

```bash
python -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 127.0.0.1 --port 8000
```

Buka `http://127.0.0.1:8000/` untuk dashboard atau `http://127.0.0.1:8000/docs` untuk dokumentasi API. Tes: `pytest -q`.

## API tersedia

- `GET /` — dashboard web.
- `GET /health` — status service.
- `GET /capabilities` — fitur dan batasan.
- `POST /hunter/v2/candidates` — catat peluang/kandidat.
- `GET /hunter/v2/candidates` — daftar kandidat.
- `GET /hunter/v2/candidates/{id}` — detail dan riwayat feedback.
- `PATCH /hunter/v2/candidates/{id}/status` — ubah status: new, researching, verified, rejected, archived.
- `POST /hunter/v2/candidates/{id}/feedback` — simpan evaluasi: success, failed, pending.
- `GET /hunter/v2/learning` — ringkasan hitungan feedback.

## Prinsip dan batasan

- Local-first dengan FastAPI dan SQLite.
- Skor adalah kelengkapan informasi (bukti, biaya, pembeli, legal), bukan prediksi laba atau peluang sukses.
- Ringkasan feedback adalah hitungan sederhana; belum ada pelatihan model AI.
- Belum ada data pasar eksternal otomatis.
- Tidak ada kredensial/API key di repository. Simpan rahasia hanya di environment lokal.
- GitHub Actions menjalankan tes otomatis; bukan server yang selalu hidup.
