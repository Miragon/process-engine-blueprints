import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { backendsOf, repoRoot, variantsOf } from './examples.mjs';
import { engines, integrationLabel } from './readme.mjs';

export function repositorySlug() {
  const { repository } = JSON.parse(readFileSync(join(repoRoot, 'package.json'), 'utf8'));
  return repository.url.match(/github\.com\/([^/]+\/[^/.]+)/)[1];
}

const engineFamilies = { cibseven: 'engine-rest', operaton: 'engine-rest', fluxnova: 'engine-rest', zeebe: 'zeebe' };

function frontendOf(example) {
  if (!example.appPort) {
    return undefined;
  }
  return {
    appPort: example.appPort,
    engineFamily: engineFamilies[example.engine] ?? null,
    engineApi: example.engineApi ?? null,
    engineUis: example.engineUis ?? [],
  };
}

export function starterCatalog(examples) {
  return {
    repository: repositorySlug(),
    examples: backendsOf(examples).map((example) => ({
      name: example.name,
      engine: example.engine,
      engineLabel: engines[example.engine],
      integration: example.integration,
      integrationLabel: integrationLabel(example),
      topology: example.topology,
      summary: example.summary,
      variants: variantsOf(example).map(({ variant }) => variant),
      frontend: frontendOf(example),
    })),
  };
}

export function renderCatalog(catalog) {
  return `${JSON.stringify(catalog, null, 2)}\n`;
}
