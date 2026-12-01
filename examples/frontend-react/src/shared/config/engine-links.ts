import { z } from "zod";

const EngineLinksSchema = z.array(
  z.object({ label: z.string().min(1), href: z.string().regex(/^https?:\/\//) }),
);

export type EngineLink = z.infer<typeof EngineLinksSchema>[number];

export const parseEngineLinks = (raw: string | undefined): EngineLink[] => {
  if (!raw) return [];
  try {
    return EngineLinksSchema.parse(JSON.parse(raw));
  } catch (cause) {
    throw new Error('VITE_ENGINE_LINKS must be a JSON array of {"label": string, "href": string}', {
      cause,
    });
  }
};
