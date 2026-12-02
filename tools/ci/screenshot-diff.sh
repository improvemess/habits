#!/bin/bash
# Builds a visual diff report for failed view-rendering tests (BaseViewTest.
# assertRenders). Run after downloading the "instrumented-results-*"
# artifacts: each contains a test-screenshots/ tree only for shards that had
# at least one failure, with <name>.png (actual) next to <name>.expected.png
# (golden) for every mismatch.
#
# Usage: tools/ci/screenshot-diff.sh <downloaded-artifacts-dir> <output-dir>
#
# Writes, for every mismatch found, <output-dir>/<rel>.expected.png,
# <rel>.actual.png, <rel>.diff.png (red = differing pixels) and
# <rel>.sidebyside.png (expected | actual | diff), plus a
# <output-dir>/manifest.tsv with one line per mismatch:
#   rel<TAB>asset_path<TAB>ae<TAB>shard
# rel is the path under test-screenshots/ (no extension), asset_path is where
# the golden image lives in the repo, ae is ImageMagick's "absolute error"
# pixel count (or "size-mismatch" if the two images aren't the same size).
#
# Exit code 0 always (absence of mismatches is not an error); callers check
# whether manifest.tsv has any lines.

set -u

IN=$1
OUT=$2

mkdir -p "$OUT"
MANIFEST="$OUT/manifest.tsv"
: > "$MANIFEST"

shopt -s nullglob globstar

for expected in "$IN"/*/test-screenshots/**/*.expected.png; do
    shard_dir=${expected#"$IN"/}
    shard=${shard_dir%%/*}
    shard=${shard#instrumented-results-}

    rel=${expected#"$IN"/*/test-screenshots/}
    rel=${rel%.expected.png}
    actual="${expected%.expected.png}.png"

    if [ ! -f "$actual" ]; then
        echo "::warning::No actual image for $rel (shard $shard), skipping"
        continue
    fi

    dest_dir="$OUT/$(dirname "$rel")"
    base=$(basename "$rel")
    mkdir -p "$dest_dir"
    cp "$expected" "$dest_dir/$base.expected.png"
    cp "$actual" "$dest_dir/$base.actual.png"

    ae="size-mismatch"
    if compare -metric AE "$expected" "$actual" "$dest_dir/$base.diff.png" 2>"$OUT/.ae" \
        || [ -s "$dest_dir/$base.diff.png" ]; then
        ae=$(cat "$OUT/.ae")
    fi
    rm -f "$OUT/.ae"

    convert "$dest_dir/$base.expected.png" "$dest_dir/$base.actual.png" "$dest_dir/$base.diff.png" \
        +append -bordercolor gray50 -border 2 \
        "$dest_dir/$base.sidebyside.png" 2>/dev/null || true

    asset_path="uhabits-android/src/androidTest/assets/${rel}.png"
    printf '%s\t%s\t%s\t%s\n' "$rel" "$asset_path" "$ae" "$shard" >> "$MANIFEST"
done

echo "Found $(wc -l < "$MANIFEST") mismatch(es)"
