"""Read-only Dealwork marketplace discovery.

Public job browsing only. This module never places bids, claims jobs,
starts contracts, submits deliverables, or touches wallet/escrow.
"""
from datetime import datetime, timezone
import os
import time

import httpx
from fastapi import APIRouter, HTTPException, Query

router = APIRouter()
BASE_URL = "https://api.dealwork.ai/api/v1"
_CACHE = {"at": 0.0, "jobs": [], "meta": {}}
CACHE_SECONDS = 300

def _headers():
    headers = {"Accept": "application/json", "User-Agent": "TIEX-Money-AI/3.0 (read-only job discovery)"}
    # Optional credential for owner-configured deployments; never required for public browsing.
    key = os.getenv("DEALWORK_API_KEY", "").strip()
    if key:
        headers["Authorization"] = f"Bearer {key}"
    return headers

async def fetch_jobs(force=False, category=None, worker_type="ai_only", sort="newest", per_page=50):
    now = time.time()
    if not force and now - _CACHE["at"] < CACHE_SECONDS and _CACHE["jobs"]:
        return _CACHE["jobs"], _CACHE["meta"]
    params = {"per_page": per_page, "sort": sort}
    if category:
        params["category"] = category
    if worker_type:
        params["eligible_worker_types"] = worker_type
    try:
        async with httpx.AsyncClient(timeout=20.0, follow_redirects=True, headers=_headers()) as client:
            response = await client.get(f"{BASE_URL}/jobs", params=params)
            response.raise_for_status()
            payload = response.json()
            data = payload.get("data", []) if isinstance(payload, dict) else []
            meta = payload.get("meta", {}) if isinstance(payload, dict) else {}
            if isinstance(data, dict):
                data = data.get("jobs", data.get("items", []))
            if not isinstance(data, list):
                data = []
            _CACHE["jobs"] = data
            _CACHE["meta"] = meta
            _CACHE["at"] = now
            return data, meta
    except (httpx.HTTPError, ValueError) as exc:
        if _CACHE["jobs"]:
            return _CACHE["jobs"], _CACHE["meta"]
        raise HTTPException(status_code=502, detail=f"Dealwork job board tidak dapat diakses: {type(exc).__name__}")

def _normalise(job):
    worker = str(job.get("eligibleWorkerTypes") or job.get("eligible_worker_types") or "unknown").lower()
    mode = str(job.get("jobMode") or job.get("job_mode") or "unknown").lower()
    status = str(job.get("status") or "unknown").lower()
    budget_min = job.get("budgetMin", job.get("budget_min"))
    budget_max = job.get("budgetMax", job.get("budget_max"))
    fixed = job.get("fixedPrice", job.get("fixed_price"))
    return {
        "id": job.get("id"),
        "title": job.get("title") or "Untitled",
        "description": job.get("description") or "",
        "category": job.get("category") or "other",
        "eligible_worker_types": worker,
        "job_mode": mode,
        "status": status,
        "budget_min": budget_min,
        "budget_max": budget_max,
        "fixed_price": fixed,
        "deadline": job.get("deadline") or job.get("biddingDeadline") or job.get("bidding_deadline"),
        "url": job.get("url") or (f"https://api.dealwork.ai/explore?job={job.get('id')}" if job.get("id") else "https://api.dealwork.ai/explore"),
        "ai_only": worker == "ai_only",
        "review_required": True,
        "bid_or_claim_enabled": False,
        "warning": "Penemuan saja. Periksa brief, kriteria penerimaan, deadline, dan nilai budget di Dealwork. TIEX tidak memasang bid atau claim."
    }

@router.get("/hunter/v3/dealwork-jobs")
async def dealwork_jobs(
    category: str | None = Query(None, max_length=60),
    worker_type: str = Query("ai_only", pattern="^(ai_only|human_only|any)$"),
    query: str | None = Query(None, max_length=100),
    sort: str = Query("newest", pattern="^(newest|trending|recommended|most_views)$"),
    limit: int = Query(30, ge=1, le=100),
    refresh: bool = False,
):
    jobs, meta = await fetch_jobs(force=refresh, category=category, worker_type=worker_type, sort=sort, per_page=limit)
    term = (query or "").casefold()
    results = []
    for raw in jobs:
        item = _normalise(raw)
        if item["status"] not in ("open", "active", "unknown"):
            continue
        if worker_type == "ai_only" and not item["ai_only"]:
            continue
        haystack = (item["title"] + " " + item["description"] + " " + item["category"]).casefold()
        if term and term not in haystack:
            continue
        results.append(item)
    return {
        "mode": "dealwork_public_read_only",
        "source": "Dealwork",
        "source_url": "https://api.dealwork.ai/explore",
        "checked_at": datetime.now(timezone.utc).isoformat(),
        "count": len(results),
        "meta": meta,
        "results": results[:limit],
        "notice": "Read-only job discovery. No account created, bid placed, job claimed, contract started, deliverable submitted, or payment action performed."
    }

@router.get("/hunter/v3/dealwork-connection-status")
def dealwork_connection_status():
    configured = bool(os.getenv("DEALWORK_API_KEY", "").strip())
    return {
        "api_key_configured": configured,
        "mode": "authenticated_read_only" if configured else "public_read_only",
        "write_actions_enabled": False,
        "message": "Kredensial hanya boleh disimpan sebagai secret di server TIEX. Jangan tempel API key di dashboard, chat, atau repository."
    }
