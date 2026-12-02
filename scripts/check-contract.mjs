import { findDivergingExamples, loadContracts, mostCommonContractOwner } from './lib/contract.mjs';

const contracts = loadContracts();
if (Object.keys(contracts).length < 2) {
  console.error('Found fewer than two examples with an openapi/openapi.json to compare.');
  process.exit(1);
}

const diverging = findDivergingExamples(contracts);
if (diverging.length > 0) {
  console.error(`The REST contract of ${diverging.join(', ')} differs from the one most examples share (e.g. ${mostCommonContractOwner(contracts)}).`);
  console.error('Every example exposes the same API, so the frontend works with any of them.');
  process.exit(1);
}
console.log(`All ${Object.keys(contracts).length} examples expose the same REST contract.`);
