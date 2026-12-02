import assert from 'node:assert/strict';
import { test } from 'node:test';
import { appPortMismatch, composeHostPorts, portClashes, serverPortOf } from '../lib/ports.mjs';

test('reads the host side of every port mapping of a compose file', () => {
  const compose = ['services:', '  db:', '    ports:', '      - "5441:5432"', '      - 9209:9200', '      - "127.0.0.1:5451:5432"', '      - "${PORT:-8111}:8080"', '      - "8305:8080"   # the bridge', '    expose:', '      - "8787"'].join('\n');

  assert.deepEqual(composeHostPorts(compose), [5441, 9209, 5451, 8111, 8305]);
});

test('reads server.port of an application.yaml', () => {
  assert.equal(serverPortOf('server:\n  port: 8101\n\nspring:\n  x: 1\n'), 8101);
  assert.equal(serverPortOf('spring:\n  server:\n    port: 1\n'), undefined);
});

test('names every port two examples bind', () => {
  const clashes = portClashes({ a: new Set([8101, 5441]), b: new Set([8102, 5441]), c: new Set([8101]) });

  assert.deepEqual(clashes, ['host port 8101 is bound by a and c', 'host port 5441 is bound by a and b']);
});

test('flags an appPort that no service listens on', () => {
  assert.match(appPortMismatch({ name: 'a', appPort: 8101 }, new Set([8102])), /a: appPort 8101/);
  assert.equal(appPortMismatch({ name: 'a', appPort: 8101 }, new Set([8101])), undefined);
  assert.equal(appPortMismatch({ name: 'f' }, new Set()), undefined);
});
