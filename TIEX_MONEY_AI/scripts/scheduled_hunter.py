#!/usr/bin/env python3
"""Scheduled, read-only public job scan for TIEX Money AI."""
import json
import os
import re
import subprocess
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from html import unescape
from pathlib import Path

TERMS = {
    "ai": ["ai trainer", "ai evaluator", "data annotation", "ai training", "llm", "annotator", "data labeling", "machine learning"],
    "transcription": ["transcription", "transcriber", "voice", "speech", "linguist", "audio"],
    "data": ["data entry", "web research", "research assistant", "data collection", "virtual assistant", "internet research"],
    "photo": ["photo", "image collection", "image annotation", "field data"],
}
REGIONS = ["indonesia", "worldwide", "anywhere", "global", "asia", "apac"]
ROLE_EXCLUDED_TITLE_TERMS = {
    "ai": ["growth", "marketing", "sales", "business development", "account executive",
           "demand generation", "seo", "social media", "brand strategist", "public relations"],
}

def plain(value):
    return re.sub(r"\s+", " ", unescape(re.sub(r"<[^>]+>", " ", str(value or "")))).strip()

def role_matches(job, role):
    title = plain(job.get("jobTitle")).lower()
    if any(term in title for term in ROLE_EXCLUDED_TITLE_TERMS.get(role, [])):
        return False
    haystack = " ".join([title, plain(job.get("jobExcerpt")), plain(job.get("jobDescription"))]).lower()
    return any(term in haystack for term in TERMS[role])

