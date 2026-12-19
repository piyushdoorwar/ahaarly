/* Ahaarly site: navigation and interactive lunch example. */
(function () {
  "use strict";

  // WS-19: the home page loads this before the first layout. Other pages
  // load it at the end of the body. Bind controls only once they exist.
  document.documentElement.classList.add("js");
  if (document.readyState === "loading") {
    document.addEventListener("readystatechange", init, { once: true });
  } else {
    init();
  }

  function init() {
    const topbar = document.querySelector(".topbar");
    const toggle = document.querySelector(".nav-toggle");
    if (topbar && toggle) {
      const setOpen = (open) => {
        topbar.classList.toggle("open", open);
        toggle.setAttribute("aria-expanded", String(open));
        toggle.setAttribute("aria-label", open ? "Close menu" : "Open menu");
      };
      toggle.addEventListener("click", () => setOpen(!topbar.classList.contains("open")));
      topbar.querySelectorAll(".nav a").forEach(a => a.addEventListener("click", () => setOpen(false)));
      const dismiss = event => {
        if (topbar.classList.contains("open") && !topbar.contains(event.target)) setOpen(false);
      };
      document.addEventListener("pointerdown", dismiss);
      document.addEventListener("focusin", dismiss);
      document.addEventListener("keydown", event => {
        if (event.key === "Escape" && topbar.classList.contains("open")) {
          setOpen(false);
          toggle.focus();
        }
      });
    }

    const screen = document.getElementById("screen");
    if (screen) initDemo(screen);
  }

  // WS-13/19: fictional example only. No storage, uploads or service calls.
  function initDemo(screen) {
    const byId = id => document.getElementById(id);
    const proposal = byId("proposal"), totals = byId("dayTotals");
    const review = byId("mockReview"), sheet = byId("mockSheet");
    const back = byId("mockBack"), reset = byId("mockReset");
    const attach = byId("mockAttach"), options = byId("mockAttachmentOptions");
    const closeAttach = byId("mockCloseAttach"), status = byId("mockStatus");
    const outcome = byId("mockOutcome"), sync = byId("mockSync");
    const original = totals.textContent;
    const savedLabel = outcome.textContent, savedSync = sync.textContent;
    const background = screen.querySelectorAll(
      ".app-bar, .day-summary, .thread > :not(.sheet), .composer, .mock-bottom-nav"
    );

    // A pointer click must not drag the page down to Reset or back up to
    // Review. Keyboard users still need to follow focus on a short screen.
    function focusControl(control, event) {
      control.focus({ preventScroll: true });
      if (event.detail === 0 && control.scrollIntoView) {
        const box = control.getBoundingClientRect();
        const header = document.querySelector(".topbar").getBoundingClientRect();
        if (box.top < header.bottom || box.bottom > window.innerHeight) {
          control.scrollIntoView({ block: "nearest", behavior: "instant" });
        }
      }
    }

    function hideAttachments() {
      options.hidden = true;
      options.classList.remove("beside");
      attach.setAttribute("aria-expanded", "false");
    }
    function closeOptions(event) {
      hideAttachments();
      focusControl(attach, event);
    }
    attach.addEventListener("click", event => {
      if (!options.hidden) return closeOptions(event);
      options.hidden = false;
      // Measure only on open. Scrolling the demo near the sticky bar must
      // not leave the disclosure hidden behind it or scroll the hero away.
      const headerBottom = document.querySelector(".topbar").getBoundingClientRect().bottom;
      if (options.getBoundingClientRect().top < headerBottom + 4 && headerBottom > 0) {
        options.classList.add("beside");
      }
      attach.setAttribute("aria-expanded", "true");
      focusControl(closeAttach, event);
    });
    closeAttach.addEventListener("click", closeOptions);
    const dismissOptions = event => {
      if (!options.hidden && !attach.contains(event.target) && !options.contains(event.target)) {
        hideAttachments();
      }
    };
    document.addEventListener("pointerdown", dismissOptions);
    document.addEventListener("focusin", dismissOptions);

    function setReview(open) {
      hideAttachments();
      screen.classList.toggle("reviewing", open);
      sheet.inert = !open;
      sheet.setAttribute("aria-hidden", String(!open));
      background.forEach(el => { el.inert = open; });
      reset.disabled = open;
    }
    function cancelReview(event) {
      setReview(false);
      focusControl(review, event);
    }
    function finish(saved, event) {
      setReview(false);
      proposal.classList.toggle("saved", saved);
      proposal.classList.add("done");
      totals.textContent = saved ? byId("savedTotals").textContent : original;
      if (!saved) {
        outcome.textContent = "Sample proposal discarded";
        sync.textContent = "No entry saved";
      }
      status.textContent = saved
        ? "Sample lunch saved in this demonstration only. Nothing was written to your device."
        : "Sample proposal discarded. Nothing was saved.";
      focusControl(reset, event);
    }

    review.addEventListener("click", event => {
      setReview(true);
      sheet.querySelector(".sheet-body").scrollTop = 0;
      focusControl(back, event);
    });
    back.addEventListener("click", cancelReview);
    screen.querySelector(".scrim").addEventListener("click", cancelReview);
    byId("mockSave").addEventListener("click", event => finish(true, event));
    byId("mockDiscard").addEventListener("click", event => finish(false, event));
    reset.addEventListener("click", event => {
      hideAttachments();
      proposal.classList.remove("done", "saved");
      totals.textContent = original;
      outcome.textContent = savedLabel;
      sync.textContent = savedSync;
      status.textContent = "Example reset.";
      focusControl(review, event);
    });
    document.addEventListener("focusin", event => {
      if (screen.classList.contains("reviewing") && !sheet.contains(event.target)) setReview(false);
    });
    document.addEventListener("keydown", event => {
      if (event.key !== "Escape") return;
      if (screen.classList.contains("reviewing")) cancelReview(event);
      else if (!options.hidden) closeOptions(event);
      else return;
      event.preventDefault();
    });
  }
})();
