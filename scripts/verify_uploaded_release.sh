#!/usr/bin/env bash
# Read-only confirmation of the newly published tag and asset without GitHub credentials.
source scripts/release_gate_lib.sh
release_identity "${1:?}"
check=$(mktemp -d)
trap 'rm -rf "$check"' EXIT
public_get() {
    curl -q --fail --silent --show-error --location --retry 2 --retry-all-errors \
        --connect-timeout 10 --max-time 40 --proto '=https' --proto-redir '=https' "$1"
}
public_get "https://api.github.com/repos/$repo/commits/$tag" > "$check/source.json"
jq -e --arg sha "$reviewed" '.sha == $sha' "$check/source.json"
public_get "https://api.github.com/repos/$repo/releases/tags/$tag" > "$check/release.json"
jq -e --arg tag "$tag" --arg asset "$asset" --arg url "$asset_url" --arg branch "$branch" \
    '.draft == false and .tag_name == $tag and .prerelease == ($branch=="dev") and ([.assets[].name] == [$asset]) and .assets[0].browser_download_url == $url' "$check/release.json"
public_get "$asset_url" > "$check/$asset"
printf '%s  %s\n' "$expected_sha" "$asset" | (cd "$check" && sha256sum -c --strict -)
