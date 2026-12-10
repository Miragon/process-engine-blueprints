import { execFileSync, spawnSync } from 'node:child_process';
import { acknowledgesBreakingChange, isContractPath } from './lib/contract.mjs';

const breakingChangeFound = 1;
const [base = 'origin/main'] = process.argv.slice(2);
const pullRequestTitle = process.env.PR_TITLE ?? '';
const git = (...args) => execFileSync('git', args, { encoding: 'utf8' }).trim();

const mergeBase = git('merge-base', base, 'HEAD');
const changedContracts = git('diff', '--name-only', '--diff-filter=d', mergeBase).split('\n').filter(isContractPath);
if (changedContracts.length === 0) {
  console.log(`No REST contract changed since ${base}.`);
  process.exit(0);
}

const oasdiff = spawnSync('oasdiff', ['breaking-files', '--base', mergeBase, '--fail-on', 'ERR', '--allow-external-refs=false', ...changedContracts], {
  stdio: 'inherit',
});
if (oasdiff.error) {
  console.error(`Could not run oasdiff (${oasdiff.error.message}). Install it: https://github.com/oasdiff/oasdiff#installation`);
  process.exit(1);
}
if (oasdiff.status === breakingChangeFound && acknowledgesBreakingChange(pullRequestTitle)) {
  console.log(`Breaking change to the REST contract acknowledged by the pull request title: ${pullRequestTitle}`);
  process.exit(0);
}
if (oasdiff.status === breakingChangeFound) {
  console.error('The change breaks existing clients of the REST contract (the frontend and every starter built from this repository).');
  console.error('Make it compatible (add instead of remove or rename, keep new parameters optional), or, if the break is intended,');
  console.error('mark the pull request title as breaking (`feat!: …`, `refactor(api)!: …`) and re-run this job.');
}
process.exit(oasdiff.status);
