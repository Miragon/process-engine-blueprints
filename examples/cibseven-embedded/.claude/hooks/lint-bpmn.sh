#!/usr/bin/env bash
# Claude Code adapter (PostToolUse): after an edit of an executable model, run the same lint as the
# pre-commit hook and CI (`npm run lint:bpmn` in package.json) and hand its findings back.
set -uo pipefail

edited_file=$(node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{try{process.stdout.write(JSON.parse(s).tool_input?.file_path??"")}catch{}})')

case "$edited_file" in
  */src/main/resources/bpmn/*.bpmn) ;;
  *) exit 0 ;;
esac

cd "${CLAUDE_PROJECT_DIR:-.}" || exit 1
if [ ! -x node_modules/.bin/bpmnlint ]; then
  echo "bpmnlint is not installed, the model was not linted: run npm ci in the repo root" >&2
  exit 1
fi

if ! findings=$(npm run --silent lint:bpmn 2>&1); then
  printf 'npm run lint:bpmn failed after the edit of %s:\n%s\n' "$edited_file" "$findings" >&2
  exit 2
fi
