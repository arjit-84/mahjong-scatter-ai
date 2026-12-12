"""Deterministic, explainable V1.6 opportunity scoring baseline."""
from dataclasses import dataclass

@dataclass(frozen=True)
class Score:
    value: int
    risk: str
    reasons: list[str]

def score_candidate(*, evidence_count: int, cost_known: bool, buyer_known: bool, legal_clear: bool) -> Score:
    """Score completeness, not profitability or probability of success."""
    value = 0
    reasons: list[str] = []
    if evidence_count > 0:
        value += min(evidence_count, 3) * 15
        reasons.append("Bukti pendukung tersedia" if evidence_count >= 2 else "Bukti masih terbatas")
    else:
        reasons.append("Belum ada bukti pendukung")
    if cost_known:
        value += 20
        reasons.append("Biaya awal diketahui")
    else:
        reasons.append("Biaya awal belum diketahui")
    if buyer_known:
        value += 20
        reasons.append("Calon pembeli teridentifikasi")
    else:
        reasons.append("Calon pembeli belum teridentifikasi")
    if legal_clear:
        value += 15
        reasons.append("Pemeriksaan legal awal ditandai selesai")
    else:
        reasons.append("Status legal belum terverifikasi")
    risk = "low" if value >= 75 else "medium" if value >= 40 else "high"
    return Score(min(value, 100), risk, reasons)
