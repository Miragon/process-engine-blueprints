import { readdirSync, readFileSync } from 'node:fs';
import { join, posix } from 'node:path';
import { isDocument, parse, parseDocument, stringify, YAMLMap } from 'yaml';
import { isFrontend } from './examples.mjs';

const exampleWorkflowPattern = /^(pre-merge|nightly)(-[a-z-]+)?\.yml$/;
const localWorkflowCall = /^\.\/\.github\/workflows\/([^/]+\.ya?ml)$/;
const workspacePathInputs = ['cache-dependency-path', 'node-version-file', 'java-version-file', 'build-root-directory'];
const actionsWithWorkspacePath = ['actions/upload-artifact', 'actions/download-artifact', 'actions/cache'];
const callerWorkflows = { 'pre-merge': 'ci', nightly: 'nightly' };
const setupGradle = 'gradle/actions/setup-gradle';
const setupJava = 'actions/setup-java';

export function exampleWorkflows(example) {
  const workflowsDir = join(example.dir, '.github', 'workflows');
  const workflow = (file, kind) => {
    const text = readFileSync(join(workflowsDir, file), 'utf8');
    return { file, kind, generatedFile: `${example.name}.${file}`, text, source: parse(text) };
  };
  const callers = readdirSync(workflowsDir)
    .filter((file) => exampleWorkflowPattern.test(file))
    .sort()
    .map((file) => workflow(file, file.match(exampleWorkflowPattern)[1]));
  const calledFiles = [...new Set(callers.flatMap((caller) => locallyCalledFiles(caller.source)))].sort();
  return [...callers, ...calledFiles.map((file) => workflow(file, 'called'))];
}

function locallyCalledFiles(source) {
  return Object.values(source.jobs ?? {})
    .map((job) => job.uses?.match(localWorkflowCall)?.[1])
    .filter(Boolean);
}

export function callerOf(workflow) {
  return callerWorkflows[workflow.kind];
}

export function reusableWorkflow(example, workflow) {
  const exampleRoot = `examples/${example.name}`;
  const doc = parseDocument(workflow.text);
  doc.set('name', `${example.name} · ${doc.get('name')}`);
  if (workflow.kind !== 'called') {
    doc.set('on', doc.createNode({ workflow_call: {} }));
  }
  doc.delete('concurrency');
  if (workflow.kind === 'pre-merge') {
    doc.deleteIn(['jobs', 'backend']);
  }
  const workingDirectory = doc.getIn(['defaults', 'run', 'working-directory']) ?? '.';
  doc.setIn(['defaults', 'run', 'working-directory'], prefixed(exampleRoot, workingDirectory));
  moveAfter(doc, 'defaults', 'on');
  for (const { key, value: job } of doc.get('jobs').items) {
    relocateJob(example, exampleRoot, job);
    if (!isFrontend(example)) {
      keyGradleCachePerExample(example, workflow.kind === 'called' ? key.value : null, job);
      readMavenCacheOfStarter(exampleRoot, job);
    }
  }
  return doc;
}

function moveAfter(doc, key, anchor) {
  const items = doc.contents.items;
  const moved = items.splice(items.findIndex((pair) => pair.key.value === key), 1)[0];
  items.splice(items.findIndex((pair) => pair.key.value === anchor) + 1, 0, moved);
}

function relocateJob(example, exampleRoot, job) {
  const calledFile = job.get('uses')?.match(localWorkflowCall)?.[1];
  if (calledFile) {
    job.set('uses', `./.github/workflows/${example.name}.${calledFile}`);
    return;
  }
  const jobWorkingDirectory = job.getIn(['defaults', 'run', 'working-directory']);
  if (jobWorkingDirectory) {
    job.setIn(['defaults', 'run', 'working-directory'], prefixed(exampleRoot, jobWorkingDirectory));
  }
  for (const step of job.get('steps').items) {
    relocateStep(example, exampleRoot, step);
  }
}

