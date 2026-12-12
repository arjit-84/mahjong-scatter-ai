from app.auto_apply import evaluate_submission


def test_auto_apply_fails_closed_without_official_adapter(monkeypatch):
    monkeypatch.delenv("TIEX_AUTO_APPLY_ENABLED", raising=False)
    monkeypatch.delenv("TIEX_AUTO_APPLY_PLATFORMS", raising=False)
    result = evaluate_submission(platform="Example")
    assert result["can_submit_automatically"] is False
    assert result["status"] == "blocked"
    assert result["manual_review_required"] is True


def test_auto_apply_requires_platform_allowlist_and_policy(monkeypatch):
    monkeypatch.setenv("TIEX_AUTO_APPLY_ENABLED", "1")
    monkeypatch.setenv("TIEX_AUTO_APPLY_PLATFORMS", "example")
    result = evaluate_submission(
        platform="Example", adapter_available=True,
        platform_allows_automation=True,
    )
    assert result["can_submit_automatically"] is True


def test_auto_apply_blocks_assessments_and_sensitive_fields(monkeypatch):
    monkeypatch.setenv("TIEX_AUTO_APPLY_ENABLED", "1")
    monkeypatch.setenv("TIEX_AUTO_APPLY_PLATFORMS", "example")
    result = evaluate_submission(
        platform="Example", adapter_available=True,
        platform_allows_automation=True, requires_assessment=True,
        sensitive_fields=["otp", "ktp"],
    )
    assert result["can_submit_automatically"] is False
    assert any("asesmen" in reason for reason in result["reasons"])
    assert any("Data sensitif" in reason for reason in result["reasons"])
