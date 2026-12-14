#!/usr/bin/env bash
# PostToolUse (Edit|Write|MultiEdit): fast, deterministic checks on ONE edited Kotlin file.
# - Never formats or rewrites files (ktlint runs in check mode only, if installed).
# - Never runs Gradle (no builds on every edit).
# Errors are fed back to Claude (decision=block); warnings are added as context.
set -u
. "$(dirname "$0")/_lib.sh"

file="$(json_get tool_input.file_path)"
case "$file" in *.kt|*.kts) ;; *) exit 0 ;; esac
[ -f "$file" ] || exit 0
rel="$(rel_path "$file")"

errors=""
warns=""
add_err()  { errors="${errors}- ${1}"$'\n'; }
add_warn() { warns="${warns}- ${1}"$'\n'; }
hits() { grep -n${2:-}E "$1" "$file" 2>/dev/null | grep -vE '^[0-9]+:[[:space:]]*(//|\*)' | head -n 5 | sed 's/^/    line /'; }

is_main=0; case "$rel" in */src/main/*) is_main=1 ;; esac
is_test=0; case "$rel" in */src/test/*|*/src/androidTest/*) is_test=1 ;; esac

if [ $is_main = 1 ]; then
  # v4 design system: Tokens.kt is the only colour source.
  case "$rel" in */Tokens.kt) ;; *)
    h="$(hits 'Color\(0x[0-9A-Fa-f]+')"; [ -n "$h" ] && add_err "Raw Color(0x…) outside Tokens.kt (use InnovaTheme colours):"$'\n'"$h" ;;
  esac
  # Secret logging.
  h="$(hits '(Log\.[vdiwe]|println|Timber\.[a-z]+)\(.*([Aa]pi_?[Kk]ey|[Tt]oken|[Ss]ecret|[Pp]assword|clientId)')"
  [ -n "$h" ] && add_err "Possible secret in log output (ARCHITECTURE.md §3 — never log keys/tokens):"$'\n'"$h"
  # :ui:car hosting contract.
  case "$rel" in ui/car/*)
    h="$(hits 'hiltViewModel[<(]')"; [ -n "$h" ] && add_err ":ui:car must not use hiltViewModel() (Presentation is not a ComponentActivity, ARCHITECTURE.md §5):"$'\n'"$h" ;;
  esac
  # Concurrency smells.
  h="$(hits '\bGlobalScope\b')";  [ -n "$h" ] && add_warn "GlobalScope — use ApplicationScope / a lifecycle scope:"$'\n'"$h"
  h="$(hits '\brunBlocking\b')"; [ -n "$h" ] && add_warn "runBlocking in production code (ANR risk on main thread):"$'\n'"$h"
  h="$(hits 'Thread\.sleep\(')";  [ -n "$h" ] && add_warn "Thread.sleep in production code:"$'\n'"$h"
  # Hard-coded UI copy (strings.xml rule).
  h="$(hits '(Text|title|contentDescription)[[:space:]]*(=|\()[[:space:]]*"[^"$]*[A-Za-zÇĞİÖŞÜçğıöşü]{3,}')"
  [ -n "$h" ] && add_warn "Hard-coded user-visible text? Turkish copy belongs in the module's res/values/strings.xml:"$'\n'"$h"
  # Fake data.
  h="$(hits '(lorem ipsum|fake_?(data|price|station|song|channel)|dummy_?(data|station|song|price)|placeholder_?price)' i)"
  [ -n "$h" ] && add_err "Looks like fabricated/placeholder data (No fake data rule):"$'\n'"$h"
  # Cleartext literals in API layers (radio/IPTV streams may be http by design).
  case "$rel" in core/network/*|data/fuel/*|data/weather/*|data/places/*|data/traffic/*|data/trip/*|data/pharmacy/*|data/earthquake/*|data/speedlimit/*|data/toll/*|data/youtube/*)
    h="$(hits '"http://' | grep -vE 'xmlns|schemas|/xml/|mrss')"; [ -n "$h" ] && add_warn "Cleartext http:// in an API layer (APIs must be HTTPS):"$'\n'"$h" ;;
  esac
fi

if [ $is_test = 1 ]; then
  h="$(hits 'Thread\.sleep\(')"; [ -n "$h" ] && add_warn "Thread.sleep in a test — use runTest/advanceTimeBy/Turbine:"$'\n'"$h"
  h="$(hits '@Ignore')";         [ -n "$h" ] && add_warn "@Ignore added — state the reason and track it in PROGRESS.md:"$'\n'"$h"
fi

# Optional ktlint (check mode only; never -F).
if command -v ktlint >/dev/null 2>&1; then
  out="$(cd "$PROJECT_DIR" && ktlint --relative "$file" 2>&1 | head -n 15)"
  [ -n "$out" ] && add_warn "ktlint:"$'\n'"$out"
fi

if [ -n "$errors" ]; then
  reason="$(printf 'INNOVA kotlin-check for %s found rule violations — fix them before continuing:\n%s%s' "$rel" "$errors" "${warns:+Warnings:
$warns}" | json_escape)"
  printf '{"decision":"block","reason":"%s"}\n' "$reason"
elif [ -n "$warns" ]; then
  ctx="$(printf 'INNOVA kotlin-check warnings for %s (verify, fix if real):\n%s' "$rel" "$warns" | json_escape)"
  printf '{"hookSpecificOutput":{"hookEventName":"PostToolUse","additionalContext":"%s"}}\n' "$ctx"
fi
exit 0
