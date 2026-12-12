#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
if [ ! -x ".venv/bin/python" ]; then
  echo "Virtual environment belum ada. Jalankan: bash termux-install.sh"
  exit 1
fi
. .venv/bin/activate
mkdir -p data
echo "TIEX Money AI aktif. Buka browser HP: http://127.0.0.1:8000/"
echo "Untuk berhenti, tekan CTRL+C di Termux."
exec uvicorn app.main:app --host 127.0.0.1 --port 8000