function relocateStep(example, exampleRoot, step) {
  if (step.get('working-directory')) {
    step.set('working-directory', prefixed(exampleRoot, step.get('working-directory')));
  }
  const run = step.get('run', true);
  if (run) {
    run.value = run.value.replaceAll('git diff --name-only', 'git diff --relative --name-only').replaceAll('$GITHUB_WORKSPACE/', `$GITHUB_WORKSPACE/${exampleRoot}/`);
  }
  const action = step.get('uses')?.split('@')[0];
  const inputs = step.get('with');
  if (inputs) {
    relocateInputs(example, exampleRoot, action, inputs);
  }
  if (action === setupGradle) {
    summarizeOnlyFailedGradleBuilds(step);
  }
}

// One Gradle summary per job would bury the nightly report among dozens of them; a starter on its own keeps them.
function summarizeOnlyFailedGradleBuilds(step) {
  if (!step.get('with')) {
    step.set('with', new YAMLMap());
  }
  if (!step.get('with').has('add-job-summary')) {
    step.get('with').set('add-job-summary', 'on-failure');
  }
}

// Gradle derives them locally from the cached dependencies, so leaving them out saves space and costs no download.
const gradleTransforms = 'caches/*/transforms';

// setup-gradle keys its cache by job id, which every example shares: one example would save the cache for all of them.
// A called workflow (PIT) keeps a cache of its own; every other job only reads the cache of the example's starter
// build (`starter` in _blueprint.yml), which holds its dependencies, so the cache fits into GitHub's 10 GB.
function keyGradleCachePerExample(example, ownCacheJobId, job) {
  for (const step of stepsUsing(setupGradle, job)) {
    step.setIn(['env', 'GRADLE_BUILD_ACTION_CACHE_KEY_JOB'], `${ownCacheJobId ?? 'starter'}-${example.name}`);
    if (ownCacheJobId) {
      step.get('with').set('gradle-home-cache-excludes', gradleTransforms);
    } else {
      step.get('with').set('cache-read-only', true);
    }
  }
}

// setup-java hashes the build files of every example into one key, so one example would save the cache for all of them.
// Every job only reads the cache its example's starter build saves, so these inputs match `starter` in _blueprint.yml.
function readMavenCacheOfStarter(exampleRoot, job) {
  for (const step of stepsUsing(setupJava, job).filter((step) => step.getIn(['with', 'cache']) === 'maven')) {
    const inputs = step.get('with');
    inputs.set('cache-dependency-path', `${exampleRoot}/**/pom.xml\n${exampleRoot}/**/maven-wrapper.properties\n`);
    inputs.set('cache-path', '~/.m2/repository\n~/.m2/wrapper\n');
    inputs.set('cache-read-only', true);
  }
}

function stepsUsing(action, job) {
  return (job.get('steps')?.items ?? []).filter((step) => step.get('uses')?.startsWith(`${action}@`));
}

function relocateInputs(example, exampleRoot, action, inputs) {
  const relocate = (key) => {
    const node = inputs.get(key, true);
    node.value = prefixedLines(exampleRoot, node.value);
  };
  workspacePathInputs.filter((input) => typeof inputs.get(input) === 'string').forEach(relocate);
  if (actionsWithWorkspacePath.includes(action) && typeof inputs.get('path') === 'string') {
    relocate('path');
  }
  if (action === 'actions/upload-artifact' && inputs.get('name')) {
    inputs.get('name', true).value = `${example.name}-${inputs.get('name')}`;
  }
}

function prefixedLines(root, value) {
  return value
    .split('\n')
    .map((line) => (line.trim() === '' ? line : prefixed(root, line.trim())))
    .join('\n');
}

function prefixed(root, path) {
  if (path.startsWith('/') || path.startsWith('${{') || path.startsWith('$')) {
    return path;
  }
  return posix.normalize(posix.join(root, path)).replace(/\/$/, '');
}

export function renderWorkflow(header, workflow) {
  const body = isDocument(workflow) ? workflow.toString({ lineWidth: 0 }) : withVersionComments(stringify(workflow, { lineWidth: 0, aliasDuplicateObjects: false }));
  return `${header}\n${body}`;
}

function withVersionComments(text) {
  return text.replace(/^(\s*-?\s*uses: )(\S+)$/gm, (line, prefix, action) => (actionPins[action] ? `${prefix}${action} # ${actionPins[action]}` : line));
}

