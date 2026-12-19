import { first } from "./cycle-first";

export const second = (): number => (first ? 1 : 0);
