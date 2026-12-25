#!/usr/bin/env bash
source scripts/release_gate_lib.sh
release_identity "${1:?}"
assert_reviewed_tip
id=$(cat "$stage/draft-id")
[[ "$id" =~ ^[1-9][0-9]*$ ]]
# Reconfirm ID, target, asset digest, and draft state after attestation and immediately before promoting.
gh api "repos/$repo/releases/$id" > "$stage/current-draft.json"
jq -e --arg tag "$tag" --arg sha "$reviewed" --arg asset "$asset" --arg digest "sha256:$expected_sha" --arg branch "$branch" --rawfile notes "$stage/notes.md" \
    '.draft and .tag_name==$tag and .target_commitish==$sha and .prerelease==($branch=="dev") and ([.assets[].name]==[$asset]) and .assets[0].digest==$digest and ((.body|rtrimstr("\n"))==($notes|rtrimstr("\n")))' \
    "$stage/current-draft.json"
assert_tag_absent
assert_reviewed_tip
latest=true; [[ "$branch" == main ]] || latest=false
echo 'Promotion is the last release mutation. On failure or ambiguous response, inspect the exact draft/tag; do not rerun blindly.'
gh api --method PATCH "repos/$repo/releases/$id" --field draft=false --raw-field "make_latest=$latest" > "$stage/promoted.json"
bash scripts/verify_uploaded_release.sh "$version" || {
    echo 'Public confirmation failed; the Manager feed was not moved. Follow the documented recovery procedure.' >&2; exit 1;
}
# Move the feed only after public confirmation, and only as a commit on the reviewed tip.
sha256sum -c --strict "$stage/feed.sha256"
assert_reviewed_tip
git config user.name 'github-actions[bot]'
git config user.email '41898282+github-actions[bot]@users.noreply.github.com'
git add -- CHANGELOG.md README.md PATCHES.md patches-list.json patches-bundle.json
git commit -m "chore: Publish $tag in the Morphe feed [skip ci]"
[[ "$(git rev-parse HEAD^)" == "$reviewed" ]]
git push --force-with-lease="$ref:$reviewed" origin "HEAD:$ref" || {
    echo 'Release is public, but the Manager feed push failed or was refused. The branch was not rebased.' >&2; exit 1;
}
