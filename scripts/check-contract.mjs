import { findDivergingExamples, loadContracts } from './lib/contract.mjs';

const contracts = loadContracts();
const [reference] = Object.keys(contracts);
const diverging = findDivergingExamples(contracts);

if (diverging.length > 0) {
  console.error(`The REST contract of ${diverging.join(', ')} differs from the one of ${reference}.`);
  console.error('Every example exposes the same API, so the frontend works with any of them.');
  process.exit(1);
}
console.log(`All ${Object.keys(contracts).length} examples expose the same REST contract.`);
