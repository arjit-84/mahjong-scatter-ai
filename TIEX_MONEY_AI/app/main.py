"""TIEX Money AI V1.6 local-first API baseline."""
import os
import sqlite3
from contextlib import contextmanager
from pathlib import Path
from uuid import uuid4

from fastapi import FastAPI, HTTPException
from fastapi.responses import FileResponse
from pydantic import BaseModel, Field

from .v16_engine import score_candidate

DB_PATH = Path(os.getenv("TIEX_DB_PATH", "./data/tiex_money_ai.db"))
DASHBOARD_PATH = Path(__file__).resolve().parent.parent / "dashboard" / "index.html"
STATUSES = {"new", "researching", "verified", "rejected", "archived"}
app = FastAPI(title="TIEX Money AI", version="1.6.0",
              description="Local-first opportunity tracking and evidence review")


@contextmanager
def db():
    DB_PATH.parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    try:
        conn.execute("""CREATE TABLE IF NOT EXISTS candidates (
            id TEXT PRIMARY KEY, title TEXT NOT NULL, description TEXT NOT NULL,
            evidence_count INTEGER NOT NULL, cost_known INTEGER NOT NULL,
            buyer_known INTEGER NOT NULL, legal_clear INTEGER NOT NULL,
            score INTEGER NOT NULL, risk TEXT NOT NULL,
            status TEXT NOT NULL DEFAULT 'new')""")
        conn.execute("""CREATE TABLE IF NOT EXISTS feedback (
            id INTEGER PRIMARY KEY AUTOINCREMENT, candidate_id TEXT NOT NULL,
            outcome TEXT NOT NULL, note TEXT NOT NULL DEFAULT '',
            created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)""")
        conn.commit()
        yield conn
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


class CandidateIn(BaseModel):
    title: str = Field(min_length=2, max_length=120)
    description: str = Field(default="", max_length=2000)
    evidence_count: int = Field(default=0, ge=0, le=100)
    cost_known: bool = False
    buyer_known: bool = False
    legal_clear: bool = False


class FeedbackIn(BaseModel):
    outcome: str = Field(pattern="^(success|failed|pending)$")
    note: str = Field(default="", max_length=1000)


class StatusIn(BaseModel):
    status: str = Field(pattern="^(new|researching|verified|rejected|archived)$")


@app.get("/", include_in_schema=False)
def dashboard():
    return FileResponse(DASHBOARD_PATH)


@app.get("/health")
def health():
    return {"status": "ok", "version": "1.6.0", "storage": "sqlite"}


@app.get("/capabilities")
def capabilities():
    return {
        "features": ["mobile_dashboard", "candidate_tracking",
                     "candidate_status_workflow", "explainable_completeness_score",
                     "feedback_log", "learning_summary"],
        "limitations": ["score_is_not_profit_probability",
                        "feedback_summary_is_not_model_training",
                        "no_external_market_data"],
    }


@app.post("/hunter/v2/candidates")
def create_candidate(payload: CandidateIn):
    score = score_candidate(evidence_count=payload.evidence_count,
                            cost_known=payload.cost_known,
                            buyer_known=payload.buyer_known,
                            legal_clear=payload.legal_clear)
    candidate_id = str(uuid4())
    with db() as conn:
        conn.execute("""INSERT INTO candidates
            (id,title,description,evidence_count,cost_known,buyer_known,
             legal_clear,score,risk,status)
            VALUES (?,?,?,?,?,?,?,?,?,'new')""",
            (candidate_id, payload.title, payload.description,
             payload.evidence_count, int(payload.cost_known),
             int(payload.buyer_known), int(payload.legal_clear),
             score.value, score.risk))
    return {"id": candidate_id, "title": payload.title, "score": score.value,
            "risk": score.risk, "reasons": score.reasons, "status": "new"}


@app.get("/hunter/v2/candidates")
def list_candidates():
    with db() as conn:
        rows = conn.execute("""SELECT id,title,description,score,risk,status
            FROM candidates ORDER BY rowid DESC""").fetchall()
    return [dict(row) for row in rows]


@app.get("/hunter/v2/candidates/{candidate_id}")
def get_candidate(candidate_id: str):
    with db() as conn:
        row = conn.execute("SELECT * FROM candidates WHERE id=?",
                           (candidate_id,)).fetchone()
        if row is None:
            raise HTTPException(status_code=404, detail="Candidate not found")
        feedback = conn.execute("""SELECT outcome,note,created_at FROM feedback
            WHERE candidate_id=? ORDER BY id DESC""", (candidate_id,)).fetchall()
    result = dict(row)
    result["feedback"] = [dict(item) for item in feedback]
    return result


@app.patch("/hunter/v2/candidates/{candidate_id}/status")
def update_candidate_status(candidate_id: str, payload: StatusIn):
    with db() as conn:
        exists = conn.execute("SELECT 1 FROM candidates WHERE id=?",
                              (candidate_id,)).fetchone()
        if exists is None:
            raise HTTPException(status_code=404, detail="Candidate not found")
        conn.execute("UPDATE candidates SET status=? WHERE id=?",
                     (payload.status, candidate_id))
    return {"updated": True, "candidate_id": candidate_id,
            "status": payload.status}


@app.post("/hunter/v2/candidates/{candidate_id}/feedback")
def add_feedback(candidate_id: str, payload: FeedbackIn):
    with db() as conn:
        exists = conn.execute("SELECT 1 FROM candidates WHERE id=?",
                              (candidate_id,)).fetchone()
        if exists is None:
            raise HTTPException(status_code=404, detail="Candidate not found")
        conn.execute("""INSERT INTO feedback(candidate_id,outcome,note)
            VALUES (?,?,?)""", (candidate_id, payload.outcome, payload.note))
    return {"saved": True, "candidate_id": candidate_id,
            "outcome": payload.outcome}


@app.get("/hunter/v2/learning")
def learning_summary():
    with db() as conn:
        rows = conn.execute("""SELECT outcome,COUNT(*) AS count FROM feedback
            GROUP BY outcome""").fetchall()
    counts = {row["outcome"]: row["count"] for row in rows}
    return {"feedback_count": sum(counts.values()), "outcomes": counts,
            "learning_mode": "feedback_counters_only", "model_training": False}
