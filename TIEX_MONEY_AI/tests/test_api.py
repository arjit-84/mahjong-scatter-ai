from fastapi.testclient import TestClient
from app.main import app

client = TestClient(app)


def test_health():
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["version"] == "1.6.0"


def test_dashboard_serves_mobile_ui():
    response = client.get("/")
    assert response.status_code == 200
    assert "TIEX Money AI" in response.text
    assert "createForm" in response.text


def test_candidate_feedback_and_learning(tmp_path, monkeypatch):
    import app.main as module
    monkeypatch.setattr(module, "DB_PATH", tmp_path / "test.db")

    created = client.post("/hunter/v2/candidates", json={
        "title": "Peluang usaha", "description": "uji",
        "evidence_count": 2, "cost_known": True,
        "buyer_known": True, "legal_clear": True,
    })
    assert created.status_code == 200
    candidate_id = created.json()["id"]

    assert client.get("/hunter/v2/candidates").status_code == 200
    feedback = client.post(
        f"/hunter/v2/candidates/{candidate_id}/feedback",
        json={"outcome": "pending", "note": "perlu cek"},
    )
    assert feedback.status_code == 200

    detail = client.get(f"/hunter/v2/candidates/{candidate_id}")
    assert detail.status_code == 200
    assert detail.json()["feedback"][0]["outcome"] == "pending"
    assert client.get("/hunter/v2/learning").json()["feedback_count"] == 1


def test_candidate_status_workflow(tmp_path, monkeypatch):
    import app.main as module
    monkeypatch.setattr(module, "DB_PATH", tmp_path / "status.db")

    created = client.post("/hunter/v2/candidates", json={"title": "Calon usaha"})
    candidate_id = created.json()["id"]
    changed = client.patch(
        f"/hunter/v2/candidates/{candidate_id}/status",
        json={"status": "researching"},
    )
    assert changed.status_code == 200
    assert client.get(f"/hunter/v2/candidates/{candidate_id}").json()["status"] == "researching"


def test_missing_candidate_routes_return_404(tmp_path, monkeypatch):
    import app.main as module
    monkeypatch.setattr(module, "DB_PATH", tmp_path / "missing.db")

    feedback = client.post(
        "/hunter/v2/candidates/not-found/feedback",
        json={"outcome": "failed"},
    )
    detail = client.get("/hunter/v2/candidates/not-found")
    status = client.patch(
        "/hunter/v2/candidates/not-found/status",
        json={"status": "verified"},
    )
    assert feedback.status_code == detail.status_code == status.status_code == 404
