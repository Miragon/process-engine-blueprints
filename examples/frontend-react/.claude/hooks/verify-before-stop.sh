#!/usr/bin/env bash
# Claude Code adapter (Stop): when Claude wants to finish with changed files in this project, run
# `npm run verify` and send it back to work if something is red. A second stop in the same turn is let
# through, so an error Claude cannot fix does not keep it in a loop.
set -uo pipefail

stop_hook_active=$(node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{try{process.stdout.write(String(JSON.parse(s).stop_hook_active??false))}catch{process.stdout.write("false")}})')
[ "$stop_hook_active" = "true" ] && exit 0

cd "${CLAUDE_PROJECT_DIR:-.}" || exit 1
[ -z "$(git status --porcelain -- . 2>/dev/null)" ] && exit 0

if ! output=$(npm run --silent verify 2>&1); then
  printf 'npm run verify failed; fix it before you finish:\n%s\n' "$(printf '%s\n' "$output" | tail -n 60)" >&2
  exit 2
fi
