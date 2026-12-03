"use strict";
const $ = id => document.getElementById(id);
const player = $("player"), overlay = $("captionOverlay"), list = $("cueList");
let cues = [], ccOn = true, active = -1, previewUrl;
const fmt = t => [Math.floor(t / 3600), Math.floor(t / 60) % 60, Math.floor(t) % 60]
  .map(n => String(n).padStart(2, "0")).join(":");
function renderCaption() {
  const i = cues.findIndex(c => player.currentTime >= c.start && player.currentTime < c.end);
  overlay.replaceChildren();
  if (ccOn && i >= 0) {
    const span = document.createElement("span");
    span.textContent = cues[i].text;
    span.dir = "auto";
    overlay.append(span);
  }
  if (i !== active) {
    active = i;
    list.querySelectorAll(".cue").forEach((el, j) => el.classList.toggle("active", j === i));
  }
}
$("ccBtn").setAttribute("aria-pressed", "true");
$("ccBtn").addEventListener("click", () => {
  ccOn = !ccOn;
  $("ccBtn").classList.toggle("off", !ccOn);
  $("ccBtn").setAttribute("aria-pressed", String(ccOn));
  renderCaption();
});
player.addEventListener("timeupdate", renderCaption);
player.addEventListener("seeked", renderCaption);
$("file").addEventListener("change", () => {
  if (previewUrl) URL.revokeObjectURL(previewUrl);
  const file = $("file").files[0];
  if (!file) return;
  previewUrl = URL.createObjectURL(file);
  player.src = previewUrl;
  player.style.display = "block";
  $("emptyPlayer").style.display = "none";
  cues = [];
  list.replaceChildren();
  renderCaption();
});
async function jsonRequest(url, options = {}) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), options.body ? 30 * 60 * 1000 : 30000);
  try {
    const response = await fetch(url, { ...options, signal: controller.signal });
    let data;
    try { data = await response.json(); }
    catch { throw new Error(`HTTP ${response.status}: invalid server response`); }
    if (!response.ok) throw new Error(data.error || `HTTP ${response.status}`);
    return data;
  } finally { clearTimeout(timeout); }
}
function showResult(job) {
  cues = job.cues;
  active = -1;
  list.replaceChildren();
  const fragment = document.createDocumentFragment();
  cues.forEach(cue => {
    const li = document.createElement("li"), button = document.createElement("button");
    button.type = "button";
    button.className = "cue";
    const time = document.createElement("span"), text = document.createElement("span");
    time.className = "cue-time";
    time.dir = "ltr";
    time.textContent = `${fmt(cue.start)} – ${fmt(cue.end)}`;
    text.className = "cue-text";
    text.dir = "auto";
    text.textContent = cue.text;
    button.append(time, text);
    button.addEventListener("click", () => {
      player.currentTime = cue.start;
      player.play().catch(() => {});
    });
    li.append(button);
    fragment.append(li);
  });
  list.append(fragment);
  $("downloads").replaceChildren();
  Object.entries(job.files).forEach(([kind, url]) => {
    const link = document.createElement("a");
    link.href = url;
    link.textContent = `↓ ${kind.toUpperCase()}`;
    $("downloads").append(link);
  });
  $("downloads").style.display = "flex";
  $("meta").textContent = `Engine: ${job.meta.engine} · Model: ${job.meta.model} · Language: ${job.meta.language}`;
  $("status").textContent = job.meta.engine === "demo"
    ? "تەنها دەقی نموونەییە؛ ئەمە ژێرنووسی ڤیدیۆکەت نییە."
    : cues.length ? `تەواو بوو · ${cues.length} ژێرنووس` : "هیچ قسەیەکی ناسراوە نەدۆزرایەوە.";
  $("status").className = "status done";
  renderCaption();
}
$("form").addEventListener("submit", async event => {
  event.preventDefault();
  const demo = $("demo").checked, file = $("file").files[0];
  $("progressWrap").style.display = "block";
  $("status").className = "status";
  if (!demo && !file) { $("status").textContent = "تکایە فایلێک هەڵبژێرە."; return; }
  $("go").disabled = true;
  $("file").disabled = true;
  $("downloads").style.display = "none";
  $("meta").textContent = "";
  cues = [];
  list.replaceChildren();
  renderCaption();
  $("progressFill").style.width = "0%";
  $("status").textContent = "ناردنی فایل…";
  try {
    const body = new FormData();
    if (!demo && file) body.append("video", file);
    body.append("demo", String(demo));
    for (const key of ["language", "model", "format", "duration"]) body.append(key, $(key).value);
    body.append("chunk_seconds", $("chunk").value);
    body.append("burn", String($("burn").checked));
    body.append("mux", String($("mux").checked));
    const { job_id } = await jsonRequest("/api/process", { method: "POST", body });
    for (;;) {
      const job = await jsonRequest(`/api/job/${job_id}`);
      $("progressFill").style.width = Math.max(0, Math.min(100, job.progress || 0)) + "%";
      $("status").textContent = job.log || job.status;
      if (job.status === "error") throw new Error(job.error || "Transcription failed");
      if (job.status === "done") { showResult(job); break; }
      await new Promise(resolve => setTimeout(resolve, 1200));
    }
  } catch (error) {
    $("status").className = "status error";
    $("status").textContent = "هەڵە: " + (error.name === "AbortError" ? "Connection timed out. Check your server." : error.message);
  } finally {
    $("go").disabled = false;
    $("file").disabled = false;
  }
});
