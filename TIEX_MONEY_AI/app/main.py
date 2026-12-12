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
from .live_hunter import router as live_hunter_router
from .agent_gig_hunter import router as agent_gig_hunter_router
from .dealwork_hunter import router as dealwork_hunter_router
from .makefun_hunter import router as makefun_hunter_router
from .auto_hunter import router as auto_hunter_router
from .task_workbench import router as task_workbench_router
from .manual_intake import router as manual_intake_router
from .auto_apply import evaluate_submission

DB_PATH = Path(os.getenv("TIEX_DB_PATH", "./data/tiex_money_ai.db"))
DASHBOARD_PATH = Path(__file__).resolve().parent.parent / "dashboard" / "index.html"
app = FastAPI(title="TIEX Money AI", version="1.6.0",
              description="Local-first opportunity tracking, evidence review and payment verification")
app.include_router(live_hunter_router)
app.include_router(agent_gig_hunter_router)
app.include_router(dealwork_hunter_router)
app.include_router(makefun_hunter_router)
app.include_router(auto_hunter_router)
app.include_router(task_workbench_router)
app.include_router(manual_intake_router)

DISCOVERY_SOURCES = [
    {"id":"adwa","name":"Adwa Data Solutions","category":"AI data collection","url":"https://adwadatasolutions.com/id/contribute/indonesia","country_status":"Halaman khusus kontributor Indonesia tersedia","payout":"Metode ditentukan saat pendaftaran: transfer bank, mobile money jika tersedia, Payoneer, Wise, PayPal atau USDC","cost":"Gratis; tidak membayar untuk bergabung atau memperoleh tugas","device":"HP atau laptop","note":"Foto/video, rekaman suara, transkripsi, dan pemeriksaan jawaban AI. Bayaran untuk tugas yang disetujui; pencairan disebut 3 hari kerja setelah permintaan.","automation_policy":"Ikuti instruksi tugas. Jangan mengirim hasil otomatis atau palsu.","source_level":"Halaman resmi Indonesia","source_checked":"2026-12-12","eligibility":"Halaman Indonesia menyebut usia 18+; tugas tetap bergantung bahasa dan ketersediaan."},
    {"id":"outlier","name":"Outlier","category":"AI evaluation and writing","url":"https://outlier.ai/legal/flexible-working-guidelines","country_status":"Indonesia tercantum pada daftar negara yang dapat bekerja; proyek dapat membatasi lebih lanjut","payout":"Periksa opsi dan jadwal pada akun serta proyek yang diterima","cost":"Tidak ada biaya pendaftaran yang disebut; jangan membayar pihak perekrut","device":"Laptop atau perangkat sesuai proyek","note":"Peluang evaluasi dan penulisan AI; lolos verifikasi dan kualifikasi tidak menjamin proyek tersedia.","automation_policy":"Jangan gunakan VPN untuk menyamarkan lokasi. Ikuti aturan proyek dan orisinalitas tugas.","source_level":"Panduan resmi negara Outlier","source_checked":"2026-12-12","eligibility":"Indonesia tercantum di panduan lokasi; kelayakan tiap proyek tetap berbeda."},
    {"id":"mindrift","name":"Mindrift","category":"AI training tasks","url":"https://mindrift.ai/welcome","country_status":"Platform menyatakan dapat bergabung dari berbagai negara; cek pembatasan dan proyek","payout":"Payoneer atau Tipalti (PayPal/bank tergantung negara); jadwal dua kali sebulan untuk tugas diterima","cost":"Gratis bergabung","device":"Laptop/HP tergantung tugas","note":"Tugas dibayar setelah diterima. Pemeriksaan rata-rata 5 hari kerja dan dapat sampai 30 hari.","automation_policy":"Karya harus orisinal. Jangan gunakan AI kecuali panduan proyek secara eksplisit mengizinkan.","source_level":"Halaman resmi Mindrift dan pusat bantuan pembayaran","source_checked":"2026-12-12","eligibility":"Periksa daftar pembatasan geografis dan metode payout sebelum mengerjakan."},
    {"id":"microworkers","name":"Microworkers","category":"Microtasks","url":"https://www.microworkers.com/faq.php","country_status":"Pilihan tugas dan penarikan berbeda menurut negara; cek Worker dashboard","payout":"USD; opsi yang tersedia ditampilkan di halaman Withdrawal akun. KYC wajib untuk mengaktifkan penarikan.","cost":"Jangan deposit untuk membuka pekerjaan; abaikan permintaan uang dari pihak yang mengaku perekrut","device":"Browser HP atau komputer; tergantung tugas","note":"FAQ resmi menyebut minimum penarikan dan metode berbeda menurut negara; verifikasi akun diperlukan sebelum pencairan.","automation_policy":"Dilarang mengirim bukti palsu, spam, atau salinan; patuhi aturan setiap tugas.","source_level":"FAQ resmi Microworkers","source_checked":"2026-12-12","eligibility":"Keanggotaan dan metode payout perlu dicek dari akun yang terdaftar di Indonesia."},
    {"id":"crowdgen","name":"CrowdGen by Appen","category":"AI data projects","url":"https://crowdgen.com/","country_status":"Ketersediaan proyek dan metode pembayaran bergantung lokasi serta proyek","payout":"Pilihan dapat mencakup PayPal, Payoneer, Airtm atau transfer bank; cek akun negara Anda","cost":"CrowdGen menyatakan tidak meminta kontributor membayar untuk bergabung ke proyek","device":"HP atau laptop sesuai proyek","note":"Proyek memerlukan kualifikasi. Jangan anggap ada proyek aktif untuk Indonesia sebelum akun menampilkannya.","automation_policy":"AI generatif/alat otomatis dilarang pada sebagian besar proyek kecuali instruksi proyek mengizinkan.","source_level":"FAQ resmi CrowdGen","source_checked":"2026-12-12","eligibility":"Status Indonesia tidak dijamin secara umum; periksa syarat proyek tertentu."}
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
        conn.execute("""CREATE TABLE IF NOT EXISTS user_profile (
            id INTEGER PRIMARY KEY CHECK (id=1), display_name TEXT NOT NULL DEFAULT '',
            country TEXT NOT NULL DEFAULT 'Indonesia', languages TEXT NOT NULL DEFAULT '',
            skills TEXT NOT NULL DEFAULT '', experience TEXT NOT NULL DEFAULT '',
            device TEXT NOT NULL DEFAULT '', updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)""")
        conn.execute("""CREATE TABLE IF NOT EXISTS wallet_ledger (
            id TEXT PRIMARY KEY, platform TEXT NOT NULL, gross_amount REAL NOT NULL,
            currency TEXT NOT NULL, fee_amount REAL NOT NULL DEFAULT 0,
            net_amount_idr REAL, status TEXT NOT NULL DEFAULT 'pending',
            bank_reference TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '',
            created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
            received_at TEXT)""")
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
        "features": ["mobile_dashboard", "curated_discovery_directory", "live_public_job_search", "live_ai_agent_gig_index", "dealwork_ai_only_job_discovery", "explainable_job_match_ranking",
                     "opportunity_tracking", "evidence_links", "candidate_status_workflow",
                     "explainable_completeness_score", "feedback_log",
                     "manual_payment_verification", "audit_log", "safe_auto_apply_adapter_gate"],
        "limitations": ["discovery_directory_is_curated_not_live_scraping", "live_search_uses_jobicy_public_api_and_requires_manual_review",
                        "jobbi_is_read_only_index_and_does_not_claim_verify_or_pay_gigs",
                        "dealwork_connector_is_read_only_and_never_bids_or_claims",
                        "score_is_not_profit_probability",
                        "feedback_summary_is_not_model_training",
                        "payment_verification_requires_human_confirmation",
                        "auto_apply_blocked_until_official_platform_adapter_and_policy_are_verified"],
    }


