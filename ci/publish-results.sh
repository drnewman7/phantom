#!/usr/bin/env bash
# Pushes the evidence from ci-out/ to the ci-results branch so it can be read without a PC.
set -u
[ -d ci-out ] || { echo "no results"; exit 0; }
REMOTE="https://x-access-token:${GITHUB_TOKEN}@github.com/${GITHUB_REPOSITORY}.git"
rm -rf /tmp/res
git clone --depth 1 --branch ci-results "$REMOTE" /tmp/res 2>/dev/null || {
  mkdir /tmp/res && cd /tmp/res && git init -q && git checkout -q -b ci-results && git remote add origin "$REMOTE"
}
cd /tmp/res
rm -rf latest && mkdir latest
cp -r "$GITHUB_WORKSPACE"/ci-out/. latest/
echo "$GITHUB_SHA" > latest/commit.txt
git config user.name "phantom-ci"
git config user.email "ci@users.noreply.github.com"
git add -A
git commit -q -m "compat results for $GITHUB_SHA" || true
git push -q origin ci-results
