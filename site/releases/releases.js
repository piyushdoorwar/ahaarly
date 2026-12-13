/* releases.js: renders releases.json (SU-05) as a list of versions with release notes. */
(function () {
  "use strict";

  const ICONS = "../assets/icons.svg";
  const $ = (id) => document.getElementById(id);
  const loadingEl = $("rel-loading");
  const errorEl = $("rel-error");
  const emptyEl = $("rel-empty");
  const listEl = $("rel-list");

  let latest = null;
  let releases = null;

  const esc = (s) =>
    String(s ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");

  const icon = (name) => `<svg class="ic" aria-hidden="true"><use href="${ICONS}#i-${name}" /></svg>`;

  function formatDate(iso) {
    const d = new Date(iso);
    return isNaN(d) ? "" : d.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
  }

  // Minimal, safe markdown for release notes: escape first, then format.
  function inline(text) {
    return esc(text)
      .replace(/`([^`]+)`/g, "<code>$1</code>")
      .replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>")
      .replace(/\[([^\]]+)\]\((https:\/\/[^\s)]+)\)/g, '<a href="$2" rel="noreferrer">$1</a>');
  }

  function renderMarkdown(md) {
    const lines = String(md || "").replace(/\r\n/g, "\n").split("\n");
    const out = [];
    let list = false;
    let para = [];
    const flushPara = () => {
      if (para.length) out.push(`<p>${inline(para.join(" "))}</p>`);
      para = [];
    };
    const closeList = () => {
      if (list) out.push("</ul>");
      list = false;
    };
    for (const raw of lines) {
      const line = raw.trim();
      const heading = /^#{1,6}\s+(.*)$/.exec(line);
      const item = /^[-*+]\s+(.*)$/.exec(line);
      if (!line) { flushPara(); closeList(); continue; }
      if (heading) { flushPara(); closeList(); out.push(`<h4>${inline(heading[1])}</h4>`); continue; }
      if (item) {
        flushPara();
        if (!list) { out.push("<ul>"); list = true; }
        out.push(`<li>${inline(item[1])}</li>`);
        continue;
      }
      closeList();
      para.push(line);
    }
    flushPara();
    closeList();
    return out.join("");
  }

  function renderRelease(r, isLatest) {
    const notes = String(r.notes || "").trim();
    // SU-03: the site's own copy, not apk_url (the updater's GitHub asset, SU-05a).
    const apk = isLatest && latest && latest.version === r.version
      ? `https://ahaarly.piyushdoorwar.com/downloads/ahaarly-${r.version}.apk` : "";
    return `<article class="release${isLatest ? " latest" : ""}">
      <div class="release-head">
        <h3>Ahaarly ${esc(r.version)}</h3>
        ${isLatest ? '<span class="badge badge-latest">Latest</span>' : ""}
        ${r.prerelease ? '<span class="badge badge-pre">Pre-release</span>' : ""}
        <time class="release-date" datetime="${esc(r.published_at)}">${esc(formatDate(r.published_at))}</time>
      </div>
      ${
        notes
          ? `<details class="changelog"${isLatest ? " open" : ""}>
              <summary>${icon("chevron")}Release notes</summary>
              <div class="md">${renderMarkdown(notes)}</div>
            </details>`
          : ""
      }
      ${apk ? `<div class="release-links"><a data-apk-link href="${esc(apk)}">${icon("download")}<span class="btn-label">Download APK<small data-download-feedback aria-hidden="true"></small></span></a></div>` : ""}
    </article>`;
  }

  function render() {
    if (!releases) return;
    if (!releases.length) {
      emptyEl.classList.remove("hidden");
      return;
    }
    // The latest is the one the app is offered (latest.json); before that loads, the newest.
    const latestVersion = latest && latest.version ? latest.version : releases[0].version;
    listEl.innerHTML = releases.map((r) => renderRelease(r, r.version === latestVersion)).join("");
  }

  document.addEventListener("ahaarly:latest", (e) => {
    latest = e.detail;
    render();
  });

  (async function init() {
    try {
      const res = await fetch("../releases.json", { cache: "no-cache" });
      if (!res.ok) throw new Error(`Release list ${res.status}`);
      const data = await res.json();
      // The generator already sorts newest version first and drops drafts.
      releases = (Array.isArray(data) ? data : []).filter((r) => r && r.version);
      loadingEl.classList.add("hidden");
      render();
    } catch {
      loadingEl.classList.add("hidden");
      errorEl.classList.remove("hidden");
    }
  })();
})();
