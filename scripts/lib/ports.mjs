import { readdirSync, readFileSync, existsSync } from 'node:fs';
import { join } from 'node:path';

const composeHostPort = /^\s*-\s*["']?(?:[\d.]+:)?(?:\$\{\w+:-(\d+)\}|(\d+)):\d+(?:\/\w+)?["']?\s*(?:#.*)?$/;
const serverPort = /^server:\s*\n\s+port:\s*(\d+)/m;
const skippedDirectories = new Set(['node_modules', 'build', 'target', '.gradle', '.git']);

export function composeHostPorts(composeText) {
  return composeText.split('\n').flatMap((line) => {
    const match = line.match(composeHostPort);
    return match ? [Number(match[1] ?? match[2])] : [];
  });
}

export function serverPortOf(applicationYaml) {
  const match = applicationYaml.match(serverPort);
  return match ? Number(match[1]) : undefined;
}

function* applicationYamlsOf(dir) {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const path = join(dir, entry.name);
    if (entry.isDirectory() && !skippedDirectories.has(entry.name)) {
      yield* applicationYamlsOf(path);
    } else if (entry.isFile() && entry.name === 'application.yaml' && path.includes(join('src', 'main', 'resources'))) {
      yield path;
    }
  }
}

export function hostPortsOf(example) {
  const stackDir = join(example.dir, 'stack');
  const composeFiles = existsSync(stackDir) ? readdirSync(stackDir).filter((file) => /^docker-compose.*\.yml$/.test(file)) : [];
  const composePorts = composeFiles.flatMap((file) => composeHostPorts(readFileSync(join(stackDir, file), 'utf8')));
  const appPorts = [...applicationYamlsOf(example.dir)].map((file) => serverPortOf(readFileSync(file, 'utf8'))).filter(Boolean);
  return new Set([...composePorts, ...appPorts]);
}

export function portClashes(portsByExample) {
  const owners = new Map();
  for (const [example, ports] of Object.entries(portsByExample)) {
    for (const port of ports) {
      owners.set(port, [...(owners.get(port) ?? []), example]);
    }
  }
  return [...owners].filter(([, examples]) => examples.length > 1).map(([port, examples]) => `host port ${port} is bound by ${examples.join(' and ')}`);
}

export function appPortMismatch(example, ports) {
  return example.appPort && !ports.has(example.appPort) ? `${example.name}: appPort ${example.appPort} in blueprint.yaml is not the server.port of any of its services` : undefined;
}
