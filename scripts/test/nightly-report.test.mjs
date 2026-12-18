import assert from 'node:assert/strict';
import { test } from 'node:test';
import { nightlyReport } from '../lib/nightly-report.mjs';

const job = (name, conclusion, html_url = `https://example.test/${encodeURIComponent(name)}`) => ({ name, conclusion, html_url });

const run = [
  job('Select the examples to check', 'success'),
  job('demo-embedded · Nightly Checks · Java/Maven / Domain mutation testing (PIT, gate 80) / PIT (gate 80)', 'success'),
  job('demo-embedded · Nightly Checks · Kotlin/Gradle / Domain mutation testing (PIT, gate 80) / PIT (gate 80)', 'failure', 'https://example.test/pit-kotlin'),
  job('demo-embedded · Nightly Checks · Kotlin/Gradle / Bruno end-to-end scenarios', 'success'),
  job('demo-embedded · Blueprint checks / Starter builds on its own (kotlin-gradle)', 'success'),
  job('frontend-react · Nightly Checks / Playwright against demo-embedded', 'success'),
  job('other-native · Nightly Checks · Kotlin/Gradle', 'skipped'),
  job('Nightly report', null),
];

test('counts only the finished jobs and leads with the failures and their logs', () => {
  const report = nightlyReport(run, 51);

  assert.match(report, /^## Nightly #51: 1 of 6 jobs failed$/m);
  assert.match(report, /\| demo-embedded \| demo-embedded · Nightly Checks · Kotlin\/Gradle \/ .* \| \[log\]\(https:\/\/example\.test\/pit-kotlin\) \|/);
  assert.ok(report.indexOf('Failed job') < report.indexOf('All checked examples'));
});

test('puts one row per checked example, Kotlin/Gradle before Java/Maven, and the e2e run under its backend', () => {
  const report = nightlyReport(run, 51);

  assert.match(report, /^\| Example \| PIT \| Bruno \| Starter \| Frontend e2e \|$/m);
  assert.match(report, /^\| demo-embedded \| ❌ ✅ \| ✅ \| ✅ \| ✅ \|$/m);
  assert.doesNotMatch(report, /other-native|Select the examples|Nightly report \|/);
});

test('says so when every job passed and lists no failures', () => {
  const report = nightlyReport([job('demo-embedded · Blueprint checks / Starter builds on its own (java-maven)', 'success')], 52);

  assert.match(report, /^## Nightly #52: all 1 jobs passed$/m);
  assert.doesNotMatch(report, /Failed job/);
});
