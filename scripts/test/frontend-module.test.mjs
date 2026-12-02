import assert from 'node:assert/strict';
import { test } from 'node:test';
import { selectChanges } from '../changed-examples.mjs';
import { starterCatalog } from '../lib/catalog.mjs';
import { backendsOf, loadExamples } from '../lib/examples.mjs';
import { examplesTable } from '../lib/readme.mjs';
import { ciWorkflow, exampleWorkflows, reusableWorkflow } from '../lib/workflows.mjs';

const frontend = { name: 'frontend-react', kind: 'frontend', variants: {} };
const backend = { name: 'zeebe-native', engine: 'zeebe', integration: 'native', topology: 'engine cluster', summary: 's', variants: { 'kotlin-gradle': { path: 'kotlin-gradle' } } };

test('a frontend module is no backend', () => {
  assert.deepEqual(backendsOf([backend, frontend]), [backend]);
});

test('a frontend module stays out of the starter catalog and the README table', () => {
  assert.deepEqual(starterCatalog([backend, frontend]).examples.map((example) => example.name), ['zeebe-native']);
  assert.ok(!examplesTable([backend, frontend]).includes('frontend-react'));
});

test('a change inside a frontend module selects the module but no variant', () => {
  assert.deepEqual(selectChanges([backend, frontend], ['examples/frontend-react/src/app/main.tsx']), { examples: ['frontend-react'], variants: [] });
});

test('a change in the backend a frontend module tests against selects the module too', () => {
  const tested = { ...frontend, testsAgainst: 'zeebe-native' };

  assert.deepEqual(selectChanges([backend, tested], ['examples/zeebe-native/README.md']).examples, ['zeebe-native', 'frontend-react']);
});

test('the repository has a frontend module that CI runs without starter build', () => {
  const jobs = ciWorkflow(loadExamples()).jobs;

  assert.match(jobs['frontend-react--pre-merge'].if, /outputs\.examples/);
  assert.equal(jobs['frontend-react--blueprint'], undefined);
});

test('paths of the module workflow are relocated into the monorepo, dotfiles and sibling examples included', () => {
  const example = loadExamples().find(({ name }) => name === 'frontend-react');
  const preMerge = exampleWorkflows(example).find(({ kind }) => kind === 'pre-merge');

  const generated = reusableWorkflow(example, preMerge).toString();

  assert.ok(generated.includes('node-version-file: examples/frontend-react/.nvmrc'));
  assert.ok(generated.includes('working-directory: examples/cibseven-embedded/kotlin-gradle'));
});
