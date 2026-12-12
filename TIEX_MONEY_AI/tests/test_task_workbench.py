from fastapi.testclient import TestClient
from app.main import app

client = TestClient(app)


def test_prepare_task_extracts_requirements_and_does_not_submit():
    response = client.post("/worker/task/prepare", json={
        "platform": "Demo platform",
        "brief": "Please deliver 20 rows in CSV format by deadline Friday. Payment reward is 25 USD."
    })
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "human_policy_check"
    labels = {item["label"] for item in data["requirements"]}
    assert "Jumlah item" in labels
    assert "Format keluaran" in labels
    assert "Pembayaran" in labels
    assert "belum membuat akun" in data["work_package"]


def test_prepare_task_flags_human_only_test_and_deposit():
    response = client.post("/worker/task/prepare", json={
        "platform": "Example",
        "brief": "This is a human only qualification test. Do not use AI. Pay a registration fee to unlock the task."
    })
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "do_not_auto_work"
    assert len(data["risk_flags"]) >= 3


def test_prepare_task_rejects_short_brief():
    response = client.post("/worker/task/prepare", json={
        "platform": "Example", "brief": "Too short"
    })
    assert response.status_code == 422
