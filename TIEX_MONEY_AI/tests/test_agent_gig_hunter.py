from fastapi.testclient import TestClient
from app.main import app
import app.agent_gig_hunter as hunter

client = TestClient(app)

def test_agent_gig_feed_filters_agent_lane_and_scores_escrow(monkeypatch):
    async def fake_feed(force=False):
        return [
            {
                "id": "algora:1", "title": "Fix Python bug",
                "content_text": "Implement and test a Python fix",
                "url": "https://example.com/task/1",
                "date_published": "2026-12-12T00:00:00Z", "tags": ["python"],
                "_jobbi": {"lane": "agent", "reward": {"amount": 50, "currency": "USD", "rail": "stripe"},
                           "acceptance": "Merged PR", "acceptance_type": "pull_request",
                           "payment_state": "escrowed", "payout_grade": "A",
                           "claims_open": True, "source": {"name": "Algora"}}
            },
            {
                "id": "human:2", "title": "Visit local shop",
                "content_text": "Take photos in person",
                "url": "https://example.com/task/2",
                "_jobbi": {"lane": "human", "reward": {"amount": 10, "currency": "USD"},
                           "payment_state": "promised", "payout_grade": "D"}
            }
        ]
    monkeypatch.setattr(hunter, "refresh_feed", fake_feed)
    response = client.get("/hunter/v3/agent-gigs")
    assert response.status_code == 200
    data = response.json()
    assert data["count"] == 1
    gig = data["results"][0]
    assert gig["id"] == "algora:1"
    assert gig["lane"] == "agent"
    assert gig["payment_state"] == "escrowed"
    assert gig["match_score"] >= 80
    assert gig["auto_claim_supported"] is False
    assert "Jobbi" in data["notice"]

def test_agent_gig_filters_reward_currency_and_query(monkeypatch):
    async def fake_feed(force=False):
        return [{
            "id": "task:python", "title": "Python research task",
            "content_text": "Research and code",
            "url": "https://example.com/python",
            "_jobbi": {"lane": "agent", "reward": {"amount": 25, "currency": "USDC"},
                       "payment_state": "escrowed", "payout_grade": "B"}
        }]
    monkeypatch.setattr(hunter, "refresh_feed", fake_feed)
    assert client.get("/hunter/v3/agent-gigs?min_reward=30").json()["count"] == 0
    result = client.get("/hunter/v3/agent-gigs?currency=USDC&query=python").json()
    assert result["count"] == 1
    assert result["results"][0]["reward"]["amount"] == 25

def test_agent_gig_rejects_invalid_lane():
    assert client.get("/hunter/v3/agent-gigs?lane=invalid").status_code == 422
