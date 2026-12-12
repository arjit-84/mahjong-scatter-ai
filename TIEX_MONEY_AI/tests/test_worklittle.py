import pytest
from app import worklittle


def test_worklittle_free_test_sends_only_test_payload(monkeypatch):
    monkeypatch.setenv("WORKLITTLE_API_KEY", "test-secret")
    captured = {}

    class Response:
        status_code = 200
        def json(self):
            return {"status": "completed", "session_id": "test-session"}

    def fake_post(url, headers, json, timeout):
        captured.update(url=url, headers=headers, json=json, timeout=timeout)
        return Response()

    monkeypatch.setattr(worklittle.httpx, "post", fake_post)
    result = worklittle.run_free_test()

    assert captured["url"] == "https://api.worklittle.com/v1/apply"
    assert captured["json"] == {"test": True}
    assert captured["headers"]["Authorization"] == "Bearer test-secret"
    assert result["mode"] == "free_test_only"
    assert result["application_submitted"] is False
    assert result["personal_data_sent"] is False


def test_worklittle_free_test_requires_server_secret(monkeypatch):
    monkeypatch.delenv("WORKLITTLE_API_KEY", raising=False)
    with pytest.raises(worklittle.WorklittleNotConfigured):
        worklittle.run_free_test()


def test_worklittle_api_error_does_not_leak_secret(monkeypatch):
    monkeypatch.setenv("WORKLITTLE_API_KEY", "never-print-this")

    class Response:
        status_code = 403

    def fake_post(*args, **kwargs):
        return Response()

    monkeypatch.setattr(worklittle.httpx, "post", fake_post)
    with pytest.raises(RuntimeError) as error:
        worklittle.run_free_test()
    assert "never-print-this" not in str(error.value)
