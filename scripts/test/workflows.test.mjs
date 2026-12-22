import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { parse } from 'yaml';
import { ciWorkflow, exampleWorkflows, nightlyWorkflow, renderWorkflow, reusableWorkflow } from '../lib/workflows.mjs';

const source = `name: Pre-Merge Checks · Java/Maven

on:
  pull_request:
    branches: [ main ]

concurrency:
  group: \${{ github.workflow }}
  cancel-in-progress: true

jobs:
  backend:
    runs-on: ubuntu-latest
    steps:
      - run: ./mvnw verify
  mutation:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout code
        uses: actions/checkout@abc # v7.0.1
      - uses: actions/setup-node@def # v7.1.0
        with:
          cache-dependency-path: package-lock.json
      - working-directory: java-maven
        run: ./mvnw verify
      - run: git diff --name-only base HEAD -- java-maven/src
      - run: ./mvnw spring-boot:run > "$GITHUB_WORKSPACE/app.log" 2>&1 &
      - uses: actions/upload-artifact@ghi # v7
        with:
          name: pitest-report
          path: java-maven/target/pit-reports
`;

function exampleWith(file, content, variants = { 'kotlin-gradle': {}, 'java-maven': {} }) {
  const dir = mkdtempSync(join(tmpdir(), 'example-'));
  mkdirSync(join(dir, '.github/workflows'), { recursive: true });
  writeFileSync(join(dir, '.github/workflows', file), content);
  return { name: 'demo-embedded', dir, variants };
}

