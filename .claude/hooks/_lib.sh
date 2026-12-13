#!/usr/bin/env bash
# Shared helpers for INNOVA Drive Claude Code hooks.
# Portable: Linux, macOS, Git Bash on Windows. Uses jq or python3 when present, otherwise a sed fallback.
# Hooks never print secret values and never modify files outside .claude/state/.

HOOK_INPUT="$(cat)"

# json_get <dotted.key> — read a string field from the hook input JSON.
json_get() {
  local key="$1"
  if command -v jq >/dev/null 2>&1; then
    printf '%s' "$HOOK_INPUT" | jq -r ".${key} // empty" 2>/dev/null
  elif command -v python3 >/dev/null 2>&1; then
    printf '%s' "$HOOK_INPUT" | python3 -c '
import json, sys
d = json.load(sys.stdin)
for k in sys.argv[1].split("."):
    d = d.get(k) if isinstance(d, dict) else None
print("" if d is None else (d if isinstance(d, str) else json.dumps(d)))' "$key" 2>/dev/null
  else
    local leaf="${key##*.}"
    printf '%s' "$HOOK_INPUT" | tr '\n' ' ' \
      | sed -n "s/.*\"${leaf}\"[[:space:]]*:[[:space:]]*\"\(\([^\"\\\\]\|\\\\.\)*\)\".*/\1/p" \
      | sed 's/\\\\/\\/g; s/\\"/"/g' | head -n 1
  fi
}

# json_escape — stdin → JSON string body (no surrounding quotes).
json_escape() {
  if command -v jq >/dev/null 2>&1; then
    jq -Rs . | sed 's/^"//; s/"$//'
  else
    sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's/\t/\\t/g' -e 's/\r//g' | awk 'BEGIN{ORS=""} NR>1{print "\\n"} {print}'
  fi
}

PROJECT_DIR="${CLAUDE_PROJECT_DIR:-$(pwd)}"

# rel_path <path> — project-relative path with forward slashes; strips .claude/worktrees/<name>/ prefixes.
rel_path() {
  local p="${1//\\//}"
  local root="${PROJECT_DIR//\\//}"
  p="${p#"$root"/}"
  # Windows drive-letter case differences (C:/ vs c:/)
  case "$p" in [A-Za-z]:/*) p="$(printf '%s' "$p" | sed "s#^[A-Za-z]:##")"; root="$(printf '%s' "$root" | sed "s#^[A-Za-z]:##")"; p="${p#"$root"/}";; esac
  p="$(printf '%s' "$p" | sed -E 's#^(.*/)?\.claude/worktrees/[^/]+/##')"
  printf '%s' "$p"
}

# pretool_decision <allow|ask|deny> <reason>
pretool_decision() {
  local reason
  reason="$(printf '%s' "$2" | json_escape)"
  printf '{"hookSpecificOutput":{"hookEventName":"PreToolUse","permissionDecision":"%s","permissionDecisionReason":"%s"}}\n' "$1" "$reason"
  exit 0
}
