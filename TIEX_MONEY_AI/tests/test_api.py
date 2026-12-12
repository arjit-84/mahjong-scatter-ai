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
    assert "Hunter Otomatis" in response.text
    assert "runLiveSearch" in response.text
    assert "TIEX AI Worker" in response.text
    assert "prepareWorker" in response.text
    assert "TIEX Task Workbench" in response.text
    assert "analyzeTask" in response.text
    assert "buildTaskPlan" in response.text
    assert "TIEX Daily Work Queue" in response.text
    assert "buildDailyQueue" in response.text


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


def test_payment_requires_manual_confirmation_and_audit(tmp_path, monkeypatch):
    import app.main as module
    monkeypatch.setattr(module, "DB_PATH", tmp_path / "payment.db")
    candidate = client.post("/hunter/v2/candidates", json={"title": "Task data"})
    candidate_id = candidate.json()["id"]
    payment = client.post("/hunter/v2/payments", json={
        "candidate_id": candidate_id, "amount": 150000, "currency": "IDR",
        "reward_kind": "cash", "evidence_url": "https://example.com/bukti",
    })
    assert payment.status_code == 200
    payment_id = payment.json()["id"]
    blocked = client.patch(f"/hunter/v2/payments/{payment_id}/verify", json={
        "status": "verified", "manual_confirmation": False,
    })
    assert blocked.status_code == 400
    approved = client.patch(f"/hunter/v2/payments/{payment_id}/verify", json={
        "status": "verified", "manual_confirmation": True, "note": "Sudah dicek manual",
    })
    assert approved.status_code == 200
    assert client.get("/hunter/v2/payments?status=verified").json()[0]["id"] == payment_id
    actions = [x["action"] for x in client.get("/hunter/v2/audit").json()]
    assert "recorded_pending" in actions
    assert "manually_verified" in actions


def test_evidence_urls_saved(tmp_path, monkeypatch):
    import app.main as module
    monkeypatch.setattr(module, "DB_PATH", tmp_path / "evidence.db")
    created = client.post("/hunter/v2/candidates", json={
        "title": "Peluang bukti", "evidence_urls": ["https://example.com/source"],
    })
    assert created.status_code == 200
    detail = client.get(f"/hunter/v2/candidates/{created.json()['id']}")
    assert detail.json()["evidence_urls"] == ["https://example.com/source"]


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


def test_discovery_directory_has_indonesia_sources():
    response = client.get("/hunter/v2/discovery")
    assert response.status_code == 200
    data = response.json()
    assert data["country"] == "Indonesia"
    assert data["mode"] == "curated_directory"
    assert any(item["id"] == "adwa" for item in data["sources"])
    assert "not a live job feed" in data["notice"]


def test_discovery_category_filter():
    response = client.get("/hunter/v2/discovery?category=AI")
    assert response.status_code == 200
    assert all("AI" in item["category"] or "AI" in item["name"]
               for item in response.json()["sources"])


def test_discovery_source_records_include_safety_metadata():
    response = client.get("/hunter/v2/discovery")
    assert response.status_code == 200
    sources = response.json()["sources"]
    assert len(sources) >= 5
    assert all(item.get("automation_policy") for item in sources)
    assert all(item.get("source_checked") == "2026-12-12" for item in sources)
    mindrift = next(item for item in sources if item["id"] == "mindrift")
    assert "Payoneer" in mindrift["payout"]


def test_bca_wallet_pending_then_manual_received(tmp_path, monkeypatch):
    import app.main as module
    monkeypatch.setattr(module, "DB_PATH", tmp_path / "wallet.db")
    info = client.get("/wallet/bca")
    assert info.status_code == 200
    assert info.json()["swift_code"] == "CENAIDJA"

    created = client.post("/wallet/entries", json={
        "platform": "Example platform", "gross_amount": 25,
        "currency": "USD", "fee_amount": 2,
    })
    assert created.status_code == 200
    entry_id = created.json()["id"]
    assert client.get("/wallet/summary").json()["bca_received_total_idr"] == 0

    received = client.patch(f"/wallet/entries/{entry_id}/received", json={
        "net_amount_idr": 350000, "bank_reference": "TEST-123",
    })
    assert received.status_code == 200
    summary = client.get("/wallet/summary").json()
    assert summary["bca_received_count"] == 1
    assert summary["bca_received_total_idr"] == 350000


def test_wallet_entry_not_found(tmp_path, monkeypatch):
    import app.main as module
    monkeypatch.setattr(module, "DB_PATH", tmp_path / "wallet-missing.db")
    response = client.patch("/wallet/entries/missing/received", json={
        "net_amount_idr": 100000,
    })
    assert response.status_code == 404


def test_profile_saved_and_reused_locally(tmp_path, monkeypatch):
    import app.main as module
    monkeypatch.setattr(module, "DB_PATH", tmp_path / "profile.db")
    saved = client.put("/profile", json={
        "display_name": "Contoh Pengguna", "country": "Indonesia",
        "languages": "Indonesia, English dasar",
        "skills": "transkripsi, riset web",
        "experience": "Pengalaman administrasi",
        "device": "Android",
    })
    assert saved.status_code == 200
    profile = client.get("/profile")
    assert profile.status_code == 200
    assert profile.json()["display_name"] == "Contoh Pengguna"
    assert profile.json()["skills"] == "transkripsi, riset web"



def test_live_hunter_filters_and_scores_public_jobs(monkeypatch):
    import time
    import app.live_hunter as hunter
    monkeypatch.setitem(hunter._CACHE, "at", time.time())
    monkeypatch.setitem(hunter._CACHE, "jobs", [{
        "id": 123, "jobTitle": "Indonesian AI Data Annotator",
        "companyName": "Example Labs", "jobGeo": "Indonesia",
        "jobExcerpt": "Review and label Indonesian language data for AI.",
        "jobDescription": "Remote task. Smartphone or computer may be used.",
        "url": "https://jobicy.com/jobs/example-annotator",
        "pubDate": "2026-12-11T10:00:00Z",
        "salaryMin": 10, "salaryMax": 20,
        "salaryCurrency": "USD", "salaryPeriod": "hourly",
    }])
    response = client.get("/hunter/v2/live-search?role=ai&device=phone")
    assert response.status_code == 200
    data = response.json()
    assert data["mode"] == "live_public_api"
    assert data["count"] == 1
    assert data["results"][0]["company"] == "Example Labs"
    assert data["results"][0]["region_status"] == "perlu_verifikasi"
    assert data["results"][0]["match_score"] > 0
    assert data["results"][0]["source"] == "Jobicy"


def test_live_hunter_rejects_invalid_filters():
    assert client.get("/hunter/v2/live-search?role=unknown").status_code == 422
    assert client.get("/hunter/v2/live-search?device=drone").status_code == 422


def test_verified_leads_include_employer_application_page():
    response = client.get("/hunter/v2/verified-leads")
    assert response.status_code == 200
    data = response.json()
    assert data["count"] >= 1
    lead = next(item for item in data["results"] if item["company"] == "TSMG")
    assert "Indonesia" in lead["location"]
    assert lead["apply_url"].startswith("https://jobs.lever.co/tsmg/")
    assert lead["review_required"] is True
    assert lead["auto_apply_supported"] is False


def test_dashboard_exposes_verified_leads_panel():
    response = client.get("/")
    assert response.status_code == 200
    assert "TIEX Verified Job Leads" in response.text
    assert "loadVerifiedLeads" in response.text
