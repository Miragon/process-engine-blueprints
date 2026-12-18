import type { Engine } from "./engine";
import { engineRest } from "./engine-rest";
import { zeebe } from "./zeebe";

const FAMILIES: Record<string, Engine> = { "engine-rest": engineRest, zeebe };
const family = process.env.ENGINE_FAMILY ?? "engine-rest";

const selected = FAMILIES[family];
if (!selected) {
  throw new Error(
    `ENGINE_FAMILY must be one of ${Object.keys(FAMILIES).join(", ")}, not "${family}"`,
  );
}

export const engine: Engine = selected;
