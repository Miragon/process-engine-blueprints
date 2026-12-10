import assert from 'node:assert/strict';
import { test } from 'node:test';
import { acknowledgesBreakingChange, findDivergingExamples, isContractPath, normalizeContract } from '../lib/contract.mjs';

const contract = (overrides = {}) => ({
  info: { title: 'MiraVelo', description: 'Endpoints', ...overrides.info },
  components: { schemas: { Dto: { properties: { id: { type: 'string' }, ...overrides.properties } } } },
});

test('ignores key order, the info description and empty response content', () => {
  const reordered = { components: contract().components, info: { description: 'Other text', title: 'MiraVelo' } };
  const withEmptyContent = { ...contract(), paths: { '/a': { get: { responses: { 404: { content: {} } } } } } };
  const withoutContent = { ...contract(), paths: { '/a': { get: { responses: { 404: {} } } } } };

  assert.equal(normalizeContract(contract()), normalizeContract(reordered));
  assert.equal(normalizeContract(withEmptyContent), normalizeContract(withoutContent));
});

test('names the examples whose contract has another field', () => {
  const diverging = findDivergingExamples({
    'cibseven-embedded': contract({ properties: { age: { type: 'integer' } } }),
    'zeebe-native': contract(),
    'temporal-native': contract({ properties: { age: { type: 'integer' } } }),
  });

  assert.deepEqual(diverging, ['zeebe-native']);
});

test('reports the odd one out even when it sorts first', () => {
  const diverging = findDivergingExamples({
    'a-example': contract(),
    'b-example': contract({ properties: { age: { type: 'integer' } } }),
    'c-example': contract({ properties: { age: { type: 'integer' } } }),
  });

  assert.deepEqual(diverging, ['a-example']);
});

test('keeps a schema property named content', () => {
  const withProperty = { ...contract(), components: { schemas: { Dto: { properties: { content: {} } } } } };

  assert.notEqual(normalizeContract(withProperty), normalizeContract(contract()));
});

test('recognizes the contract of every example and of the frontend, nothing else', () => {
  assert.ok(isContractPath('examples/zeebe-native/openapi/openapi.json'));
  assert.ok(isContractPath('examples/frontend-react/openapi/openapi.json'));
  assert.ok(!isContractPath('examples/zeebe-native/kotlin-gradle/build/openapi/openapi.json'));
  assert.ok(!isContractPath('examples/zeebe-native/openapi/openapi.yaml'));
});

test('a breaking change is acknowledged only by the breaking marker in the pull request title', () => {
  assert.ok(acknowledgesBreakingChange('feat!: drop the legacy endpoint'));
  assert.ok(acknowledgesBreakingChange('refactor(zeebe-native)!: rename a field'));
  assert.ok(!acknowledgesBreakingChange('feat: add an optional field'));
  assert.ok(!acknowledgesBreakingChange('fix(api): mention ! in the text'));
  assert.ok(!acknowledgesBreakingChange(''));
});
