#!/usr/bin/env bash
# Builds the committed HEAD the way F-Droid's `fdroid build` CI job does (fdroiddata
# .gitlab-ci.yml, job "fdroid build"): in F-Droid's buildserver image, freshly pulled and upgraded,
# with OpenJDK 21 as the only JDK and no toolchain auto-provisioning, fdroidserver from git, and the
# newest build entry for one ABI from metadata/com.cloudbasepredictor.yml, pointed at HEAD and at
# the version HEAD declares. `fdroid build --on-server` runs the recipe's prebuild, F-Droid's source
# scanner and the Gradle build; the check passes when it leaves the unsigned APK.
# Needs Docker. Commit a change before checking it: only HEAD is built. The container sees a bare
# copy of HEAD, the recipe and this script, nothing else of the checkout.
# Usage: fdroid-build.sh [work-dir]
#   work-dir keeps build.log and the APK; by default a temporary directory, removed on exit.
# Environment: FDROID_ABI (default arm64-v8a); FDROID_GRADLE_CACHE, the name of a Docker volume
# kept as the Gradle cache (~/.gradle/caches) between runs (default: none, a cold cache like
# F-Droid's).
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
app=com.cloudbasepredictor
image=registry.gitlab.com/fdroid/fdroidserver:buildserver-trixie
# fdroidserver is cloned and verified from this commit, then fast-forwarded to master, like
# fdroiddata's CI does (.install_fdroid_server). Bump it together with fdroiddata.
fdroidserver_commit=a35fdfddd9c66823987a410566a6101186e39c84
fdroidserver_since=2026-07-13

# Runs as root inside the buildserver image. /in (read-only) holds repo.git, a bare copy of HEAD,
# recipe.yml, HEAD's F-Droid metadata, and this script; the APK goes to /out, owned by the host user.
in_buildserver() {
  local abi="$1" commit="$2" version_name="$3" version_code="$4" owner="$5"
  local home=/home/vagrant
  local server="$home/fdroidserver"
  # shellcheck disable=SC1091 # ANDROID_HOME and PATH of the buildserver
  source /etc/profile.d/bsenv.sh
  set -x
  apt-get update
  apt-get -y dist-upgrade
  sdkmanager "platform-tools" "build-tools;31.0.0"
  git clone --quiet --shallow-since="$fdroidserver_since" https://gitlab.com/fdroid/fdroidserver.git "$server"
  git -C "$server" config transfer.fsckObjects true
  git -C "$server" checkout --quiet -B master "$fdroidserver_commit"
  git -C "$server" pull --quiet origin master --ff-only
  git -C "$server" log -1 --format='fdroidserver %H %cs'
  git -C "$home/gradlew-fdroid" pull --quiet
  apt-get install -y openjdk-21-jdk-headless
  update-alternatives --set java /usr/lib/jvm/java-21-openjdk-amd64/bin/java
  ls /usr/lib/jvm
  cat "$home/.gradle/gradle.properties"

  mkdir -p "$home/metadata" "$home/.gradle/caches"
  cp -r /in/repo.git /work-repo.git
  python3 -I - /in/recipe.yml /work-repo.git "$abi" "$commit" "$version_name" "$version_code" \
    "$home/metadata/$app.yml" <<'PY'
import sys
from ruamel.yaml import YAML

source, repo, abi, commit, version_name, version_code, target = sys.argv[1:]
yaml = YAML()
with open(source) as f:
    recipe = yaml.load(f)
prop = f"ABI_FILTERS={abi}"
build = max((b for b in recipe["Builds"] if prop in b.get("gradleprops", [])),
            key=lambda b: int(b["versionCode"]))
build["commit"] = commit
build["versionName"] = version_name
build["versionCode"] = int(version_code)
recipe["Builds"] = [build]
recipe["Repo"] = repo
recipe["CurrentVersion"] = version_name
recipe["CurrentVersionCode"] = int(version_code)
with open(target, "w") as f:
    yaml.dump(recipe, f)
PY
  cat "$home/metadata/$app.yml"
  # Only container paths; the Gradle cache volume, if any, gets its top directory.
  chown -R vagrant "$server" "$home/metadata" /work-repo.git
  chown vagrant "$home/.gradle/caches"
  local fdroid=(sudo --preserve-env --user vagrant
    env "PATH=$server:$(sudo --user vagrant -i printenv PATH)"
    env "PYTHONPATH=$server:$server/examples" env PYTHONUNBUFFERED=true env TERM=dumb
    env "HOME=$home" env "GRADLE_USER_HOME=$home/.gradle" fdroid)
  cd "$home"
  "${fdroid[@]}" fetchsrclibs "$app:$version_code" --verbose
  # `--on-server` uninstalls sudo before it builds; the container is thrown away afterwards.
  (unset CI; "${fdroid[@]}" build --verbose --test --refresh-scanner --on-server --no-tarball "$app:$version_code")
  test -s "$home/tmp/${app}_${version_code}.apk"
  install -o "${owner%:*}" -g "${owner#*:}" -m 0644 "$home/tmp/${app}_${version_code}.apk" /out/
}

