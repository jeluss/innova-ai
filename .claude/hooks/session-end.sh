#!/usr/bin/env bash
# Stop / SubagentStop: once per change-set, remind which module tests to run and that PROGRESS.md
# must be updated. Never blocks twice for the same working tree (fingerprint in .claude/state/).
# Opt-in: INNOVA_HOOK_AUTOTEST=1 runs the affected modules' unit tests instead of only reminding.
set -u
. "$(dirname "$0")/_lib.sh"

[ "$(json_get stop_hook_active)" = "true" ] && exit 0
work_dir="$(json_get cwd)"; [ -z "$work_dir" ] && work_dir="$PROJECT_DIR"
cd "$work_dir" 2>/dev/null || exit 0
work_dir="$(git rev-parse --show-toplevel 2>/dev/null || pwd)"; cd "$work_dir" || exit 0
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || exit 0

changed="$(git status --porcelain --untracked-files=all 2>/dev/null | sed -E 's/^.{3}//; s/.* -> //' | grep -vE '^\.claude/(state|worktrees)/')"
[ -z "$changed" ] && exit 0

state_dir="$work_dir/.claude/state"
mkdir -p "$state_dir" 2>/dev/null || exit 0
fp="$( { git diff HEAD 2>/dev/null; printf '%s\n' "$changed"; } | cksum | cut -d' ' -f1)"
[ "$(cat "$state_dir/last-reminder" 2>/dev/null)" = "$fp" ] && exit 0
printf '%s' "$fp" > "$state_dir/last-reminder"

# Map changed source files to Gradle modules (nearest dir with build.gradle.kts, excluding root/build-logic).
modules=""
code_changed=0
while IFS= read -r f; do
  case "$f" in *.kt|*.kts|*.xml|*.json|*.pro) ;; *) continue ;; esac
  case "$f" in build-logic/*|gradle/*|settings.gradle.kts|build.gradle.kts) modules="ALL"; code_changed=1; continue ;; esac
  d="$(dirname "$f")"
  while [ "$d" != "." ] && [ "$d" != "/" ]; do
    if [ -f "$d/build.gradle.kts" ]; then
      m=":$(printf '%s' "$d" | tr '/' ':')"
      case " $modules " in *" $m "*) ;; *) [ "$modules" != "ALL" ] && modules="$modules $m" ;; esac
      code_changed=1
      break
    fi
    d="$(dirname "$d")"
  done
done <<EOF
$changed
EOF

if [ "$modules" = "ALL" ]; then
  test_cmd="./gradlew testDebugUnitTest :app:assembleDebug --max-workers=2"
elif [ -n "$modules" ]; then
  test_cmd="./gradlew$(for m in $modules; do printf ' %s:testDebugUnitTest' "$m"; done) --max-workers=2"
else
  test_cmd=""
fi

progress_touched=0
printf '%s\n' "$changed" | grep -qx 'PROGRESS.md' && progress_touched=1

msg=""
if [ -n "$test_cmd" ]; then
  if [ "${INNOVA_HOOK_AUTOTEST:-0}" = "1" ] && [ "$modules" != "ALL" ]; then
    run() { if command -v timeout >/dev/null 2>&1; then timeout 900 sh -c "$1"; else sh -c "$1"; fi; }
    if out="$(run "$test_cmd" 2>&1)"; then
      msg="Affected module tests PASSED ($test_cmd)."
    else
      msg="Affected module tests FAILED ($test_cmd). Last lines:
$(printf '%s' "$out" | tail -n 25)"
    fi
  else
    msg="Changed modules:${modules}. If not already run since your last edit: $test_cmd"
  fi
fi
if [ $code_changed = 1 ] && [ $progress_touched = 0 ]; then
  msg="${msg:+$msg
}PROGRESS.md is not updated yet — record status (✅ verified by build/tests · 🟡 not verified on real car) or say why not."
fi
[ -z "$msg" ] && exit 0

reason="$(printf 'INNOVA end-of-task check (shown once per change-set):\n%s\nReport test results honestly; never claim DHU/emulator results as real-car results.' "$msg" | json_escape)"
printf '{"decision":"block","reason":"%s"}\n' "$reason"
exit 0
