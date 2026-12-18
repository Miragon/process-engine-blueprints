# MiraVelo frontend

One React frontend for the bike-leasing process that works with the backend of every example, so every engine can
be demoed and compared through the same UI. It talks to `/api` only; which engine runs behind it does not matter.

## Quick start

Requirements: Node 26 (the version in `.nvmrc`; 24 works too) and a running backend of any example (its README tells how to start it and on which port).

```bash
cd examples/frontend-react
npm ci
BACKEND_URL=http://localhost:8101 npm run dev   # UI on http://localhost:5173
```

| Setting             | Meaning                                                                              | Default                 |
| ------------------- | ------------------------------------------------------------------------------------ | ----------------------- |
| `BACKEND_URL`       | where `/api` is forwarded                                                            | `http://localhost:8101` |
| `VITE_ENGINE_LINKS` | links to the engine's own UI in the header, JSON `[{"label": "...", "href": "..."}]` | none                    |

`.env.example` has both for CIB seven. Examples of `VITE_ENGINE_LINKS` for the others:

| Engine            | Value                                                                                                                       |
| ----------------- | --------------------------------------------------------------------------------------------------------------------------- |
| Camunda 8 (Zeebe) | `[{"label":"operate","href":"http://localhost:8209/operate"},{"label":"tasklist","href":"http://localhost:8209/tasklist"}]` |
| Temporal          | `[{"label":"temporal","href":"http://localhost:8233"}]`                                                                     |

## Commands

| What                                                  | Command                                             |
| ----------------------------------------------------- | --------------------------------------------------- |
| Format, lint, FSD rules, dead code, types, unit tests | `npm run verify`                                    |
| Build                                                 | `npm run build`                                     |
| Browser tests against a running backend               | `npm run e2e`                                       |
| Regenerate the API client from `openapi/openapi.json` | `npm run api:generate` (check: `npm run api:check`) |

## Container

```bash
docker build -t miravelo-frontend --build-arg VITE_ENGINE_LINKS='[...]' .
docker run -p 5173:80 -e BACKEND_URL=http://host.docker.internal:8101 miravelo-frontend
```

## Why does the detail page poll?

Actions return `202 Accepted` and the engine advances the case asynchronously, so the read model is a beat behind.
The detail page re-reads every two seconds while the case is not in a final state (`ACTIVE`, `REJECTED`,
`CANCELLED`). That is the lesson of the process, not a flaw to remove.

## More

[AGENTS.md](AGENTS.md) for the architecture and the rules, [docs/adr](docs/adr) for why it is shaped this way, [docs/guardrails-assessment.md](docs/guardrails-assessment.md) for how its checks were chosen.

## License

[MIT](LICENSE)
