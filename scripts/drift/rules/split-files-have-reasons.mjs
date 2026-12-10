import { DriftRule } from '../drift-rule.mjs';
import { ManifestScope } from '../manifest-scope.mjs';

export class SplitFilesHaveReasons extends DriftRule {
  check(context) {
    const differs = new ManifestScope(context.manifest.differs ?? []);
    const hasReason = (path, sets) => sets.some((set) => set.split(', ').some((example) => differs.entryFor(example, path)));
    return [...context.lockedByPath]
      .filter(([path, sets]) => context.isSplit(path) && !hasReason(path, sets))
      .map(([path, sets]) => `${path} splits into ${sets.length} locked groups ${sets.map((set) => `[${set}]`).join(' ')}: `
        + 'make the copies identical, or list the file under differs in drift.yml with a reason');
  }
}
