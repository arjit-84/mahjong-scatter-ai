"""TIEX Money AI V1.6 local-first API."""
import json
import os
import sqlite3
from contextlib import contextmanager
from pathlib import Path
from uuid import uuid4

from fastapi import FastAPI, HTTPException
from fastapi.responses import FileResponse
from pydantic import BaseModel, Field, HttpUrl

from .v16_engine import score_candidate

DB_PATH = Path(os.getenv("TIEX_DB_PATH", "./data/tiex_money_ai.db"))
DASHBOARD_PATH = Path(__file__).resolve().parent.parent / "dashboard" / "index.html"
app = FastAPI(title="TIEX Money AI", version="1.6.0",
              description="Local-first opportunity tracking, evidence review and payment verification")

DISCOVERY_SOURCES = [
    {"id":"adwa","name":"Adwa Data Solutions","category":"AI data collection","url":"https://adwadatasolutions.com/contribute/indonesia","country_status":"Indonesia page published","payout":"Bank transfer, mobile money where available, Payoneer, Wise, PayPal or USDC; confirm at signup","cost":"Free to join; no task fee","device":"Phone or laptop","note":"Photo/video, voice recording, transcription and AI answer checking. Task availability varies.","source_level":"Official Indonesia page"},
    {"id":"outlier","name":"Outlier","category":"AI evaluation and writing","url":"https://app.outlier.ai/opportunities/4485700005","country_status":"Indonesia listed on some role pages; role-specific","payout":"PayPal or AirTM on the listed role; check account/project terms","cost":"No joining deposit stated; identity and skill checks apply","device":"Phone/laptop; role dependent","note":"Some language-specific roles list Indonesia. This linked example is Mandarin, so only apply if qualified; other roles may differ.","source_level":"Official role listing"},
    {"id":"mindrift","name":"Mindrift","category":"AI training tasks","url":"https://mindrift.ai/welcome","country_status":"Check current project eligibility in account","payout":"Payoneer or Tipalti/PayPal depending on method; twice monthly","cost":"Free to join","device":"Some tasks on phone","note":"Accepted tasks only are paid; qualifications unlock specialized work.","source_level":"Official contributor page"},
    {"id":"microworkers","name":"Microworkers","category":"Microtasks","url":"https://www.microworkers.com/faq.php","country_status":"International membership; task and withdrawal methods vary by country","payout":"USD; options and minimum depend on country/account; KYC required before withdrawal","cost":"Worker signup is free; never deposit to unlock tasks","device":"Browser on phone or computer","note":"Read each task carefully; fake proof, spam and prohibited activity risk account termination.","source_level":"Official FAQ and guidelines"},
    {"id":"crowdgen","name":"CrowdGen by Appen","category":"AI data projects","url":"https://crowdgen.com/","country_status":"Project and country availability must be checked after signup","payout":"Methods vary; platform says local currency options include bank transfer and payment providers","cost":"CrowdGen says it never asks contributors to pay to join projects","device":"Phone or laptop depending on project","note":"Most projects require qualification; no guarantee of an open project in Indonesia.","source_level":"Official platform FAQ"}
]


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
            status TEXT NOT NULL DEFAULT 'new',
            evidence_urls TEXT NOT NULL DEFAULT '[]')""")
        columns = {row["name"] for row in conn.execute("PRAGMA table_info(candidates)")}
        if "evidence_urls" not in columns:
            conn.execute("ALTER TABLE candidates ADD COLUMN evidence_urls TEXT NOT NULL DEFAULT '[]'")
        conn.execute("""CREATE TABLE IF NOT EXISTS feedback (
            id INTEGER PRIMARY KEY AUTOINCREMENT, candidate_id TEXT NOT NULL,
            outcome TEXT NOT NULL, note TEXT NOT NULL DEFAULT '',
            created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)""")
        conn.execute("""CREATE TABLE IF NOT EXISTS payments (
            id TEXT PRIMARY KEY, candidate_id TEXT NOT NULL, amount REAL NOT NULL,
            currency TEXT NOT NULL, reward_kind TEXT NOT NULL, evidence_url TEXT NOT NULL,
            status TEXT NOT NULL DEFAULT 'pending', manual_confirmation INTEGER NOT NULL DEFAULT 0,
            note TEXT NOT NULL DEFAULT '', created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
            updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)""")
        conn.execute("""CREATE TABLE IF NOT EXISTS audit_log (
            id INTEGER PRIMARY KEY AUTOINCREMENT, entity_type TEXT NOT NULL,
            entity_id TEXT NOT NULL, action TEXT NOT NULL, detail TEXT NOT NULL DEFAULT '',
            created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)""")
        conn.commit()
        yield conn
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


def audit(conn, entity_type, entity_id, action, detail=""):
    conn.execute("INSERT INTO audit_log(entity_type,entity_id,action,detail) VALUES (?,?,?,?)",
                 (entity_type, entity_id, action, detail))


class CandidateIn(BaseModel):
    title: str = Field(min_length=2, max_length=120)
    description: str = Field(default="", max_length=2000)
    evidence_count: int = Field(default=0, ge=0, le=100)
    evidence_urls: list[HttpUrl] = Field(default_factory=list, max_length=20)
    cost_known: bool = False
    buyer_known: bool = False
    legal_clear: bool = False


class FeedbackIn(BaseModel):
    outcome: str = Field(pattern="^(success|failed|pending)$")
    note: str = Field(default="", max_length=1000)


class StatusIn(BaseModel):
    status: str = Field(pattern="^(new|researching|verified|rejected|archived)$")


class PaymentIn(BaseModel):
    candidate_id: str
    amount: float = Field(gt=0, le=1000000000000)
    currency: str = Field(default="IDR", min_length=3, max_length=8)
    reward_kind: str = Field(default="cash", pattern="^(cash|points|coins|crypto|other)$")
    evidence_url: HttpUrl
    note: str = Field(default="", max_length=1000)


class PaymentVerifyIn(BaseModel):
    status: str = Field(pattern="^(verified|rejected)$")
    manual_confirmation: bool = False
    note: str = Field(default="", max_length=1000)


@app.get("/", include_in_schema=False)
def dashboard():
    return FileResponse(DASHBOARD_PATH)


@app.get("/health")
def health():
    return {"status": "ok", "version": "1.6.0", "storage": "sqlite"}


@app.get("/capabilities")
def capabilities():
    return {
        "features": ["mobile_dashboard", "curated_discovery_directory",
                     "opportunity_tracking", "evidence_links", "candidate_status_workflow",
                     "explainable_completeness_score", "feedback_log",
                     "manual_payment_verification", "audit_log"],
        "limitations": ["discovery_directory_is_curated_not_live_scraping",
                        "score_is_not_profit_probability",
                        "feedback_summary_is_not_model_training",
                        "payment_verification_requires_human_confirmation"],
    }


@app.get("/hunter/v2/discovery")
def discover_sources(category: str | None = None):
    items = DISCOVERY_SOURCES
    if category:
        term = category.casefold()
        items = [item for item in items if term in item["category"].casefold()
                 or term in item["name"].casefold()]
    return {"country": "Indonesia", "mode": "curated_directory",
            "count": len(items), "sources": items,
            "notice": "This is a directory, not a live job feed. Check eligibility, terms, tasks and payout inside each official account before working."}


@app.post("/hunter/v2/candidates")
def create_candidate(payload: CandidateIn):
    score = score_candidate(evidence_count=max(payload.evidence_count, len(payload.evidence_urls)),
                            cost_known=payload.cost_known,
                            buyer_known=payload.buyer_known,
                            legal_clear=payload.legal_clear)
    candidate_id = str(uuid4())
    with db() as conn:
        conn.execute("""INSERT INTO candidates
            (id,title,description,evidence_count,cost_known,buyer_known,
             legal_clear,score,risk,status,evidence_urls)
            VALUES (?,?,?,?,?,?,?,?,?,'new',?)""",
            (candidate_id, payload.title, payload.description,
             max(payload.evidence_count, len(payload.evidence_urls)),
             int(payload.cost_known), int(payload.buyer_known),
             int(payload.legal_clear), score.value, score.risk,
             json.dumps([str(url) for url in payload.evidence_urls])))
        audit(conn, "candidate", candidate_id, "created", payload.title)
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
        payments = conn.execute("SELECT * FROM payments WHERE candidate_id=? ORDER BY created_at DESC",
                                (candidate_id,)).fetchall()
    result = dict(row)
    result["evidence_urls"] = json.loads(result["evidence_urls"])
    result["feedback"] = [dict(item) for item in feedback]
    result["payments"] = [dict(item) for item in payments]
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
        audit(conn, "candidate", candidate_id, "status_changed", payload.status)
    return {"updated": True, "candidate_id": candidate_id, "status": payload.status}


@app.post("/hunter/v2/candidates/{candidate_id}/feedback")
def add_feedback(candidate_id: str, payload: FeedbackIn):
    with db() as conn:
        exists = conn.execute("SELECT 1 FROM candidates WHERE id=?",
                              (candidate_id,)).fetchone()
        if exists is None:
            raise HTTPException(status_code=404, detail="Candidate not found")
        conn.execute("""INSERT INTO feedback(candidate_id,outcome,note)
            VALUES (?,?,?)""", (candidate_id, payload.outcome, payload.note))
        audit(conn, "candidate", candidate_id, "feedback_added", payload.outcome)
    return {"saved": True, "candidate_id": candidate_id, "outcome": payload.outcome}


@app.post("/hunter/v2/payments")
def create_payment(payload: PaymentIn):
    payment_id = str(uuid4())
    with db() as conn:
        exists = conn.execute("SELECT 1 FROM candidates WHERE id=?",
                              (payload.candidate_id,)).fetchone()
        if exists is None:
            raise HTTPException(status_code=404, detail="Candidate not found")
        conn.execute("""INSERT INTO payments
            (id,candidate_id,amount,currency,reward_kind,evidence_url,note)
            VALUES (?,?,?,?,?,?,?)""",
            (payment_id, payload.candidate_id, payload.amount, payload.currency.upper(),
             payload.reward_kind, str(payload.evidence_url), payload.note))
        audit(conn, "payment", payment_id, "recorded_pending", payload.candidate_id)
    return {"id": payment_id, "status": "pending",
            "message": "Payment recorded; not verified until manually confirmed."}


@app.get("/hunter/v2/payments")
def list_payments(status: str | None = None):
    with db() as conn:
        if status:
            rows = conn.execute("SELECT * FROM payments WHERE status=? ORDER BY created_at DESC",
                                (status,)).fetchall()
        else:
            rows = conn.execute("SELECT * FROM payments ORDER BY created_at DESC").fetchall()
    return [dict(row) for row in rows]


@app.patch("/hunter/v2/payments/{payment_id}/verify")
def verify_payment(payment_id: str, payload: PaymentVerifyIn):
    if payload.status == "verified" and not payload.manual_confirmation:
        raise HTTPException(status_code=400,
                            detail="Manual confirmation is required to mark payment verified")
    with db() as conn:
        row = conn.execute("SELECT id FROM payments WHERE id=?", (payment_id,)).fetchone()
        if row is None:
            raise HTTPException(status_code=404, detail="Payment not found")
        conn.execute("""UPDATE payments SET status=?,manual_confirmation=?,
            note=?,updated_at=CURRENT_TIMESTAMP WHERE id=?""",
            (payload.status, int(payload.manual_confirmation), payload.note, payment_id))
        audit(conn, "payment", payment_id, "manually_verified" if payload.status == "verified"
              else "rejected", payload.note)
    return {"updated": True, "payment_id": payment_id, "status": payload.status}


@app.get("/hunter/v2/audit")
def audit_history(limit: int = 100):
    limit = max(1, min(limit, 500))
    with db() as conn:
        rows = conn.execute("SELECT * FROM audit_log ORDER BY id DESC LIMIT ?",
                            (limit,)).fetchall()
    return [dict(row) for row in rows]


@app.get("/hunter/v2/learning")
def learning_summary():
    with db() as conn:
        rows = conn.execute("""SELECT outcome,COUNT(*) AS count FROM feedback
            GROUP BY outcome""").fetchall()
    counts = {row["outcome"]: row["count"] for row in rows}
    return {"feedback_count": sum(counts.values()), "outcomes": counts,
            "learning_mode": "feedback_counters_only", "model_training": False}
