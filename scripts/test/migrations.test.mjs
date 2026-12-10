import assert from 'node:assert/strict';
import { test } from 'node:test';
import { findEditedMigrations, parseNameStatus } from '../lib/migrations.mjs';

const migrations = 'examples/zeebe-vanillabp/kotlin-gradle/service/app/src/main/resources/db/migration';
const onHead = [`${migrations}/V1__init.sql`, `${migrations}/V2__workflow_aggregate.sql`, `${migrations}/V3__clarify_return_task.sql`];

test('parses modified, deleted, added and renamed entries', () => {
  assert.deepEqual(parseNameStatus('M\ta.sql\nD\tb.sql\nA\tc.sql\nR087\told.sql\tnew.sql\n'), [
    { status: 'M', basePath: 'a.sql', headPath: undefined },
    { status: 'D', basePath: 'b.sql', headPath: undefined },
    { status: 'A', basePath: 'c.sql', headPath: undefined },
    { status: 'R', basePath: 'old.sql', headPath: 'new.sql' },
  ]);
});

test('allows adding a new migration', () => {
  const entries = parseNameStatus(`A\t${migrations}/V4__add_column.sql`);
  assert.deepEqual(findEditedMigrations(entries, [...onHead, `${migrations}/V4__add_column.sql`]), []);
});

test('rejects an edited migration and names the next version', () => {
  const entries = parseNameStatus(`M\t${migrations}/V3__clarify_return_task.sql`);
  assert.deepEqual(findEditedMigrations(entries, onHead), [
    { path: `${migrations}/V3__clarify_return_task.sql`, change: 'modified', nextMigration: 'V4__<description>.sql' },
  ]);
});

test('rejects a deleted or renamed migration', () => {
  const entries = parseNameStatus(`D\t${migrations}/V3__clarify_return_task.sql\nR100\t${migrations}/V2__workflow_aggregate.sql\t${migrations}/V2__aggregate.sql`);
  const edited = findEditedMigrations(entries, [`${migrations}/V1__init.sql`, `${migrations}/V2__aggregate.sql`]);
  assert.deepEqual(
    edited.map(({ change, nextMigration }) => [change, nextMigration]),
    [
      ['deleted', 'V4__<description>.sql'],
      ['renamed', 'V3__<description>.sql'],
    ],
  );
});

test('ignores repeatable migrations and other SQL files', () => {
  const entries = parseNameStatus(`M\t${migrations}/R__views.sql\nM\texamples/zeebe-native/stack/init.sql`);
  assert.deepEqual(findEditedMigrations(entries, onHead), []);
});
