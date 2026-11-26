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
  const n = state.conflicts.length;
  $('.tab[data-tab="conflicts"]').textContent = n ? `Conflicts (${n})` : "Conflicts";
  fillDropdowns();
  renderManage();
  renderActiveTab();
}

// ---------- Small DOM helpers ----------

function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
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

let toastTimer;
function toast(text, ok = true) {
  const t = $("#toast");
  t.textContent = text;
  t.className = "toast " + (ok ? "ok" : "err");
  t.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (t.hidden = true), 3000);
}

// Stable colour per subject code.
function hue(code) {
  let h = 0;
  for (const ch of code) h = (h * 31 + ch.charCodeAt(0)) % 360;
  return h;
}

const periodStart = p => `${String(8 + p).padStart(2, "0")}:00`;
const nameOf = {
  teacher: id => state.teachers.find(t => t.id === id)?.name ?? id,
  batch: id => state.batches.find(b => b.id === id)?.name ?? id,
};

// ---------- Tabs & segmented controls ----------

function activeTab() {
  return $(".tab.active").dataset.tab;
}

$$(".tab").forEach(btn => btn.addEventListener("click", () => {
  $$(".tab").forEach(b => b.classList.toggle("active", b === btn));
  $$(".panel").forEach(p => p.classList.toggle("active", p.id === "tab-" + btn.dataset.tab));
  renderActiveTab();
}));

function segValue(id) {
  return $(`#${id} .on`).dataset.kind;
}

for (const id of ["tt-kind", "free-kind", "search-kind"]) {
  $$(`#${id} button`).forEach(btn => btn.addEventListener("click", () => {
    $$(`#${id} button`).forEach(b => b.classList.toggle("on", b === btn));
    fillDropdowns(false);
    renderActiveTab();
  }));
}

["tt-who", "free-who", "search-who"].forEach(id => $("#" + id).addEventListener("change", renderActiveTab));

function renderActiveTab() {
  const tab = activeTab();
  if (tab === "timetable") renderTimetable();
  else if (tab === "free") renderFree();
  else if (tab === "search") renderSearch();
  else if (tab === "conflicts") renderConflicts();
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

  const f = $("#entry-form");
  for (const k of ["teacher", "subject", "batch", "room"]) setOptions(f.elements[k], optionsFor[k]());
  setOptions(f.elements.day, state.days.map(d => [d, d]));
  setOptions(f.elements.period, Array.from({ length: state.periods }, (_, i) =>
    [String(i + 1), `P${i + 1} (${periodStart(i + 1)})`]));
}

// ---------- 1. Timetable grid ----------

function gridHeader() {
  return el("thead", {}, el("tr", {},
    el("th", { class: "day" }, ""),
    Array.from({ length: state.periods }, (_, i) =>
      el("th", {}, `P${i + 1}`, el("small", {}, periodStart(i + 1))))));
}

async function renderTimetable() {
  const kind = segValue("tt-kind");
  const who = $("#tt-who").value;
  const table = $("#tt-grid");
  if (!who) { table.replaceChildren(); $("#tt-summary").textContent = "Nothing to show yet."; return; }

  const entries = await getJSON(`/api/search?${kind}=${encodeURIComponent(who)}`);
  const at = new Map(entries.map(e => [`${e.slot.day}-${e.slot.period}`, e]));

  const body = el("tbody", {}, state.days.map(day => el("tr", {},
    el("th", { class: "day" }, day),
    Array.from({ length: state.periods }, (_, i) => {
      const e = at.get(`${day}-${i + 1}`);
      if (!e) return el("td", { class: "empty" });
      const other = kind === "batch" ? `${e.teacher} · ${e.teacherName}` : `${e.batch} · ${e.batchName}`;
      return el("td", { class: "class", style: `--hue:${hue(e.subject)}`, title: e.subjectName },
        el("b", {}, e.subject), other, el("br"), e.room,
        el("button", { class: "del", title: "Delete this class", "aria-label": "Delete", onclick: () => deleteEntry(e) }, "✕"));
    }))));

  table.replaceChildren(gridHeader(), body);
  const label = kind === "batch" ? nameOf.batch(who) : nameOf.teacher(who);
  $("#tt-summary").textContent = `${label}: ${entries.length} class(es) this week.`;
}

