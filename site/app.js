// SU-03: fill the Download button from latest.json; keep the GitHub Releases fallback if
// the manifest is missing or empty (before the first release, or offline).
(async () => {
  const btn = document.getElementById("download-btn");
  const meta = document.getElementById("download-meta");
  const sum = document.getElementById("checksum");
  try {
    const res = await fetch("latest.json", { cache: "no-cache" });
    if (!res.ok) return;
    const latest = await res.json();
    if (!latest || !latest.version || !latest.apk_url) return;
    btn.href = latest.apk_url;
    const mb = latest.apk_size ? ` · ${(latest.apk_size / 1048576).toFixed(1)} MB` : "";
    const date = latest.published_at
      ? ` · ${new Date(latest.published_at).toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" })}`
      : "";
    meta.textContent = `Version ${latest.version}${mb}${date}`;
    if (latest.apk_sha256) {
      sum.textContent = `SHA-256: ${latest.apk_sha256}`;
    }
  } catch {
    // Fallback link stays.
  }
})();
