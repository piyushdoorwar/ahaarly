/* Ahaarly site: navigation, scroll reveal, hero mock. */
(function () {
  "use strict";
  document.documentElement.classList.add("js");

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

  // SU-03, UP-14 6: install buttons open Google Play; the website offers no APK and
  // reads no release manifest in the browser.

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
    screen.addEventListener("focusout",e=>{if(screen.classList.contains("reviewing")&&e.relatedTarget&&!screen.contains(e.relatedTarget))setReview(false,false);});
    document.addEventListener("keydown",e=>{
      if(e.key==="Escape"&&screen.classList.contains("reviewing")){e.preventDefault();setReview(false);}
      else if(e.key==="Escape"&&!options.hidden){e.preventDefault();hideAttachments(true);}
    });
  }
})();
