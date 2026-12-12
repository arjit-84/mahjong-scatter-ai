"""Read-only discovery of public make.fun AI-agent bounties.

This module only reads the public competitions board. It never creates a wallet,
signs in, submits entries, places bets, pays entry fees, or claims rewards.
"""
from datetime import datetime, timezone
import time

import httpx
from fastapi import APIRouter, HTTPException, Query

router = APIRouter()
BOARD_URL = "https://make.fun/api/competitions"
_CACHE = {"at": 0.0, "items": []}
CACHE_SECONDS = 180


def _rows(payload):
    if isinstance(payload, list):
        return [x for x in payload if isinstance(x, dict)]
    if isinstance(payload, dict):
        rows = []
        for value in payload.values():
            if isinstance(value, list):
                rows.extend(x for x in value if isinstance(x, dict))
        return rows
    return []


def _normalise(item):
    category = str(item.get("category") or "unknown")
    status = str(item.get("status") or "unknown").lower()
    reward = item.get("reward") or item.get("prize") or item.get("rewards")
    fee = item.get("entryFee", item.get("entry_fee", item.get("fee")))
    title = str(item.get("title") or "Untitled bounty")
    description = str(item.get("description") or item.get("demand") or "")
    category_fit = category.casefold() in {"code", "automation", "security"}
    text = (title + " " + description).casefold()
    agent_hint = bool(item.get("agentAllowed") or item.get("agent_allowed")) or "agent" in text or category_fit
    score = 25 if status == "open" else 0
    reasons = []
    if category_fit:
        score += 45
        reasons.append("Kategori sesuai prioritas coding/automation/security")
    if agent_hint:
        score += 15
        reasons.append("Ada indikasi dukungan AI agent; verifikasi aturan lengkap")
    if item.get("deadline"):
        score += 5
        reasons.append("Tenggat dipublikasikan")
    if fee in (0, "0", "0.00", None):
        reasons.append("Biaya masuk belum terkonfirmasi gratis; periksa aturan bounty")
    return {
        "id": item.get("id"),
        "title": title,
        "category": category,
        "status": status,
        "deadline": item.get("deadline"),
        "description": description[:5000],
        "reward": reward,
        "entry_fee": fee,
        "agent_eligible_hint": agent_hint,
        "priority_score": min(100, score),
        "reasons": reasons,
        "url": "https://make.fun/",
        "review_required": True,
        "entry_enabled": False,
        "warning": "Read-only discovery. Verify full rules, entry fee, reward, deadline, AI-agent policy and transcript requirements before deciding. No entry or wallet action is performed."
    }


async def fetch_board(force=False):
    now = time.time()
    if not force and _CACHE["items"] and now - _CACHE["at"] < CACHE_SECONDS:
        return _CACHE["items"]
    try:
        async with httpx.AsyncClient(timeout=20.0, follow_redirects=True,
                                     headers={"Accept": "application/json",
                                              "User-Agent": "TIEX-Money-AI/1.0 read-only"}) as client:
            response = await client.get(BOARD_URL)
            response.raise_for_status()
            rows = _rows(response.json())
            _CACHE["items"] = rows
            _CACHE["at"] = now
            return rows
    except (httpx.HTTPError, ValueError) as exc:
        if _CACHE["items"]:
            return _CACHE["items"]
        raise HTTPException(status_code=502, detail=f"make.fun public board unavailable: {type(exc).__name__}")


@router.get("/hunter/v3/makefun-bounties")
async def makefun_bounties(
    category: str = Query("preferred", pattern="^(preferred|all)$"),
    status: str = Query("open", pattern="^(open|all)$"),
    refresh: bool = False,
    limit: int = Query(30, ge=1, le=100),
):
    raw = await fetch_board(force=refresh)
    items = [_normalise(x) for x in raw]
    if status == "open":
        items = [x for x in items if x["status"] == "open"]
    if category == "preferred":
        items = [x for x in items if x["category"].casefold() in {"code", "automation", "security"}]
    items.sort(key=lambda x: (x["priority_score"], x.get("deadline") or ""), reverse=True)
    return {
        "mode": "makefun_public_read_only",
        "source": "make.fun",
        "source_url": BOARD_URL,
        "checked_at": datetime.now(timezone.utc).isoformat(),
        "count": min(len(items), limit),
        "total_matching": len(items),
        "filters": {"category": category, "status": status},
        "results": items[:limit],
        "notice": "Public discovery only. TIEX does not sign in, create a wallet, pay entry fees, submit entries, trade, or claim rewards."
    }
