#!/usr/bin/env python3
"""Generate docs/artifacts/troubleshooting-blog.html from docs/TROUBLESHOOTING.md."""

from __future__ import annotations

import html
import json
import re
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MD_PATH = ROOT / "docs" / "TROUBLESHOOTING.md"
OUT_PATH = Path(__file__).resolve().parent / "troubleshooting-blog.html"
META_PATH = Path(__file__).resolve().parent / "hub-meta.json"

ENTRY_RE = re.compile(
    r"^(#{2,3})\s+((?:TS-\d{8}-\d{3})|(?:AURA-OPT-\d{3}))[:\s—\-]+\s*(.+)$",
    re.M,
)
OPT_ENTRY_DATE = "20260521"
FIELD_RE = re.compile(r"^- \*\*(.+?)\*\*\s*$")

FIELD_ORDER = [
    "ID",
    "증상",
    "영향 범위",
    "영향",
    "재현 절차",
    "재현",
    "원인",
    "원인(복합)",
    "원인 (3가지 누적)",
    "해결",
    "해결(단계적)",
    "검증",
    "검증(권장)",
    "회귀 방지",
    "Go/No-Go",
]

FIELD_CLASS = {
    "증상": "field-symptom",
    "영향 범위": "field-impact",
    "영향": "field-impact",
    "재현 절차": "field-repro",
    "재현": "field-repro",
    "원인": "field-cause",
    "원인(복합)": "field-cause",
    "원인 (3가지 누적)": "field-cause",
    "해결": "field-fix",
    "해결(단계적)": "field-fix",
    "검증": "field-verify",
    "검증(권장)": "field-verify",
    "회귀 방지": "field-guard",
    "Go/No-Go": "field-gonogo",
}

TABS = [
    ("all", "전체"),
    ("opt", "최적화 (AURA-OPT)"),
    ("build", "빌드·CI"),
    ("camera", "카메라·MediaPipe"),
    ("gesture", "제스처·터치"),
    ("other", "기타"),
]

TAB_COLORS = {
    "all": "#00BCD4",
    "opt": "#10B981",
    "build": "#3B82F6",
    "camera": "#F59E0B",
    "gesture": "#8B5CF6",
    "other": "#9CA3AF",
}

TAB_ICONS = {
    "all": "apps",
    "opt": "speed",
    "build": "build_circle",
    "camera": "photo_camera",
    "gesture": "gesture",
    "other": "more_horiz",
}

FIELD_ICONS = {
    "증상": "warning_amber",
    "영향 범위": "place",
    "영향": "place",
    "재현 절차": "play_circle_outline",
    "재현": "play_circle_outline",
    "원인": "psychology",
    "원인(복합)": "psychology",
    "원인 (3가지 누적)": "psychology",
    "해결": "build",
    "해결(단계적)": "build",
    "검증": "fact_check",
    "검증(권장)": "fact_check",
    "회귀 방지": "shield",
    "Go/No-Go": "flag",
}

BUILD_KW = (
    "gradle",
    "빌드",
    "16kb",
    "play console",
    "gesturedetectortest",
    "컴파일",
    "agp",
)
CAMERA_KW = (
    "camera",
    "camerax",
    "mediapipe",
    "pip",
    "preview",
    "landmark",
    "roi",
    "rotation",
    "손 인식",
    "검출",
    "프레임",
    "16kb",
    "카메라",
    "analyzer",
    "one euro",
)
GESTURE_KW = (
    "gesture",
    "pinch",
    "scroll",
    "tap",
    "touch",
    "curl",
    "핀치",
    "검지",
    "제스처",
    "overlay",
    "커서",
    "스크롤",
    "클릭",
    "터치",
    "accessibility",
    "핀치",
    "스와이프",
)


def inline_format(text: str) -> str:
    parts: list[str] = []
    pos = 0
    for m in re.finditer(r"`([^`]+)`", text):
        parts.append(html.escape(text[pos : m.start()]))
        parts.append(f"<code>{html.escape(m.group(1))}</code>")
        pos = m.end()
    parts.append(html.escape(text[pos:]))
    return "".join(parts)


