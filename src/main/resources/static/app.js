/* Groundtruth inspection UI. Plain JS, no build step. */
const $ = (sel) => document.querySelector(sel);
const fmt = (v, digits = 4) => (v == null ? "n/a" : Number(v).toFixed(digits));
const esc = (s) => (s == null ? "" : String(s).replace(/[&<>"']/g, (c) => ({
  "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
}[c])));

let state = { runs: [], cases: [], runDetail: null };

/* ---------------- navigation ---------------- */
document.querySelectorAll("nav button").forEach((btn) => {
  btn.addEventListener("click", () => {
    document.querySelectorAll("nav button").forEach((b) => b.classList.remove("active"));
    document.querySelectorAll(".view").forEach((v) => v.classList.remove("active"));
    btn.classList.add("active");
    $("#view-" + btn.dataset.view).classList.add("active");
  });
});

/* ---------------- drawer ---------------- */
function openDrawer(html) {
  $("#drawer-content").innerHTML = html;
  $("#drawer").classList.remove("hidden");
}
$("#drawer-close").addEventListener("click", () => $("#drawer").classList.add("hidden"));
document.addEventListener("keydown", (e) => { if (e.key === "Escape") $("#drawer").classList.add("hidden"); });

const pill = (text) => `<span class="pill ${esc(text.toLowerCase())}">${esc(text.toLowerCase())}</span>`;

/* ---------------- dataset view ---------------- */
async function loadDataset() {
  const meta = await fetch("/api/datasets").then((r) => r.json());
  const review = meta.review || {};
  $("#dataset-meta").innerHTML = `
    <div class="card"><div class="k">Dataset</div><div class="v">${esc(meta.name)}</div></div>
    <div class="card"><div class="k">Cases</div><div class="v">${meta.caseCount}</div></div>
    <div class="card"><div class="k">Corpus documents</div><div class="v">${meta.corpusSize}</div></div>
    <div class="card"><div class="k">Reviewed / unreviewed</div>
      <div class="v">${review.reviewedCaseCount ?? "?"} / ${review.unreviewedCaseCount ?? "?"}</div></div>
    <div class="card"><div class="k">Validation</div>
      <div class="v ${meta.validationErrors.length ? "regression" : ""}">
        ${meta.validationErrors.length ? meta.validationErrors.length + " errors" : "valid"}</div></div>`;

  const cases = await fetch("/api/datasets/cases").then((r) => r.json());
  state.cases = cases;
  renderCases(cases);
}

function renderCases(cases) {
  $("#cases-table tbody").innerHTML = cases.map((c) => `
    <tr data-id="${esc(c.id)}">
      <td><code>${esc(c.id)}</code></td>
      <td>${esc(c.query)}</td>
      <td>${pill(c.difficulty)}</td>
      <td><code>${esc((c.relevantDocIds || []).join(", ")) || "—"}</code></td>
      <td>${pill(c.labelStatus)}</td>
    </tr>`).join("");
  $("#cases-table tbody").querySelectorAll("tr").forEach((tr) => {
    tr.addEventListener("click", () => openCase(tr.dataset.id));
  });
}

$("#case-search").addEventListener("input", applyCaseFilters);
$("#case-difficulty").addEventListener("change", applyCaseFilters);
$("#case-status").addEventListener("change", applyCaseFilters);
function applyCaseFilters() {
  const q = $("#case-search").value.toLowerCase();
  const d = $("#case-difficulty").value;
  const s = $("#case-status").value;
  renderCases(state.cases.filter((c) =>
    (!q || c.query.toLowerCase().includes(q)) &&
    (!d || c.difficulty === d) && (!s || c.labelStatus === s)));
}