if [ "${1:-}" = --in-buildserver ]; then
  shift
  in_buildserver "$@"
  exit 0
fi

if [ -n "${1:-}" ]; then
  work="$1"
  mkdir -p "$work"
else
  work="$(mktemp -d)"
  trap 'rm -rf "$work"' EXIT
fi
work="$(cd "$work" && pwd)"
abi="${FDROID_ABI:-arm64-v8a}"
declare -A offsets=([armeabi-v7a]=1 [arm64-v8a]=2 [x86]=3 [x86_64]=4)
offset="${offsets[$abi]:?unsupported FDROID_ABI: $abi}"
commit="$(git -C "$ROOT" rev-parse HEAD)"
gradle_file="$(git -C "$ROOT" show HEAD:app/build.gradle.kts)"
version_name="$(sed -n -E 's/^ *versionName = "([^"]+)".*/\1/p' <<<"$gradle_file" | head -n 1)"
base_code="$(sed -n -E 's/^ *versionCode = ([0-9]+).*/\1/p' <<<"$gradle_file" | head -n 1)"
if [ -z "$version_name" ] || [ -z "$base_code" ]; then
  echo "fdroid-build.sh: no versionName or versionCode in app/build.gradle.kts" >&2
  exit 1
fi
version_code=$((base_code * 10 + offset))

# The container's inputs: fdroidserver clones the source from Repo, a bare copy of HEAD with only
# committed objects (--update-shallow: CI checks out a shallow clone).
in="$work/in"
mkdir -p "$in" "$work/out"
git init --quiet --bare "$in/repo.git"
git -C "$in/repo.git" fetch --quiet --update-shallow --no-tags "$ROOT" "+HEAD:refs/heads/fdroid-check"
git -C "$in/repo.git" symbolic-ref HEAD refs/heads/fdroid-check
git -C "$ROOT" show "HEAD:metadata/$app.yml" > "$in/recipe.yml"
cp "${BASH_SOURCE[0]}" "$in/fdroid-build.sh"

# fdroiddata's job always pulls the image; the digest tells an image change from a repository one.
docker pull --quiet "$image" >/dev/null
digest="$(docker image inspect --format '{{index .RepoDigests 0}}' "$image")"
mounts=(-v "$in:/in:ro" -v "$work/out:/out")
if [ -n "${FDROID_GRADLE_CACHE:-}" ]; then
  # A volume for the caches only: the image's ~/.gradle/gradle.properties turns toolchain
  # auto-download off.
  mounts+=(-v "$FDROID_GRADLE_CACHE:/home/vagrant/.gradle/caches")
fi
echo "F-Droid build of $app:$version_code ($version_name, $abi) at $commit in $digest"
# Ctrl-C or a timeout stops the container too, not only the client.
container="fdroid-build-$$"
trap 'docker kill "$container" >/dev/null 2>&1; exit 130' INT TERM
docker run --rm --init --name "$container" "${mounts[@]}" "$digest" \
  bash /in/fdroid-build.sh --in-buildserver "$abi" "$commit" "$version_name" "$version_code" \
  "$(id -u):$(id -g)" 2>&1 | tee "$work/build.log"
test -s "$work/out/${app}_${version_code}.apk"
echo "F-Droid built ${app}_${version_code}.apk"