@app.get("/worker/auto-apply/status")
def auto_apply_status(platform: str = "unconfigured"):
    """Report whether an official, reviewed adapter is allowed to submit."""
    return evaluate_submission(platform=platform)


@app.get("/hunter/v2/verified-leads")
def verified_leads():
    """Curated lead checked against an employer-hosted application page."""
    return {
        "checked_at": "2026-12-12",
        "source": "TSMG official Lever careers page",
        "count": 1,
        "results": [{
            "id": "tsmg-audio-transcription-indonesian",
            "title": "Audio Transcription Specialist (Indonesian language)",
            "company": "TSMG",
            "location": "Remote in Indonesia",
            "work_type": "Full time or Part time",
            "pay": "Paid per validated work completed; rate not stated on listing",
            "requirements": ["English B2", "Indonesian B2", "Good listening and typing", "Reliable internet and computer access"],
            "tasks": ["Listen to recorded audio", "Transcribe accurately", "Review and correct transcripts"],
            "fit_note": "Komputer/laptop dan kemampuan bahasa Inggris B2 diminta. Kelayakan perangkat HP saja belum terkonfirmasi.",
            "apply_url": "https://jobs.lever.co/tsmg/42cd38d4-0a6f-4f8a-b1a9-d81c8303e4da/apply",
            "source_url": "https://jobs.lever.co/tsmg/",
            "status": "Listed on employer-hosted careers page at check time; confirm still open before applying",
            "application_cost": "Employer application page; no application fee stated",
            "auto_apply_supported": False,
            "review_required": True
        }],
        "notice": "Lead discovery only. No application submitted; verify current availability, qualifications and terms on employer page."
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


class WalletEntryIn(BaseModel):
    platform: str = Field(min_length=2, max_length=100)
    gross_amount: float = Field(gt=0, le=1000000000000)
    currency: str = Field(default="USD", min_length=3, max_length=8)
    fee_amount: float = Field(default=0, ge=0, le=1000000000)
    note: str = Field(default="", max_length=1000)


class WalletReceiveIn(BaseModel):
    net_amount_idr: float = Field(gt=0, le=1000000000000)
    bank_reference: str = Field(default="", max_length=100)
    note: str = Field(default="", max_length=1000)


@app.get("/wallet/bca")
def bca_wallet_instructions():
    return {
        "destination": "BCA",
        "swift_code": "CENAIDJA",
        "account_number_format": "10 digit BCA account number; enter only on the official platform payout form",
        "beneficiary_name": "Must exactly match the BCA account holder name",
        "purpose": "State the actual purpose, e.g. freelance/digital task payment, as applicable",
        "security": "TIEX does not store full account number, PIN, password or OTP",
        "important": "Confirm platform supports direct bank payout to Indonesia. If not, use its supported regulated payout provider and withdraw to your own BCA account.",
    }


@app.post("/wallet/entries")
def create_wallet_entry(payload: WalletEntryIn):
    entry_id = str(uuid4())
    with db() as conn:
        conn.execute("""INSERT INTO wallet_ledger
            (id,platform,gross_amount,currency,fee_amount,note)
            VALUES (?,?,?,?,?,?)""",
            (entry_id, payload.platform, payload.gross_amount,
             payload.currency.upper(), payload.fee_amount, payload.note))
        audit(conn, "wallet", entry_id, "reward_recorded_pending", payload.platform)
    return {"id": entry_id, "status": "pending",
            "message": "Reward recorded, not yet confirmed as received in BCA."}


@app.get("/wallet/entries")
def list_wallet_entries(status: str | None = None):
    with db() as conn:
        if status:
            rows = conn.execute("SELECT * FROM wallet_ledger WHERE status=? ORDER BY created_at DESC",
                                (status,)).fetchall()
        else:
            rows = conn.execute("SELECT * FROM wallet_ledger ORDER BY created_at DESC").fetchall()
    return [dict(row) for row in rows]


@app.patch("/wallet/entries/{entry_id}/received")
def confirm_wallet_received(entry_id: str, payload: WalletReceiveIn):
    with db() as conn:
        row = conn.execute("SELECT id,status FROM wallet_ledger WHERE id=?",
                           (entry_id,)).fetchone()
        if row is None:
            raise HTTPException(status_code=404, detail="Wallet entry not found")
        conn.execute("""UPDATE wallet_ledger SET status='received',net_amount_idr=?,
            bank_reference=?,note=?,received_at=CURRENT_TIMESTAMP WHERE id=?""",
            (payload.net_amount_idr, payload.bank_reference, payload.note, entry_id))
        audit(conn, "wallet", entry_id, "bca_receipt_manually_confirmed",
              f"IDR {payload.net_amount_idr:.2f}")
    return {"updated": True, "id": entry_id, "status": "received",
            "net_amount_idr": payload.net_amount_idr}


@app.get("/wallet/summary")
def wallet_summary():
    with db() as conn:
        rows = conn.execute("""SELECT currency,status,COUNT(*) AS count,
            SUM(gross_amount) AS gross,SUM(fee_amount) AS fees
            FROM wallet_ledger GROUP BY currency,status""").fetchall()
        received = conn.execute("""SELECT COUNT(*) AS count,
            COALESCE(SUM(net_amount_idr),0) AS total_idr
            FROM wallet_ledger WHERE status='received'""").fetchone()
    return {"by_currency_status":[dict(row) for row in rows],
            "bca_received_count":received["count"],
            "bca_received_total_idr":received["total_idr"],
            "note":"Only manually confirmed BCA credits are included in received total."}


class ProfileIn(BaseModel):
    display_name: str = Field(default="", max_length=100)
    country: str = Field(default="Indonesia", max_length=80)
    languages: str = Field(default="", max_length=300)
    skills: str = Field(default="", max_length=1000)
    experience: str = Field(default="", max_length=1500)
    device: str = Field(default="", max_length=200)


@app.get("/profile")
def get_profile():
    with db() as conn:
        row = conn.execute("SELECT * FROM user_profile WHERE id=1").fetchone()
    return dict(row) if row else {
        "display_name": "", "country": "Indonesia", "languages": "",
        "skills": "", "experience": "", "device": ""
    }


@app.put("/profile")
def save_profile(payload: ProfileIn):
    with db() as conn:
        conn.execute("""INSERT INTO user_profile
            (id,display_name,country,languages,skills,experience,device,updated_at)
            VALUES (1,?,?,?,?,?,?,CURRENT_TIMESTAMP)
            ON CONFLICT(id) DO UPDATE SET display_name=excluded.display_name,
            country=excluded.country,languages=excluded.languages,skills=excluded.skills,
            experience=excluded.experience,device=excluded.device,
            updated_at=CURRENT_TIMESTAMP""",
            (payload.display_name.strip(), payload.country.strip() or "Indonesia",
             payload.languages.strip(), payload.skills.strip(),
             payload.experience.strip(), payload.device.strip()))
        audit(conn, "profile", "1", "profile_saved", "Non-sensitive application profile")
    return {"saved": True, "message": "Profil umum tersimpan secara lokal."}
