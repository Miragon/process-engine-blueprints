// Reads the jobs of a nightly run as JSON lines on stdin (gh api … --jq '.jobs[]') and prints the Markdown report.
import { readFileSync } from 'node:fs';
import { nightlyReport } from './lib/nightly-report.mjs';

const jobs = readFileSync(0, 'utf8')
  .split('\n')
  .filter((line) => line.trim() !== '')
  .map((line) => JSON.parse(line));

process.stdout.write(nightlyReport(jobs, process.env.GITHUB_RUN_NUMBER ?? '?'));
