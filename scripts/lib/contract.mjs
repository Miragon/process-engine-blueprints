import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { loadExamples } from './examples.mjs';

export function normalizeContract(contract) {
  const withoutInfoDescription = { ...contract, info: { ...contract.info, description: undefined } };
  return JSON.stringify(sortedKeys(withoutInfoDescription, []));
}

function sortedKeys(node, path) {
  if (Array.isArray(node)) {
    return node.map((item) => sortedKeys(item, path));
  }
  if (node === null || typeof node !== 'object') {
    return node;
  }
  return Object.fromEntries(
    Object.keys(node)
      .sort()
      .filter((key) => !isEmptyResponseContent(path, key, node[key]))
      .map((key) => [key, sortedKeys(node[key], [...path, key])]),
  );
}

function isEmptyResponseContent(path, key, value) {
  const isResponseContent = path[0] === 'paths' && path.length === 5 && path[3] === 'responses' && key === 'content';
  return isResponseContent && Object.keys(value).length === 0;
}

export function mostCommonContractOwner(contractsByExample) {
  const counts = new Map();
  const ownerByContract = new Map();
  for (const [name, contract] of Object.entries(contractsByExample)) {
    const normalized = normalizeContract(contract);
    counts.set(normalized, (counts.get(normalized) ?? 0) + 1);
    if (!ownerByContract.has(normalized)) ownerByContract.set(normalized, name);
  }
  const [reference] = [...counts.entries()].sort((left, right) => right[1] - left[1])[0];
  return ownerByContract.get(reference);
}

export function findDivergingExamples(contractsByExample) {
  const expected = normalizeContract(contractsByExample[mostCommonContractOwner(contractsByExample)]);
  return Object.entries(contractsByExample)
    .filter(([, contract]) => normalizeContract(contract) !== expected)
    .map(([name]) => name);
}

export function isContractPath(path) {
  return /^examples\/[^/]+\/openapi\/openapi\.json$/.test(path);
}

// A Conventional Commits title with the breaking marker, e.g. `feat!: …` or `refactor(api)!: …`.
export function acknowledgesBreakingChange(pullRequestTitle) {
  return /^[a-z]+(\([^)]*\))?!:/i.test(pullRequestTitle.trim());
}

export function loadContracts() {
  return Object.fromEntries(
    loadExamples().map((example) => [example.name, JSON.parse(readFileSync(join(example.dir, 'openapi', 'openapi.json'), 'utf8'))]),
  );
}
