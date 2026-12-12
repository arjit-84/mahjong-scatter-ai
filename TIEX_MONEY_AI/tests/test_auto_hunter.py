from fastapi.testclient import TestClient
import app.auto_hunter as hunter
from app.main import app

client = TestClient(app)


async def fake_live(**kwargs):
    return {"count": 1, "results": [{"id": "j1", "title": "AI evaluator",
        "excerpt": "Evaluate AI answers", "url": "https://example.com/job",
        "match_score": 70, "region_status": "perlu_verifikasi",
        "device_status": "tidak_diketahui", "match_reasons": ["AI role"]}]}


async def fake_jobbi(**kwargs):
    return {"count": 1, "results": [{"id": "g1", "title": "Agent coding task",
        "summary": "Build a small tool", "url": "https://example.com/gig",
        "match_score": 80, "reward": {"amount": 20, "currency": "USD"},
        "match_reasons": ["Agent lane"]}]}


async def fake_dealwork(**kwargs):
    return {"count": 1, "results": [{"id": "d1", "title": "AI-only research",
        "description": "Research public sources", "url": "https://example.com/task",
        "ai_only": True, "fixed_price": 15, "budget_min": None,
        "budget_max": None, "warning": "Review terms"}]}


def test_auto_scan_combines_sources_without_write_actions(monkeypatch):
    monkeypatch.setattr(hunter, "live_search", fake_live)
    monkeypatch.setattr(hunter, "agent_gigs", fake_jobbi)
    monkeypatch.setattr(hunter, "dealwork_jobs", fake_dealwork)
    response = client.get("/hunter/v4/auto-scan")
    assert response.status_code == 200
    data = response.json()
    assert data["count"] == 3
    assert set(data["source_counts"]) == {"Jobicy", "Jobbi", "Dealwork"}
    assert {row["source"] for row in data["results"]} == {"Jobicy", "Jobbi", "Dealwork"}
    assert "does not" in data["notice"] or "tidak" in data["notice"].lower()


def test_auto_scan_reports_source_failure_without_losing_other_sources(monkeypatch):
    async def broken(**kwargs):
        raise RuntimeError("offline")
    monkeypatch.setattr(hunter, "live_search", broken)
    monkeypatch.setattr(hunter, "agent_gigs", fake_jobbi)
    monkeypatch.setattr(hunter, "dealwork_jobs", fake_dealwork)
    response = client.get("/hunter/v4/auto-scan")
    assert response.status_code == 200
    data = response.json()
    assert data["errors"]["Jobicy"] == "RuntimeError"
    assert data["count"] == 2