async function openCase(caseId) {
  const c = await fetch(`/api/datasets/cases/${caseId}`).then((r) => r.json());
  openDrawer(`
    <h3 style="margin-top:0">Case ${esc(c.id)}</h3>
    <div class="kv">
      <div class="k">Query</div><div>${esc(c.query)}</div>
      <div class="k">Difficulty</div><div>${pill(c.difficulty)}</div>
      <div class="k">Label status</div><div>${pill(c.labelStatus)}</div>
      <div class="k">Notes</div><div>${esc(c.notes) || "—"}</div>
    </div>
    <h3>Relevant documents</h3>
    ${c.relevantDocuments.map((d) => `
      <div class="rank-list"><li><span class="docid"><code>${esc(d.id)}</code></span>
      <span>${esc(d.title || "")}</span></li></div>`).join("")}
    <h3>Expected evidence phrases</h3>
    ${(c.expectedEvidence || []).length
      ? "<ul>" + c.expectedEvidence.map((p) => `<li><code>${esc(p)}</code></li>`).join("") + "</ul>"
      : '<p class="hint">none</p>'}
    ${c.referenceAnswer ? `<h3>Reference answer</h3><pre class="doc">${esc(c.referenceAnswer)}</pre>` : ""}`);
}

/* ---------------- runs view ---------------- */
async function loadRuns() {
  state.runs = await fetch("/api/runs").then((r) => r.json());
  const body = $("#runs-table tbody");
  body.innerHTML = state.runs.map((r) => {
    const s10 = (r.summary || []).find((s) => s.cutoff === 10) || {};
    return `<tr data-id="${esc(r.runId)}">
      <td><code>${esc(r.runId)}</code></td>
      <td>${esc((r.createdAt || "").replace("T", " ").slice(0, 19))}</td>
      <td>${esc(r.adapterName)}</td>
      <td>${r.durationMs} ms</td>
      <td>${fmt(r.consistency, 3)}</td>
      <td>${fmt(s10.recallAtK)}</td>
      <td>${fmt(s10.ndcgAtK)}</td>
      <td>${fmt(s10.mrr)}</td>
    </tr>`;
  }).join("");
  body.querySelectorAll("tr").forEach((tr) => {
    tr.addEventListener("click", () => openRun(tr.dataset.id));
  });
  // populate compare selectors
  const opts = state.runs.map((r) =>
    `<option value="${esc(r.runId)}">${esc(r.runId)} · ${esc(r.adapterName)} · ${(r.createdAt || "").slice(0, 10)}</option>`);
  $("#cmp-a").innerHTML = opts.join("");
  $("#cmp-b").innerHTML = opts.join("");
  if (state.runs.length > 1) { $("#cmp-a").selectedIndex = 1; }
}

async function openRun(runId) {
  const run = await fetch(`/api/runs/${runId}`).then((r) => r.json());
  state.runDetail = run;
  const s10 = run.summaries.find((s) => s.cutoff === 10);
  const cases = [...run.cases].sort((a, b) =>
    (a.metricsAtPrimaryCutoff.recallAtK ?? 1) - (b.metricsAtPrimaryCutoff.recallAtK ?? 1));
  openDrawer(`
    <h3 style="margin-top:0">Run <code>${esc(run.metadata.runId)}</code></h3>
    <div class="kv">
      <div class="k">Adapter</div><div>${esc(run.metadata.configuration.adapterName)}</div>
      <div class="k">Created</div><div>${esc(run.metadata.createdAt)}</div>
      <div class="k">Duration</div><div>${run.metadata.durationMs} ms</div>
      <div class="k">Run-to-run consistency</div><div>${fmt(run.metadata.runToRunConsistency, 3)}</div>
    </div>
    <h3>Metrics</h3>
    <div class="metric-grid">
      <div class="metric"><div class="k">Recall@10</div><div class="v">${fmt(s10.recallAtK)}</div></div>
      <div class="metric"><div class="k">Precision@10</div><div class="v">${fmt(s10.precisionAtK)}</div></div>
      <div class="metric"><div class="k">MRR</div><div class="v">${fmt(s10.mrr)}</div></div>
      <div class="metric"><div class="k">NDCG@10</div><div class="v">${fmt(s10.ndcgAtK)}</div></div>
      <div class="metric"><div class="k">Evidence coverage</div><div class="v">${fmt(s10.evidenceCoverage)}</div></div>
      <div class="metric"><div class="k">Unanswerable rejection</div><div class="v">${fmt(s10.unanswerableRejectionRate)}</div></div>
    </div>
    <h3>Worst cases (Recall@10)</h3>
    <table class="data"><thead><tr><th>Case</th><th>Query</th><th>Recall</th></tr></thead><tbody>
      ${cases.slice(0, 15).map((c) => `
        <tr data-id="${esc(c.caseId)}"><td><code>${esc(c.caseId)}</code></td>
        <td>${esc(c.query)}</td>
        <td class="${(c.metricsAtPrimaryCutoff.recallAtK ?? 1) < 1 ? "regression" : ""}">${fmt(c.metricsAtPrimaryCutoff.recallAtK)}</td></tr>`).join("")}
    </tbody></table>`);
  $("#drawer-content").querySelectorAll("tr[data-id]").forEach((tr) => {
    tr.addEventListener("click", () => openRunCase(run.metadata.runId, tr.dataset.id));
  });
}

