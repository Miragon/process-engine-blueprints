import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { existsSync, mkdtempSync, readdirSync, readFileSync } from 'node:fs';
import { parseEnv } from 'node:util';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { main } from '../src/cli.mjs';

const checkout = new URL('../../../', import.meta.url).pathname;

Object.assign(process.env, {
  GIT_AUTHOR_NAME: 'Test',
  GIT_AUTHOR_EMAIL: 'test@example.com',
  GIT_COMMITTER_NAME: 'Test',
  GIT_COMMITTER_EMAIL: 'test@example.com',
});

function newProjectDirectory() {
  return join(mkdtempSync(join(tmpdir(), 'project-')), 'leasing-service');
}

test('creates a renamed single-variant project with its own repository', async () => {
  const target = newProjectDirectory();
  await main([target, '--example', 'operaton-process-engine-api', '--lang', 'java', '--package', 'com.acme.leasing', '--from-checkout', checkout, '--yes']);

  const pom = readFileSync(join(target, 'pom.xml'), 'utf8');
  assert.match(pom, /<groupId>com\.acme\.leasing<\/groupId>/);
  assert.match(pom, /<artifactId>leasing-service<\/artifactId>/);
  assert.equal(existsSync(join(target, 'service/app/src/main/java/com/acme/leasing')), true);
  assert.equal(existsSync(join(target, 'service/app/src/main/java/io')), false);
  assert.equal(existsSync(join(target, 'blueprint.yaml')), false);
  assert.equal(execFileSync('git', ['rev-list', '--count', 'HEAD'], { cwd: target, encoding: 'utf8' }).trim(), '1');
});

test('refuses a language the example does not have and leaves nothing behind', async () => {
  const target = newProjectDirectory();
  await assert.rejects(main([target, '--example', 'fullstack-cibseven-embedded', '--lang', 'java', '--from-checkout', checkout, '--yes']), /has no java-maven variant/);
  assert.equal(existsSync(target), false);
});

test('adds the frontend, configured for the example, next to the backend', async () => {
  const target = newProjectDirectory();
  await main([target, '--example', 'zeebe-native', '--lang', 'kotlin', '--frontend', '--from-checkout', checkout, '--yes']);

  const env = readFileSync(join(target, 'frontend/.env'), 'utf8');
  assert.match(env, /^BACKEND_URL=http:\/\/localhost:8081$/m);
  assert.match(env, /^ENGINE_FAMILY=zeebe$/m);
  assert.match(env, /"label":"operate"/);
  assert.match(readFileSync(join(target, 'frontend/orval.config.ts'), 'utf8'), /target: "\.\.\/openapi\/openapi\.json"/);
  assert.equal(existsSync(join(target, 'frontend/e2e/engines/zeebe.ts')), true);
  assert.equal(existsSync(join(target, 'frontend/docs/adr')), true);
  assert.equal(existsSync(join(target, 'frontend/.github')), false);
  const compose = readFileSync(join(target, 'stack/docker-compose.full.yml'), 'utf8');
  assert.match(compose, /image: miravelo\/leasing-service:1\.0-SNAPSHOT/);
  assert.match(readFileSync(join(target, 'service/app/build.gradle.kts'), "utf8"), /miravelo\/leasing-service:/);
  assert.match(compose, /BACKEND_URL: http:\/\/host\.docker\.internal:8081/);
  assert.match(readFileSync(join(target, 'README.md'), 'utf8'), /gradlew :service:app:bootBuildImage/);
  assert.match(readFileSync(join(target, 'README.md'), 'utf8'), /## Frontend/);
  assert.equal(execFileSync('git', ['status', '--porcelain'], { cwd: target, encoding: 'utf8' }).trim(), '');
});

test('exports the plain backend without a frontend unless asked', async () => {
  const target = newProjectDirectory();
  await main([target, '--example', 'zeebe-native', '--lang', 'kotlin', '--from-checkout', checkout, '--yes']);

  assert.equal(existsSync(join(target, 'frontend')), false);
  assert.doesNotMatch(readFileSync(join(target, 'README.md'), 'utf8'), /## Frontend/);
});

test('leaves out the e2e specs that need an engine API for Temporal', async () => {
  const target = newProjectDirectory();
  await main([target, '--example', 'temporal-native', '--lang', 'kotlin', '--frontend', '--from-checkout', checkout, '--yes']);

  assert.deepEqual(readdirSync(join(target, 'frontend/e2e')).filter((file) => file.endsWith('.spec.ts')), ['04-not-solvent.spec.ts']);
  assert.doesNotMatch(readFileSync(join(target, 'frontend/.env'), 'utf8'), /ENGINE_FAMILY/);
});

test('refuses a frontend for an example that has none', async () => {
  const target = newProjectDirectory();
  await assert.rejects(main([target, '--example', 'fullstack-cibseven-embedded', '--lang', 'kotlin', '--frontend', '--from-checkout', checkout, '--yes']), /has no frontend/);
  assert.equal(existsSync(target), false);
});

test('writes engine links with a hash in their URL so a dotenv parser reads them back', async () => {
  const target = newProjectDirectory();
  await main([target, '--example', 'cibseven-embedded', '--lang', 'kotlin', '--frontend', '--from-checkout', checkout, '--yes']);

  const links = JSON.parse(parseEnv(readFileSync(join(target, 'frontend/.env'), 'utf8')).VITE_ENGINE_LINKS);
  assert.equal(links[0].href, 'http://localhost:8081/webapp/#/seven/auth/start');
});
