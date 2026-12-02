import assert from 'node:assert/strict';
import { test } from 'node:test';
import { findDivergingExamples, normalizeContract } from '../lib/contract.mjs';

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
