import js from "@eslint/js";
import tseslint from "typescript-eslint";
import globals from "globals";

/** The three FSD rules steiger doesn't cover, enforced as import restrictions. */
const PROCESSES_BAN = {
  group: ["**/processes", "**/processes/**", "@/processes", "@/processes/**"],
  message:
    "the FSD `processes` layer is banned — in this codebase 'process' means the BPMN model. use widgets/leasing-progress.",
};

const DEEP_CROSS_SLICE = {
  group: ["@/entities/*/**", "@/features/*/**", "@/widgets/*/**", "@/pages/*/**"],
  message: "import slices through their public index.ts, not a deep path.",
};

const GENERATED_CLIENT = {
  group: ["@/shared/api/generated", "@/shared/api/generated/**"],
  message:
    "only entities/*/api and features/*/api may touch the generated client; expose reads/writes through a slice's public API.",
};

export default tseslint.config(
  {
    ignores: ["dist", "coverage", "src/app/route-tree.gen.ts", "src/shared/api/generated/**"],
  },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  {
    files: ["**/*.{ts,tsx}"],
    languageOptions: {
      ecmaVersion: 2022,
      globals: { ...globals.browser },
    },
  },
  {
    // Complexity and size limits. To change a limit on purpose, change it here in its own reviewed pull request.
    // The function length counts JSX too; 100 is a start that can come down as components get split.
    files: ["**/*.{ts,tsx}"],
    rules: {
      complexity: ["error", 10],
      "max-depth": ["error", 3],
      "max-params": ["error", 3],
      "max-lines-per-function": ["error", { max: 100, skipBlankLines: true, skipComments: true }],
    },
  },
  {
    // A test may be long (arrange, act, assert); every other limit applies to it too.
    files: ["**/*.test.{ts,tsx}", "e2e/**/*.ts"],
    rules: {
      "max-lines-per-function": "off",
    },
  },
  {
    // Default: the generated client is off-limits (widgets, pages, app go through slice APIs).
    files: ["src/**/*.{ts,tsx}"],
    rules: {
      "no-restricted-imports": [
        "error",
        { patterns: [PROCESSES_BAN, DEEP_CROSS_SLICE, GENERATED_CLIENT] },
      ],
    },
  },
  {
    // entities/api, features/api and shared may import the generated client.
    files: ["src/entities/**", "src/features/**", "src/shared/**"],
    rules: {
      "no-restricted-imports": ["error", { patterns: [PROCESSES_BAN, DEEP_CROSS_SLICE] }],
    },
  },
);
