// Slotify frontend: talks to the Java server's /api endpoints.

const state = { subjects: [], teachers: [], batches: [], rooms: [], entries: [], conflicts: [], days: [], periods: 8 };
const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];

// ---------- API helpers ----------

async function api(method, url, data) {
  const opts = { method };
  if (data) {
    opts.headers = { "Content-Type": "application/x-www-form-urlencoded" };
    opts.body = new URLSearchParams(data);
  }
  const res = await fetch(url, opts);
  const json = await res.json().catch(() => ({ error: "Bad response from server" }));
  if (!res.ok) throw new Error(json.error || res.statusText);
  return json;
}
const getJSON = url => api("GET", url);
const postForm = (url, data) => api("POST", url, data);

async function reload() {
  Object.assign(state, await getJSON("/api/data"));
  state.loaded = true;
  const count = $("#nav-conflicts");
  count.textContent = String(state.conflicts.length);
  count.hidden = !state.conflicts.length;
  fillDropdowns();
  renderManage();
  await renderActiveTab();
}

// ---------- Small DOM helpers ----------

function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (v == null || v === false) continue;
    if (k === "class") node.className = v;
    else if (k === "style") node.style.cssText = v;
    else if (k.startsWith("on")) node.addEventListener(k.slice(2), v);
    else node.setAttribute(k, v);
  }
  for (const c of children.flat()) {
    if (c != null) node.append(c instanceof Node ? c : document.createTextNode(c));
  }
  return node;
}

function setOptions(select, items, keep = true) {
  const old = select.value;
  select.replaceChildren(...items.map(([value, label]) => el("option", { value }, label)));
  if (keep && items.some(([v]) => v === old)) select.value = old;
}

const SVG_NS = "http://www.w3.org/2000/svg";
function icon(name) {
  const svg = document.createElementNS(SVG_NS, "svg");
  svg.setAttribute("class", "icon");
  svg.setAttribute("aria-hidden", "true");
  const use = document.createElementNS(SVG_NS, "use");
  use.setAttribute("href", "#i-" + name);
  svg.append(use);
  return svg;
}

let toastTimer;
function toast(text, ok = true) {
  const t = $("#toast");
  t.replaceChildren(icon(ok ? "check" : "alert"), el("span", {}, text));
  t.className = "toast " + (ok ? "ok" : "err");
  t.setAttribute("role", ok ? "status" : "alert");
  t.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (t.hidden = true), ok ? 3500 : 7000);
}

// Colour per subject: a fixed set of well-separated hues, given out in subject-list order.
// Reds are left out so they only ever mean "clash".
const SUBJECT_HUES = [215, 165, 30, 280, 190, 320, 50, 95, 245, 135];
function hue(code) {
  const i = state.subjects.findIndex(s => s.code === code);
  if (i >= 0) return SUBJECT_HUES[i % SUBJECT_HUES.length];
  let h = 0;
  for (const ch of code) h = (h * 31 + ch.charCodeAt(0)) % SUBJECT_HUES.length;
  return SUBJECT_HUES[h];
}

const periodStart = p => `${String(8 + p).padStart(2, "0")}:00`;
const periodEnd = p => periodStart(p + 1);
const DAY_NAMES = { MON: "Monday", TUE: "Tuesday", WED: "Wednesday", THU: "Thursday", FRI: "Friday" };
const dayName = d => DAY_NAMES[d] ?? d;
const todayCode = () => ["SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"][new Date().getDay()];
const plural = (n, word, many = word + "s") => `${n} ${n === 1 ? word : many}`;

// ---------- Loading, empty and error states ----------

// Each view keeps a counter so a slow, older response never overwrites a newer one.
const renderSeq = {};
const nextToken = key => (renderSeq[key] = (renderSeq[key] ?? 0) + 1);
const isCurrent = (key, token) => renderSeq[key] === token;

// Runs show() only if the work takes long enough to be noticed; returns a cancel function.
function afterDelay(show, ms = 150) {
  const timer = setTimeout(show, ms);
  return () => clearTimeout(timer);
}

function stateBox({ icon: name, title, text, action, kind = "" }) {
  return el("div", { class: "state " + kind, role: kind === "error" ? "alert" : null },
    icon(name), el("h3", {}, title), text ? el("p", {}, text) : null, action ?? null);
}

function errorState(err, retry) {
  const network = err instanceof TypeError || /fetch/i.test(err.message);
  return stateBox({
    kind: "error", icon: "alert", title: "Couldn't load this",
    text: network ? "Can't reach the Slotify server. Check that it's running, then try again." : err.message,
    action: el("button", { type: "button", class: "btn", onclick: retry }, icon("refresh"), "Try again"),
  });
}

// Shows a state box in place of a view's main content (or clears it).
function setViewState(prefix, box) {
  const holder = $(`#${prefix}-state`);
  const main = $(`#${prefix}-wrap`);
  if (box) { holder.replaceChildren(box); holder.hidden = false; main.hidden = true; }
  else { holder.replaceChildren(); holder.hidden = true; main.hidden = false; }
}
const nameOf = {
  teacher: id => state.teachers.find(t => t.id === id)?.name ?? id,
  batch: id => state.batches.find(b => b.id === id)?.name ?? id,
  subject: id => state.subjects.find(s => s.code === id)?.name ?? id,
};

// ---------- Pages (hash routing: #/timetable, #/add, ...) ----------

const PAGES = $$(".page").map(p => p.id.replace("page-", ""));
const DEFAULT_PAGE = "dashboard";

