const versionedMigration = /(^|\/)db\/migration\/V(\d+)__[^/]+\.sql$/;

const changeByStatus = { M: 'modified', D: 'deleted', R: 'renamed', T: 'modified' };

// One entry per line of `git diff --name-status`: the status letter, the path on the base side and, for a rename or
// copy, the path on the head side.
export function parseNameStatus(output) {
  return output
    .split('\n')
    .filter(Boolean)
    .map((line) => {
      const [status, basePath, headPath] = line.split('\t');
      return { status: status[0], basePath, headPath };
    });
}

// The versioned migrations of the base that the change edits, renames or deletes. Adding one is the only allowed change.
export function findEditedMigrations(entries, migrationPathsOnHead) {
  return entries
    .filter((entry) => entry.status in changeByStatus && versionedMigration.test(entry.basePath))
    .map((entry) => ({
      path: entry.basePath,
      change: changeByStatus[entry.status],
      nextMigration: `V${highestVersionIn(directoryOf(entry.basePath), [...migrationPathsOnHead, entry.basePath]) + 1}__<description>.sql`,
    }));
}

function highestVersionIn(directory, migrationPaths) {
  return Math.max(
    0,
    ...migrationPaths.filter((path) => directoryOf(path) === directory).map((path) => Number(path.match(versionedMigration)?.[2] ?? 0)),
  );
}

function directoryOf(path) {
  return path.slice(0, path.lastIndexOf('/'));
}

export function isVersionedMigration(path) {
  return versionedMigration.test(path);
}
