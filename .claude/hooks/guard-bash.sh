#!/usr/bin/env bash
# PreToolUse (Bash): release safety, secret exposure, destructive git.
set -u
. "$(dirname "$0")/_lib.sh"

cmd="$(json_get tool_input.command)"
[ -z "$cmd" ] && exit 0

# ---- deny: anything that would print signing secrets or env dumps into the transcript ----------
if printf '%s' "$cmd" | grep -Eq '(^|[;&|[:space:]])(printenv|env)([[:space:]]*($|[;&|]))'; then
  pretool_decision deny "INNOVA guard: dumping the environment can expose CI/signing secrets. Query a single non-secret variable instead (e.g. echo \$ANDROID_HOME)."
fi
if printf '%s' "$cmd" | grep -Eq '\$\{?INNOVA_(KEYSTORE_B64|KEYSTORE_PASSWORD|KEY_PASSWORD|KEY_ALIAS)'; then
  pretool_decision deny "INNOVA guard: command references signing secrets (INNOVA_KEYSTORE_*/INNOVA_KEY_*). Never echo, log or copy them; the build reads them itself."
fi
if printf '%s' "$cmd" | grep -Eq '(cat|type|more|less|head|tail|base64|xxd|strings|cp|scp|curl)[^;&|]*(\.jks|release-signing\.properties|\.env)([^a-zA-Z]|$)'; then
  pretool_decision deny "INNOVA guard: reading or copying signing/secret files is not allowed from an agent session."
fi

# ---- deny / ask: git history and remotes -------------------------------------------------------
if printf '%s' "$cmd" | grep -Eq 'git[[:space:]]+push[^;&|]*(--force|[[:space:]]-f([[:space:]]|$)|--force-with-lease|\+[A-Za-z])'; then
  pretool_decision deny "INNOVA guard: force-push is never done by an agent. Ask the user."
fi
if printf '%s' "$cmd" | grep -Eq 'git[[:space:]]+push([[:space:]]|$)'; then
  pretool_decision ask "INNOVA: pushing publishes work (CI builds APKs from main, ccr-*, claude/** branches). Confirm branch and remote."
fi
if printf '%s' "$cmd" | grep -Eq 'git[[:space:]]+(reset[[:space:]]+--hard|clean[[:space:]]+-[a-zA-Z]*f|checkout[[:space:]]+--[[:space:]]+\.|restore[[:space:]]+\.)|--no-verify'; then
  pretool_decision ask "INNOVA: this discards local work or skips checks. Confirm no other agent's uncommitted changes are in this tree."
fi
if printf '%s' "$cmd" | grep -Eq 'gh[[:space:]]+(pr[[:space:]]+merge|release[[:space:]]+create|repo[[:space:]]+delete|secret[[:space:]]+set)'; then
  pretool_decision ask "INNOVA: merging/releasing/secret changes on GitHub need explicit user approval."
fi

# ---- ask: release builds (run the release-audit skill first) -----------------------------------
if printf '%s' "$cmd" | grep -Eq 'gradlew(\.bat)?[^;&|]*((assemble|bundle|install|publish)[A-Za-z]*Release|:app:(bundle|publish))'; then
  pretool_decision ask "INNOVA release build requested. Before approving, the release-audit checklist should be green: tests pass, no new exported components/permissions without review, minify ON, no secrets in BuildConfig/resources, signing from env/CI only (repo debug key = not for distribution), versionCode from INNOVA_VERSION_CODE."
fi

# ---- ask: recursive deletes outside build outputs ----------------------------------------------
if printf '%s' "$cmd" | grep -Eq 'rm[[:space:]]+-[a-zA-Z]*r[a-zA-Z]*[[:space:]]'; then
  if ! printf '%s' "$cmd" | grep -Eq 'rm[[:space:]]+-[a-zA-Z]+[[:space:]]+((\./)?([A-Za-z0-9_./-]*/)?(build|\.gradle|\.kotlin|captures|screenshots/tmp)/?|/tmp/[^[:space:]]+)([[:space:]]|$)'; then
    pretool_decision ask "INNOVA: recursive delete outside build outputs. Confirm the target."
  fi
fi
exit 0