async function deleteEntry(e) {
  if (!confirm(`Delete ${e.subject} for ${e.batch} on ${e.slot.day} P${e.slot.period}?`)) return;
  try {
    await api("DELETE", `/api/entries?id=${e.id}`);
    toast("Class deleted.");
    await reload();
  } catch (err) {
    toast(err.message, false);
  }
}

// ---------- 2. Add class ----------

$("#entry-form").addEventListener("submit", async ev => {
  ev.preventDefault();
  const msg = $("#entry-msg");
  try {
    const e = await postForm("/api/entries", new FormData(ev.target));
    msg.className = "msg ok";
    msg.textContent = `Added: ${e.subject} for ${e.batch} with ${e.teacherName} in ${e.room}, ${e.slot.day} P${e.slot.period} (${e.slot.start}-${e.slot.end}).`;
    await reload();
  } catch (err) {
    msg.className = "msg err";
    msg.textContent = err.message;
    if (err.message.startsWith("Clash:")) {
      msg.textContent += "  (Saved in the Conflicts tab.)";
      await reload().catch(() => {}); // pick up the new conflict record and the tab count
    }
  }
  msg.hidden = false;
});

// ---------- 3. Free slots ----------

async function renderFree() {
  const kind = segValue("free-kind");
  const who = $("#free-who").value;
  const table = $("#free-grid");
  if (!who) { table.replaceChildren(); $("#free-count").textContent = ""; return; }

  const free = await getJSON(`/api/free?${kind}=${encodeURIComponent(who)}`);
  const freeSet = new Set(free.map(s => `${s.day}-${s.period}`));
  const busy = new Map(state.entries
    .filter(e => (kind === "teacher" ? e.teacher : e.room) === who)
    .map(e => [`${e.slot.day}-${e.slot.period}`, e]));

  const body = el("tbody", {}, state.days.map(day => el("tr", {},
    el("th", { class: "day" }, day),
    Array.from({ length: state.periods }, (_, i) => {
      const key = `${day}-${i + 1}`;
      if (freeSet.has(key)) return el("td", { class: "free" });
      const e = busy.get(key);
      return el("td", { title: e ? `${e.subject} · ${e.batch} · ${e.room}` : "" }, e ? e.subject : "");
    }))));

  table.replaceChildren(gridHeader(), body);
  const total = state.days.length * state.periods;
  $("#free-count").textContent = `${free.length} of ${total} slots free for ${kind === "teacher" ? nameOf.teacher(who) : who}`;
}

// ---------- 4. Search ----------

async function renderSearch() {
  const kind = segValue("search-kind");
  const who = $("#search-who").value;
  const tbody = $("#search-results");
  if (!who) { tbody.replaceChildren(); return; }

  const found = await getJSON(`/api/search?${kind}=${encodeURIComponent(who)}`);
  if (!found.length) {
    tbody.replaceChildren(el("tr", {}, el("td", { class: "none", colspan: 7 }, "No classes found.")));
    return;
  }
  tbody.replaceChildren(...found.map(e => el("tr", {},
    el("td", {}, e.slot.day), el("td", {}, `P${e.slot.period}`), el("td", {}, `${e.slot.start}–${e.slot.end}`),
    el("td", {}, `${e.subject} · ${e.subjectName}`), el("td", {}, `${e.teacher} · ${e.teacherName}`),
    el("td", {}, e.batch), el("td", {}, e.room))));
}

// ---------- 5. Conflicts ----------

