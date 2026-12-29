# Shared checks for the protected GitHub Actions release job.
set -euo pipefail
repo=MtndaleRedneck/MtndalePatches
: "${GITHUB_SHA:?}" "${GITHUB_REF_NAME:?}" "${REVIEWED_COMMIT:?}" "${GITHUB_REPOSITORY:?}"
branch=$GITHUB_REF_NAME
reviewed=$REVIEWED_COMMIT
[[ "$GITHUB_REPOSITORY" == "$repo" && "$reviewed" =~ ^[a-f0-9]{40}$ && "$GITHUB_SHA" == "$reviewed" ]]
[[ "$branch" == main || "$branch" == dev ]]
ref="refs/heads/$branch"
assert_reviewed_tip() {
    local remote
    [[ "$(git rev-parse HEAD)" == "$reviewed" ]]
    remote=$(git ls-remote --exit-code --refs origin "$ref")
    [[ "$remote" == "$reviewed"$'\t'"$ref" ]] || { echo 'The reviewed branch moved. Stop without pushing.' >&2; return 1; }
}
assert_tag_absent() {
    local remote status
    if remote=$(git ls-remote --exit-code --refs origin "refs/tags/$tag"); then
        echo 'A matching remote tag exists. Inspect the existing release state before retrying.' >&2
        return 1
    else
        status=$?
    fi
    if [[ "$status" != 2 || -n "$remote" ]]; then
        echo 'Unable to verify absence of the remote tag. No release change was attempted.' >&2
        return 1
    fi
}

assert_release_absent() {
    local permission pages
    # GitHub only lists draft releases for callers with push access. A public-only listing is not evidence.
    permission=$(gh api "repos/$repo") || { echo 'Cannot verify release access.' >&2; return 1; }
    jq -e --arg repo "$repo" '.full_name == $repo and .permissions.push == true' <<< "$permission" || {
        echo 'Unable to verify repository push access for the draft inventory.' >&2; return 1;
    }
    pages=$(gh api --paginate --slurp "repos/$repo/releases?per_page=100") || {
        echo 'Could not read the complete release inventory. No release change was attempted.' >&2; return 1;
    }
    jq -e --arg tag "$tag" 'type=="array" and length>0 and all(.[]; type=="array")
        and all(.[][]; type=="object" and (.tag_name | type)=="string")
        and all(.[][]; .tag_name!=$tag)' <<< "$pages" || {
        echo 'A matching release exists or the release inventory could not be verified.' >&2; return 1;
    }
}

release_identity() {
    version=${1:?missing version}
    if [[ "$branch" == dev ]]; then
        [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+-dev\.[1-9][0-9]*$ ]]
    else
        [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
    fi
    tag="v$version"
    asset="patches-$version.mpp"
    stage=patches/build/release-upload
    asset_url="https://github.com/$repo/releases/download/$tag/$asset"
    expected_sha=$(awk 'NR==1 {print $1}' "$stage/bundle.sha256")
    [[ "$expected_sha" =~ ^[a-f0-9]{64}$ ]]
    sha256sum -c --strict "$stage/feed.sha256"
    printf '%s  %s\n' "$expected_sha" "$asset" | (cd "$stage" && sha256sum -c --strict -)
}
