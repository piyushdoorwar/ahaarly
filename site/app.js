/* Ahaarly site: navigation, Download buttons from latest.json, scroll reveal, hero mock. */
(function () {
  "use strict";

  // Mobile navigation toggle
  const topbar = document.querySelector(".topbar");
  const toggle = document.querySelector(".nav-toggle");
  if (topbar && toggle) {
    const setOpen = (open) => {
      topbar.classList.toggle("open", open);
      toggle.setAttribute("aria-expanded", String(open));
      toggle.setAttribute("aria-label", open ? "Close menu" : "Open menu");
    };
    toggle.addEventListener("click", () => setOpen(!topbar.classList.contains("open")));
    topbar.querySelectorAll(".nav a").forEach((a) => a.addEventListener("click", () => setOpen(false)));
    document.addEventListener("keydown", (e) => { if (e.key === "Escape" && topbar.classList.contains("open")) {setOpen(false);toggle.focus();} });
  }

  // SU-03: every Download button points at the APK from latest.json. If the manifest is
  // missing or empty, the link in the page stays available.
  const base = document.documentElement.dataset.base || "";
  const downloads = document.querySelectorAll("[data-download]");
  if (downloads.length) {
    fetch(base + "latest.json", { cache: "no-cache" })
      .then((res) => (res.ok ? res.json() : null))
      .then((latest) => {
        const version = latest?.version;
        if (typeof version !== "string" || !/^\d+\.\d+\.\d+$/.test(version)) return;
        // SU-03: the website links its own copy; apk_url is the updater's GitHub asset (SU-05a).
        const apk = `https://ahaarly.piyushdoorwar.com/downloads/ahaarly-${version}.apk`;
        const parts = [`Version ${latest.version}`];
        if (Number.isFinite(latest.apk_size) && latest.apk_size > 0) {
          parts.push(`${(latest.apk_size / 1048576).toFixed(1)} MB`);
        }
        if (latest.published_at) {
          parts.push(new Date(latest.published_at).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" }));
        }
        downloads.forEach((a) => { a.href = apk; });
        document.querySelectorAll("[data-download-meta]").forEach((el) => { el.textContent = parts.join(" · "); });
        if (/^[0-9a-f]{64}$/.test(latest.apk_sha256 || "")) {
          document.querySelectorAll("[data-checksum-value]").forEach((el) => { el.textContent = latest.apk_sha256; });
          document.querySelectorAll("[data-checksum]").forEach((el) => { el.hidden = false; });
        }
        document.dispatchEvent(new CustomEvent("ahaarly:latest", { detail: latest }));
      })
      .catch(() => {});
  }

  // WS-09/10: acknowledge only an actual native APK link activation. Never infer
  // transfer progress, success or installation; the browser owns the download.
  // Delegation also covers release links inserted after the manifest loads.
  const downloadStatus = document.createElement("div");
  downloadStatus.className = "download-live-status";
  downloadStatus.setAttribute("role", "status");
  downloadStatus.setAttribute("aria-atomic", "true");
  document.body.append(downloadStatus);
  let feedbackTimer;
  let activeFeedback;
  const clearDownloadFeedback = () => {
    clearTimeout(feedbackTimer);
    if (activeFeedback) activeFeedback.textContent = "";
    activeFeedback = null;
    downloadStatus.textContent = "";
  };
  document.addEventListener("click", (event) => {
    const link = event.target.closest?.("a[data-download], a[data-apk-link]");
    if (!link || event.defaultPrevented || event.button !== 0 ||
        event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    const url = new URL(link.href, document.baseURI);
    if (url.origin !== "https://ahaarly.piyushdoorwar.com" ||
        !/^\/downloads\/ahaarly-\d+\.\d+\.\d+\.apk$/.test(url.pathname)) return;
    const feedback = link.querySelector("[data-download-feedback]");
    if (!feedback) return;
    clearDownloadFeedback();
    activeFeedback = feedback;
    feedback.textContent = "Download requested";
    downloadStatus.textContent = "Download requested. Check your browser downloads.";
    feedbackTimer = setTimeout(clearDownloadFeedback, 1800);
    // Keep native navigation, keyboard, browser download manager and repeat attempts.
  });
  window.addEventListener("pagehide", clearDownloadFeedback);
  window.addEventListener("pageshow", (event) => { if (event.persisted) clearDownloadFeedback(); });

  // WS-13: core content stays visible; no intersection-dependent reveal.

  // WS-13: entirely fictional, keyboard-operable demo; never touches storage or services.
  const screen = document.getElementById("screen");
  if (screen) {
    const proposal = document.getElementById("proposal"), totals = document.getElementById("dayTotals");
    const review=document.getElementById("mockReview"),sheet=document.getElementById("mockSheet");
    const back=document.getElementById("mockBack"),save=document.getElementById("mockSave");
    const discard=document.getElementById("mockDiscard"),reset=document.getElementById("mockReset");
    const attach=document.getElementById("mockAttach"),options=document.getElementById("mockAttachmentOptions");
    const closeAttach=document.getElementById("mockCloseAttach"),status=document.getElementById("mockStatus");
    const outcome=document.getElementById("mockOutcome"),sync=document.getElementById("mockSync");
    const original=totals.textContent;
    const underlying=[screen.querySelector(".app-bar"),screen.querySelector(".day-summary"),screen.querySelector(".thread"),screen.querySelector(".composer")];
    const announce=text=>{status.textContent=text;};
    function hideAttachments(focus=false){options.hidden=true;attach.setAttribute("aria-expanded","false");if(focus)attach.focus();}
    function setReview(open,restore=true){
      hideAttachments();screen.classList.toggle("reviewing",open);sheet.inert=!open;
      sheet.setAttribute("aria-hidden",String(!open));underlying.forEach(el=>{el.inert=open;});
      reset.disabled=open;
      if(open)back.focus();else if(restore)review.focus();
    }
    function finish(saved){
      setReview(false,false);proposal.classList.add("done");totals.textContent=saved?"832 kcal · P 35 · C 123 · F 23":original;
      outcome.textContent=saved?"Logged to Lunch · 522 kcal":"Sample proposal discarded";
      sync.textContent=saved?"Saved locally · demo":"No entry saved";
      announce(saved?"Sample lunch saved in this demonstration only. Nothing was written to your device.":"Sample proposal discarded. Nothing was saved.");
      reset.focus();
    }
    review.addEventListener("click",()=>setReview(true));
    back.addEventListener("click",()=>setReview(false));
    screen.querySelector(".scrim").addEventListener("click",()=>setReview(false));
    save.addEventListener("click",()=>finish(true));
    discard.addEventListener("click",()=>finish(false));
    attach.addEventListener("click",()=>{if(!options.hidden)hideAttachments(true);else{options.hidden=false;attach.setAttribute("aria-expanded","true");closeAttach.focus();}});
    closeAttach.addEventListener("click",()=>hideAttachments(true));
    reset.addEventListener("click",()=>{setReview(false,false);proposal.classList.remove("done");totals.textContent=original;announce("Example reset.");review.focus();});
    document.addEventListener("keydown",e=>{
      if(e.key==="Escape"&&screen.classList.contains("reviewing")){e.preventDefault();setReview(false);}
      else if(e.key==="Escape"&&!options.hidden){e.preventDefault();hideAttachments(true);}
      if(e.key==="Tab"&&screen.classList.contains("reviewing")){
        if(e.shiftKey&&document.activeElement===back){e.preventDefault();save.focus();}
        else if(!e.shiftKey&&document.activeElement===save){e.preventDefault();back.focus();}
      }
    });
  }
})();
