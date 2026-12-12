#!/usr/bin/env bash
# Downloads a few open-source apps from F-Droid to use as compatibility test targets.
set -u
mkdir -p apps
for pkg in org.fossify.calculator org.fossify.notes org.fossify.clock org.fossify.musicplayer; do
  v=$(curl -fsSL "https://f-droid.org/api/v1/packages/$pkg" | jq -r '.suggestedVersionCode // empty')
  if [ -n "$v" ]; then
    curl -fsSL -o "apps/$pkg.apk" "https://f-droid.org/repo/${pkg}_${v}.apk" || echo "download failed: $pkg"
  else
    echo "no version found: $pkg"
  fi
done
ls -la apps
