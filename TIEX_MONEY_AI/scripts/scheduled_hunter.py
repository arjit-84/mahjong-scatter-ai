#!/usr/bin/env python3
"""Scheduled, read-only public job scan for TIEX Money AI."""
import json
import os
import re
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

def plain(value):
    return re.sub(r"\\s+", " ", unescape(re.sub(r"<[^>]+>", " ", str(value or "")))).strip()

def main():
    role = os.getenv("TIEX_ROLE", "ai").lower()
    if role not in TERMS:
        role = "ai"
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
        if not any(term in haystack for term in TERMS[role]):
            continue
        if not any(region in geo.lower() for region in REGIONS):
            continue
        results.append({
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
        "count": len(results),
        "results": results[:50],
        "notice": "Discovery only. Worldwide/Asia does not guarantee Indonesia eligibility. No applications are submitted."
    }
    Path("hunter-report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    lines = [
        "# TIEX Scheduled Hunter Report",
        "",
        f"- Checked (UTC): {checked}",
        f"- Role filter: {role}",
        f"- Matching public listings: {len(results)}",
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