async function openRunCase(runId, caseId) {
  const c = await fetch(`/api/runs/${runId}/cases/${caseId}`).then((r) => r.json());
  const caseMeta = await fetch(`/api/datasets/cases/${caseId}`).then((r) => r.json());
  const relevant = new Set(caseMeta.relevantDocIds || []);
  const eval10 = (c.evaluations || []).find((e) => e.k === 10) || {};
  openDrawer(`
    <h3 style="margin-top:0"><code>${esc(c.caseId)}</code> in run <code>${esc(runId)}</code></h3>
    <div class="kv"><div class="k">Query</div><div>${esc(c.query)}</div>
      <div class="k">Difficulty</div><div>${pill(c.difficulty)}</div></div>
    <h3>Ranking (top 10)</h3>
    <ol class="rank-list">
      ${(c.ranked || []).slice(0, 10).map((r) => `
        <li class="${relevant.has(r.docId) ? "hit" : ""}">
          <span class="rk">${r.rank}</span>
          <code class="docid">${esc(r.docId)}</code>
          <span>${relevant.has(r.docId) ? "relevant" : ""}</span>
          <span class="sc">${r.score.toFixed(3)}</span>
          <button class="ghost view-doc" data-id="${esc(r.docId)}">view</button>
        </li>`).join("")}
      ${(c.ranked || []).length === 0 ? '<p class="hint">no results — retrieval abstained or found nothing</p>' : ""}
    </ol>
    <h3>Evidence phrases</h3>
    <ul>${Object.entries(eval10.evidencePhrasesFound || {}).map(([p, ok]) =>
      `<li>${ok ? "✅" : "❌"} <code>${esc(p)}</code></li>`).join("")}</ul>
    <div class="metric-grid">
      <div class="metric"><div class="k">Recall@10</div><div class="v">${fmt(eval10.recallAtK)}</div></div>
      <div class="metric"><div class="k">NDCG@10</div><div class="v">${fmt(eval10.ndcgAtK)}</div></div>
      <div class="metric"><div class="k">Evidence coverage</div><div class="v">${fmt(eval10.evidenceCoverage)}</div></div>
      <div class="metric"><div class="k">Citation coverage</div><div class="v">${fmt(eval10.citationCoverage)}</div></div>
    </div>`);
  $("#drawer-content").querySelectorAll(".view-doc").forEach((btn) => {
    btn.addEventListener("click", () => openDoc(btn.dataset.id));
  });
}

async function openDoc(docId) {
  const d = await fetch(`/api/datasets/corpus/${docId}`).then((r) => r.json());
  openDrawer(`
    <h3 style="margin-top:0"><code>${esc(d.id)}</code> — ${esc(d.title)}</h3>
    <pre class="doc">${esc(d.text)}</pre>`);
}

