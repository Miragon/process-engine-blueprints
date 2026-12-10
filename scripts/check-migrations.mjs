import { execFileSync } from 'node:child_process';
import { findEditedMigrations, isVersionedMigration, parseNameStatus } from './lib/migrations.mjs';

const [base = 'origin/main', head = 'HEAD'] = process.argv.slice(2);
const git = (...args) => execFileSync('git', args, { encoding: 'utf8' });

const changes = parseNameStatus(git('diff', '--name-status', '--find-renames', `${base}...${head}`));
const migrationsOnHead = git('ls-tree', '-r', '--name-only', head).split('\n').filter(isVersionedMigration);
const edited = findEditedMigrations(changes, migrationsOnHead);

if (edited.length > 0) {
  for (const { path, change, nextMigration } of edited) {
    console.error(`${path} was ${change}. Restore it and add a new migration ${nextMigration} next to it instead.`);
  }
  console.error('Flyway migrations are forward-only (ADR-0010): a database that applied the old one refuses to start on a checksum mismatch.');
  process.exit(1);
}
console.log(`No existing Flyway migration changed since ${base}.`);
