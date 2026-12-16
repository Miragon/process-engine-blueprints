// Turns the jobs of a nightly run (GitHub REST API: name, conclusion, html_url) into a Markdown summary: the failed
// jobs first, each with a link to its log, then one row per checked example and one column per kind of check.

const checks = [
  { column: 'PIT', pattern: /PIT/ },
  { column: 'Bruno', pattern: /Bruno/ },
  { column: 'Starter', pattern: /Starter builds/ },
  { column: 'Starter + frontend', pattern: /Starter with the frontend/ },
  { column: 'Frontend e2e', pattern: /Playwright against/ },
];
const otherColumn = 'Other';
const icons = { success: '✅', failure: '❌', timed_out: '❌', startup_failure: '❌', cancelled: '⏹️' };
const failed = new Set(['failure', 'timed_out', 'startup_failure', 'cancelled']);
const playwrightAgainst = /Playwright against (\S+)/;

function classify(job) {
  const [workflowName] = job.name.split(' / ');
  return {
    ...job,
    example: job.name.match(playwrightAgainst)?.[1] ?? (workflowName.includes(' · ') ? workflowName.split(' · ')[0] : undefined),
    column: checks.find(({ pattern }) => pattern.test(job.name))?.column ?? otherColumn,
    variantOrder: /Java\/Maven|java-maven/.test(job.name) ? 1 : 0,
  };
}

function failedJobs(jobs) {
  if (jobs.every((job) => !failed.has(job.conclusion))) return [];
  return [
    '| Example | Failed job | |',
    '|---|---|---|',
    ...jobs.filter((job) => failed.has(job.conclusion)).map((job) => `| ${job.example ?? '–'} | ${job.name} | [log](${job.html_url}) |`),
    '',
  ];
}

function overview(allJobs) {
  const jobs = allJobs.filter((job) => job.example);
  const columns = [...checks.map(({ column }) => column), otherColumn].filter((column) => jobs.some((job) => job.column === column));
  const examples = [...new Set(jobs.map((job) => job.example))].sort();
  const cell = (example, column) =>
    jobs
      .filter((job) => job.example === example && job.column === column)
      .sort((left, right) => left.variantOrder - right.variantOrder)
      .map((job) => icons[job.conclusion])
      .join(' ') || '–';
  return [
    '<details><summary>All checked examples</summary>',
    '',
    `| Example | ${columns.join(' | ')} |`,
    `|---|${columns.map(() => '---|').join('')}`,
    ...examples.map((example) => `| ${example} | ${columns.map((column) => cell(example, column)).join(' | ')} |`),
    '',
    'Two marks in a cell: Kotlin/Gradle, then Java/Maven.',
    '',
    '</details>',
  ];
}

export function nightlyReport(jobs, runNumber) {
  const finished = jobs.filter((job) => icons[job.conclusion]).map(classify);
  const failures = finished.filter((job) => failed.has(job.conclusion)).length;
  const headline = failures === 0 ? `all ${finished.length} jobs passed` : `${failures} of ${finished.length} jobs failed`;
  return [`## Nightly #${runNumber}: ${headline}`, '', ...failedJobs(finished), ...overview(finished), ''].join('\n');
}
