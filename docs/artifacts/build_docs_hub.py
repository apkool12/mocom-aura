#!/usr/bin/env python3
"""Generate docs/artifacts/index.html hub from hub-meta.json."""

from __future__ import annotations

import html
import json
from pathlib import Path

ARTIFACTS = Path(__file__).resolve().parent
META_PATH = ARTIFACTS / "hub-meta.json"
OUT_PATH = ARTIFACTS / "index.html"

TAB_LABELS = {
    "opt": "최적화",
    "build": "빌드·CI",
    "camera": "카메라",
    "gesture": "제스처",
    "other": "기타",
}

OPT_CYCLES = [
    {"cycle": 1, "label": "루프·틱 검증"},
    {"cycle": 5, "label": "EMA·드랍 목표"},
    {"cycle": 10, "label": "핀치·오버레이"},
    {"cycle": 15, "label": "발열 완화"},
    {"cycle": 20, "label": "정량 마일스톤"},
]


def main() -> None:
    if not META_PATH.exists():
        raise SystemExit("hub-meta.json missing — run build_troubleshooting_blog.py first")
    meta = json.loads(META_PATH.read_text(encoding="utf-8"))
    built_at = html.escape(meta["built_at"])
    entry_count = meta["entry_count"]
    cats = meta.get("categories", {})
    chart_labels = json.dumps(
        [TAB_LABELS.get(k, k) for k in cats],
        ensure_ascii=False,
    )
    chart_data = json.dumps(list(cats.values()), ensure_ascii=False)
    chart_colors = json.dumps(
        ["#3dd6c6", "#5b8def", "#ff9f43", "#b07cff", "#8b95ad"][: len(cats)],
        ensure_ascii=False,
    )
    opt_json = json.dumps(
        {"labels": [f"C{c['cycle']}" for c in OPT_CYCLES], "data": [1, 1, 1, 1, 1]},
        ensure_ascii=False,
    )

    html_out = f"""<!DOCTYPE html>
<html lang="ko">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>Aura Docs Hub</title>
  <link href="https://fonts.googleapis.com/css2?family=Roboto:wght@400;500;700&display=swap" rel="stylesheet" />
  <link href="https://fonts.googleapis.com/icon?family=Material+Icons" rel="stylesheet" />
  <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/materialize/1.0.0/css/materialize.min.css" />
  <script src="https://cdn.jsdelivr.net/npm/chart.js@4.4.1/dist/chart.umd.min.js"></script>
  <style>
    :root {{
      --bg: #0a0c10; --surface: #12161f; --outline: #2a3348;
      --text: #e8ecf4; --muted: #8b95ad; --primary: #7c6cf0; --secondary: #3dd6c6;
    }}
    body {{ background: var(--bg); color: var(--text); font-family: Roboto, sans-serif; min-height: 100vh; display: flex; flex-direction: column; }}
    nav {{ background: linear-gradient(135deg, #141828, #0c1018); border-bottom: 1px solid var(--outline); box-shadow: none; }}
    nav .brand-logo {{ color: var(--secondary) !important; font-weight: 700; font-size: 1.4rem; }}
    nav a {{ color: var(--muted); }}
    .container-main {{ flex: 1; width: 100%; max-width: 1200px; margin: 0 auto; padding: 0 1rem 1rem; }}
    .hero {{ padding: 1.25rem 0 0.5rem; }}
    .hero h4 {{ margin: 0.25rem 0; font-weight: 700; }}
    .chip {{ background: var(--surface); color: var(--text); border: 1px solid var(--outline); }}
    .dash {{ display: grid; grid-template-columns: repeat(auto-fit, minmax(140px, 1fr)); gap: 0.75rem; margin: 1rem 0; }}
    .dash .card-panel {{ background: var(--surface); border: 1px solid var(--outline); border-radius: 12px; padding: 1rem; margin: 0; text-align: center; }}
    .dash .big {{ font-size: 1.75rem; font-weight: 700; color: var(--secondary); }}
    .charts {{ display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 0.75rem; margin-bottom: 1rem; }}
    @media (max-width: 900px) {{ .charts {{ grid-template-columns: 1fr; }} }}
    .chart-box {{ background: var(--surface); border: 1px solid var(--outline); border-radius: 12px; padding: 0.5rem; height: 200px; }}
    .tabs {{ background: var(--surface); border-radius: 12px 12px 0 0; border: 1px solid var(--outline); border-bottom: none; }}
    .tabs .tab a {{ color: var(--muted); }}
    .tabs .tab a.active {{ color: var(--secondary); }}
    .tabs .indicator {{ background: var(--secondary); }}
    .frame-wrap {{
      border: 1px solid var(--outline);
      border-radius: 0 0 12px 12px;
      overflow: hidden;
      background: #0c0e14;
      min-height: 70vh;
    }}
    .frame-wrap iframe {{ width: 100%; height: 72vh; border: 0; display: block; }}
    footer {{ border-top: 1px solid var(--outline); padding: 1rem; text-align: center; font-size: 0.85rem; color: var(--muted); }}
    footer a {{ color: var(--secondary); }}
    code {{ background: #1a2030; padding: 0.1em 0.35em; border-radius: 4px; font-size: 0.85em; }}
  </style>
</head>
<body>
  <nav>
    <div class="nav-wrapper container">
      <a href="#" class="brand-logo">Aura Docs</a>
      <ul class="right hide-on-med-and-down">
        <li><a href="../TROUBLESHOOTING.md">TROUBLESHOOTING.md</a></li>
        <li><a href="../TECH_SPEC.md">TECH_SPEC.md</a></li>
        <li><a href="../OPTIMIZATION_LOOP.md">OPTIMIZATION_LOOP.md</a></li>
      </ul>
    </div>
  </nav>

  <div class="container-main">
    <div class="hero">
      <p class="grey-text text-lighten-1" style="margin:0;font-size:0.75rem;text-transform:uppercase;letter-spacing:0.1em;">Documentation hub</p>
      <h4>AirTouch · 트러블슈팅 통합 뷰</h4>
      <p class="grey-text">SSOT는 Markdown · 이 페이지는 Chart.js + Material 탭/iframe 뷰어</p>
      <div>
        <div class="chip">빌드 {built_at}</div>
        <div class="chip">트러블슈팅 <strong>{entry_count}</strong>건</div>
        <div class="chip">SSOT <code>docs/TROUBLESHOOTING.md</code></div>
      </div>
    </div>

    <div class="dash">
      <div class="card-panel"><div class="big">{entry_count}</div><div class="grey-text">TS + OPT 항목</div></div>
      <div class="card-panel"><div class="big">{cats.get('opt', 0)}</div><div class="grey-text">AURA-OPT</div></div>
      <div class="card-panel"><div class="big">{cats.get('camera', 0)}</div><div class="grey-text">카메라·MP</div></div>
      <div class="card-panel"><div class="big">{cats.get('gesture', 0)}</div><div class="grey-text">제스처·터치</div></div>
      <div class="card-panel"><div class="big">5</div><div class="grey-text">OPT 마일스톤</div></div>
    </div>

    <div class="charts">
      <div class="chart-box"><canvas id="hubCatChart"></canvas></div>
      <div class="chart-box"><canvas id="hubOptChart"></canvas></div>
      <div class="chart-box"><canvas id="hubBarChart"></canvas></div>
    </div>

    <ul class="tabs">
      <li class="tab col s6"><a class="active" href="#panel-pipeline"><i class="material-icons left" style="font-size:1.1rem">account_tree</i>파이프라인</a></li>
      <li class="tab col s6"><a href="#panel-ts"><i class="material-icons left" style="font-size:1.1rem">bug_report</i>트러블슈팅</a></li>
    </ul>

    <div id="panel-pipeline" class="col s12 frame-wrap">
      <iframe src="airtouch-pipeline.html" title="AirTouch 파이프라인" loading="lazy"></iframe>
    </div>
    <div id="panel-ts" class="col s12 frame-wrap">
      <iframe src="troubleshooting-blog.html" title="트러블슈팅 블로그" loading="lazy"></iframe>
    </div>
  </div>

  <footer class="container">
    <p>재생성: <code>scripts/build-docs-artifacts.sh</code> · pre-commit은 troubleshooting-blog.html만 자동 갱신</p>
    <p><a href="troubleshooting-blog.html">트러블슈팅 단독</a> · <a href="airtouch-pipeline.html">파이프라인 단독</a></p>
  </footer>

  <script src="https://cdnjs.cloudflare.com/ajax/libs/materialize/1.0.0/js/materialize.min.js"></script>
  <script>
    const CAT = {{ labels: {chart_labels}, data: {chart_data}, colors: {chart_colors} }};
    Chart.defaults.color = "#8b95ad";
    Chart.defaults.borderColor = "#2a3348";

    new Chart(document.getElementById("hubCatChart"), {{
      type: "doughnut",
      data: {{ labels: CAT.labels, datasets: [{{ data: CAT.data, backgroundColor: CAT.colors, borderWidth: 0 }}] }},
      options: {{ responsive: true, maintainAspectRatio: false, plugins: {{ title: {{ display: true, text: "카테고리", color: "#e8ecf4", font: {{ size: 12 }} }}, legend: {{ position: "bottom", labels: {{ boxWidth: 8, font: {{ size: 9 }} }} }} }} }}
    }});

    const OPT = {opt_json};
    new Chart(document.getElementById("hubOptChart"), {{
      type: "line",
      data: {{ labels: OPT.labels, datasets: [{{ data: OPT.data, borderColor: "#3dd6c6", backgroundColor: "rgba(61,214,198,0.15)", fill: true, tension: 0.3 }}] }},
      options: {{ responsive: true, maintainAspectRatio: false, plugins: {{ title: {{ display: true, text: "OPT 루프 마일스톤", color: "#e8ecf4", font: {{ size: 12 }} }}, legend: {{ display: false }} }}, scales: {{ y: {{ display: false }}, x: {{ ticks: {{ font: {{ size: 9 }} }} }} }} }}
    }});

    new Chart(document.getElementById("hubBarChart"), {{
      type: "bar",
      data: {{ labels: CAT.labels, datasets: [{{ data: CAT.data, backgroundColor: CAT.colors, borderRadius: 6 }}] }},
      options: {{ responsive: true, maintainAspectRatio: false, plugins: {{ title: {{ display: true, text: "항목 수", color: "#e8ecf4", font: {{ size: 12 }} }}, legend: {{ display: false }} }}, scales: {{ y: {{ beginAtZero: true, ticks: {{ stepSize: 1 }} }} }} }}
    }});

    M.Tabs.init(document.querySelector(".tabs"));
  </script>
</body>
</html>
"""
    OUT_PATH.write_text(html_out, encoding="utf-8")
    print(f"Wrote hub → {OUT_PATH}")


if __name__ == "__main__":
    main()
