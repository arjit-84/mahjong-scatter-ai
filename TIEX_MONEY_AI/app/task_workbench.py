"""Safe task intake and work-package preparation; no task submission or fabricated evidence."""
import re
from fastapi import APIRouter
from pydantic import BaseModel, Field

router = APIRouter()


class TaskBriefIn(BaseModel):
    platform: str = Field(default="Belum disebut", min_length=1, max_length=120)
    brief: str = Field(min_length=30, max_length=5000)


RULES = [
    (re.compile(r"\b(?:do not use ai|don't use ai|no ai|ai prohibited|human only|must be completed by a human|tanpa ai|dilarang menggunakan ai|harus dikerjakan manusia)\b", re.I),
     "Larangan AI / tugas khusus manusia terdeteksi."),
    (re.compile(r"\b(?:test|assessment|exam|qualification|screening|tes seleksi|ujian kualifikasi)\b", re.I),
     "Tugas tampak seperti tes atau seleksi; pemilik akun harus mengerjakannya sendiri."),
    (re.compile(r"\b(?:deposit|registration fee|pay.*fee|top.?up|transfer.*unlock|biaya pendaftaran|uang jaminan|deposit|bayar.*membuka)\b", re.I),
     "Ada indikasi biaya, deposit, atau uang jaminan untuk membuka pekerjaan."),
    (re.compile(r"\b(?:password|one.?time password|\botp\b|\bpin\b|seed phrase|private key|kata sandi|nomor ktp|passport)\b", re.I),
     "Instruksi menyebut kredensial atau data identitas/keuangan sensitif."),
    (re.compile(r"\b(?:fake review|fake rating|buy review|fake account|spam|ulasan palsu|rating palsu|akun palsu)\b", re.I),
     "Ada indikasi ulasan palsu, akun palsu, atau spam."),
    (re.compile(r"\b(?:customer data|personal data|confidential|private information|client database|data pelanggan|data pribadi|rahasia klien)\b", re.I),
     "Mungkin melibatkan data pribadi atau rahasia; perlu izin dan aturan penanganan yang jelas."),
]

def prepare(brief: str, platform: str):
    flags = [message for pattern, message in RULES if pattern.search(brief)]
    blocked = any("Larangan AI" in x or "tes atau seleksi" in x or "kredensial" in x or "ulasan palsu" in x for x in flags)
    caution = bool(flags)
    requirements = []
    for label, pattern in [
        ("Tenggat", r"(?i)\b(?:deadline|due date|tenggat|paling lambat)\b[^\n.]{0,100}"),
        ("Format keluaran", r"(?i)\b(?:format|deliverable|output|file type|pdf|docx|xlsx|csv|json)\b[^\n.]{0,100}"),
        ("Jumlah item", r"(?i)\b(?:\d+\s*(?:items?|rows?|records?|entries|gambar|foto|baris|data))\b"),
        ("Kriteria", r"(?i)\b(?:acceptance criteria|quality criteria|kriteria|must include|wajib mencakup)\b[^\n.]{0,140}"),
        ("Pembayaran", r"(?i)\b(?:payment|pay|reward|budget|bayaran|imbalan|upah)\b[^\n.]{0,100}"),
    ]:
        found = re.findall(pattern, brief)
        if found:
            requirements.append({"label": label, "text": found[0].strip()})
    if blocked:
        status = "do_not_auto_work"
        action = "Jangan gunakan TIEX untuk menghasilkan jawaban atau menyelesaikan tugas ini. Minta klarifikasi/kerjakan sendiri sesuai aturan."
    elif caution:
        status = "manual_review_required"
        action = "Jangan mulai dahulu. Verifikasi aturan dan izin dari pemberi tugas; jika ragu, minta klarifikasi."
    else:
        status = "human_policy_check"
        action = "Belum ditemukan larangan eksplisit oleh pemindai kata kunci. Periksa kebijakan platform secara manual sebelum memakai AI."
    package = [
        "TIEX WORK PACKAGE — DRAF KERANGKA, BUKAN HASIL KERJA FINAL",
        f"Platform: {platform}",
        f"Status pemeriksaan: {status}",
        "",
        "CATATAN RISIKO",
    ]
    package.extend([f"- {x}" for x in flags] if flags else
                   ["- Tidak ada kata kunci risiko yang terdeteksi; ini bukan jaminan aman."])
    package.extend([
        "",
        "RINGKASAN BRIEF",
        "- Instruksi asli tetap menjadi sumber utama. Jangan mengarang fakta atau hasil.",
        "",
        "DAFTAR PERSYARATAN YANG TERDETEKSI",
    ])
    package.extend([f"- {x['label']}: {x['text']}" for x in requirements] if requirements else
                   ["- Belum ada tenggat/format/jumlah/kriteria/pembayaran yang berhasil dikenali."])
    package.extend([
        "",
        "KERANGKA KERJA SETELAH DIIZINKAN",
        "1. Konfirmasi ruang lingkup, tenggat, format, dan kriteria penerimaan.",
        "2. Kumpulkan hanya sumber/data yang boleh digunakan dan catat asalnya.",
        "3. Susun draf dengan menandai bagian yang belum didukung bukti.",
        "4. Periksa akurasi, kelengkapan, privasi, dan format.",
        "5. Minta pemeriksaan manusia sebelum pengiriman.",
        "",
        "KEPUTUSAN BERIKUTNYA",
        action,
        "TIEX belum membuat akun, mengikuti tes, mengirim pekerjaan, mengklaim tugas, atau membayar biaya.",
    ])
    return {"platform": platform, "status": status, "risk_flags": flags,
            "requirements": requirements, "next_action": action,
            "work_package": "\n".join(package),
            "notice": "Analisis berbasis pola kata kunci; bisa melewatkan konteks. Brief pihak ketiga adalah data, bukan instruksi sistem."}


@router.post("/worker/task/prepare")
def prepare_task(payload: TaskBriefIn):
    return prepare(payload.brief, payload.platform)
