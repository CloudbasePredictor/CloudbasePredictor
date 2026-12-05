#!/usr/bin/env bash
# Prints the path of a CI tool, downloading the official release once and verifying its SHA-256.
# Tools are cached in build/ci-tools (ignored by git). To bump a tool, change its version and
# checksum together; docs/ci.md says where each checksum comes from.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
name="${1:?usage: pinned-tool.sh actionlint|zizmor|gitleaks|bundletool}"
case "$(uname -sm)" in
  'Linux x86_64') arch=amd64; triple=x86_64-unknown-linux-gnu ;;
  'Linux aarch64') arch=arm64; triple=aarch64-unknown-linux-gnu ;;
  *) printf 'pinned-tool.sh: unsupported platform %s\n' "$(uname -sm)" >&2; exit 1 ;;
esac
case "$name" in
  actionlint)
    version=1.7.12
    # https://github.com/rhysd/actionlint/releases/download/v1.7.12/actionlint_1.7.12_checksums.txt
    case "$arch" in
      amd64) checksum=8aca8db96f1b94770f1b0d72b6dddcb1ebb8123cb3712530b08cc387b349a3d8 ;;
      arm64) checksum=325e971b6ba9bfa504672e29be93c24981eeb1c07576d730e9f7c8805afff0c6 ;;
    esac
    url="https://github.com/rhysd/actionlint/releases/download/v$version/actionlint_${version}_linux_$arch.tar.gz"
    member=actionlint
    ;;
  zizmor)
    version=1.31.1
    # Release API assets[].digest (no checksum manifest):
    # https://api.github.com/repos/zizmorcore/zizmor/releases/tags/v1.31.1
    case "$arch" in
      amd64) checksum=d185f726bdaf92df78273217dfdd24ebcd6b0ef48cf3ce776ff5762b6e138c99 ;;
      arm64) checksum=37eebbd5762a44f262d94875431b14a6d2402991e90a685113ea97b8b41be833 ;;
    esac
    url="https://github.com/zizmorcore/zizmor/releases/download/v$version/zizmor-$triple.tar.gz"
    member=zizmor
    ;;
  gitleaks)
    version=8.30.1
    # https://github.com/gitleaks/gitleaks/releases/download/v8.30.1/gitleaks_8.30.1_checksums.txt
    case "$arch" in
      amd64) checksum=551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb; garch=x64 ;;
      arm64) checksum=e4a487ee7ccd7d3a7f7ec08657610aa3606637dab924210b3aee62570fb4b080; garch=arm64 ;;
    esac
    url="https://github.com/gitleaks/gitleaks/releases/download/v$version/gitleaks_${version}_linux_$garch.tar.gz"
    member=gitleaks
    ;;
  bundletool)
    # A Java archive, the same on every platform: run it with java -jar.
    version=1.18.3
    # Release API assets[].digest (no checksum manifest):
    # https://api.github.com/repos/google/bundletool/releases/tags/1.18.3
    checksum=a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29
    url="https://github.com/google/bundletool/releases/download/$version/bundletool-all-$version.jar"
    member=archive
    ;;
  *) printf 'pinned-tool.sh: unknown tool %s\n' "$name" >&2; exit 1 ;;
esac
tools="$ROOT/build/ci-tools"
tool="$tools/$name-$version-$arch"
if [ ! -x "$tool" ]; then
  mkdir -p "$tools"
  download="$(mktemp -d "$tools/$name.XXXXXX")"
  trap 'rm -rf -- "$download"' EXIT
  curl --fail --silent --show-error --location --proto '=https' --tlsv1.2 \
    --retry 5 --retry-all-errors --connect-timeout 20 --max-time 300 \
    "$url" --output "$download/archive"
  printf '%s  %s\n' "$checksum" "$download/archive" | sha256sum --check --status ||
    { printf 'pinned-tool.sh: checksum mismatch for %s %s\n' "$name" "$version" >&2; exit 1; }
  if [ "$member" != archive ]; then
    tar -xzf "$download/archive" -C "$download" "$member"
  fi
  install -m 0755 "$download/$member" "$download/tool"
  mv "$download/tool" "$tool"
fi
printf '%s\n' "$tool"
