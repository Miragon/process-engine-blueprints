import { execFileSync } from 'node:child_process';
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const skippedInTheStarter = ['.github', 'openapi', 'blueprint.yaml'];
const fileMentioningTheEngine = /from ['"]\.{1,2}\/engines/;

const [example, variant, target] = process.argv.slice(2);
const root = resolve(dirname(fileURLToPath(import.meta.url)), '..', '..');
const catalog = JSON.parse(readFileSync(join(root, 'tooling', 'create-blueprint', 'catalog.json'), 'utf8'));
const frontend = catalog.examples.find((candidate) => candidate.name === example)?.frontend;

if (!frontend) {
  console.error(`${example} has no frontend`);
  process.exit(1);
}

const moduleDir = join(root, 'examples', 'frontend-react');
const frontendDir = join(resolve(target), 'frontend');

function copyModule() {
  const tracked = execFileSync('git', ['ls-files', '-z', '--cached', '--others', '--exclude-standard', '--', '.'], { cwd: moduleDir, encoding: 'utf8' })
    .split('\0')
    .filter((path) => path && !skippedInTheStarter.includes(path.split('/')[0]));
  for (const path of tracked) {
    mkdirSync(dirname(join(frontendDir, path)), { recursive: true });
    cpSync(join(moduleDir, path), join(frontendDir, path));
  }
}

function adaptToTheStarterLayout() {
  const readme = join(frontendDir, 'README.md');
  writeFileSync(readme, readFileSync(readme, 'utf8').replaceAll('cd examples/frontend-react', 'cd frontend'));
}

function* generatedFiles(dir) {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) {
      yield* generatedFiles(path);
    } else {
      yield path;
    }
  }
}

function describeTheApiAsTheBackendDoes() {
  const descriptionOf = (file) => JSON.parse(readFileSync(file, 'utf8')).info.description;
  const copied = descriptionOf(join(moduleDir, 'openapi', 'openapi.json'));
  const backends = descriptionOf(join(resolve(target), 'openapi', 'openapi.json'));
  if (copied === backends) {
    return;
  }
  for (const file of generatedFiles(join(frontendDir, 'src', 'shared', 'api', 'generated'))) {
    writeFileSync(file, readFileSync(file, 'utf8').replaceAll(` * ${copied}\n`, ` * ${backends}\n`));
  }
}

function pointOrvalAtTheBackendContract() {
  const orval = join(frontendDir, 'orval.config.ts');
  writeFileSync(orval, readFileSync(orval, 'utf8').replaceAll('openapi/openapi.json', '../openapi/openapi.json'));
}

function writeConfiguration() {
  const links = frontend.engineUis.map(({ label, url }) => ({ label, href: url }));
  const lines = [
    `BACKEND_URL=http://localhost:${frontend.appPort}`,
    `VITE_ENGINE_LINKS='${JSON.stringify(links)}'`,
  ];
  if (frontend.engineFamily) {
    lines.push(`ENGINE_FAMILY=${frontend.engineFamily}`, `ENGINE_URL=${frontend.engineApi}`);
  }
  writeFileSync(join(frontendDir, '.env'), `${lines.join('\n')}\n`);
}

function leaveOutSpecsWithoutAnEngineFamily() {
  if (frontend.engineFamily) {
    return;
  }
  const e2e = join(frontendDir, 'e2e');
  for (const spec of readdirSync(e2e).filter((file) => file.endsWith('.spec.ts'))) {
    if (fileMentioningTheEngine.test(readFileSync(join(e2e, spec), 'utf8'))) {
      rmSync(join(e2e, spec));
    }
  }
}

const frontendPort = 8090;
const imageTag = '1.0-SNAPSHOT';

function imageBuildCommand(module) {
  return variant === 'kotlin-gradle'
    ? `./gradlew :service:${module}:bootBuildImage`
    : `./mvnw -pl service/${module} -am -DskipTests install\n./mvnw -pl service/${module} -DskipTests spring-boot:build-image-no-fork`;
}

