#!/usr/bin/env bash
set -euo pipefail
version=${1:?missing version}
branch=${2:?missing branch}
if [[ ! "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-dev\.[1-9][0-9]*)?$ ]] ||
   [[ "$branch" != main && "$branch" != dev ]] ||
   [[ "$branch" == main && "$version" == *-dev.* ]] ||
   [[ "$branch" == dev && "$version" != *-dev.* ]]; then
    echo 'Release channel/version mismatch.' >&2
    exit 1
fi
[[ -n "${MORPHE_SIGNING_KEY:-}" && -s morphe-signing.pub ]] || { echo 'Missing Morphe release signing configuration.' >&2; exit 1; }
repo=MtndaleRedneck/MtndalePatches
asset="patches-$version.mpp"
bundle="patches/build/libs/$asset"
stage=patches/build/release-upload
key=$(tr -d '\r\n' < morphe-signing.pub)
[[ -n "${MORPHE_TRUSTED_PUBLIC_KEY:-}" && "$key" == "$MORPHE_TRUSTED_PUBLIC_KEY" ]] || {
    echo 'The checked-in key differs from the protected release environment trust anchor.' >&2; exit 1;
}
[[ -s "$stage/notes.md" ]] || { echo 'The audited release plan is missing notes.' >&2; exit 1; }
python3 scripts/check_release_notes.py --version "$version" --notes "$stage/notes.md"
jq -n --arg version "$version" --arg url "https://github.com/$repo/releases/download/v$version/$asset" \
   --arg key "$key" --arg created "$(date -u +%Y-%m-%dT%H:%M:%SZ)" --rawfile notes "$stage/notes.md" \
   '{created_at:$created,description:($notes|rtrimstr("\n")),download_url:$url,signature_download_url:"",public_key:$key,version:$version}' \
   > patches-bundle.json
bash ./gradlew --no-daemon "-Pversion=$version" :patches:buildAndroid :patches:generatePatchesList
# Verification is separate so Gradle cannot verify before buildAndroid finalizes the MPP.
bash ./gradlew --no-daemon "-Pversion=$version" :patches:verifyReleaseArtifact
jq -e --arg version "$version" '.version == $version' patches-list.json
python3 .github/scripts/generate_patches_readme.py "$repo" "$branch" patches-list.json README.md
python3 - "$repo" "$version" <<'TAGLINK'
import sys
from pathlib import Path
repo, version = sys.argv[1:]
p = Path('README.md')
marker = '<!-- mtndale exact release source -->'
text = p.read_text().partition(marker)[0].rstrip()
root = f'https://github.com/{repo}'
p.write_text(text + f'\n\n{marker}\nCurrent feed: [release notes]({root}/releases/tag/v{version}) and [exact corresponding source and build files]({root}/tree/v{version}). See the [tagged GPLv3]({root}/blob/v{version}/LICENSE) and [tagged attribution]({root}/blob/v{version}/docs/third-party/Fakh-NOTICE.txt).\n')
TAGLINK
cat "$stage/notes.md" CHANGELOG.md > "$stage/CHANGELOG.new"
mv "$stage/CHANGELOG.new" CHANGELOG.md
python3 scripts/audit_release_bundle.py "$bundle" "$version" "$stage/notes.md" \
   CHANGELOG.md patches-bundle.json patches-list.json README.md PATCHES.md
install -m 444 "$bundle" "$stage/$asset"
(cd "$stage" && sha256sum "$asset" > bundle.sha256)
sha256sum CHANGELOG.md README.md PATCHES.md patches-list.json patches-bundle.json "$stage/notes.md" > "$stage/feed.sha256"
