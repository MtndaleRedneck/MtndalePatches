#!/usr/bin/env bash
source scripts/release_gate_lib.sh
release_identity "${1:?}"
assert_reviewed_tip
# Never reuse, modify, or overwrite an existing tag or draft automatically.
assert_tag_absent
assert_release_absent
assert_reviewed_tip
args=()
title="MtndalePatches v$version"
if [[ "$version" == 1.0.0 || "$version" == 1.0.0-dev.* ]]; then title="MtndalePatches v1.0${version#1.0.0}"; fi
if [[ "$branch" == dev ]]; then args+=(--prerelease --latest=false); fi
gh release create "$tag" "$stage/$asset" --repo "$repo" --draft --target "$reviewed" \
    --title "$title" --notes-file "$stage/notes.md" "${args[@]}"
gh release view "$tag" --repo "$repo" --json databaseId,isDraft,isPrerelease,tagName,targetCommitish,assets > "$stage/draft.json"
draft_id=$(jq -er --arg tag "$tag" --arg sha "$reviewed" --arg asset "$asset" --arg branch "$branch" \
    'select(.tagName==$tag and .targetCommitish==$sha and .isDraft and .isPrerelease==($branch=="dev") and ([.assets[].name]==[$asset])) | .databaseId' "$stage/draft.json")
[[ "$draft_id" =~ ^[1-9][0-9]*$ ]]
# Verify before publication, including downloading from the draft rather than trusting upload success.
mkdir -p "$stage/draft-download"
gh release download "$tag" --repo "$repo" --pattern "$asset" --output "$stage/draft-download/$asset"
printf '%s  %s\n' "$expected_sha" "$asset" | (cd "$stage/draft-download" && sha256sum -c --strict -)
printf '%s\n' "$draft_id" > "$stage/draft-id"