const KIND_LABEL = { TEACHER: "Teacher clash", ROOM: "Room clash", BATCH: "Batch clash" };

function renderConflicts() {
  const all = state.conflicts;
  $("#cf-total").textContent = all.length ? `${all.length} blocked clash(es) recorded` : "No clashes recorded yet";
  $("#cf-clear").disabled = !all.length;

  const byTeacher = new Map(state.teachers.map(t => [t.id, []]));
  for (const c of all) byTeacher.get(c.teacher)?.push(c);

  // Teachers with conflicts first (most first), then the rest in id order.
  const teachers = [...state.teachers].sort((a, b) =>
    byTeacher.get(b.id).length - byTeacher.get(a.id).length || a.id.localeCompare(b.id));

  $("#cf-cards").replaceChildren(...teachers.map(t => {
    const list = byTeacher.get(t.id);
    const bad = list.length > 0;
    const items = bad
      ? [...list].reverse().map(c => el("div", { class: "cf-item" },
          el("div", { class: "top" },
            el("span", { class: "kind" }, KIND_LABEL[c.kind] ?? c.kind),
            el("b", {}, `${c.slot.day} P${c.slot.period}`),
            el("span", {}, `${c.subject} · ${c.batch} · ${c.room}`),
            el("span", { class: "when" }, c.time)),
          el("div", { class: "why" }, c.reason)))
      : [el("p", { class: "cf-none" }, "No conflicts for this teacher.")];
    return el("article", { class: "cf-card" + (bad ? " bad" : "") },
      el("div", { class: "cf-head" },
        el("div", {}, el("b", {}, t.name), el("small", {}, `${t.id} · ${t.subjects.join(", ")}`)),
        el("span", { class: "badge " + (bad ? "bad" : "ok") }, bad ? `${list.length} conflict${list.length > 1 ? "s" : ""}` : "Clean")),
      ...items);
  }));
}

$("#cf-clear").addEventListener("click", async () => {
  if (!confirm("Clear the whole conflicts list? Your timetable is not changed.")) return;
  try {
    const r = await api("DELETE", "/api/conflicts");
    toast(`Cleared ${r.cleared} conflict(s).`);
    await reload();
  } catch (err) {
    toast(err.message, false);
  }
});

// ---------- 6. Manage data ----------

function renderManage() {
  // Subject checkboxes in the teacher/batch forms (keep what was ticked).
  for (const box of $$("[data-subjects]")) {
    const ticked = new Set($$("input:checked", box).map(i => i.value));
    box.replaceChildren(...state.subjects.map(s => el("label", {},
      Object.assign(el("input", { type: "checkbox", value: s.code }), { checked: ticked.has(s.code) }), s.code)));
  }

  const item = (main, extra) => el("li", {}, main, " ", el("span", {}, extra));
  $("#list-subjects").replaceChildren(...state.subjects.map(s => item(s.code, s.name)));
  $("#list-teachers").replaceChildren(...state.teachers.map(t => item(`${t.id} · ${t.name}`, t.subjects.join(", "))));
  $("#list-batches").replaceChildren(...state.batches.map(b => item(`${b.id} · ${b.name}`, `${b.size} students · ${b.subjects.join(", ")}`)));
  $("#list-rooms").replaceChildren(...state.rooms.map(r => item(r.id, `${r.capacity} seats`)));
}

$$(".add-form").forEach(form => form.addEventListener("submit", async ev => {
  ev.preventDefault();
  const data = new URLSearchParams(new FormData(form));
  const box = $("[data-subjects]", form);
  if (box) data.set("subjects", $$("input:checked", box).map(i => i.value).join(","));
  try {
    await postForm("/api/" + form.dataset.endpoint, data);
    form.reset();
    toast("Saved.");
    await reload();
  } catch (err) {
    toast(err.message, false);
  }
}));

// ---------- Start ----------

reload().catch(err => toast("Can't reach the server: " + err.message, false));
