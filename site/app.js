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
    document.addEventListener("keydown", (e) => { if (e.key === "Escape") setOpen(false); });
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

  // Scroll reveal
  const revealEls = document.querySelectorAll("[data-reveal]");
  if ("IntersectionObserver" in window) {
    const obs = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          // Also reveal anything already scrolled past (anchor jumps, reloads mid-page).
          if (entry.isIntersecting || entry.boundingClientRect.top < 0) {
            entry.target.classList.add("in");
            obs.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.08, rootMargin: "0px 0px -40px 0px" }
    );
    revealEls.forEach((el) => obs.observe(el));
  } else {
    revealEls.forEach((el) => el.classList.add("in"));
  }

  // Hero mock: Review and save opens the review sheet; Save logs the lunch.
  const screen = document.getElementById("screen");
  if (screen) {
    const proposal = document.getElementById("proposal");
    const totals = document.getElementById("dayTotals");
    const before = totals.textContent;
    document.getElementById("mockReview").addEventListener("click", () => screen.classList.add("reviewing"));
    document.getElementById("mockBack").addEventListener("click", () => screen.classList.remove("reviewing"));
    screen.querySelector(".scrim").addEventListener("click", () => screen.classList.remove("reviewing"));
    document.getElementById("mockSave").addEventListener("click", () => {
      screen.classList.remove("reviewing");
      proposal.classList.add("done");
      totals.textContent = "832 kcal · P 35 · C 123 · F 23";
      // Put the demo back after a while so the next visitor sees the card again.
      setTimeout(() => {
        proposal.classList.remove("done");
        totals.textContent = before;
      }, 6000);
    });
  }
})();
