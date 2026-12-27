#!/usr/bin/env bash
# Lets the apps on an emulator use the local stand-in for Open-Meteo (open-meteo-stand-in.mjs) as
# their HTTP proxy; sourced by update-check.sh and scripts/store/capture-pictures.sh, which set work
# (a private directory) and PKG, define fail(), run adb as root and call undo_stand_in on every exit.
# The apps trust it through a CA made for the run, which root adds to what the zygote sees of the
# system's trust store. Emulators only.
# shellcheck disable=SC2154 # work and PKG come from the script that sources this file
STAND_IN_PORT=18080
DEVICE_CA=/data/local/tmp/stand-in-ca
DEVICE_STAND_IN=/data/local/tmp/open-meteo-stand-in
TRUST_STORE=/apex/com.android.conscrypt/cacerts
stand_in=""

require_emulator() {
  [ "$(adb shell getprop ro.boot.qemu | tr -d '\r')" = 1 ] || [ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] \
    || fail "this script changes the trust store and runs on an emulator only"
}

root_adb() {
  adb root >/dev/null
  adb wait-for-device
  [ "$(adb shell id -u | tr -d '\r')" = 0 ] || fail "adb root does not work on this emulator image"
}

set_proxy() { adb shell settings put global http_proxy "$1"; }

# Adds a throwaway CA to the trust store as the zygote, and so every app started from now on, sees it.
# The arguments are the openssl options for the validity.
trust_stand_in() {
  local hash
  openssl req -x509 -newkey rsa:2048 -nodes "$@" -keyout "$work/ca.key" -out "$work/ca.pem" \
    -subj "/CN=Stand-in $(date +%s)" -addext "basicConstraints=critical,CA:TRUE" 2>/dev/null
  openssl req -newkey rsa:2048 -nodes -keyout "$work/site.key" -out "$work/site.csr" \
    -subj "/CN=api.open-meteo.com" 2>/dev/null
  printf 'subjectAltName=DNS:api.open-meteo.com,DNS:cloudbasepredictor.github.io\nextendedKeyUsage=serverAuth\n' > "$work/site.ext"
  openssl x509 -req "$@" -in "$work/site.csr" -CA "$work/ca.pem" -CAkey "$work/ca.key" -CAcreateserial \
    -extfile "$work/site.ext" -out "$work/site.pem" 2>/dev/null
  hash="$(openssl x509 -in "$work/ca.pem" -noout -subject_hash_old)"
  adb shell "mkdir $DEVICE_CA && mount -t tmpfs tmpfs $DEVICE_CA && cp $TRUST_STORE/* $DEVICE_CA/"
  adb push "$work/ca.pem" "$DEVICE_CA/$hash.0" >/dev/null
  adb shell "chmod 755 $DEVICE_CA && chmod 644 $DEVICE_CA/* \
    && chcon u:object_r:system_security_cacerts_file:s0 $DEVICE_CA $DEVICE_CA/* \
    && for pid in \$(pidof zygote64 zygote); do \
      nsenter --mount=/proc/\$pid/ns/mnt -- mount --bind $DEVICE_CA $TRUST_STORE || exit 1; done"
}

# Starts the stand-in with that recording, a file or a directory, and that log.
start_stand_in() {
  local recording="$1" log="$2" deadline=$((SECONDS + 30))
  node "$(dirname "${BASH_SOURCE[0]}")/open-meteo-stand-in.mjs" "$work/site.pem" "$work/site.key" \
    "$recording" "$log" "$STAND_IN_PORT" > "$work/stand-in.txt" 2>&1 &
  stand_in=$!
  until grep -q '^ready$' "$work/stand-in.txt" 2>/dev/null; do
    if [ "$SECONDS" -ge "$deadline" ] || ! kill -0 "$stand_in" 2>/dev/null; then
      cat "$work/stand-in.txt"
      fail "the stand-in for Open-Meteo did not start"
    fi
    sleep 0.5
  done
}

# Uninstalls the app, takes the proxy, the stand-in and the CA away, and then looks: prints what is
# left, or nothing. A proxy or a CA left behind on a shared emulator must fail the run.
undo_stand_in() {
  local trusting state
  # An app that was started meanwhile keeps its own view of the mounts, so every process counts.
  trusting="trusting() { for m in /proc/[0-9]*/mounts; do if grep -q ' $TRUST_STORE tmpfs' \$m; then \
    m=\${m#/proc/}; echo \${m%/mounts}; fi; done 2>/dev/null; }"
  adb uninstall "$PKG" >/dev/null 2>&1
  # The setting ":0" is what makes the system drop the proxy; deleting the value alone does not.
  set_proxy :0 >/dev/null
  adb shell "settings delete global http_proxy; settings delete global global_http_proxy_host; \
    settings delete global global_http_proxy_port" >/dev/null
  [ -z "$stand_in" ] || kill "$stand_in" 2>/dev/null
  adb shell "$trusting; [ ! -f $DEVICE_STAND_IN/pid ] || kill \$(cat $DEVICE_STAND_IN/pid); rm -rf /data/local/tmp/open-meteo-stand-in; \
    for pid in \$(pidof zygote64 zygote) \$(trusting); do \
      nsenter --mount=/proc/\$pid/ns/mnt -- umount -l $TRUST_STORE; done; \
    umount -l $DEVICE_CA; rmdir $DEVICE_CA" >/dev/null 2>&1
  case "$(adb shell settings get global http_proxy | tr -d '\r')" in null|:0) ;; *) printf ' proxy' ;; esac
  state="$(adb shell dumpsys connectivity)" || printf ' unknown-proxy'
  ! grep -q "127\.0\.0\.1.*$STAND_IN_PORT" <<< "$state" || printf ' active-proxy'
  [ -z "$(adb shell "$trusting; trusting")" ] || printf ' CA'
}