def parse_fields(body: str) -> dict[str, list[str]]:
    fields: dict[str, list[str]] = {}
    current: str | None = None
    for raw in body.splitlines():
        fm = FIELD_RE.match(raw)
        if fm:
            current = fm.group(1).strip()
            fields.setdefault(current, [])
            continue
        if current and raw.startswith("  - "):
            fields[current].append(raw[4:].strip())
        elif current and raw.strip() and not raw.startswith("#"):
            fields[current].append(raw.strip())
    return fields


def fields_blob(fields: dict[str, list[str]]) -> str:
    return " ".join(" ".join(v) for v in fields.values())


def categorize_entry(entry: dict) -> str:
    eid = entry["id"]
    if eid.startswith("AURA-OPT"):
        return "opt"
    title = entry["title"].lower()
    if any(k in title for k in BUILD_KW):
        return "build"
    if any(k in title for k in CAMERA_KW):
        return "camera"
    if any(k in title for k in GESTURE_KW):
        return "gesture"
    return "other"


def parse_entries(text: str) -> tuple[str, str, list[dict]]:
    first_entry = re.search(r"^## (?:TS-|AURA-OPT-)", text, re.M)
    intro_end = first_entry.start() if first_entry else -1
    if intro_end < 0:
        intro = text
        rest = ""
    else:
        intro = text[:intro_end].strip()
        rest = text[intro_end:]

    entries: list[dict] = []
    splits = ENTRY_RE.split(rest)
    i = 1
    while i + 3 < len(splits):
        level = splits[i]
        entry_id = splits[i + 1]
        title = splits[i + 2].strip()
        body = splits[i + 3]
        i += 4
        entry = {
            "level": len(level),
            "id": entry_id,
            "title": title,
            "fields": parse_fields(body),
            "date": entry_id[3:11]
            if entry_id.startswith("TS-")
            else OPT_ENTRY_DATE,
        }
        entry["category"] = categorize_entry(entry)
        entries.append(entry)
    return intro, rest, entries


def field_sort_key(name: str) -> tuple[int, str]:
    try:
        return (FIELD_ORDER.index(name), name)
    except ValueError:
        return (999, name)


def symptom_preview(entry: dict) -> str:
    for key in ("증상",):
        items = entry["fields"].get(key, [])
        if items:
            text = items[0]
            return text[:140] + ("…" if len(text) > 140 else "")
    return entry["title"][:100]


def render_field(name: str, items: list[str]) -> str:
    cls = FIELD_CLASS.get(name, "field-default")
    icon = FIELD_ICONS.get(name, "label")
    lis = "".join(f"<li>{inline_format(x)}</li>" for x in items if x)
    if not lis:
        return ""
    return f"""
      <div class="ts-field {cls}">
        <h6 class="field-label">
          <span class="material-icons-outlined" aria-hidden="true">{icon}</span>
          <span>{html.escape(name)}</span>
        </h6>
        <ul class="field-list">{lis}</ul>
      </div>"""


def render_entry(e: dict) -> str:
    sub = " ts-sub" if e["level"] == 3 else ""
    fields_html = ""
    for name in sorted(e["fields"].keys(), key=field_sort_key):
        fields_html += render_field(name, e["fields"][name])
    preview = inline_format(symptom_preview(e))
    cat = e["category"]
    cat_label = next(l for k, l in TABS if k == cat)
    cat_icon = TAB_ICONS.get(cat, "label")
    pretty_date = f"{e['date'][:4]}-{e['date'][4:6]}-{e['date'][6:8]}"
    return f"""
    <details class="ts-entry{sub}" id="{e['id']}" data-id="{e['id']}"
        data-title="{html.escape(e['title'])} {e['id']}"
        data-date="{e['date']}" data-category="{cat}">
      <summary class="ts-entry-header">
        <div class="entry-head-row">
          <span class="ts-id">{e['id']}</span>
          <span class="cat-chip cat-{cat}">
            <span class="material-icons-outlined" aria-hidden="true">{cat_icon}</span>
            <span>{html.escape(cat_label)}</span>
          </span>
          <span class="entry-date">
            <span class="material-icons-outlined" aria-hidden="true">event</span>
            <span class="tnum">{pretty_date}</span>
          </span>
          <span class="entry-title">{inline_format(e['title'])}</span>
          <span class="entry-chevron material-icons-outlined" aria-hidden="true">expand_more</span>
        </div>
        <p class="entry-preview">{preview}</p>
      </summary>
      <div class="ts-entry-body">
        <div class="entry-fields">{fields_html}</div>
      </div>
    </details>"""