function variantOf(example, workflow) {
  const variants = Object.keys(example.variants);
  return variants.find((variant) => workflow.file.includes(variant)) ?? variants[0];
}

function selectedVariantOrFrontend(example, workflow) {
  return isFrontend(example)
    ? `contains(fromJSON(needs.changes.outputs.examples), '${example.name}')`
    : `contains(fromJSON(needs.changes.outputs.variants), '${example.name}/${variantOf(example, workflow)}')`;
}

function jobId(example, workflow) {
  return `${example.name}--${workflow.file.replace(/\.yml$/, '')}`.replaceAll('.', '-');
}

const actionPins = {
  'actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1': 'v7.0.1',
  'actions/setup-node@949feb2413d6458794dcd2491c4babbbce0c15c1': 'v7.1.0',
  'actions/dependency-review-action@bbc44d14a204704ccc493733616cd1e93a0321ec': 'v5.0.1',
  'Miragon/actions/validate-agents-md@d6fa23c44e9ec42a949d73646c963928ccd88229': 'v2.1.0',
};
const checkout = { name: 'Checkout code', uses: 'actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1' };
const setupNode = {
  name: 'Set up Node',
  uses: 'actions/setup-node@949feb2413d6458794dcd2491c4babbbce0c15c1',
  with: { 'node-version-file': '.nvmrc', cache: 'npm', 'cache-dependency-path': 'package-lock.json' },
};

function blueprintChecks(example) {
  return {
    name: `${example.name} · Blueprint checks`,
    needs: 'changes',
    if: `contains(fromJSON(needs.changes.outputs.examples), '${example.name}')`,
    uses: './.github/workflows/_blueprint.yml',
    with: { example: example.name, variants: JSON.stringify(Object.keys(example.variants)), frontend: example.appPort != null },
  };
}

export function ciWorkflow(examples) {
  const exampleJobs = {};
  for (const example of examples) {
    for (const workflow of exampleWorkflows(example).filter((candidate) => callerOf(candidate) === 'ci')) {
      exampleJobs[jobId(example, workflow)] = {
        name: `${example.name} · ${workflow.source.name}`,
        needs: 'changes',
        if: selectedVariantOrFrontend(example, workflow),
        uses: `./.github/workflows/${workflow.generatedFile}`,
      };
    }
    if (isFrontend(example)) continue;
    exampleJobs[`${example.name}--blueprint`] = blueprintChecks(example);
  }
  const gatedJobs = ['changes', 'generated', 'tooling', 'dependency-review', ...Object.keys(exampleJobs)];
  return {
    name: 'CI',
    on: { pull_request: { branches: ['main'] } },
    concurrency: { group: '${{ github.workflow }}-${{ github.head_ref || github.ref }}', 'cancel-in-progress': true },
    permissions: { contents: 'read' },
    jobs: {
      changes: {
        name: 'Select the examples to check',
        'runs-on': 'ubuntu-latest',
        outputs: { examples: '${{ steps.select.outputs.examples }}', variants: '${{ steps.select.outputs.variants }}' },
        steps: [
          { ...checkout, with: { 'fetch-depth': 0 } },
          setupNode,
          { name: 'Install the maintainer tooling', run: 'npm ci' },
          {
            name: 'Select examples and variants by the changed paths',
            id: 'select',
            env: { BASE_SHA: '${{ github.event.pull_request.base.sha }}' },
            run: 'selection=$(node scripts/changed-examples.mjs "$BASE_SHA" HEAD)\necho "$selection"\necho "$selection" >> "$GITHUB_OUTPUT"',
          },
        ],
      },
      generated: {
        name: 'Generated files and cross-example drift',
        'runs-on': 'ubuntu-latest',
        steps: [
          checkout,
          { name: 'Verify the agent instructions live in AGENTS.md and are read', uses: 'Miragon/actions/validate-agents-md@d6fa23c44e9ec42a949d73646c963928ccd88229' },
          setupNode,
          { name: 'Install the maintainer tooling', run: 'npm ci' },
          { name: 'Verify the generated files are in sync with examples/*/blueprint.yaml', run: 'npm run generate:check' },
          { name: 'Verify the examples and their variants have not drifted apart (drift.yml)', run: 'npm run drift' },
          { name: 'Verify every example exposes the same REST contract', run: 'npm run contract' },
          { name: 'Verify no hard-coded owner outside the owner setting', run: 'scripts/check-owner.sh' },
        ],
      },
      tooling: {
        name: 'Tooling tests',
        'runs-on': 'ubuntu-latest',
        steps: [checkout, setupNode, { name: 'Install the maintainer tooling', run: 'npm ci' }, { name: 'Test the generator and the starter CLI', run: 'npm test' }],
      },
      'dependency-review': {
        name: 'Dependency review',
        'runs-on': 'ubuntu-latest',
        steps: [checkout, { name: 'Fail on new dependencies with known vulnerabilities', uses: 'actions/dependency-review-action@bbc44d14a204704ccc493733616cd1e93a0321ec' }],
      },
      ...exampleJobs,
      'ci-gate': {
        name: 'CI gate',
        if: 'always()',
        needs: gatedJobs,
        'runs-on': 'ubuntu-latest',
        steps: [
          {
            name: 'Fail when a needed job failed or was cancelled',
            env: { RESULTS: '${{ join(needs.*.result, \' \') }}' },
            run: 'echo "$RESULTS"\nif [[ " $RESULTS " =~ " failure " || " $RESULTS " =~ " cancelled " ]]; then exit 1; fi',
          },
        ],
      },
    },
  };
}