/* ---------------- compare view ---------------- */
$("#cmp-go").addEventListener("click", async () => {
  const a = $("#cmp-a").value, b = $("#cmp-b").value;
  if (!a || !b || a === b) return;
  const cmp = await fetch(`/api/compare?runA=${a}&runB=${b}`).then((r) => r.json());
  const hasRegression = cmp.metricDeltas.some((d) => d.regression);
  // MRR, evidence and citation coverage are computed over the same retrieval at
  // every cutoff; showing them once at @10 keeps the table readable.
  const cutoffIndependent = new Set(["mrr", "evidenceCoverage", "citationCoverage"]);
  const rows = cmp.metricDeltas
    .filter((d) => !cutoffIndependent.has(d.metric) || d.cutoff === 10)
    .map((d) => `
    <tr><td>${esc(d.metric)}@${d.cutoff}</td>
      <td class="num">${fmt(d.runAValue)}</td>
      <td class="num">${fmt(d.runBValue)}</td>
      <td class="num ${d.delta < 0 ? "regression" : "improvement"}">${d.delta >= 0 ? "+" : ""}${fmt(d.delta)}</td>
      <td>${d.regression ? "REGRESSION" : ""}</td></tr>`).join("");
  const caseRows = cmp.caseDeltas.map((c) => `
    <tr data-id="${esc(c.caseId)}"><td><code>${esc(c.caseId)}</code></td>
      <td>${esc(c.query)}</td><td>${pill(c.difficulty)}</td>
      <td class="num">${fmt(c.recallA)}</td><td class="num">${fmt(c.recallB)}</td>
      <td class="num regression">${fmt(c.delta)}</td></tr>`).join("");
  $("#compare-result").innerHTML = `
    <div class="banner ${hasRegression ? "fail" : "pass"}">
      ${hasRegression ? "Recall regression beyond 1 percentage point — the CI gate would fail this change."
        : "No recall regression beyond the 1pp threshold."}
    </div>
    <table class="data delta-table"><thead><tr><th>Metric</th><th>A</th><th>B</th><th>Δ</th><th></th></tr></thead>
      <tbody>${rows}</tbody></table>
    <h3>Cases with declining recall (${cmp.caseDeltas.length})</h3>
    ${caseRows ? `<table class="data"><thead><tr><th>Case</th><th>Query</th><th>Difficulty</th><th>A</th><th>B</th><th>Δ</th></tr></thead><tbody>${caseRows}</tbody></table>`
      : '<p class="hint">No individual case lost recall.</p>'}`;
});

/* ---------------- baseline view ---------------- */
async function loadBaseline() {
  const info = await fetch("/api/baseline").then((r) => r.json());
  const pin = info.pinned;
  $("#baseline-info").innerHTML = pin ? `
    <div class="cards">
      <div class="card"><div class="k">Pinned baseline run</div><div class="v"><code>${esc(pin.runId)}</code></div></div>
      <div class="card"><div class="k">Dataset</div><div class="v">${esc(pin.datasetId)}</div></div>
      <div class="card"><div class="k">Pinned by</div><div class="v">${esc(pin.pinnedBy)}</div></div>
      <div class="card"><div class="k">Reason</div><div class="v" style="font-size:13px">${esc(pin.reason)}</div></div>
    </div>` : '<p class="hint">No baseline pinned yet. Run <code>groundtruth pin-baseline</code>.</p>';
  $("#overrides-info").innerHTML = (info.overrides || []).length
    ? `<table class="data"><thead><tr><th>Run</th><th>Approved by</th><th>Reason</th></tr></thead><tbody>
        ${info.overrides.map((o) => `<tr><td><code>${esc(o.runId)}</code></td>
          <td>${esc(o.approvedBy)}</td><td>${esc(o.reason)}</td></tr>`).join("")}
       </tbody></table>`
    : '<p class="hint">No overrides recorded.</p>';
}

/* ---------------- boot ---------------- */
loadDataset();
loadRuns().then(loadBaseline);
