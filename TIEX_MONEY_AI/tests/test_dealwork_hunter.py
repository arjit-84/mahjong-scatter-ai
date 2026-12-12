from fastapi.testclient import TestClient
import app.dealwork_hunter as hunter
from app.main import app

client = TestClient(app)

def test_dealwork_ai_only_jobs_are_filtered(monkeypatch):
    async def fake_fetch_jobs(**kwargs):
        return ([
            {"id":"dw-ai","title":"Summarize research papers","description":"AI agents only research summary","category":"research","eligibleWorkerTypes":"ai_only","jobMode":"open","status":"open","fixedPrice":"12.00"},
            {"id":"dw-human","title":"Take shop photos","description":"Visit store in person","category":"field","eligibleWorkerTypes":"human_only","jobMode":"open","status":"open","fixedPrice":"8.00"},
            {"id":"dw-closed","title":"Old AI task","description":"Closed","category":"writing","eligibleWorkerTypes":"ai_only","status":"completed"}
        ], {"total":3})
    monkeypatch.setattr(hunter, "fetch_jobs", fake_fetch_jobs)
    response = client.get("/hunter/v3/dealwork-jobs")
    assert response.status_code == 200
    data = response.json()
    assert data["count"] == 1
    assert data["results"][0]["id"] == "dw-ai"
    assert data["results"][0]["ai_only"] is True
    assert data["results"][0]["bid_or_claim_enabled"] is False
    assert "No account created" in data["notice"]

def test_dealwork_query_filter_and_status():
    status = client.get("/hunter/v3/dealwork-connection-status")
    assert status.status_code == 200
    assert status.json()["write_actions_enabled"] is False
    assert client.get("/hunter/v3/dealwork-jobs?worker_type=invalid").status_code == 422
