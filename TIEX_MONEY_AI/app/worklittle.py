"""Worklittle integration: free, non-submitting connectivity test only.

The test payload contains no applicant data and never submits an application.
Real application submission is intentionally not implemented here.
"""
import os
import httpx

API_BASE = "https://api.worklittle.com"


class WorklittleNotConfigured(RuntimeError):
    pass


def run_free_test() -> dict:
    api_key = os.getenv("WORKLITTLE_API_KEY", "").strip()
    if not api_key:
        raise WorklittleNotConfigured(
            "WORKLITTLE_API_KEY belum disetel sebagai secret server."
        )
    response = httpx.post(
        f"{API_BASE}/v1/apply",
        headers={
            "Authorization": f"Bearer {api_key}",
            "Content-Type": "application/json",
            "User-Agent": "TIEX-Money-AI/2.5",
        },
        json={"test": True},
        timeout=35.0,
    )
    if response.status_code >= 400:
        # Never include request headers or secrets in surfaced errors.
        raise RuntimeError(
            f"Worklittle test gagal: HTTP {response.status_code}. "
            "Periksa scope jobs:apply dan status API key."
        )
    data = response.json()
    return {
        "provider": "Worklittle",
        "mode": "free_test_only",
        "status": data.get("status", "unknown"),
        "session_id": data.get("session_id"),
        "status_url": data.get("status_url"),
        "next_step": data.get("next_step"),
        "application_submitted": False,
        "personal_data_sent": False,
        "note": "Uji koneksi gratis; tidak mengirim lamaran ke perusahaan.",
    }
