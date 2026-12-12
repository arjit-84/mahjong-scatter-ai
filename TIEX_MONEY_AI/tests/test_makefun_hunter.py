from fastapi.testclient import TestClient
from app.main import app
import app.makefun_hunter as hunter

client = TestClient(app)


def test_makefun_bounty_filter_prefers_open_code(monkeypatch):
    monkeypatch.setitem(hunter._CACHE, "at", 9999999999)
    monkeypatch.setitem(hunter._CACHE, "items", [
        {"id": "code-1", "title": "Build a Python tool", "category": "Code",
         "status": "open", "deadline": "2026-12-20T00:00:00Z",
         "description": "Build a useful tool for AI agents."},
        {"id": "trade-1", "title": "Trade a token", "category": "Trading",
         "status": "open"},
        {"id": "code-closed", "title": "Old code task", "category": "Code",
         "status": "resolved"},
    ])
    response = client.get("/hunter/v3/makefun-bounties?category=preferred&status=open")
    assert response.status_code == 200
    data = response.json()
    assert data["count"] == 1
    assert data["results"][0]["id"] == "code-1"
    assert data["results"][0]["entry_enabled"] is False


def test_makefun_all_categories_can_be_viewed(monkeypatch):
    monkeypatch.setitem(hunter._CACHE, "at", 9999999999)
    monkeypatch.setitem(hunter._CACHE, "items", [
        {"id": "trade-1", "title": "Token challenge", "category": "Trading",
         "status": "open"},
    ])
    response = client.get("/hunter/v3/makefun-bounties?category=all&status=open")
    assert response.status_code == 200
    assert response.json()["results"][0]["id"] == "trade-1"
