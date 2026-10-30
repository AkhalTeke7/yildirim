#!/usr/bin/env bash
# Rebuilds vendor/dylanpersonguy-opencharts-<version>.tgz from upstream.
#
# Pinned to the commit the bundled assets were built from, so the terminal in
# `app/src/main/assets/opencharts/` can be reproduced exactly:
#
#   commit d3fc63cc002e6e651801be6e952e7514e58fa5fe  (v0.3.0)
#
# Usage: bash scripts/vendor-opencharts.sh [commit]
set -euo pipefail

COMMIT="${1:-d3fc63cc002e6e651801be6e952e7514e58fa5fe}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

git clone --quiet https://github.com/dylanpersonguy/OpenCharts "$WORK/OpenCharts"
cd "$WORK/OpenCharts"
git checkout --quiet "$COMMIT"
npm ci --ignore-scripts --no-audit --no-fund
npm run build:lib
npm pack --silent >/dev/null

DEST="$(dirname "$0")/../vendor"
mkdir -p "$DEST"
cp ./*.tgz "$DEST/"
echo "vendored $(ls "$DEST") from OpenCharts@$COMMIT"
