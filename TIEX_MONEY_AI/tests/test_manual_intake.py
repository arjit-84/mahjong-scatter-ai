from fastapi.testclient import TestClient
from app.main import app

client = TestClient(app)


def test_manual_intake_flags_open_label_with_expired_deadline():
    response = client.post("/hunter/v4/manual-intake", json={
        "platform": "Braintrust",
        "title": "AI Data Collection Contributor",
        "provider": "DataMundi",
        "location": "Indonesia",
        "task_summary": "Take high-quality smartphone photos of everyday objects and submit required metadata.",
        "compensation": "USD 1 per approved asset; roughly USD 18/hour at expected productivity",
        "target_volume": "100-400 approved assets per week",
        "deadline": "2026-10-30",
        "displayed_status": "Accepting Applications",
        "source_url": "https://www.braintrust.com/"
    })
    assert response.status_code == 200
    data = response.json()
    assert data["deadline_passed"] is True
    assert data["assessment_status"] == "conflicting_status_expired_deadline"
    assert any("deadline" in warning.lower() for warning in data["warnings"])


def test_manual_intake_without_deadline_requires_verification():
    response = client.post("/hunter/v4/manual-intake", json={
        "platform": "Braintrust",
        "title": "Example data collection task",
        "task_summary": "Collect and submit photos of everyday objects following the project quality guide."
    })
    assert response.status_code == 200
    assert response.json()["assessment_status"] == "needs_manual_verification"
