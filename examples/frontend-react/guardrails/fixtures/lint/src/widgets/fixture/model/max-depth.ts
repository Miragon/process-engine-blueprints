export function tooDeep(value: number): number {
  if (value > 0) {
    if (value > 1) {
      if (value > 2) {
        if (value > 3) {
          return 4;
        }
      }
    }
  }
  return 0;
}
