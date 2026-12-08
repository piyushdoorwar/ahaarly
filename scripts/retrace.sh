#!/usr/bin/env bash
# OB-06c: decode stack frames from Grafana or Cloudflare Workers Logs with a release's R8 mapping.
# Usage: scripts/retrace.sh <tag> [file-with-frames]   (reads stdin when no file is given)
# Example: echo 'at com.piyushdoorwar.ahaarly.ui.day.DayViewModel.send(DayViewModel.kt:396)' | scripts/retrace.sh v0.5.5
set -euo pipefail
tag="${1:?Give the release tag, for example v0.5.5}"
version="${tag#v}"
cache="${XDG_CACHE_HOME:-$HOME/.cache}/ahaarly/mapping"
mapping="$cache/ahaarly-$version-mapping.txt"
if [[ ! -s "$mapping" ]]; then
  mkdir -p "$cache"
  gh release download "$tag" --repo piyushdoorwar/ahaarly --pattern "ahaarly-$version-mapping.txt.gz" --dir "$cache" --clobber
  gunzip -f "$mapping.gz"
fi
if [[ -z "${JAVA_HOME:-}" && -d "$HOME/.local/share/jdk/jdk-21.0.13.1+2" ]]; then
  export JAVA_HOME="$HOME/.local/share/jdk/jdk-21.0.13.1+2"
fi
sdk="${ANDROID_HOME:-$HOME/.local/share/android-sdk}"
retrace=$(ls "$sdk"/cmdline-tools/*/bin/retrace 2>/dev/null | sort -V | tail -1)
[[ -x "$retrace" ]] || { echo "retrace not found under $sdk/cmdline-tools; install Android command-line tools." >&2; exit 2; }
"$retrace" "$mapping" "${2:-/dev/stdin}"