def extract_intro_paragraphs(intro: str) -> tuple[str, str]:
    lines = [ln.strip() for ln in intro.splitlines() if ln.strip()]
    title = "Aura Troubleshooting Log"
    paras: list[str] = []
    for ln in lines:
        if ln.startswith("# "):
            title = ln[2:].strip()
        elif ln.startswith("## "):
            continue
        elif ln.startswith("- "):
            continue
        else:
            paras.append(ln)
    return title, " ".join(paras[:2])


def chart_datasets(entries: list[dict]) -> tuple[str, str]:
    counts = Counter(e["category"] for e in entries)
    labels = [label for key, label in TABS if key != "all"]
    data = [counts.get(key, 0) for key, _ in TABS if key != "all"]
    colors = [TAB_COLORS[key] for key, _ in TABS if key != "all"]
    pie = json.dumps(
        {"labels": labels, "data": data, "colors": colors},
        ensure_ascii=False,
    )
    bar_labels = [label for _, label in TABS]
    bar_data = [len(entries) if k == "all" else counts.get(k, 0) for k, _ in TABS]
    bar_colors = [TAB_COLORS[k] for k, _ in TABS]
    bar = json.dumps(
        {"labels": bar_labels, "data": bar_data, "colors": bar_colors},
        ensure_ascii=False,
    )
    return pie, bar


def tab_counts_html(entries: list[dict]) -> str:
    counts = Counter(e["category"] for e in entries)
    parts = []
    for key, label in TABS:
        n = len(entries) if key == "all" else counts.get(key, 0)
        active_cls = "is-active" if key == "all" else ""
        icon = TAB_ICONS.get(key, "label")
        parts.append(
            f'<button type="button" class="tab-pill {active_cls}" data-filter="{key}">'
            f'<span class="material-icons-outlined" aria-hidden="true">{icon}</span>'
            f'<span>{html.escape(label)}</span>'
            f'<span class="badge tnum">{n}</span>'
            f"</button>"
        )
    return "\n".join(parts)


def entries_list_html(entries: list[dict]) -> str:
    items = "\n".join(render_entry(e) for e in entries)
    return f'<div class="ts-list" id="tsList">{items}</div>'


