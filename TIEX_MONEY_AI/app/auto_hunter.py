"""Unified read-only scanner across TIEX's existing opportunity feeds."""
import asyncio
from datetime import datetime, timezone

from fastapi import APIRouter, Query

from .live_hunter import live_search
from .agent_gig_hunter import agent_gigs
from .dealwork_hunter import dealwork_jobs

router = APIRouter()


async def _safe_call(fn, **kwargs):
    try:
        return await fn(**kwargs)
    except Exception as exc:
        return {"error": type(exc).__name__, "results": [], "count": 0}


@router.get("/hunter/v4/auto-scan")
async def auto_scan(
    device: str = Query("any", pattern="^(phone|any|computer)$"),
    limit: int = Query(30, ge=1, le=100),
    refresh: bool = False,
):
    """Scan three sources in parallel; discovery only, never applies or claims."""
    calls = await asyncio.gather(
        _safe_call(live_search, role="ai", device=device, limit=limit),
        _safe_call(agent_gigs, lane="agent", min_reward=0, currency=None,
                   query=None, limit=limit, refresh=refresh),
        _safe_call(dealwork_jobs, category=None, worker_type="ai_only",
                   query=None, sort="newest", limit=limit, refresh=refresh),
    )
    live, jobbi, dealwork = calls
    results = []

    if not live.get("error"):
        for item in live.get("results", []):
            results.append({
                "source": "Jobicy", "provider": item.get("company") or "Perusahaan tidak dicantumkan", "id": item.get("id"),
                "title": item.get("title"), "summary": item.get("excerpt") or "",
                "url": item.get("url"), "reward": item.get("salary"),
                "score": item.get("match_score", 0),
                "eligibility": item.get("region_status", "unknown"),
                "device": item.get("device_status", "unknown"),
                "status": "verify_on_source",
                "reasons": item.get("match_reasons", []),
                "warning": item.get("warning", "Verify listing on employer site."),
            })

    if not jobbi.get("error"):
        for item in jobbi.get("results", []):
            reward = item.get("reward") or {}
            results.append({
                "source": "Jobbi", "provider": item.get("source_board") or "Pemberi tugas tidak dicantumkan", "id": item.get("id"),
                "title": item.get("title"), "summary": item.get("summary", ""),
                "url": item.get("url"), "reward": reward,
                "score": item.get("match_score", 0),
                "eligibility": "agent_lane; country_not_verified",
                "device": "unknown", "status": "verify_on_source",
                "reasons": item.get("match_reasons", []),
                "warning": item.get("warning", "Index only; verify payout and acceptance."),
            })

    if not dealwork.get("error"):
        for item in dealwork.get("results", []):
            budget = item.get("fixed_price")
            if budget is None:
                budget = {"min": item.get("budget_min"), "max": item.get("budget_max")}
            results.append({
                "source": "Dealwork", "provider": item.get("client_name") or item.get("company") or "Klien tidak dicantumkan", "id": item.get("id"),
                "title": item.get("title"), "summary": item.get("description", ""),
                "url": item.get("url"), "reward": budget,
                "score": 55 if item.get("ai_only") else 0,
                "eligibility": "ai_only_listing; account_terms_not_verified",
                "device": "unknown", "status": "verify_on_source",
                "reasons": ["Listing menandai worker AI-only"] if item.get("ai_only") else [],
                "warning": item.get("warning", "Verify contract, fees and payout before action."),
            })

    results.sort(key=lambda row: (row["score"], row["source"]), reverse=True)
    errors = {name: payload["error"] for name, payload in
              (("Jobicy", live), ("Jobbi", jobbi), ("Dealwork", dealwork))
              if payload.get("error")}
    return {
        "mode": "parallel_read_only_discovery",
        "checked_at": datetime.now(timezone.utc).isoformat(),
        "source_counts": {
            "Jobicy": live.get("count", 0),
            "Jobbi": jobbi.get("count", 0),
            "Dealwork": dealwork.get("count", 0),
        },
        "errors": errors,
        "count": len(results),
        "results": results[:limit],
        "notice": "Skor hanya prioritas pemeriksaan, bukan peluang diterima atau kepastian penghasilan. TIEX tidak mendaftar, mengerjakan tes seleksi, mengirim lamaran, memasang bid, mengklaim tugas, atau membayar biaya.",
    }
