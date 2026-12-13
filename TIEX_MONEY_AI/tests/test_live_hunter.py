from app.live_hunter import _role_matches


def test_ai_filter_rejects_growth_marketing_role_even_if_description_mentions_ai():
    job = {
        "jobTitle": "Growth Manager, GEO / AEO",
        "jobExcerpt": "Help developers reach more users.",
        "jobDescription": "Work with AI tools, ChatGPT, and machine learning content.",
    }
    assert _role_matches(job, "ai") is False


def test_ai_filter_keeps_direct_ai_evaluation_role():
    job = {
        "jobTitle": "AI Evaluator - Indonesian",
        "jobExcerpt": "Evaluate AI-generated answers for quality.",
        "jobDescription": "Review model responses and label errors.",
    }
    assert _role_matches(job, "ai") is True
