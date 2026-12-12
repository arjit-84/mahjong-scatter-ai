"""Safe Auto Apply adapter gate.

No platform is enabled until TIEX has a documented official submission API
and a reviewed adapter. Browser-form automation is deliberately not treated
as an approved submission channel.
"""
import os

SENSITIVE_FIELDS = {
    "password", "otp", "pin", "national_id", "ktp", "bank_account",
    "full_card_number", "security_answer",
}


def enabled_platforms() -> set[str]:
    raw = os.getenv("TIEX_AUTO_APPLY_PLATFORMS", "")
    return {part.strip().casefold() for part in raw.split(",") if part.strip()}


def evaluate_submission(*, platform: str, adapter_available: bool = False,
                        platform_allows_automation: bool = False,
                        requires_assessment: bool = False,
                        sensitive_fields: list[str] | None = None) -> dict:
    """Fail closed unless a reviewed official adapter and policy checks exist."""
    reasons = []
    enabled = enabled_platforms()
    name = platform.strip().casefold()
    if os.getenv("TIEX_AUTO_APPLY_ENABLED", "").casefold() not in {"1", "true", "yes"}:
        reasons.append("Auto Apply belum diaktifkan pada konfigurasi server.")
    if name not in enabled:
        reasons.append("Platform belum masuk daftar integrasi resmi yang disetujui.")
    if not adapter_available:
        reasons.append("Belum ada adapter pengiriman resmi untuk platform ini.")
    if not platform_allows_automation:
        reasons.append("Izin otomatisasi dari aturan platform belum terverifikasi.")
    if requires_assessment:
        reasons.append("Tes atau asesmen seleksi harus dikerjakan sendiri.")
    supplied = {str(item).strip().casefold() for item in (sensitive_fields or [])}
    blocked = sorted(supplied & SENSITIVE_FIELDS)
    if blocked:
        reasons.append("Data sensitif tidak boleh dikirim otomatis: " + ", ".join(blocked))
    return {
        "platform": platform,
        "can_submit_automatically": not reasons,
        "status": "ready" if not reasons else "blocked",
        "reasons": reasons,
        "manual_review_required": True,
        "note": "TIEX hanya boleh mengirim melalui API resmi dengan adapter yang ditinjau. Tidak ada lamaran yang dikirim oleh pemeriksaan ini."
    }
