#!/usr/bin/env bash
# Makes real backups with the system's backup manager of an emulator and its local test transport,
# which keeps them on the device: no account and no network. Sourced by update-check.sh, which sets
# PKG, defines fail() and calls undo_backup on every exit. The transport says to the system what kind of
# backup it makes, and so which part of the app's data_extraction_rules.xml counts:
# https://developer.android.com/identity/data/testingbackup
# shellcheck disable=SC2154 # PKG comes from the script that sources this file
LOCAL_TRANSPORT=com.android.localtransport/.LocalTransport
TRANSPORT_SETTING=backup_local_transport_parameters
backup_before=""

# One line each: on or off, the transport, its parameters, the restore at an install.
backup_state() {
  adb shell "bmgr enabled; bmgr list transports | grep '\*'; settings get secure $TRANSPORT_SETTING; \
    settings get secure backup_auto_restore" | tr -d '\r'
}

prepare_backup() {
  backup_before="$(backup_state)"
  adb shell "bmgr enable true; bmgr autorestore true; bmgr transport $LOCAL_TRANSPORT" >/dev/null
  case "$(backup_state)" in
    *"currently enabled"*"* $LOCAL_TRANSPORT"*) ;;
    *) fail "the emulator does not use the local backup transport" ;;
  esac
  drop_backup || fail "the local backup transport was not emptied"
}

# Every install restores the backup, also where a check wants an empty app. This empties the transport:
# `bmgr wipe` says that it erases the backup of one app and keeps this kind of it.
# Now and then `bmgr init` prints -1000 for a success, when it ends before it has taken over the result
# (22 of 150 calls on API 34), so an attempt without a success is repeated.
drop_backup() {
  local attempt
  for attempt in 1 2 3 4 5; do
    ! adb shell bmgr init "$LOCAL_TRANSPORT" | grep "Initialization result: 0" >/dev/null || return 0
    echo "emptying the local backup transport: attempt $attempt reported no success" >&2
  done
  return 1
}

# back_up cloud|transfer|unencrypted: replaces the backup of the app by a new one and prints what the
# system says about it, or, with status 1, what failed before that. The app must have been in use:
# Android backs up no force-stopped app.
back_up() {
  local parameters written
  case "$1" in
    cloud) parameters=is_encrypted=true ;;
    transfer) parameters=is_device_transfer=true ;;
    unencrypted) parameters=is_encrypted=false ;;
    *) echo "unknown kind of backup"; return 1 ;;
  esac
  drop_backup || { echo "the local backup transport was not emptied"; return 1; }
  adb shell settings put secure "$TRANSPORT_SETTING" "$parameters" >/dev/null \
    || { echo "the setting $parameters was not written"; return 1; }
  written="$(adb shell settings get secure "$TRANSPORT_SETTING" | tr -d '\r')" \
    || { echo "the setting was not read"; return 1; }
  [ "$written" = "$parameters" ] || { echo "the setting is not $parameters after writing it"; return 1; }
  # The transport hears of the setting a moment later.
  sleep 2
  adb shell bmgr backupnow "$PKG" | tr -d '\r' | sed -n "s/^Package $PKG with result: //p"
}

# Puts every setting back and then looks: prints what is left, or nothing.
undo_backup() {
  local transport parameters restore automatic=true
  [ -n "$backup_before" ] || return 0
  transport="$(sed -n 's/^ *\* //p' <<< "$backup_before")"
  parameters="$(sed -n 3p <<< "$backup_before")"
  restore="$(sed -n 4p <<< "$backup_before")"
  drop_backup || printf ' backup'
  [ -z "$transport" ] || adb shell bmgr transport "$transport" >/dev/null
  put_back "$TRANSPORT_SETTING" "$parameters"
  # The running service hears of it only through bmgr; without a value it restores.
  [ "$restore" != 0 ] || automatic=false
  adb shell bmgr autorestore "$automatic" >/dev/null || printf ' automatic-restore'
  put_back backup_auto_restore "$restore"
  case "$backup_before" in *"currently disabled"*) adb shell bmgr enable false >/dev/null ;; esac
  [ "$(backup_state)" = "$backup_before" ] || printf ' backup-settings'
}

put_back() {
  if [ "$2" = null ]; then
    adb shell settings delete secure "$1" >/dev/null
  else
    adb shell settings put secure "$1" "$2"
  fi
}