function activeTab() {
  const page = location.hash.replace(/^#\/?/, "");
  return PAGES.includes(page) ? page : DEFAULT_PAGE;
}

function showPage(moveFocus) {
  const page = activeTab();
  for (const p of $$(".page")) p.hidden = p.id !== "page-" + page;
  for (const a of $$(".nav a")) {
    if (a.dataset.page === page) a.setAttribute("aria-current", "page");
    else a.removeAttribute("aria-current");
  }
  const title = $("#page-" + page).dataset.title;
  $("#page-title").textContent = title;
  document.title = `${title} · Slotify`;
  $("#topbar-add").hidden = page === "add";
  closeDrawer(false);
  if (moveFocus) $("#page-title").focus();
}

// Skip link: move focus into the page without changing the route.
$(".skip-link").addEventListener("click", ev => {
  ev.preventDefault();
  $("#main").focus();
});

window.addEventListener("hashchange", () => {
  showPage(true);
  renderActiveTab();
});

// ---------- Mobile drawer ----------

function openDrawer() {
  $("#sidebar").classList.add("open");
  $("#scrim").hidden = false;
  $("#menu-btn").setAttribute("aria-expanded", "true");
  // Wait a frame so the drawer is visible (and focusable) before moving focus into it.
  setTimeout(() => $(".nav a[aria-current]")?.focus(), 50);
}
function closeDrawer(returnFocus = true) {
  if (!$("#sidebar").classList.contains("open")) return;
  $("#sidebar").classList.remove("open");
  $("#scrim").hidden = true;
  $("#menu-btn").setAttribute("aria-expanded", "false");
  if (returnFocus) $("#menu-btn").focus();
}
$("#menu-btn").addEventListener("click", openDrawer);
$("#menu-close").addEventListener("click", () => closeDrawer());
$("#scrim").addEventListener("click", () => closeDrawer());
document.addEventListener("keydown", ev => { if (ev.key === "Escape") closeDrawer(); });

// ---------- Theme ----------

function setTheme(theme, save) {
  document.documentElement.dataset.theme = theme;
  const btn = $("#theme-toggle");
  btn.setAttribute("aria-checked", String(theme === "dark"));
  $("use", btn).setAttribute("href", theme === "dark" ? "#i-sun" : "#i-moon");
  if (save) try { localStorage.setItem("slotify-theme", theme); } catch { /* private mode */ }
}
$("#theme-toggle").addEventListener("click", () =>
  setTheme(document.documentElement.dataset.theme === "dark" ? "light" : "dark", true));
// Follow the system setting until the user picks a theme.
matchMedia("(prefers-color-scheme: dark)").addEventListener("change", ev => {
  let saved = null;
  try { saved = localStorage.getItem("slotify-theme"); } catch { /* ignore */ }
  if (!saved) setTheme(ev.matches ? "dark" : "light", false);
});
setTheme(document.documentElement.dataset.theme || "light", false);

// ---------- Segmented controls (radio groups) ----------

function segValue(id) {
  return $(`#${id} .on`).dataset.kind;
}

function selectSeg(id, btn) {
  for (const b of $$(`#${id} button`)) {
    const on = b === btn;
    b.classList.toggle("on", on);
    b.setAttribute("aria-checked", String(on));
    b.tabIndex = on ? 0 : -1;
  }
}

for (const id of ["tt-kind", "free-kind", "search-kind", "report-kind"]) {
  const buttons = $$(`#${id} button`);
  selectSeg(id, $(`#${id} .on`));
  const choose = btn => {
    selectSeg(id, btn);
    fillDropdowns(false);
    renderActiveTab();
  };
  buttons.forEach((btn, i) => {
    btn.addEventListener("click", () => choose(btn));
    btn.addEventListener("keydown", ev => {
      const step = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[ev.key];
      if (!step) return;
      ev.preventDefault();
      const next = buttons[(i + step + buttons.length) % buttons.length];
      next.focus();
      choose(next);
    });
  });
}

["tt-who", "free-who", "search-who", "report-who"].forEach(id => $("#" + id).addEventListener("change", renderActiveTab));

function renderActiveTab() {
  const tab = activeTab();
  if (!state.loaded) {
    // First load still running: show placeholders, not "nothing here".
    if (tab === "dashboard") dashboardSkeleton();
    else if (tab === "timetable") { setViewState("tt", null); skeletonWeek($("#tt-grid")); }
    return;
  }
  // Returns the render's promise so callers (e.g. reload) can wait for it.
  if (tab === "dashboard") return renderDashboard();
  if (tab === "timetable") return renderTimetable();
  if (tab === "add") return renderAddPreview();
  if (tab === "free") return renderFree();
  if (tab === "search") return renderSearch();
  if (tab === "conflicts") return renderConflicts();
  if (tab === "report") return renderReport();
}

// ---------- Dropdowns ----------

const optionsFor = {
  teacher: () => state.teachers.map(t => [t.id, `${t.id} · ${t.name}`]),
  batch: () => state.batches.map(b => [b.id, `${b.id} · ${b.name} (${b.size})`]),
  room: () => state.rooms.map(r => [r.id, `${r.id} (seats ${r.capacity})`]),
  subject: () => state.subjects.map(s => [s.code, `${s.code} · ${s.name}`]),
};

function fillDropdowns(keep = true) {
  setOptions($("#tt-who"), optionsFor[segValue("tt-kind")](), keep);
  setOptions($("#free-who"), optionsFor[segValue("free-kind")](), keep);
  setOptions($("#search-who"), optionsFor[segValue("search-kind")](), keep);
  const reportKind = segValue("report-kind");
  setOptions($("#report-who"), [["", `All ${reportKind === "batch" ? "batches" : reportKind + "s"}`], ...optionsFor[reportKind]()], keep);

  const f = $("#entry-form");
  for (const k of ["teacher", "subject", "batch", "room"]) setOptions(f.elements[k], optionsFor[k]());
  setOptions(f.elements.day, state.days.map(d => [d, d]));
  setOptions(f.elements.period, Array.from({ length: state.periods }, (_, i) =>
    [String(i + 1), `P${i + 1} (${periodStart(i + 1)})`]));
}

// ---------- 0. Dashboard ----------

const WEEK_PERIODS = () => state.days.length * state.periods;

function dashboardSkeleton() {
  setViewState("dash", null);
  $("#dash-stats").replaceChildren(...Array.from({ length: 4 }, () =>
    el("div", { class: "stat" }, el("div", { class: "skeleton", style: "height:12px;width:60%" }), el("div", { class: "skeleton", style: "height:24px;width:40%;margin-top:8px" }))));
  $("#dash-today").replaceChildren(...Array.from({ length: 3 }, () => el("div", { class: "skeleton", style: "height:44px;margin-bottom:8px" })));
  for (const id of ["#dash-rooms", "#dash-teachers"]) {
    $(id).replaceChildren(...Array.from({ length: 3 }, () => el("li", {}, el("div", { class: "skeleton", style: "height:28px" }))));
  }
}

// Opens the Timetable page for one batch / teacher / subject.
function openTimetable(kind, who) {
  selectSeg("tt-kind", $(`#tt-kind [data-kind="${kind}"]`));
  fillDropdowns(false);
  $("#tt-who").value = who;
  location.hash = "#/timetable";
}

function barRow(label, sub, value, max, onClick) {
  const pct = max ? Math.round((value / max) * 100) : 0;
  return el("li", {},
    el(onClick ? "button" : "div", { class: "bar-row", type: onClick ? "button" : null, onclick: onClick ?? null },
      el("span", { class: "bar-label" }, label, sub ? el("span", { class: "muted" }, sub) : null),
      el("span", { class: "bar-value" }, `${value} of ${max}`, el("span", { class: "muted" }, ` · ${pct}%`)),
      el("span", { class: "bar", "aria-hidden": "true" }, el("span", { style: `width:${value ? Math.max(pct, 1.5) : 0}%` }))));
}

function renderDashboard() {
  setViewState("dash", null);
  const entries = state.entries;
  const total = WEEK_PERIODS();
  const students = state.batches.reduce((n, b) => n + b.size, 0);
  const seats = state.rooms.reduce((n, r) => n + r.capacity, 0);
  const capacity = state.batches.length * total;

  // Today, or the next school day at the weekend.
  let day = todayCode();
  const isSchoolDay = state.days.includes(day);
  if (!isSchoolDay) day = state.days[0];
  const todays = entries.filter(e => e.slot.day === day)
    .sort((a, b) => a.slot.period - b.slot.period || a.batch.localeCompare(b.batch));
  const teachingToday = new Set(todays.map(e => e.teacher)).size;

  const stat = (label, value, note) => el("div", { class: "stat" }, el("dt", {}, label), el("dd", {}, value), el("dd", { class: "stat-note" }, note));
  $("#dash-stats").replaceChildren(
    stat("Classes this week", entries.length, capacity ? `${Math.round((entries.length / capacity) * 100)}% of batch periods filled` : "Add a batch to start"),
    stat("Teachers", state.teachers.length, `${teachingToday} teaching ${isSchoolDay ? "today" : "on " + dayName(day)}`),
    stat("Batches", state.batches.length, plural(students, "student")),
    stat("Rooms", state.rooms.length, plural(seats, "seat")));

  $("#today-title").textContent = isSchoolDay ? "Today" : `Next: ${dayName(day)}`;
  $("#today-note").textContent = isSchoolDay ? dayName(day) : "It's the weekend";
  $("#dash-today").replaceChildren(todays.length
    ? el("ol", { class: "agenda" }, todays.map(e => el("li", {},
        el("button", { type: "button", class: "agenda-item", onclick: () => openTimetable("batch", e.batch),
            "aria-label": `${e.slot.start}, ${e.subjectName} for ${e.batchName} with ${e.teacherName} in ${e.room}. Open ${e.batchName}'s timetable` },
          el("span", { class: "agenda-time" }, el("b", {}, e.slot.start), el("span", {}, `P${e.slot.period}`)),
          el("span", { class: "badge subject", style: `--hue:${hue(e.subject)}` }, e.subject),
          el("span", { class: "agenda-text" }, el("span", { class: "agenda-title" }, e.subjectName),
            el("span", { class: "muted" }, `${e.batchName} · ${e.teacherName} · ${e.room}`))))))
    : stateBox({ icon: "calendar", title: `No classes on ${dayName(day)}`, text: "Pick an empty slot in the timetable to add one.",
        action: el("a", { class: "btn", href: "#/timetable" }, icon("calendar"), "Open timetable") }));

  const busy = (field, id) => new Set(entries.filter(e => e[field] === id).map(e => `${e.slot.day}-${e.slot.period}`)).size;
  $("#dash-rooms").replaceChildren(...(state.rooms.length
    ? state.rooms.map(r => barRow(r.id, `${r.capacity} seats`, busy("room", r.id), total))
    : [el("li", {}, stateBox({ icon: "door", title: "No rooms yet", action: el("a", { class: "btn", href: "#/manage" }, "Add a room") }))]));

  const loads = state.teachers.map(t => ({ t, n: entries.filter(e => e.teacher === t.id).length })).sort((a, b) => b.n - a.n);
  $("#dash-teachers").replaceChildren(...(loads.length
    ? loads.map(({ t, n }) => barRow(t.name, t.id, n, total, () => openTimetable("teacher", t.id)))
    : [el("li", {}, stateBox({ icon: "user", title: "No teachers yet", action: el("a", { class: "btn", href: "#/manage" }, "Add a teacher") }))]));
}

// ---------- 1. Weekly grid (shared by Timetable, Free slots and the clash preview) ----------

// Kept for compatibility: header row of the weekly grid.
function gridHeader() {
  const today = todayCode();
  return el("thead", {}, el("tr", {},
    el("th", { scope: "col", class: "corner" }, el("span", { class: "sr-only" }, "Period")),
    state.days.map(d => el("th", { scope: "col", class: d === today ? "today" : null, "aria-current": d === today ? "date" : null },
      el("span", { class: "d-long" }, dayName(d)),
      el("span", { class: "d-short", "aria-hidden": "true" }, d[0] + d.slice(1).toLowerCase()),
      d === today ? el("span", { class: "today-tag" }, "Today") : null))));
}

/** Fills a table with days as columns and periods as rows; cell(day, period) returns the cell's content. */
function fillWeek(table, cell, cellClass = () => "") {
  const today = todayCode();
  const body = el("tbody", {}, Array.from({ length: state.periods }, (_, i) => {
    const p = i + 1;
    return el("tr", {},
      el("th", { scope: "row", class: "period" }, el("span", { class: "p" }, `P${p}`), el("span", { class: "t" }, periodStart(p))),
      state.days.map(d => el("td", { class: ["slot", d === today ? "today" : "", cellClass(d, p)].join(" ").trim() }, cell(d, p))));
  }));
  table.replaceChildren(gridHeader(), body);
  initGridKeys(table);
}

function skeletonWeek(table) {
  fillWeek(table, (d, p) => ((state.days.indexOf(d) * 3 + p) % 4 === 0 ? el("div", { class: "skeleton cell-skeleton" }) : null));
  table.setAttribute("aria-busy", "true");
}

// Arrow-key movement between cells: one tab stop for the whole grid (roving tabindex).
function initGridKeys(table) {
  const buttons = $$("td button", table);
  buttons.forEach((b, i) => (b.tabIndex = i === 0 ? 0 : -1));
  if (table.dataset.keys) return;
  table.dataset.keys = "1";
  table.addEventListener("focusin", ev => {
    if (ev.target.matches("td button")) for (const b of $$("td button", table)) b.tabIndex = b === ev.target ? 0 : -1;
  });
  table.addEventListener("keydown", ev => {
    const btn = ev.target.closest("td button");
    if (!btn) return;
    const td = btn.closest("td");
    const rows = [...table.tBodies[0].rows];
    const r = rows.indexOf(td.parentElement), c = td.cellIndex;
    const inCell = $$("button", td), k = inCell.indexOf(btn);
    const cellAt = (row, col) => rows[row]?.cells[col];
    let target = null, dr = 0, dc = 0;
    switch (ev.key) {
      case "ArrowRight": dc = 1; break;
      case "ArrowLeft": dc = -1; break;
      case "ArrowDown": if (k < inCell.length - 1) target = inCell[k + 1]; else dr = 1; break;
      case "ArrowUp": if (k > 0) target = inCell[k - 1]; else dr = -1; break;
      case "Home": target = $("button", cellAt(r, 1)); break;
      case "End": target = $("button", cellAt(r, rows[r].cells.length - 1)); break;
      default: return;
    }
    ev.preventDefault();
    // Walk in the chosen direction until a cell with a button turns up.
    for (let row = r + dr, col = c + dc; !target && (dr || dc); row += dr, col += dc) {
      const next = cellAt(row, col);
      if (!next || col < 1) break;
      target = $("button", next);
    }
    target?.focus();
  });
}

// ---------- Class details popover ----------

const lessonPop = $("#lesson-pop");
let popAnchor = null;

function lessonDetails(e) {
  return [
    el("div", { class: "pop-head" },
      el("span", { class: "badge subject", style: `--hue:${hue(e.subject)}` }, e.subject),
      el("button", { type: "button", class: "icon-btn sm", "aria-label": "Close", onclick: () => lessonPop.hidePopover() }, icon("x"))),
    el("h3", { id: "pop-title" }, e.subjectName),
    el("dl", {},
      el("dt", {}, "When"), el("dd", {}, `${dayName(e.slot.day)}, P${e.slot.period} · ${e.slot.start}–${e.slot.end}`),
      el("dt", {}, "Teacher"), el("dd", {}, `${e.teacherName} (${e.teacher})`),
      el("dt", {}, "Batch"), el("dd", {}, `${e.batchName} (${e.batch})`),
      el("dt", {}, "Room"), el("dd", {}, e.room)),
    el("div", { class: "pop-actions" },
      el("button", { type: "button", class: "btn danger-ghost sm", onclick: () => { lessonPop.hidePopover(); deleteEntry(e); } },
        icon("trash"), "Delete class")),
  ];
}

function showLesson(btn, e) {
  popAnchor?.classList.remove("selected");
  popAnchor = btn;
  btn.classList.add("selected");
  lessonPop.replaceChildren(...lessonDetails(e));
  if (lessonPop.matches(":popover-open")) placePopover();
}

function placePopover() {
  if (!popAnchor || !popAnchor.isConnected) return;
  const r = popAnchor.getBoundingClientRect();
  const w = lessonPop.offsetWidth, h = lessonPop.offsetHeight, m = 8;
  const left = Math.min(Math.max(m, r.left), innerWidth - w - m);
  let top = r.bottom + 6;
  if (top + h > innerHeight - m) top = Math.max(m, r.top - h - 6);
  lessonPop.style.left = left + "px";
  lessonPop.style.top = top + "px";
}

lessonPop.addEventListener("toggle", ev => {
  if (ev.newState === "open") {
    placePopover();
    $(".pop-head button", lessonPop)?.focus();
  } else {
    popAnchor?.classList.remove("selected");
  }
});
addEventListener("resize", () => lessonPop.matches(":popover-open") && placePopover());
addEventListener("scroll", () => lessonPop.matches(":popover-open") && placePopover(), true);

// ---------- 2. Timetable page ----------

function lessonButton(e, kind) {
  const heading = kind === "subject" ? e.batch : e.subject;
  const sub = kind === "subject" ? e.batchName : e.subjectName;
  const person = kind === "teacher" ? e.batchName : e.teacherName;
  const btn = el("button", {
      type: "button", class: "lesson", style: `--hue:${hue(e.subject)}`,
      popovertarget: "lesson-pop", popovertargetaction: "show", "aria-haspopup": "dialog",
    },
    el("span", { class: "lesson-code" }, heading),
    el("span", { class: "lesson-name" }, sub),
    el("span", { class: "lesson-meta" },
      el("span", {}, icon(kind === "teacher" ? "users" : "user"), person),
      el("span", {}, icon("door"), e.room)));
  btn.addEventListener("click", () => showLesson(btn, e));
  return btn;
}

function addHereButton(day, period, prefill) {
  return el("button", {
    type: "button", class: "add-here", "aria-label": `Add a class on ${dayName(day)}, period ${period}`,
    onclick: () => openAddDialog({ day, period, ...prefill }),
  }, icon("plus"));
}

// Opens Add class with some fields already chosen.
function startAddClass(prefill = {}) {
  const f = $("#entry-form");
  for (const [k, v] of Object.entries(prefill)) {
    if (f.elements[k] && v != null) f.elements[k].value = String(v);
  }
  $("#entry-msg").hidden = true;
  justAdded = false;
  if (activeTab() === "add") renderAddPreview();
  location.hash = "#/add";
}

const KIND_WORDS = { batch: "batches", teacher: "teachers", subject: "subjects", room: "rooms" };

async function renderTimetable() {
  const kind = segValue("tt-kind");
  const who = $("#tt-who").value;
  const table = $("#tt-grid");
  const token = nextToken("timetable");

  if (!who) {
    $("#tt-summary").textContent = "";
    setViewState("tt", stateBox({
      icon: "calendar", title: `No ${KIND_WORDS[kind]} yet`,
      text: `Add ${KIND_WORDS[kind]} on the Manage data page, then come back to see their week.`,
      action: el("a", { class: "btn", href: "#/manage" }, icon("database"), "Manage data"),
    }));
    return;
  }

  const cancelSkeleton = afterDelay(() => {
    setViewState("tt", null);
    skeletonWeek(table);
    $("#tt-summary").textContent = "Loading the timetable…";
  });
  let entries;
  try {
    entries = await getJSON(`/api/search?${kind}=${encodeURIComponent(who)}`);
  } catch (err) {
    cancelSkeleton();
    if (isCurrent("timetable", token)) { $("#tt-summary").textContent = ""; setViewState("tt", errorState(err, renderTimetable)); }
    return;
  }
  cancelSkeleton();
  if (!isCurrent("timetable", token)) return;

  // A subject can run for several batches in the same slot, so each cell holds a list.
  const at = new Map();
  for (const e of entries) {
    const key = `${e.slot.day}-${e.slot.period}`;
    at.set(key, [...(at.get(key) ?? []), e]);
  }

  const label = nameOf[kind](who);
  $("#tt-print-title").textContent = `Weekly timetable · ${label} (${who})`;
  setViewState("tt", null);
  table.removeAttribute("aria-busy");
  table.setAttribute("aria-label", `Weekly timetable for ${label}`);
  fillWeek(table, (day, period) => {
    const list = at.get(`${day}-${period}`);
    return list ? list.map(e => lessonButton(e, kind)) : addHereButton(day, period, { [kind]: who });
  }, (day, period) => (at.has(`${day}-${period}`) ? "has-class" : "is-empty"));

  $("#tt-summary").textContent = entries.length
    ? `${label} has ${plural(entries.length, "class", "classes")} this week. Select a class for details, or an empty slot to add one.`
    : `${label} has no classes yet. Select any empty slot to add one.`;
}

// ---------- Dialogs ----------

/** Accessible replacement for confirm(): resolves true when the user confirms. */
function confirmDialog({ title, text, ok = "Delete" }) {
  const d = $("#confirm-dialog");
  $("#confirm-title").textContent = title;
  $("#confirm-text").textContent = text;
  $("#confirm-ok span").textContent = ok;
  d.returnValue = "";
  d.showModal();
  return new Promise(resolve => d.addEventListener("close", () => resolve(d.returnValue === "ok"), { once: true }));
}

// After a re-render takes away the focused element, put focus somewhere sensible on the page.
function restoreFocus() {
  if (document.activeElement && document.activeElement !== document.body && document.activeElement.isConnected) return;
  const target = $(`#page-${activeTab()} .week td button[tabindex="0"]`) ?? $("#page-title");
  target.focus();
}

async function deleteEntry(e) {
  const ok = await confirmDialog({
    title: "Delete this class?",
    text: `${e.subjectName} (${e.subject}) for ${e.batchName} with ${e.teacherName}, ${dayName(e.slot.day)} P${e.slot.period}. This can't be undone.`,
    ok: "Delete class",
  });
  if (!ok) return;
  try {
    await api("DELETE", `/api/entries?id=${e.id}`);
    toast("Class deleted.");
    await reload();
    restoreFocus();
  } catch (err) {
    toast(err.message, false);
  }
}

// ---------- 3. Add class + clash preview ----------

// Display-only preview of what the server will check: is the teacher, room or batch already
// booked in a period? The server still makes the final decision when the form is sent.
function slotConflicts({ teacher, room, batch }) {
  const map = new Map();
  for (const e of state.entries) {
    const why = [];
    if (teacher && e.teacher === teacher) why.push({ short: `${e.teacher} busy`, long: `${e.teacherName} already teaches ${e.subject} to ${e.batchName}` });
    if (room && e.room === room) why.push({ short: `${e.room} taken`, long: `room ${e.room} is booked by ${e.batchName}` });
    if (batch && e.batch === batch) why.push({ short: `${e.batch} busy`, long: `${e.batchName} already has ${e.subject}` });
    if (why.length) {
      const k = `${e.slot.day}-${e.slot.period}`;
      map.set(k, [...(map.get(k) ?? []), ...why]);
    }
  }
  return map;
}

let justAdded = false; // hide the pre-check right after a successful add, until a field changes

const addDialog = $("#add-dialog");

// Opens Add class as a modal; the one real form moves into the dialog and back.
function openAddDialog(prefill = {}) {
  const f = $("#entry-form");
  for (const [k, v] of Object.entries(prefill)) {
    if (f.elements[k] && v != null) f.elements[k].value = String(v);
  }
  $("#entry-msg").hidden = true;
  justAdded = false;
  $("#add-dialog-body").append($("#entry-block"));
  renderAddPreview();
  addDialog.showModal();
  // Start on the first field the user still has to choose.
  const first = ["teacher", "subject", "batch", "room"].find(k => !(k in prefill));
  f.elements[first ?? "teacher"].focus();
}

addDialog.addEventListener("close", () => {
  $("#entry-home").append($("#entry-block"));
  restoreFocus();
});
$("#add-dialog-close").addEventListener("click", () => addDialog.close());
addDialog.addEventListener("click", ev => { if (ev.target === addDialog) addDialog.close(); }); // backdrop

function renderAddPreview() {
  const f = $("#entry-form").elements;
  const table = $("#clash-grid");
  const clashes = slotConflicts({ teacher: f.teacher.value, room: f.room.value, batch: f.batch.value });
  const chosen = `${f.day.value}-${f.period.value}`;
  const hadFocus = table.contains(document.activeElement);

  fillWeek(table, (day, period) => {
    const k = `${day}-${period}`;
    const why = clashes.get(k);
    const selected = k === chosen;
    const text = `${dayName(day)}, period ${period}: ` + (why ? "clash, " + why.map(w => w.long).join("; ") : "free");
    return el("button", {
        type: "button", class: ["pick", why ? "is-clash" : "is-free", selected ? "is-selected" : ""].join(" ").trim(),
        "aria-label": text, "aria-pressed": String(selected),
        onclick: () => { f.day.value = day; f.period.value = String(period); justAdded = false; renderAddPreview(); },
      },
      why ? [icon("alert"), el("span", {}, why.map(w => w.short).join(", "))] : selected ? el("span", {}, "Selected") : null);
  });
  if (hadFocus) $(".is-selected", table)?.focus();

  const check = $("#entry-check");
  const why = clashes.get(chosen);
  check.hidden = justAdded || !f.day.value;
  check.className = "msg span2 " + (why ? "err" : "ok");
  check.replaceChildren(icon(why ? "alert" : "check"), el("span", {}, why
    ? `${dayName(f.day.value)}, P${f.period.value} clashes: ${why.map(w => w.long).join("; ")}. Pick a period that isn't red.`
    : `${dayName(f.day.value)}, P${f.period.value} is free for this teacher, room and batch.`));
}

$("#entry-form").addEventListener("change", () => { justAdded = false; renderAddPreview(); });

$("#entry-form").addEventListener("submit", async ev => {
  ev.preventDefault();
  const msg = $("#entry-msg");
  const btn = $("button[type=submit]", ev.target);
  btn.setAttribute("aria-busy", "true");
  btn.disabled = true;
  try {
    const e = await postForm("/api/entries", new FormData(ev.target));
    if (addDialog.open) {
      // Added from the grid: close the dialog and confirm with a toast.
      addDialog.close();
      msg.hidden = true;
      toast(`Added ${e.subject} for ${e.batchName}, ${dayName(e.slot.day)} P${e.slot.period}.`);
      await reload();
      return;
    }
    msg.className = "msg ok";
    msg.replaceChildren(icon("check"), el("span", {},
      `Added: ${e.subject} for ${e.batch} with ${e.teacherName} in ${e.room}, ${e.slot.day} P${e.slot.period} (${e.slot.start}-${e.slot.end}).`));
    msg.setAttribute("role", "status");
    justAdded = true;
    await reload();
  } catch (err) {
    msg.className = "msg err";
    const clash = err.message.startsWith("Clash:");
    msg.replaceChildren(icon("alert"), el("span", {}, clash ? err.message + " (Saved on the Conflicts page.)" : err.message));
    msg.setAttribute("role", "alert");
    if (clash) reload().catch(() => {}); // pick up the new conflict record and the sidebar count
  } finally {
    btn.removeAttribute("aria-busy");
    btn.disabled = false;
  }
  if (!addDialog.open || msg.classList.contains("err")) msg.hidden = false;
});

// ---------- 4. Free slots ----------

async function renderFree() {
  const kind = segValue("free-kind");
  const who = $("#free-who").value;
  const table = $("#free-grid");
  const token = nextToken("free");

  if (!who) {
    $("#free-count").replaceChildren();
    setViewState("free", stateBox({
      icon: kind === "room" ? "door" : "user", title: `No ${KIND_WORDS[kind]} yet`,
      text: `Add ${KIND_WORDS[kind]} on the Manage data page to see when they're free.`,
      action: el("a", { class: "btn", href: "#/manage" }, icon("database"), "Manage data"),
    }));
    return;
  }

  const cancelSkeleton = afterDelay(() => { setViewState("free", null); skeletonWeek(table); $("#free-count").textContent = "Loading…"; });
  let free;
  try {
    free = await getJSON(`/api/free?${kind}=${encodeURIComponent(who)}`);
  } catch (err) {
    cancelSkeleton();
    if (isCurrent("free", token)) { $("#free-count").replaceChildren(); setViewState("free", errorState(err, renderFree)); }
    return;
  }
  cancelSkeleton();
  if (!isCurrent("free", token)) return;

  const freeSet = new Set(free.map(s => `${s.day}-${s.period}`));
  const busy = new Map(state.entries
    .filter(e => (kind === "teacher" ? e.teacher : e.room) === who)
    .map(e => [`${e.slot.day}-${e.slot.period}`, e]));
  const label = kind === "teacher" ? nameOf.teacher(who) : who;

  setViewState("free", null);
  table.removeAttribute("aria-busy");
  table.setAttribute("aria-label", `Free and busy periods for ${label}`);
  fillWeek(table, (day, period) => {
    const key = `${day}-${period}`;
    if (freeSet.has(key)) {
      return el("button", {
        type: "button", class: "free-slot", "aria-label": `Free: ${dayName(day)}, period ${period}. Add a class here`,
        onclick: () => openAddDialog({ day, period, [kind]: who }),
      }, el("span", {}, "Free"), icon("plus"));
    }
    const e = busy.get(key);
    if (!e) return el("span", { class: "busy-plain" }, "Busy");
    const btn = lessonButton(e, kind === "teacher" ? "teacher" : "batch");
    btn.classList.add("busy");
    return btn;
  });

  const total = WEEK_PERIODS();
  $("#free-count").replaceChildren(
    el("span", {}, el("b", {}, String(free.length)), ` of ${total} periods free for ${label}`),
    el("span", { class: "bar free-bar", "aria-hidden": "true" }, el("span", { style: `width:${(free.length / total) * 100}%` })));
}

// ---------- 5. Search ----------

async function renderSearch() {
  const kind = segValue("search-kind");
  const who = $("#search-who").value;
  const tbody = $("#search-results");
  const count = $("#search-count");
  const token = nextToken("search");

  if (!who) {
    count.textContent = "";
    setViewState("search", stateBox({
      icon: "search", title: `No ${KIND_WORDS[kind]} yet`,
      text: `Add ${KIND_WORDS[kind]} on the Manage data page, then search their classes here.`,
      action: el("a", { class: "btn", href: "#/manage" }, icon("database"), "Manage data"),
    }));
    return;
  }

  const cancelSkeleton = afterDelay(() => {
    setViewState("search", null);
    count.textContent = "Searching…";
    tbody.replaceChildren(...Array.from({ length: 3 }, () =>
      el("tr", {}, el("td", { colspan: 7 }, el("div", { class: "skeleton", style: "height:18px" })))));
  });
  let found;
  try {
    found = await getJSON(`/api/search?${kind}=${encodeURIComponent(who)}`);
  } catch (err) {
    cancelSkeleton();
    if (isCurrent("search", token)) { count.textContent = ""; setViewState("search", errorState(err, renderSearch)); }
    return;
  }
  cancelSkeleton();
  if (!isCurrent("search", token)) return;

  const label = nameOf[kind](who);
  if (!found.length) {
    count.textContent = "";
    setViewState("search", stateBox({
      icon: "search", title: `No classes for ${label}`,
      text: "Nothing is scheduled yet. Add a class, or pick another teacher or subject.",
      action: el("button", { type: "button", class: "btn primary", onclick: () => startAddClass({ [kind]: who }) }, icon("plus"), "Add a class"),
    }));
    return;
  }

  setViewState("search", null);
  count.replaceChildren(el("b", {}, plural(found.length, "class", "classes")), ` for ${label}, in week order`);
  $("#search-caption").textContent = `Classes for ${label}`;
  const td = (label, ...content) => el("td", { "data-label": label }, ...content);
  tbody.replaceChildren(...found.map(e => el("tr", {},
    td("Day", dayName(e.slot.day)),
    td("Period", `P${e.slot.period}`),
    td("Time", `${e.slot.start}–${e.slot.end}`),
    td("Subject", el("span", { class: "badge subject", style: `--hue:${hue(e.subject)}` }, e.subject), " ", e.subjectName),
    td("Teacher", e.teacherName, el("span", { class: "muted" }, ` ${e.teacher}`)),
    td("Batch", e.batchName, el("span", { class: "muted" }, ` ${e.batch}`)),
    td("Room", e.room))));
}

// ---------- 6. Weekly reports ----------

async function renderReport() {
  const kind = segValue("report-kind");
  const who = $("#report-who").value;
  const url = `/api/report?kind=${kind}` + (who ? `&id=${encodeURIComponent(who)}` : "");
  const pre = $("#report-text");
  const token = nextToken("report");
  $("#report-download").href = url + "&download=1";

  const cancelSkeleton = afterDelay(() => {
    setViewState("report", null);
    pre.setAttribute("aria-busy", "true");
    pre.replaceChildren(...[70, 95, 95, 60, 95, 95, 80].map(w => el("div", { class: "skeleton", style: `height:12px;width:${w}%;margin:8px 0` })));
  });
  let text;
  try {
    const res = await fetch(url);
    text = await res.text();
    if (!res.ok) {
      let msg = text;
      try { msg = JSON.parse(text).error; } catch { /* plain text */ }
      throw new Error(msg);
    }
  } catch (err) {
    cancelSkeleton();
    if (isCurrent("report", token)) setViewState("report", errorState(err, renderReport));
    return;
  }
  cancelSkeleton();
  if (!isCurrent("report", token)) return;
  setViewState("report", null);
  pre.removeAttribute("aria-busy");
  pre.textContent = text;
}

$("#report-print").addEventListener("click", () => window.print());
$("#tt-print").addEventListener("click", () => window.print());

// ---------- 6b. Conflicts ----------

const KIND_LABEL = { TEACHER: "Teacher clash", ROOM: "Room clash", BATCH: "Batch clash" };

function renderConflicts() {
  const all = state.conflicts;
  $("#cf-total").textContent = all.length ? `${plural(all.length, "blocked clash", "blocked clashes")} recorded` : "No clashes recorded yet";
  $("#cf-clear").disabled = !all.length;

  const byTeacher = new Map(state.teachers.map(t => [t.id, []]));
  for (const c of all) byTeacher.get(c.teacher)?.push(c);

  // Teachers with conflicts first (most first), then the rest by id.
  const teachers = [...state.teachers].sort((a, b) =>
    byTeacher.get(b.id).length - byTeacher.get(a.id).length || a.id.localeCompare(b.id));

  if (!teachers.length) {
    $("#cf-cards").replaceChildren(stateBox({ icon: "user", title: "No teachers yet", text: "Add a teacher on the Manage data page." }));
    return;
  }

  $("#cf-cards").replaceChildren(...teachers.map(t => {
    const list = byTeacher.get(t.id);
    const bad = list.length > 0;
    const body = bad
      ? el("ul", { class: "cf-list" }, [...list].reverse().map(c => el("li", { class: "cf-item" },
          el("div", { class: "cf-top" },
            el("span", { class: "badge clash" }, KIND_LABEL[c.kind] ?? c.kind),
            el("b", {}, `${dayName(c.slot.day)} P${c.slot.period}`),
            el("span", {}, `${c.subject} · ${c.batch} · ${c.room}`),
            el("span", { class: "cf-when" }, c.time)),
          el("div", { class: "cf-why" }, c.reason))))
      : el("p", { class: "cf-none" }, "No conflicts for this teacher.");
    return el("article", { class: "card cf-card" + (bad ? " has-conflicts" : "") },
      el("div", { class: "cf-head" },
        el("div", {}, el("h2", { class: "card-title" }, t.name), el("small", {}, `${t.id} · ${t.subjects.join(", ")}`)),
        el("span", { class: "badge " + (bad ? "clash" : "free") }, bad ? plural(list.length, "conflict") : "Clean")),
      body);
  }));
}

$("#cf-clear").addEventListener("click", async () => {
  const ok = await confirmDialog({
    title: "Clear the conflicts list?",
    text: "This removes the record of blocked clashes. Your timetable is not changed.",
    ok: "Clear list",
  });
  if (!ok) return;
  try {
    const r = await api("DELETE", "/api/conflicts");
    toast(`Cleared ${plural(r.cleared, "conflict")}.`);
    await reload();
  } catch (err) {
    toast(err.message, false);
  }
});

// ---------- 7. Manage data ----------

function renderManage() {
  // Subject checkboxes in the teacher/batch forms (keep what was ticked).
  for (const box of $$("[data-subjects]")) {
    const ticked = new Set($$("input:checked", box).map(i => i.value));
    box.replaceChildren(...state.subjects.map(s => el("label", {},
      Object.assign(el("input", { type: "checkbox", value: s.code }), { checked: ticked.has(s.code) }), s.code)));
  }

  for (const box of $$("[data-subjects]")) {
    if (!state.subjects.length) box.replaceChildren(el("span", { class: "muted" }, "Add a subject first."));
  }

  const item = (main, extra) => el("li", {}, el("span", { class: "item-main" }, main), el("span", { class: "item-extra" }, extra));
  const fill = (key, rows, word) => {
    $(`#count-${key}`).textContent = String(rows.length);
    $(`#list-${key}`).replaceChildren(...(rows.length ? rows : [el("li", { class: "empty" }, `No ${word} yet. Add the first one above.`)]));
  };
  fill("subjects", state.subjects.map(s => item(s.code, s.name)), "subjects");
  fill("teachers", state.teachers.map(t => item(`${t.id} · ${t.name}`, t.subjects.join(", "))), "teachers");
  fill("batches", state.batches.map(b => item(`${b.id} · ${b.name}`, `${b.size} students · ${b.subjects.join(", ")}`)), "batches");
  fill("rooms", state.rooms.map(r => item(r.id, `${r.capacity} seats`)), "classrooms");
}

const ADDED_WORD = { subjects: "Subject", teachers: "Teacher", batches: "Batch", rooms: "Classroom" };

function showFormError(form, message) {
  const box = $(".form-error", form);
  if (!message) {
    box.hidden = true;
    for (const i of $$("[aria-invalid]", form)) i.setAttribute("aria-invalid", "false");
    return;
  }
  box.replaceChildren(icon("alert"), el("span", {}, message));
  box.hidden = false;
  // Point at the field the message is about, when it names one.
  const lower = message.toLowerCase();
  const field = $$("input[name]", form).find(i => i.type !== "checkbox" && lower.includes(i.name));
  if (field) { field.setAttribute("aria-invalid", "true"); field.focus(); }
}

$$(".add-form").forEach(form => {
  form.addEventListener("input", ev => ev.target.setAttribute("aria-invalid", "false"));
  form.addEventListener("submit", async ev => {
    ev.preventDefault();
    const data = new URLSearchParams(new FormData(form));
    const box = $("[data-subjects]", form);
    if (box) data.set("subjects", $$("input:checked", box).map(i => i.value).join(","));
    const btn = $("button[type=submit]", form);
    btn.setAttribute("aria-busy", "true");
    btn.disabled = true;
    try {
      await postForm("/api/" + form.dataset.endpoint, data);
      form.reset();
      showFormError(form, null);
      toast(`${ADDED_WORD[form.dataset.endpoint]} added.`);
      await reload();
      $("input", form).focus();
    } catch (err) {
      showFormError(form, err.message);
    } finally {
      btn.removeAttribute("aria-busy");
      btn.disabled = false;
    }
  });
});

// ---------- Start ----------

function start() {
  reload().catch(err => {
    toast("Can't reach the server: " + err.message, false);
    const retry = () => { setViewState("dash", null); setViewState("tt", null); renderActiveTab(); start(); };
    setViewState("dash", errorState(err, retry));
    setViewState("tt", errorState(err, retry));
  });
}

showPage(false);
renderActiveTab();
start();
