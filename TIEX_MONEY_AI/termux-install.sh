#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
echo "== TIEX Money AI V1.6: persiapan Termux =="
pkg update -y
pkg install -y python
python -m venv .venv
. .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
mkdir -p data
echo
echo "Instalasi selesai."
echo "Jalankan: bash termux-start.sh"
