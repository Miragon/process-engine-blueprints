import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { loadExamples } from './examples.mjs';

export function normalizeContract(contract) {
  return JSON.stringify(withoutIrrelevantParts(contract));
}

function withoutIrrelevantParts(node, key) {
  if (Array.isArray(node)) {
    return node.map((item) => withoutIrrelevantParts(item));
  }
  if (node === null || typeof node !== 'object') {
    return node;
  }
  return Object.fromEntries(
    Object.keys(node)
      .sort()
      .filter((childKey) => !isIrrelevant(key, childKey, node[childKey]))
      .map((childKey) => [childKey, withoutIrrelevantParts(node[childKey], childKey)]),
  );
}

function isIrrelevant(parentKey, key, value) {
  const isInfoDescription = parentKey === 'info' && key === 'description';
  const isEmptyContent = key === 'content' && value !== null && typeof value === 'object' && Object.keys(value).length === 0;
  return isInfoDescription || isEmptyContent;
}

export function findDivergingExamples(contractsByExample) {
  const entries = Object.entries(contractsByExample);
  const [, reference] = entries[0];
  const expected = normalizeContract(reference);
  return entries.filter(([, contract]) => normalizeContract(contract) !== expected).map(([name]) => name);
}

export function loadContracts() {
  return Object.fromEntries(
    loadExamples()
      .filter((example) => example.kind !== 'frontend')
      .map((example) => [example.name, JSON.parse(readFileSync(join(example.dir, 'openapi', 'openapi.json'), 'utf8'))]),
  );
}
