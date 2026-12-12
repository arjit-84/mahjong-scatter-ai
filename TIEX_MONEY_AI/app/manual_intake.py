"""Manual listing intake for opportunities copied from third-party pages.

This endpoint assesses the listing metadata only. It does not verify the employer,
claim that a job is open, submit applications, or perform paid work.
"""
from datetime import date, datetime, timezone
from fastapi import APIRouter
from pydantic import BaseModel, Field, HttpUrl

router = APIRouter()


class ManualIntakeIn(BaseModel):
    platform: str = Field(min_length=2, max_length=80)
    title: str = Field(min_length=3, max_length=180)
    provider: str = Field(default="Belum diketahui", max_length=160)
    location: str = Field(default="Belum diketahui", max_length=120)
    task_summary: str = Field(min_length=10, max_length=3000)
    compensation: str = Field(default="Tidak dicantumkan", max_length=300)
    target_volume: str = Field(default="Tidak dicantumkan", max_length=160)
    deadline: date | None = None
    displayed_status: str = Field(default="Tidak diketahui", max_length=100)
    source_url: HttpUrl | None = None


@router.post("/hunter/v4/manual-intake")
def assess_manual_listing(payload: ManualIntakeIn):
    today = datetime.now(timezone.utc).date()
    deadline_passed = bool(payload.deadline and payload.deadline < today)
    status_says_open = any(term in payload.displayed_status.casefold()
                           for term in ("accepting", "open", "applications"))
    warnings = [
        "Data berasal dari input manual; TIEX belum memverifikasi halaman sumber.",
        "Periksa aturan platform, persyaratan, metode pembayaran, dan identitas pemberi tugas sebelum bertindak.",
    ]
    if deadline_passed:
        warnings.append("Deadline yang tercantum sudah lewat.")
    if deadline_passed and status_says_open:
        status = "conflicting_status_expired_deadline"
        warnings.append("Status halaman tampak menerima lamaran tetapi deadline sudah lewat; wajib konfirmasi langsung.")
    elif deadline_passed:
        status = "expired_deadline"
    else:
        status = "needs_manual_verification"

    return {
        "platform": payload.platform,
        "title": payload.title,
        "provider": payload.provider,
        "location": payload.location,
        "task_summary": payload.task_summary,
        "compensation": payload.compensation,
        "target_volume": payload.target_volume,
        "deadline": payload.deadline.isoformat() if payload.deadline else None,
        "displayed_status": payload.displayed_status,
        "assessment_status": status,
        "deadline_passed": deadline_passed,
        "source_url": str(payload.source_url) if payload.source_url else None,
        "warnings": warnings,
        "next_action": "Buka sumber resmi dan konfirmasi bahwa proyek masih menerima kontributor. Jangan melamar atau mengerjakan tugas sampai status dan syaratnya jelas.",
        "notice": "Penilaian ini bukan verifikasi lowongan, prediksi pendapatan, atau pengajuan lamaran.",
        "checked_at": datetime.now(timezone.utc).isoformat(),
    }
