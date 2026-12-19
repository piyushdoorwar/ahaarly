// WS-20. The SVG in the HTML is the complete, static estimate. Only its
// decorative layer changes. No scroll binding or background animation loop.
(() => {
  "use strict";
  const svg = document.getElementById("mealStory");
  if (!svg || !window.IntersectionObserver || !window.matchMedia || !window.requestAnimationFrame) return;
  const motion = matchMedia("(prefers-reduced-motion: reduce)");
  if (!motion.addEventListener) return;
  const replay = document.getElementById("replayMeal");
  const energy = svg.querySelector("#mealEnergy");
  const front = svg.querySelector("#waveFront"), back = svg.querySelector("#waveBack");
  const pour = svg.querySelector("#pour"), stream = svg.querySelector("#stream");
  const gleam = svg.querySelector("#gleam"), drops = pour.querySelectorAll("circle");
  const labels = svg.querySelectorAll("#labels > g");
  const pins = svg.querySelectorAll("#pins circle");
  const lines = svg.querySelectorAll("#pins path");
  const photo = svg.querySelector("#lunchPhoto");
  const duration = 4100;
  const still = [front, back].map(path => path.getAttribute("d"));
  const dishes = [
    { kcal: 240, color: "#ffb23c", curve: [178, 332, 235, 160, 355, 260, 411, 378] },
    { kcal: 190, color: "#ffd452", curve: [330, 145, 422, 62, 384, 300, 466, 362] },
    { kcal: 92, color: "#8ce7cc", curve: [433, 279, 517, 169, 570, 301, 522, 378] },
  ];
  const total = dishes.reduce((sum, dish) => sum + dish.kcal, 0);
  const clamp = x => Math.min(1, Math.max(0, x));
  const ease = x => x * x * (3 - 2 * x);
  let frame = 0, seen = false;

  // A moving section of a cubic arc. Offset its two edges along the normal
  // to form a stretched drop with a narrow tail and a round leading end.
  function ribbon({ curve, color }, t) {
    const start = ease(clamp((t - 0.4) / 0.6));
    const end = ease(clamp(t / 0.68));
    const [x0, y0, x1, y1, x2, y2, x3, y3] = curve;
    const left = [], right = [], light = [];
    const strength = Math.sin(Math.PI * t);
    for (let i = 0; i <= 32; i++) {
      const f = i / 32, u = start + (end - start) * f, v = 1 - u;
      const x = v*v*v*x0 + 3*v*v*u*x1 + 3*v*u*u*x2 + u*u*u*x3;
      const y = v*v*v*y0 + 3*v*v*u*y1 + 3*v*u*u*y2 + u*u*u*y3;
      const dx = v*v*(x1-x0) + 2*v*u*(x2-x1) + u*u*(x3-x2);
      const dy = v*v*(y1-y0) + 2*v*u*(y2-y1) + u*u*(y3-y2);
      const radius = 26 * strength * Math.sqrt(f * (1-f)) * (0.5 + 1.25*f + 0.26*Math.sin(12*f-6*t));
      const scale = radius / Math.hypot(dx, dy);
      const point = k => (x + k*dy*scale).toFixed(1) + " " + (y - k*dx*scale).toFixed(1);
      left.push(point(1));
      right.push(point(-1));
      if (i > 9 && i < 29) light.push(point(0.65));
    }
    pour.setAttribute("fill", color);
    stream.setAttribute("d", "M" + left.concat(right.reverse()).join("L") + "Z");
    gleam.setAttribute("d", "M" + light.join("L"));
    gleam.setAttribute("stroke-width", 3 * strength);
    // Small beads kick up at the rim, then fall back under gravity.
    drops.forEach((drop, i) => {
      const p = clamp((t - 0.6 - i * 0.045) / 0.32);
      drop.setAttribute("cx", x3 + (i % 2 ? -52 : 38 + i*14) * p);
      drop.setAttribute("cy", y3 - (145 + 40*i) * p * (1-p));
      drop.setAttribute("r", (7 - i) * Math.sin(p * Math.PI));
    });
  }

  // The line grows out from each ingredient, then its caption settles into place.
  const captions = Array.from(labels, label => label.getAttribute("transform"));
  const offsets = [[59, 62], [-26, 79], [-53, 65]];
  const progress = [];
  function reveal(i, age) {
    // Leave the other two groups untouched between their transitions.
    age = Math.max(-0.1, Math.min(0.25, age));
    if (progress[i] === age) return;
    progress[i] = age;
    const pin = ease(clamp((age + 0.10) / 0.17));
    const line = ease(clamp((age + 0.08) / 0.19));
    const remaining = (1 - clamp((age + 0.03) / 0.28)) ** 3;
    const [x, y] = dishes[i].curve;
    const [dx, dy] = offsets[i];
    const shift = remaining * 0.25;
    pins[i].setAttribute("r", 8 * pin + 3 * Math.sin(pin * Math.PI));
    lines[i].setAttribute("d", `M${x} ${y}l${-dx * line} ${-dy * line}`);
    labels[i].setAttribute("opacity", 1 - remaining);
    labels[i].setAttribute("transform",
      `translate(${dx * shift} ${dy * shift}) ${captions[i]} scale(${1 - 0.08 * remaining})`);
  }

  function render(ms) {
    const beat = (ms - 130) / 1120;
    const index = Math.floor(beat), t = beat - index;
    const dish = dishes[index];
    pour.setAttribute("visibility", dish ? "visible" : "hidden");
    const zoom = 1 + 0.042 * (1 - clamp(ms / duration)) ** 2;
    photo.setAttribute("transform", `translate(290 267) scale(${zoom}) translate(-290 -267)`);
    if (dish) ribbon(dish, clamp((t - 0.09) / 0.91));

    let amount = 0, ripple = 0;
    dishes.forEach(({ kcal }, i) => {
      reveal(i, beat - i);
      const age = Math.max(0, beat - i - 0.68);
      amount += kcal * ease(clamp(age / 0.32));
      ripple += 20 * Math.sin(age * 12) * Math.exp(-3 * age);
    });
    energy.textContent = amount > 0 ? String(Math.round(amount)) : "…";
    const y = 522 - 172 * amount / total;
    const swing = 12 + ripple + 8 * Math.sin(ms / 165) * clamp((duration - ms) / 650);
    const wave = height => 'M370 ' + y + 'Q418 ' + (y+height) + ' 466 ' + y + 'T562 ' + y + 'V522H370Z';
    front.setAttribute("d", wave(2 * swing));
    back.setAttribute("d", wave(-2 * swing));
  }

  function finish() {
    cancelAnimationFrame(frame);
    frame = 0;
    photo.removeAttribute("transform");
    dishes.forEach((_, i) => reveal(i, 1));
    pour.setAttribute("visibility", "hidden");
    energy.textContent = String(total);
    front.setAttribute("d", still[0]);
    back.setAttribute("d", still[1]);
  }
  function play() {
    if (motion.matches || document.hidden) return;
    cancelAnimationFrame(frame);
    const start = performance.now();
    const tick = now => {
      const ms = Math.max(0, now - start);
      if (ms >= duration) return finish();
      render(ms);
      frame = requestAnimationFrame(tick);
    };
    tick(start);
  }
  const observer = new IntersectionObserver(([entry]) => {
    if (!entry.isIntersecting) {
      if (frame) finish();
    } else if (entry.intersectionRatio >= 0.4 && !seen && !document.hidden) {
      seen = true;
      play();
    }
  }, { threshold: [0, 0.4] });
  observer.observe(svg);
  replay.hidden = motion.matches;
  replay.addEventListener("click", () => { seen = true; play(); });
  motion.addEventListener("change", () => {
    replay.hidden = motion.matches;
    if (motion.matches) finish();
  });
  document.addEventListener("visibilitychange", () => {
    if (document.hidden && frame) finish();
  });
})();
