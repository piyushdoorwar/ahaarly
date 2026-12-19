"use strict";
// Spec 30 LK-62..82: the preview's motion tokens, the same values as ui/theme AhaarlyMotion.
// Durations and curves also live as CSS variables in design.css (--motion-*, --ease-*).
const PreviewMotion = (() => {
  const ms = { press: 100, small: 150, quick: 200, card: 250, sheet: 300, transform: 350, page: 400, credits: 600 };
  const ease = {
    enter: "cubic-bezier(0.05, 0.7, 0.1, 1)",
    exit: "cubic-bezier(0.3, 0, 0.8, 0.15)",
    standard: "cubic-bezier(0.2, 0, 0, 1)",
  };
  const scale = { pressed: 0.97, shutter: 0.9, dialog: 0.95, tab: 0.98 };
  const stagger = { proposal: 30, picker: 20 };
  // LK-82: the system "remove animations" setting makes every change instant.
  function reduced(env = globalThis) {
    return !!env.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
  }
  // LK-82: low-memory phones (and Android below 12) fall back to a plain fade, without blur.
  function lowEnd(env = globalThis) {
    const root = env.document?.documentElement;
    return root?.dataset.previewDevice === "low-end" || (env.navigator?.deviceMemory ?? 8) <= 2;
  }
  // Which transition a change uses: none when reduced, the fade when low-end, else the rich one.
  function choose(kind, { reducedMotion = false, lowEndDevice = false } = {}) {
    if (reducedMotion) return "none";
    if (lowEndDevice && (kind === "shared" || kind === "transform")) return "fade";
    return kind;
  }
  // Web Animations helper; returns null and changes nothing when motion is removed.
  function play(node, frames, options, env = globalThis) {
    if (!node?.animate || reduced(env)) return null;
    return node.animate(frames, options);
  }
  return { ms, ease, scale, stagger, reduced, lowEnd, choose, play };
})();
if (typeof module === "object") module.exports = PreviewMotion;