test('turns an example workflow into a reusable one rooted in the example', () => {
  const example = exampleWith('pre-merge-java-maven.yml', source);
  const [workflow] = exampleWorkflows(example);
  const rendered = renderWorkflow('# generated', reusableWorkflow(example, workflow));
  const generated = parse(rendered);
  const steps = generated.jobs.mutation.steps;

  assert.equal(workflow.generatedFile, 'demo-embedded.pre-merge-java-maven.yml');
  assert.deepEqual(generated.on, { workflow_call: {} });
  assert.equal(generated.concurrency, undefined);
  assert.equal(generated.defaults.run['working-directory'], 'examples/demo-embedded');
  assert.equal(steps[1].with['cache-dependency-path'], 'examples/demo-embedded/package-lock.json');
  assert.equal(steps[2]['working-directory'], 'examples/demo-embedded/java-maven');
  assert.equal(steps[3].run, 'git diff --relative --name-only base HEAD -- java-maven/src');
  assert.equal(steps[4].run, './mvnw spring-boot:run > "$GITHUB_WORKSPACE/examples/demo-embedded/app.log" 2>&1 &');
  assert.equal(steps[5].with.name, 'demo-embedded-pitest-report');
  assert.equal(steps[5].with.path, 'examples/demo-embedded/java-maven/target/pit-reports');
  assert.match(rendered, /uses: actions\/checkout@abc # v7\.0\.1/);
});

const nightlyCallingMutation = `name: Nightly Checks · Java/Maven

on:
  schedule:
    - cron: '0 3 * * *'

jobs:
  mutation:
    name: Domain mutation testing
    uses: ./.github/workflows/mutation-java-maven.yml
    with:
      target-classes: ''
`;

const calledMutation = `name: Domain Mutation Testing · Java/Maven

on:
  workflow_call:
    inputs:
      target-classes:
        type: string
        default: ''

jobs:
  pit:
    runs-on: ubuntu-latest
    steps:
      - working-directory: java-maven
        run: ./mvnw pitest:mutationCoverage
`;

test('points a call of a local reusable workflow at its generated root copy', () => {
  const example = exampleWith('nightly-java-maven.yml', nightlyCallingMutation);
  writeFileSync(join(example.dir, '.github/workflows', 'mutation-java-maven.yml'), calledMutation);
  const [nightly] = exampleWorkflows(example);
  const generated = parse(renderWorkflow('# generated', reusableWorkflow(example, nightly)));

  assert.equal(generated.jobs.mutation.uses, './.github/workflows/demo-embedded.mutation-java-maven.yml');
  assert.deepEqual(generated.jobs.mutation.with, { 'target-classes': '' });
});

test('generates a locally called workflow with its own inputs and never calls it from the root', () => {
  const example = exampleWith('nightly-java-maven.yml', nightlyCallingMutation);
  writeFileSync(join(example.dir, '.github/workflows', 'mutation-java-maven.yml'), calledMutation);
  writeFileSync(join(example.dir, '.github/workflows', 'unrelated.yml'), calledMutation);
  const workflows = exampleWorkflows(example);
  const called = workflows.find((workflow) => workflow.file === 'mutation-java-maven.yml');
  const generated = parse(renderWorkflow('# generated', reusableWorkflow(example, called)));

  assert.deepEqual(workflows.map((workflow) => workflow.file), ['nightly-java-maven.yml', 'mutation-java-maven.yml']);
  assert.equal(called.generatedFile, 'demo-embedded.mutation-java-maven.yml');
  assert.deepEqual(generated.on.workflow_call.inputs['target-classes'], { type: 'string', default: '' });
  assert.equal(generated.jobs.pit.steps[0]['working-directory'], 'examples/demo-embedded/java-maven');
  assert.deepEqual(Object.keys(nightlyWorkflow([example]).jobs), ['changes', 'demo-embedded--nightly-java-maven', 'demo-embedded--blueprint', 'report']);
});

test('gives the mutation tests a Gradle cache per example and lets the other jobs read the starter build cache', () => {
  const setupGradle = '      - uses: gradle/actions/setup-gradle@abc # v6\n';
  const gradleMutation = calledMutation.replace('    steps:\n', `    steps:\n${setupGradle}`);
  const callingMutation = `${nightlyCallingMutation.replaceAll('java-maven', 'kotlin-gradle')}  bruno:\n    steps:\n${setupGradle}`;
  const example = exampleWith('nightly-kotlin-gradle.yml', callingMutation);
  writeFileSync(join(example.dir, '.github/workflows', 'mutation-kotlin-gradle.yml'), gradleMutation);
  const [nightly, mutation] = exampleWorkflows(example).map((workflow) => parse(renderWorkflow('# generated', reusableWorkflow(example, workflow))));
  const [bruno] = nightly.jobs.bruno.steps;
  const [pit, pitest] = mutation.jobs.pit.steps;

  assert.deepEqual(bruno.env, { GRADLE_BUILD_ACTION_CACHE_KEY_JOB: 'starter-demo-embedded' });
  assert.equal(bruno.with['cache-read-only'], true);
  assert.deepEqual(pit.env, { GRADLE_BUILD_ACTION_CACHE_KEY_JOB: 'pit-demo-embedded' });
  assert.equal(pit.with['cache-read-only'], undefined);
  assert.equal(pit.with['gradle-home-cache-excludes'], 'caches/*/transforms');
  assert.equal(pitest.env, undefined);
});

test('lets the Maven jobs only read the cache of the starter build of their example', () => {
  const mavenSetup = "      - uses: actions/setup-java@abc # v6\n        with:\n          java-version: '21'\n          cache: maven\n";
  const example = exampleWith('nightly-java-maven.yml', `${nightlyCallingMutation}  bruno:\n    steps:\n${mavenSetup}`);
  writeFileSync(join(example.dir, '.github/workflows', 'mutation-java-maven.yml'), calledMutation.replace('    steps:\n', `    steps:\n${mavenSetup}`));
  const [nightly, mutation] = exampleWorkflows(example).map((workflow) => parse(renderWorkflow('# generated', reusableWorkflow(example, workflow))));
  const starterSetup = parse(readFileSync(new URL('../../.github/workflows/_blueprint.yml', import.meta.url), 'utf8')).jobs.starter.steps.find((step) =>
    step.uses?.startsWith('actions/setup-java@'),
  );

  for (const step of [nightly.jobs.bruno.steps[0], mutation.jobs.pit.steps[0]]) {
    assert.equal(step.with['cache-read-only'], true);
    assert.equal(step.with['cache-path'], starterSetup.with['cache-path']);
    assert.equal(step.with['cache-dependency-path'], starterSetup.with['cache-dependency-path'].replaceAll('${{ inputs.example }}', 'demo-embedded'));
  }
});

test('leaves the backend job of a pre-merge workflow to the starter build', () => {
  const example = exampleWith('pre-merge-java-maven.yml', source);
  const [workflow] = exampleWorkflows(example);
  assert.equal(parse(renderWorkflow('# generated', reusableWorkflow(example, workflow))).jobs.backend, undefined);
});

test('keeps the backend job of a nightly workflow', () => {
  const example = exampleWith('nightly-java-maven.yml', source);
  const [workflow] = exampleWorkflows(example);
  assert.ok(parse(renderWorkflow('# generated', reusableWorkflow(example, workflow))).jobs.backend);
});

test('gates a pre-merge workflow on its variant and the blueprint checks on the example', () => {
  const { jobs } = ciWorkflow([exampleWith('pre-merge-java-maven.yml', source)]);
  assert.equal(jobs['demo-embedded--pre-merge-java-maven'].if, "contains(fromJSON(needs.changes.outputs.variants), 'demo-embedded/java-maven')");
  assert.equal(jobs['demo-embedded--blueprint'].if, "contains(fromJSON(needs.changes.outputs.examples), 'demo-embedded')");
});

test('the CI gate fails on a new dependency with a known vulnerability', () => {
  const { jobs } = ciWorkflow([]);
  assert.match(jobs['dependency-review'].steps.at(-1).uses, /^actions\/dependency-review-action@[0-9a-f]{40}$/);
  assert.ok(jobs['ci-gate'].needs.includes('dependency-review'));
});

test('gates a workflow without a variant in its name on the first variant', () => {
  const { jobs } = ciWorkflow([exampleWith('pre-merge.yml', source, { 'java-maven': {} })]);
  assert.equal(jobs['demo-embedded--pre-merge'].if, "contains(fromJSON(needs.changes.outputs.variants), 'demo-embedded/java-maven')");
});

test('the nightly run builds the starters of the selected examples', () => {
  const { jobs } = nightlyWorkflow([exampleWith('nightly-java-maven.yml', source)]);
  assert.equal(jobs['demo-embedded--blueprint'].uses, './.github/workflows/_blueprint.yml');
  assert.equal(jobs['demo-embedded--blueprint'].if, "contains(fromJSON(needs.changes.outputs.examples), 'demo-embedded')");
});

test('hands the variants and the frontend flag of blueprint.yaml to the blueprint checks', () => {
  const example = { ...exampleWith('nightly-java-maven.yml', source), appPort: 8101 };
  assert.deepEqual(nightlyWorkflow([example]).jobs['demo-embedded--blueprint'].with, {
    example: 'demo-embedded',
    variants: '["kotlin-gradle","java-maven"]',
    frontend: true,
  });
  assert.equal(ciWorkflow([exampleWith('pre-merge-java-maven.yml', source)]).jobs['demo-embedded--blueprint'].with.frontend, false);
});

test('the nightly report runs after every job, also when one failed', () => {
  const { jobs } = nightlyWorkflow([exampleWith('nightly-java-maven.yml', source)]);
  assert.equal(jobs.report.if, 'always()');
  assert.deepEqual(jobs.report.needs, ['changes', 'demo-embedded--nightly-java-maven', 'demo-embedded--blueprint']);
  assert.match(jobs.report.steps.at(-1).run, /node scripts\/nightly-report\.mjs >> "\$GITHUB_STEP_SUMMARY"/);
});

test('writes a Gradle summary only for a failed build, unless the example says otherwise', () => {
  const gradleSteps = `name: Nightly Checks · Kotlin/Gradle
on:
  schedule:
    - cron: '0 3 * * *'
jobs:
  bruno:
    runs-on: ubuntu-latest
    steps:
      - uses: gradle/actions/setup-gradle@abc # v6
      - uses: gradle/actions/setup-gradle@abc # v6
        with:
          add-job-summary: always
`;
  const example = exampleWith('nightly-kotlin-gradle.yml', gradleSteps);
  const [workflow] = exampleWorkflows(example);
  const steps = parse(renderWorkflow('# generated', reusableWorkflow(example, workflow))).jobs.bruno.steps;
  assert.deepEqual(steps.map((step) => step.with['add-job-summary']), ['on-failure', 'always']);
});

test('the nightly selection keeps checking every example on a change to shared tooling', () => {
  const { jobs } = nightlyWorkflow([]);
  assert.match(jobs.changes.steps.at(-1).run, /--shared-tooling-selects-all/);
});

test('ignores workflows that are not pre-merge or nightly checks', () => {
  const example = exampleWith('blueprint.yml', source);
  assert.deepEqual(exampleWorkflows(example), []);
});