def main():
    role = os.getenv("TIEX_ROLE", "ai").lower()
    device = os.getenv("TIEX_DEVICE", "any").lower()
    if device not in {"phone", "computer", "any"}:
        device = "any"
    if role not in TERMS:
        role = "ai"
    # Non-sensitive, user-approved keywords only; never read credentials or identity data.
    profile_keywords = [part.strip().lower() for part in os.getenv("TIEX_PROFILE_KEYWORDS", "").split(",") if part.strip()][:20]
    query = urllib.parse.urlencode({"count": 100, "geo": "indonesia"})
    url = "https://jobicy.com/api/jobs?" + query
    request = urllib.request.Request(url, headers={"User-Agent": "TIEX-Money-AI/2.0 public read-only job discovery"})
    with urllib.request.urlopen(request, timeout=25) as response:
        payload = json.loads(response.read().decode("utf-8"))
    jobs = payload.get("jobs", []) if isinstance(payload, dict) else []
    results = []
    for job in jobs:
        title = plain(job.get("jobTitle"))
        excerpt = plain(job.get("jobExcerpt"))
        description = plain(job.get("jobDescription"))
        geo = plain(job.get("jobGeo"))
        haystack = (title + " " + excerpt + " " + description).lower()
        if not role_matches(job, role):
            continue
        if not any(region in geo.lower() for region in REGIONS):
            continue
        mobile_hint = any(term in haystack for term in ["mobile", "smartphone", "android", "phone", "ios", "mobile app"])
        computer_hint = any(term in haystack for term in ["desktop", "laptop", "computer", "pc", "workstation"])
        device_status = "phone_mentioned" if mobile_hint else "computer_mentioned" if computer_hint else "unknown"
        if device == "phone" and computer_hint and not mobile_hint:
            continue
        if device == "computer" and mobile_hint and not computer_hint:
            continue
        score = 40
        reasons = ["Jenis pekerjaan cocok dengan filter"]
        if "indonesia" in geo.lower():
            score += 35
            reasons.append("Indonesia disebut pada lokasi")
        elif any(term in geo.lower() for term in ["worldwide", "anywhere", "global", "asia", "apac"]):
            score += 15
            reasons.append("Wilayah luas; Indonesia perlu diverifikasi")
        if mobile_hint:
            score += 15
            reasons.append("Ada petunjuk perangkat HP")
        elif not computer_hint:
            score += 5
            reasons.append("Perangkat belum disebut")
        if job.get("salaryMin") or job.get("salaryMax"):
            score += 5
            reasons.append("Informasi gaji dicantumkan")
        profile_hits = [keyword for keyword in profile_keywords if keyword in haystack]
        if profile_hits:
            score += min(15, len(profile_hits) * 5)
            reasons.append("Kata kunci profil cocok: " + ", ".join(profile_hits[:3]))
        results.append({
            "match_score": min(score, 100),
            "match_reasons": reasons,
            "device_status": device_status,
            "title": title,
            "company": plain(job.get("companyName")),
            "location": geo,
            "published_at": job.get("pubDate"),
            "url": job.get("url"),
            "excerpt": excerpt[:500],
            "review_required": True,
            "notice": "Indonesia eligibility, active status, device and payout must be checked manually."
        })
    results.sort(key=lambda item: item.get("published_at") or "", reverse=True)
    checked = datetime.now(timezone.utc).isoformat()
    report = {
        "source": "Jobicy public API",
        "source_url": "https://jobicy.com/jobs-rss-feed",
        "checked_at": checked,
        "role": role,
        "profile_keywords_used": profile_keywords,
        "profile_match_enabled": bool(profile_keywords),
        "count": len(results),
        "results": results[:50],
        "notice": "Discovery only. Worldwide/Asia does not guarantee Indonesia eligibility. No applications are submitted."
    }
    # Create one GitHub issue per genuinely new listing URL. Existing issues are the deduplication ledger.
    # GitHub notifications depend on the repository owner's watch/notification settings.
    token = os.getenv("GITHUB_TOKEN")
    new_alerts = []
    if token:
        env = dict(os.environ, GH_TOKEN=token)
        existing = subprocess.run(
            ["gh", "issue", "list", "--state", "all", "--limit", "1000", "--json", "body", "--jq", ".[].body"],
            capture_output=True, text=True, env=env, check=False
        )
        known_bodies = existing.stdout if existing.returncode == 0 else ""
        for item in results:
            link = str(item.get("url") or "")
            if item.get("match_score", 0) < 50 or not link.startswith("https://jobicy.com/") or link in known_bodies:
                continue
            title = (item.get("title") or "New listing")[:150]
            body = "\n".join([
                "TIEX menemukan listing publik baru. Ini hanya pemberitahuan untuk ditinjau manusia.",
                "",
                f"- **Judul:** {title}",
                f"- **Perusahaan:** {item.get('company') or 'Tidak disebut'}",
                f"- **Lokasi:** {item.get('location') or 'Tidak disebut'}",
                f"- **Terbit:** {item.get('published_at') or 'Tidak disebut'}",
                f"- **Tautan sumber:** {link}",
                "",
                "**Sebelum melamar:** pastikan Indonesia diterima, lowongan masih aktif, perangkat cocok, payout jelas, tidak ada biaya/deposit, dan aturan tugas mengizinkan cara kerja yang akan digunakan.",
                "",
                "TIEX tidak melamar atau mengirim data pribadi secara otomatis."
            ])
            created = subprocess.run(
                ["gh", "issue", "create", "--title", f"TIEX opportunity: {title}", "--body", body],
                capture_output=True, text=True, env=env, check=False
            )
            if created.returncode == 0:
                new_alerts.append({"title": title, "url": link, "issue": created.stdout.strip()})
    report["new_alerts_created"] = len(new_alerts)
    report["alerts"] = new_alerts
    Path("hunter-report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    lines = [
        "# TIEX Scheduled Hunter Report",
        "",
        f"- Checked (UTC): {checked}",
        f"- Role filter: {role}",
        f"- Device filter: {device}",
        f"- Matching public listings: {len(results)}",
        f"- New GitHub alerts created: {len(new_alerts)}",
        "- Source: [Jobicy public API](https://jobicy.com/jobs-rss-feed)",
        "",
        "> Discovery only. Verify Indonesia eligibility, active status, device requirements, payout and task rules on the official listing. No applications are submitted.",
        "",
    ]
    if not results:
        lines.append("No matching listings were returned in this scan. This does not prove there are no opportunities elsewhere.")
    for index, item in enumerate(results[:30], 1):
        title = item["title"] or "Untitled listing"
        link = item["url"] or "https://jobicy.com/jobs-rss-feed"
        lines.extend([f"## {index}. [{title}]({link})", f"- Company: {item['company'] or 'Not stated'}", f"- Location: {item['location'] or 'Not stated'}", f"- Published: {item['published_at'] or 'Not stated'}", f"- Summary: {item['excerpt'] or 'No excerpt supplied'}", ""])
    Path("hunter-report.md").write_text("\n".join(lines), encoding="utf-8")
    summary_path = os.getenv("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as summary:
            summary.write("\n".join(lines))

if __name__ == "__main__":
    main()
