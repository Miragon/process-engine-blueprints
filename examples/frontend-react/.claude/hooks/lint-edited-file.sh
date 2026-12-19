#!/usr/bin/env bash
# Claude Code adapter (PostToolUse): after an edit of a TypeScript source, lint that file with the project's
# Oxlint config, the same as `npm run lint`, and hand the findings back.
set -uo pipefail

edited_file=$(node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{try{process.stdout.write(JSON.parse(s).tool_input?.file_path??"")}catch{}})')

case "$edited_file" in
  */src/shared/api/generated/* | */route-tree.gen.ts) exit 0 ;;
  *.ts | *.tsx) ;;
  *) exit 0 ;;
esac

cd "${CLAUDE_PROJECT_DIR:-.}" || exit 1
if [ ! -x node_modules/.bin/oxlint ]; then
  echo "oxlint is not installed, the file was not linted: run npm ci" >&2
  exit 1
fi

if ! findings=$(node_modules/.bin/oxlint --deny-warnings "$edited_file" 2>&1); then
  printf 'oxlint found problems in %s; fix the code, do not weaken the rule:\n%s\n' "$edited_file" "$findings" >&2
  exit 2
fi