export function nightlyWorkflow(examples) {
  const exampleJobs = {};
  for (const example of examples) {
    for (const workflow of exampleWorkflows(example).filter((candidate) => callerOf(candidate) === 'nightly')) {
      exampleJobs[jobId(example, workflow)] = {
        name: `${example.name} · ${workflow.source.name}`,
        needs: 'changes',
        if: `contains(fromJSON(needs.changes.outputs.examples), '${example.name}')`,
        uses: `./.github/workflows/${workflow.generatedFile}`,
      };
    }
    if (isFrontend(example)) continue;
    exampleJobs[`${example.name}--blueprint`] = blueprintChecks(example);
  }
  return {
    name: 'Nightly',
    on: { schedule: [{ cron: '0 3 * * *' }], workflow_dispatch: {} },
    permissions: { contents: 'read' },
    jobs: {
      changes: {
        name: 'Select the examples to check',
        'runs-on': 'ubuntu-latest',
        outputs: { examples: '${{ steps.select.outputs.examples }}' },
        steps: [
          { ...checkout, with: { 'fetch-depth': 0 } },
          setupNode,
          { name: 'Install the maintainer tooling', run: 'npm ci' },
          {
            name: 'Every example on Sundays and on demand, otherwise the ones changed in the last day',
            id: 'select',
            run: [
              'if [[ "${{ github.event_name }}" == "workflow_dispatch" || "$(date -u +%u)" == "7" ]]; then',
              '  selection=$(node scripts/changed-examples.mjs --all)',
              'else',
              '  since=$(git rev-list -n1 --before="25 hours ago" HEAD || true)',
              '  selection=$(node scripts/changed-examples.mjs "${since:-}" HEAD --shared-tooling-selects-all)',
              'fi',
              'echo "$selection"',
              'echo "$selection" >> "$GITHUB_OUTPUT"',
            ].join('\n'),
          },
        ],
      },
      ...exampleJobs,
      report: {
        name: 'Nightly report',
        if: 'always()',
        needs: ['changes', ...Object.keys(exampleJobs)],
        'runs-on': 'ubuntu-latest',
        permissions: { actions: 'read', contents: 'read' },
        steps: [
          { ...checkout, with: { 'sparse-checkout': 'scripts' } },
          {
            name: 'Summarize the results of every job, failures first',
            env: { GH_TOKEN: '${{ github.token }}' },
            run: [
              'gh api --paginate "repos/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID/jobs?filter=latest&per_page=50" --jq \'.jobs[]\' \\',
              '  | node scripts/nightly-report.mjs >> "$GITHUB_STEP_SUMMARY"',
            ].join('\n'),
          },
        ],
      },
    },
  };
}