def build_html(intro: str, entries: list[dict], built_at: str) -> str:
    title, subtitle = extract_intro_paragraphs(intro)
    dates = sorted({e["date"] for e in entries}, reverse=True)
    date_options = '<option value="">전체 날짜</option>' + "".join(
        f'<option value="{d}">{d[:4]}-{d[4:6]}-{d[6:8]}</option>' for d in dates
    )
    generated_from = MD_PATH.relative_to(ROOT)
    pie_json, bar_json = chart_datasets(entries)
    tab_links = tab_counts_html(entries)
    entries_html = entries_list_html(entries)

    return f"""<!DOCTYPE html>
<html lang="ko">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>{html.escape(title)} — Aura</title>
  <meta name="description" content="Aura 트러블슈팅 로그 — 필터 + 검색 + 카테고리 뷰" />
  <link rel="stylesheet" href="https://cdn.jsdelivr.net/gh/orioncactus/pretendard@v1.3.9/dist/web/variable/pretendardvariable-dynamic-subset.css" />
  <link href="https://fonts.googleapis.com/icon?family=Material+Icons|Material+Icons+Outlined" rel="stylesheet" />
  <link rel="stylesheet" href="_styles.css" />
  <script src="https://cdn.jsdelivr.net/npm/chart.js@4.4.1/dist/chart.umd.min.js"></script>
  <style>
    .filter-bar {{
      position: sticky;
      top: 56px;
      z-index: 20;
      display: flex;
      flex-direction: column;
      gap: var(--s-3);
      padding: var(--s-3) 0;
      margin: 0 0 var(--s-4);
      background: rgba(250, 250, 250, 0.92);
      backdrop-filter: saturate(180%) blur(8px);
      -webkit-backdrop-filter: saturate(180%) blur(8px);
      border-bottom: 1px solid var(--border);
    }}
    .filter-bar-row {{
      display: flex;
      flex-wrap: wrap;
      gap: var(--s-2);
      align-items: center;
    }}
    .search-box {{
      position: relative;
      flex: 1 1 280px;
      max-width: 380px;
    }}
    .search-box .material-icons-outlined {{
      position: absolute;
      left: 12px;
      top: 50%;
      transform: translateY(-50%);
      color: var(--subtle);
      font-size: 18px;
      pointer-events: none;
    }}
    .search-box input {{
      width: 100%;
      height: 36px;
      padding: 0 12px 0 36px;
      border-radius: var(--r-btn);
      border: 1px solid var(--border-strong);
      background: var(--surface);
      color: var(--text);
      font: inherit;
      font-size: 0.875rem;
    }}
    .search-box input:focus {{
      outline: none;
      border-color: var(--accent);
      box-shadow: 0 0 0 3px rgba(0, 188, 212, 0.15);
    }}
    .filter-select {{
      height: 36px;
      padding: 0 var(--s-3);
      border-radius: var(--r-btn);
      border: 1px solid var(--border-strong);
      background: var(--surface);
      color: var(--text);
      font: inherit;
      font-size: 0.875rem;
    }}
    .visible-count {{
      margin-left: auto;
      display: inline-flex;
      align-items: center;
      gap: var(--s-2);
      font-size: 0.8rem;
      color: var(--muted);
    }}
    .visible-count .material-icons-outlined {{ font-size: 16px; color: var(--subtle); }}

    .ts-list {{ display: flex; flex-direction: column; gap: var(--s-3); }}

    .ts-entry {{
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: var(--r-card);
      overflow: hidden;
      box-shadow: var(--shadow-1);
      transition: border-color 0.15s, box-shadow 0.15s;
    }}
    .ts-entry:hover {{ border-color: var(--border-strong); }}
    .ts-entry[open] {{
      border-color: var(--accent);
      box-shadow: 0 0 0 1px var(--accent), var(--shadow-hover);
    }}
    .ts-entry.ts-sub {{ margin-left: var(--s-4); border-style: dashed; }}
    .ts-entry summary {{
      list-style: none;
      cursor: pointer;
      padding: var(--s-3) var(--s-4);
      display: flex;
      flex-direction: column;
      gap: var(--s-2);
    }}
    .ts-entry summary::-webkit-details-marker {{ display: none; }}
    .entry-head-row {{
      display: flex;
      align-items: center;
      gap: var(--s-2);
      flex-wrap: wrap;
    }}
    .ts-id {{
      display: inline-flex;
      align-items: center;
      gap: 4px;
      font-family: var(--font-mono);
      font-size: 0.72rem;
      letter-spacing: 0.02em;
      padding: 4px 8px;
      border-radius: 6px;
      background: var(--surface-2);
      color: var(--text);
      border: 1px solid var(--border);
      font-weight: 600;
    }}
    .cat-chip {{
      display: inline-flex;
      align-items: center;
      gap: 4px;
      height: 22px;
      padding: 0 8px;
      border-radius: var(--r-chip);
      font-size: 0.72rem;
      font-weight: 600;
      line-height: 1;
    }}
    .cat-chip .material-icons-outlined {{ font-size: 14px; }}
    .entry-date {{
      display: inline-flex;
      align-items: center;
      gap: 4px;
      font-size: 0.75rem;
      color: var(--muted);
      font-variant-numeric: tabular-nums;
    }}
    .entry-date .material-icons-outlined {{ font-size: 14px; color: var(--subtle); }}
    .entry-title {{
      flex: 1 1 100%;
      font-weight: 600;
      font-size: 0.975rem;
      color: var(--text);
      letter-spacing: -0.01em;
      line-height: 1.4;
    }}
    .entry-chevron {{
      font-size: 20px;
      color: var(--muted);
      transition: transform 0.2s;
      margin-left: auto;
    }}
    .ts-entry[open] .entry-chevron {{ transform: rotate(180deg); color: var(--accent-strong); }}
    .entry-preview {{
      margin: 0;
      font-size: 0.85rem;
      color: var(--muted);
      line-height: 1.5;
    }}
    .ts-entry-body {{
      border-top: 1px solid var(--border);
      padding: var(--s-4);
      background: var(--surface-2);
    }}
    .entry-fields {{
      display: grid;
      gap: var(--s-3);
    }}
    .ts-field {{
      background: var(--surface);
      border: 1px solid var(--border);
      border-left: 3px solid var(--border-strong);
      border-radius: var(--r-btn);
      padding: var(--s-3) var(--s-4);
    }}
    .field-label {{
      display: inline-flex;
      align-items: center;
      gap: 6px;
      font-size: 0.72rem;
      text-transform: uppercase;
      letter-spacing: 0.06em;
      font-weight: 700;
      margin: 0 0 var(--s-2);
      color: var(--text);
    }}
    .field-label .material-icons-outlined {{ font-size: 16px; }}
    .field-list {{ margin: 0; padding-left: 18px; font-size: 0.9rem; line-height: 1.6; }}
    .field-list li {{ margin: 2px 0; }}
    .field-symptom {{ border-left-color: var(--field-symptom); }}
    .field-symptom .field-label {{ color: var(--field-symptom); }}
    .field-impact {{ border-left-color: var(--field-impact); }}
    .field-impact .field-label {{ color: var(--field-impact); }}
    .field-repro {{ border-left-color: var(--field-repro); }}
    .field-repro .field-label {{ color: var(--field-repro); }}
    .field-cause {{ border-left-color: var(--field-cause); }}
    .field-cause .field-label {{ color: var(--field-cause); }}
    .field-fix {{ border-left-color: var(--field-fix); }}
    .field-fix .field-label {{ color: var(--field-fix); }}
    .field-verify {{ border-left-color: var(--field-verify); }}
    .field-verify .field-label {{ color: var(--field-verify); }}
    .field-guard {{ border-left-color: var(--field-guard); }}
    .field-guard .field-label {{ color: var(--field-guard); }}
    .field-gonogo {{ border-left-color: var(--field-gonogo); }}
    .field-gonogo .field-label {{ color: var(--field-gonogo); }}
    .empty-state {{
      padding: var(--s-8);
      text-align: center;
      color: var(--muted);
      background: var(--surface);
      border: 1px dashed var(--border);
      border-radius: var(--r-card);
    }}
  </style>
</head>
<body>
  <header class="app-bar">
    <div class="app-bar-inner">
      <a href="index.html" class="brand">
        <span class="brand-mark">A</span>
        <span>Aura Docs</span>
      </a>
      <nav class="app-bar-nav">
        <a href="index.html">
          <span class="material-icons-outlined" aria-hidden="true">hub</span>
          <span>허브</span>
        </a>
        <a href="airtouch-pipeline.html">
          <span class="material-icons-outlined" aria-hidden="true">account_tree</span>
          <span>파이프라인</span>
        </a>
        <a href="troubleshooting-blog.html" class="is-active">
          <span class="material-icons-outlined" aria-hidden="true">bug_report</span>
          <span>트러블슈팅</span>
        </a>
        <a href="../TROUBLESHOOTING.md">
          <span class="material-icons-outlined" aria-hidden="true">description</span>
          <span>SSOT</span>
        </a>
      </nav>
    </div>
  </header>

  <main class="page">
    <section class="hero">
      <span class="eyebrow"><span class="dot"></span>Reliability log</span>
      <h1 class="hero-title">{html.escape(title)}</h1>
      <p class="hero-sub">{html.escape(subtitle)}</p>
      <div class="chip-row">
        <span class="chip is-accent">
          <span class="material-icons-outlined" aria-hidden="true">summarize</span>
          <span><strong class="tnum">{len(entries)}</strong> 건</span>
        </span>
        <span class="chip is-mono">
          <span class="material-icons-outlined" aria-hidden="true">folder</span>
          <code>{html.escape(str(generated_from))}</code>
        </span>
        <span class="chip">
          <span class="material-icons-outlined" aria-hidden="true">schedule</span>
          <span>빌드 {built_at}</span>
        </span>
      </div>
    </section>

    <section class="stats" aria-label="요약 카운트">
      <div class="stat">
        <span class="stat-label"><span class="material-icons-outlined" aria-hidden="true">summarize</span>전체 항목</span>
        <span class="stat-value tnum">{len(entries)}</span>
        <span class="stat-sub">TS + AURA-OPT</span>
      </div>
      <div class="stat">
        <span class="stat-label"><span class="material-icons-outlined" aria-hidden="true">speed</span>최적화</span>
        <span class="stat-value tnum">{sum(1 for e in entries if e['category']=='opt')}</span>
        <span class="stat-sub">AURA-OPT</span>
      </div>
      <div class="stat">
        <span class="stat-label"><span class="material-icons-outlined" aria-hidden="true">photo_camera</span>카메라·MediaPipe</span>
        <span class="stat-value tnum">{sum(1 for e in entries if e['category']=='camera')}</span>
        <span class="stat-sub">CameraX + MP</span>
      </div>
      <div class="stat">
        <span class="stat-label"><span class="material-icons-outlined" aria-hidden="true">touch_app</span>제스처·터치</span>
        <span class="stat-value tnum">{sum(1 for e in entries if e['category']=='gesture')}</span>
        <span class="stat-sub">FSM · 인젝션</span>
      </div>
    </section>

    <section class="chart-grid" aria-label="요약 차트" style="margin-bottom: var(--s-4);">
      <div class="chart-card">
        <span class="chart-card-title"><span class="material-icons-outlined" aria-hidden="true">donut_small</span>카테고리 비율</span>
        <canvas id="chartPie" aria-label="카테고리 비율"></canvas>
      </div>
      <div class="chart-card">
        <span class="chart-card-title"><span class="material-icons-outlined" aria-hidden="true">bar_chart</span>탭별 건수</span>
        <canvas id="chartBar" aria-label="탭별 건수"></canvas>
      </div>
    </section>

    <div class="filter-bar">
      <div class="filter-bar-row">
        <label class="search-box">
          <span class="material-icons-outlined" aria-hidden="true">search</span>
          <input type="search" id="q" placeholder="증상 · 원인 · 파일명 검색…" aria-label="검색" />
        </label>
        <select id="dateFilter" class="filter-select" aria-label="날짜 필터">{date_options}</select>
        <span class="visible-count">
          <span class="material-icons-outlined" aria-hidden="true">visibility</span>
          <span id="visibleCount" class="tnum">{len(entries)} / {len(entries)} 표시</span>
        </span>
      </div>
      <div class="tablist filter-tabs" id="categoryTabs" role="tablist">
        {tab_links}
      </div>
    </div>

    {entries_html}
    <div class="empty-state is-hidden" id="emptyState">
      <span class="material-icons-outlined" aria-hidden="true" style="font-size:28px;">filter_alt_off</span>
      <p>일치하는 항목이 없습니다. 필터를 초기화해 보세요.</p>
    </div>
  </main>

  <footer class="site">
    <div class="footer-inner">
      <span class="row-icon"><span class="material-icons-outlined" aria-hidden="true">edit</span>편집은 <a href="../TROUBLESHOOTING.md">docs/TROUBLESHOOTING.md</a></span>
      <span class="row-icon"><span class="material-icons-outlined" aria-hidden="true">link</span><a href="index.html">통합 허브</a></span>
      <span class="row-icon"><span class="material-icons-outlined" aria-hidden="true">account_tree</span><a href="airtouch-pipeline.html">AirTouch 파이프라인</a></span>
    </div>
  </footer>

  <script>
    const PIE_DATA = {pie_json};
    const BAR_DATA = {bar_json};
    Chart.defaults.font.family = "'Pretendard Variable', Pretendard, -apple-system, system-ui, sans-serif";
    Chart.defaults.color = "#6B7280";
    Chart.defaults.borderColor = "#E5E7EB";

    new Chart(document.getElementById("chartPie"), {{
      type: "doughnut",
      data: {{
        labels: PIE_DATA.labels,
        datasets: [{{ data: PIE_DATA.data, backgroundColor: PIE_DATA.colors, borderWidth: 2, borderColor: "#FFFFFF" }}],
      }},
      options: {{
        responsive: true,
        maintainAspectRatio: false,
        cutout: "62%",
        plugins: {{ legend: {{ position: "bottom", labels: {{ boxWidth: 10, font: {{ size: 11 }}, padding: 10 }} }} }},
      }},
    }});

    new Chart(document.getElementById("chartBar"), {{
      type: "bar",
      data: {{
        labels: BAR_DATA.labels,
        datasets: [{{ data: BAR_DATA.data, backgroundColor: BAR_DATA.colors, borderRadius: 6, borderSkipped: false }}],
      }},
      options: {{
        responsive: true,
        maintainAspectRatio: false,
        plugins: {{ legend: {{ display: false }} }},
        scales: {{
          y: {{ beginAtZero: true, grid: {{ color: "#F3F4F6" }}, ticks: {{ stepSize: 5, font: {{ size: 10 }} }} }},
          x: {{ grid: {{ display: false }}, ticks: {{ font: {{ size: 10 }} }} }},
        }},
      }},
    }});

    let currentTab = "all";
    document.querySelectorAll("#categoryTabs button[data-filter]").forEach((btn) => {{
      btn.addEventListener("click", () => {{
        document.querySelectorAll("#categoryTabs button").forEach((x) => x.classList.remove("is-active"));
        btn.classList.add("is-active");
        currentTab = btn.dataset.filter;
        applyFilter();
      }});
    }});

    const q = document.getElementById("q");
    const dateFilter = document.getElementById("dateFilter");
    const countEl = document.getElementById("visibleCount");
    const emptyState = document.getElementById("emptyState");
    const allEntries = () => [...document.querySelectorAll(".ts-entry")];

    function applyFilter() {{
      const term = (q.value || "").trim().toLowerCase();
      const date = dateFilter.value;
      const entries = allEntries();
      let visible = 0;
      entries.forEach((el) => {{
        const hay = (el.dataset.id + " " + el.dataset.title).toLowerCase();
        const text = el.textContent.toLowerCase();
        const matchQ = !term || hay.includes(term) || text.includes(term);
        const matchD = !date || el.dataset.date === date;
        const matchTab = currentTab === "all" || el.dataset.category === currentTab;
        const show = matchQ && matchD && matchTab;
        el.classList.toggle("is-hidden", !show);
        if (show) visible++;
      }});
      countEl.textContent = visible + " / " + entries.length + " 표시";
      emptyState.classList.toggle("is-hidden", visible !== 0);
    }}
    q.addEventListener("input", applyFilter);
    dateFilter.addEventListener("change", applyFilter);
  </script>
</body>
</html>
"""


def write_hub_meta(entries: list[dict], built_at: str) -> None:
    counts = Counter(e["category"] for e in entries)
    meta = {
        "built_at": built_at,
        "entry_count": len(entries),
        "categories": {k: counts.get(k, 0) for k, _ in TABS if k != "all"},
        "opt_count": counts.get("opt", 0),
        "ssot": str(MD_PATH.relative_to(ROOT)),
    }
    META_PATH.write_text(json.dumps(meta, ensure_ascii=False, indent=2), encoding="utf-8")


def main() -> None:
    text = MD_PATH.read_text(encoding="utf-8")
    intro, _, entries = parse_entries(text)
    built_at = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")
    OUT_PATH.write_text(build_html(intro, entries, built_at), encoding="utf-8")
    write_hub_meta(entries, built_at)
    print(f"Wrote {len(entries)} entries → {OUT_PATH}")
    print(f"Wrote hub-meta.json ({len(entries)} entries)")


if __name__ == "__main__":
    main()
