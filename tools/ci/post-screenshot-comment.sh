#!/bin/bash
# Builds the Markdown body of the screenshot-diff PR comment from the
# manifest produced by screenshot-diff.sh.
#
# Usage: tools/ci/post-screenshot-comment.sh <manifest.tsv> <image-base-url> <run-url>
#
# image-base-url: public raw.githubusercontent.com prefix the sidebyside.png
# files were pushed under, or empty if inline previews aren't available
# (e.g. a fork PR, whose GITHUB_TOKEN can't push a branch).

set -u

MANIFEST=$1
BASE_URL=$2
RUN_URL=$3

echo '<!-- screenshot-diff-report -->'
echo '## 📸 View-rendering tests changed'
echo
echo 'Expected vs. actual vs. diff (red = differing pixels) for every `assertRenders` mismatch found by the instrumented tests:'
echo

while IFS=$'\t' read -r rel asset_path ae shard; do
    echo "### \`$rel\` (shard $shard, AE=$ae)"
    echo
    echo "Golden image: \`$asset_path\`"
    echo
    if [ -n "$BASE_URL" ]; then
        echo "![diff](${BASE_URL}${rel}.sidebyside.png)"
    else
        echo "_Inline preview unavailable for this PR (fork); download the \`screenshot-diffs\` artifact from the [workflow run]($RUN_URL)._"
    fi
    echo
done < "$MANIFEST"

echo '---'
echo 'If the new rendering is correct, replace the golden image(s) above with the "actual" image shown, commit and push. If not, this is a real regression.'