function writeContainerStack() {
  const environment = (env) => (env ? `    environment:\n${Object.entries(env).map(([key, value]) => `      ${key}: ${JSON.stringify(value)}`).join('\n')}\n` : '');
  const backends = frontend.containers
    .map(({ module, image, env }) => `  ${module}:\n    image: ${image}:${imageTag}\n    network_mode: host\n    restart: on-failure\n${environment(env)}`)
    .join('');
  const links = JSON.stringify(JSON.stringify(frontend.engineUis.map(({ label, url }) => ({ label, href: url }))));
  const compose = `# Runs the backend and the frontend in containers next to the engine stack. Not production-hardened.
#   docker compose -f stack/docker-compose.yml -f stack/docker-compose.full.yml up -d
# The backend containers use the host network, so they reach the stack on localhost like the dev setup does.
services:
${backends}  frontend:
    build:
      context: ../frontend
      args:
        VITE_ENGINE_LINKS: ${links}
    restart: always
    environment:
      BACKEND_URL: http://host.docker.internal:${frontend.appPort}
    extra_hosts:
      - "host.docker.internal:host-gateway"
    ports:
      - "${frontendPort}:80"
`;
  writeFileSync(join(resolve(target), 'stack', 'docker-compose.full.yml'), compose);
}

function describeRunningBoth() {
  const e2e = frontend.engineFamily
    ? 'npm run e2e   # Playwright against the running backend and engine'
    : 'npm run e2e   # only the specs that need no engine access; the timer and wait helpers of Temporal are not built yet';
  const section = `
## Frontend

\`frontend/\` is the React UI for this backend. It talks to \`/api\` only; the dev server forwards it to the backend.

Start the backend as described above (it listens on port ${frontend.appPort}), then in a second terminal:

\`\`\`bash
cd frontend
npm ci
npm run dev   # UI on http://localhost:5173
\`\`\`

\`frontend/.env\` points the UI at this backend (\`BACKEND_URL\`) and lists the links to the engine's own UI in the header
(\`VITE_ENGINE_LINKS\`). Change them there when the backend runs elsewhere.

\`\`\`bash
npm run verify   # format, lint, architecture rules, types, unit tests
${e2e}
\`\`\`

### In containers

The backend images are built by Spring's buildpacks, so there is no Dockerfile to maintain:

\`\`\`bash
${frontend.containers.map(({ module }) => imageBuildCommand(module)).join('\n')}
docker compose -f stack/docker-compose.yml -f stack/docker-compose.full.yml up -d --build
\`\`\`

The UI is then on http://localhost:${frontendPort}, the backend on http://localhost:${frontend.appPort}. The compose file
starts the engine stack, the backend and the frontend (nginx, which forwards \`/api\` to the backend). The backend uses
the host network: that works as is on Linux; with Docker Desktop turn on host networking first.

**Podman:** the image build needs a Docker-compatible socket. Expose podman's, then build the images as above:

\`\`\`bash
podman system service --time=0 unix:///tmp/podman.sock &
export DOCKER_HOST=unix:///tmp/podman.sock
\`\`\`

See \`frontend/AGENTS.md\` for the architecture and \`frontend/docs/adr\` for the decisions.
`;
  const readme = join(resolve(target), 'README.md');
  const text = existsSync(readme) ? readFileSync(readme, 'utf8') : '';
  const licenseHeading = text.indexOf('\n## License');
  writeFileSync(readme, licenseHeading < 0 ? `${text}${section}` : `${text.slice(0, licenseHeading)}\n${section.trim()}\n${text.slice(licenseHeading)}`);
}

copyModule();
writeContainerStack();
adaptToTheStarterLayout();
describeTheApiAsTheBackendDoes();
pointOrvalAtTheBackendContract();
writeConfiguration();
leaveOutSpecsWithoutAnEngineFamily();
describeRunningBoth();
