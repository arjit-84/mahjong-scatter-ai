"""Live public remote-job discovery via Jobicy's documented public API."""
from datetime import datetime, timezone
from html import unescape
import re
import time

import httpx
from fastapi import APIRouter, Query, HTTPException

router = APIRouter()
_CACHE = {"at": 0.0, "jobs": []}
CACHE_SECONDS = 900
API_URL = "https://jobicy.com/api/jobs"

ROLE_TERMS = {
    "ai": ["ai trainer", "ai evaluator", "data annotation", "ai training", "llm", "language specialist", "annotation", "annotator", "data annotator", "data labeling", "machine learning"],
    "transcription": ["transcription", "transcriber", "voice", "speech", "linguist", "audio"],
    "data": ["data entry", "web research", "research assistant", "data collection", "virtual assistant", "internet research"],
    "photo": ["photo", "image collection", "data collection", "field data", "image annotation"],
}
# Prevent broad mentions of AI in marketing/sales roles from being treated as AI task work.
ROLE_EXCLUDED_TITLE_TERMS = {
    "ai": ["growth", "marketing", "sales", "business development", "account executive",
           "demand generation", "seo", "social media", "brand strategist", "public relations"],
}

def _plain(value):
    text = re.sub(r"<[^>]+>", " ", str(value or ""))
    return re.sub(r"\s+", " ", unescape(text)).strip()

def _match_terms(job, terms):
    haystack = " ".join([job.get("jobTitle", ""), job.get("jobExcerpt", ""),
                         job.get("jobDescription", ""), " ".join(job.get("jobIndustry") or [])]).lower()
    return any(term in haystack for term in terms)

def _role_matches(job, role):
    title = _plain(job.get("jobTitle")).lower()
    if any(term in title for term in ROLE_EXCLUDED_TITLE_TERMS.get(role, [])):
        return False
    return _match_terms(job, ROLE_TERMS[role])

def _region_status(geo):
    value = str(geo or "").lower()
    if any(x in value for x in ["indonesia", "worldwide", "anywhere", "global", "asia", "apac"]):
        return "perlu_verifikasi"
    return "tidak_jelas"

def _normalize(job, role, device):
    title = _plain(job.get("jobTitle"))
    excerpt = _plain(job.get("jobExcerpt"))
    description = _plain(job.get("jobDescription"))
    geo = _plain(job.get("jobGeo"))
    text = (title + " " + excerpt + " " + description).lower()
    region = _region_status(geo)
    role_match = _role_matches(job, role)
    phone_terms = ["mobile", "smartphone", "android", "phone", "ios", "mobile app"]
    device_status = "tidak_diketahui"
    if any(term in text for term in phone_terms):
        device_status = "ada_petunjuk_hp"
    elif any(term in text for term in ["computer", "desktop", "laptop", "pc", "software", "coding"]):
        device_status = "kemungkinan_perlu_komputer"
    score = 0
    reasons = []
    if role_match:
        score += 45
        reasons.append("Judul/deskripsi cocok dengan jenis pekerjaan")
    if "indonesia" in geo.lower():
        score += 30
        reasons.append("Lokasi Indonesia disebut pada listing")
    elif any(x in geo.lower() for x in ["worldwide", "anywhere", "global", "asia", "apac"]):
        score += 18
        reasons.append("Wilayah luas; penerimaan Indonesia wajib diperiksa")
    if device_status == "ada_petunjuk_hp":
        score += 15
        reasons.append("Ada petunjuk penggunaan perangkat mobile")
    elif device_status == "tidak_diketahui":
        score += 5
        reasons.append("Persyaratan perangkat belum jelas")
    if job.get("salaryMin") or job.get("salaryMax"):
        score += 5
        reasons.append("Informasi gaji dicantumkan")
    if job.get("pubDate"):
        score += 5
        reasons.append("Tanggal publikasi tersedia")
    salary = None
    if job.get("salaryMin") or job.get("salaryMax"):
        salary = {"min": job.get("salaryMin"), "max": job.get("salaryMax"),
                  "currency": job.get("salaryCurrency"), "period": job.get("salaryPeriod")}
    return {
        "id": str(job.get("id") or job.get("url") or title),
        "title": title, "company": _plain(job.get("companyName")),
        "location": geo, "region_status": region,
        "excerpt": excerpt[:600], "description": description[:3500],
        "url": job.get("url"), "source": "Jobicy",
        "source_url": "https://jobicy.com/jobs-rss-feed",
        "published_at": job.get("pubDate"), "job_type": job.get("jobType") or [],
        "salary": salary, "device_status": device_status,
        "match_score": min(score, 100), "match_reasons": reasons,
        "review_required": True,
        "warning": "Kecocokan otomatis awal, bukan jaminan diterima. Pastikan Indonesia, perangkat, status aktif, dan payout pada halaman resmi."
    }

@router.get("/hunter/v2/live-search")
async def live_search(role: str = Query("ai", pattern="^(ai|transcription|data|photo)$"),
                      device: str = Query("phone", pattern="^(phone|any|computer)$"),
                      limit: int = Query(30, ge=1, le=100)):
    now = time.time()
    if now - _CACHE["at"] > CACHE_SECONDS:
        try:
            async with httpx.AsyncClient(timeout=18.0, headers={"User-Agent": "TIEX-Money-AI/1.0 (personal job discovery; contact via repository)"}) as client:
                response = await client.get(API_URL, params={"count": 100, "geo": "indonesia"})
                response.raise_for_status()
                data = response.json()
                jobs = data.get("jobs", []) if isinstance(data, dict) else []
                _CACHE["jobs"] = jobs
                _CACHE["at"] = now
        except (httpx.HTTPError, ValueError) as exc:
            if not _CACHE["jobs"]:
                raise HTTPException(status_code=502, detail=f"Sumber lowongan sementara tidak dapat diakses: {type(exc).__name__}")
    jobs = _CACHE["jobs"]
    results = []
    for job in jobs:
        item = _normalize(job, role, device)
        # The API country filter is a first gate; keep broad-region listings only when explicitly marked.
        geo = item["location"].lower()
        if not any(x in geo for x in ["indonesia", "worldwide", "anywhere", "global", "asia", "apac"]):
            continue
        if not _role_matches(job, role):
            continue
        if device == "phone" and item["device_status"] == "kemungkinan_perlu_komputer":
            item["match_score"] = max(0, item["match_score"] - 20)
            item["match_reasons"].append("Kemungkinan perlu komputer; prioritas HP diturunkan")
        elif device == "computer" and item["device_status"] == "ada_petunjuk_hp":
            item["match_score"] = max(0, item["match_score"] - 5)
        results.append(item)
    results.sort(key=lambda x: (x["match_score"], x.get("published_at") or ""), reverse=True)
    return {
        "mode": "live_public_api",
        "source": "Jobicy",
        "source_url": "https://jobicy.com/jobs-rss-feed",
        "checked_at": datetime.now(timezone.utc).isoformat(),
        "cache_seconds": CACHE_SECONDS,
        "role": role, "device": device,
        "count": len(results[:limit]), "results": results[:limit],
        "notice": "Lowongan diambil dari API publik Jobicy. TIEX memberi pemeringkatan awal; setiap listing wajib diperiksa manual. Worldwide/Asia tidak otomatis berarti Indonesia diterima."
    }
