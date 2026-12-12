# TIEX Money AI V1.6 — restored baseline

This folder is isolated from the retained Fish Hunter app. The original V1.6 ZIP/source has not yet been located, so this is a clean, testable baseline reconstructed from the known project interface—not a byte-for-byte recovery.

## Local run

```bash
cd TIEX_MONEY_AI
python -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 127.0.0.1 --port 8000
```

Open `/docs` for the API. Run tests with `pytest -q`.

## Scope
- Local-first FastAPI service and SQLite storage.
- Opportunity/candidate capture, status changes and user feedback.
- Learning summaries are transparent counters from feedback; they do not claim model training or guaranteed income.
- No credentials are committed. Configure secrets only in the runtime environment.
