#!/usr/bin/env bash
# SU-08: measure the real public delivery path, not just localhost.
# Run on the affected network. Two full GETs plus one range request; no credentials.
set -euo pipefail
origin=https://ahaarly.piyushdoorwar.com
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
curl --fail --silent --show-error --max-time 30 "$origin/latest.json" -o "$work/latest.json"
metadata_text=$(python3 - "$work/latest.json" <<'PY'
import json, re, sys
m = json.load(open(sys.argv[1]))
v = m["version"]
assert re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", v)
# Releases before SU-05a name the site copy; later ones the GitHub asset.
assert m["apk_url"] in (f"https://github.com/piyushdoorwar/ahaarly/releases/download/v{v}/ahaarly-{v}.apk",
                        f"https://ahaarly.piyushdoorwar.com/downloads/ahaarly-{v}.apk")
assert re.fullmatch(r"[a-f0-9]{64}", m["apk_sha256"])
assert isinstance(m["apk_size"], int) and m["apk_size"] > 0
# SU-08 measures the site copy; the updater's GitHub asset is SU-05a.
print(f"https://ahaarly.piyushdoorwar.com/downloads/ahaarly-{v}.apk", m["apk_sha256"], m["apk_size"], sep="\n")
PY
)
mapfile -t metadata <<< "$metadata_text"
[[ ${#metadata[@]} == 3 ]]
url=${metadata[0]}
sha=${metadata[1]}
size=${metadata[2]}
echo "APK: $url ($size bytes)"
for n in 1 2; do
    echo "Full GET $n:"
    timings=$(curl --fail --silent --show-error --max-time "${DOWNLOAD_TIMEOUT_SECONDS:-180}" \
        --header 'Accept-Encoding: identity' --dump-header "$work/headers" \
        --output "$work/download" \
        --write-out 'HTTP %{http_code}; TTFB %{time_starttransfer}s; total %{time_total}s; %{speed_download} bytes/sec' "$url")
    printf '%s\n' "$timings"
    [[ $timings == "HTTP 200;"* ]]
    [[ $(wc -c < "$work/download") -eq $size ]]
    printf '%s  %s\n' "$sha" "$work/download" | sha256sum --check
    grep -Ei '^(cf-cache-status|cf-ray|age|cache-control|content-length|accept-ranges|etag|content-disposition):' "$work/headers" || true
done
end=$((size > 1024 ? 1023 : size - 1))
echo "Range GET 0-$end:"
status=$(curl --fail --silent --show-error --max-time 30 --header 'Accept-Encoding: identity' \
    --range "0-$end" --dump-header "$work/range-headers" --output "$work/range" \
    --write-out '%{http_code}' "$url")
[[ $status == 206 ]]
[[ $(wc -c < "$work/range") -eq $((end + 1)) ]]
grep -Eiq "^content-range: bytes 0-$end/$size[[:space:]]*$" "$work/range-headers"
head -c "$((end + 1))" "$work/download" | cmp - "$work/range"
grep -Ei '^(cf-cache-status|cf-ray|content-range):' "$work/range-headers" || true
echo "Integrity and range checks passed. Compare both GET times and CF-Cache-Status; HIT is location-dependent."
