# Repository Guidelines

## Project Structure & Module Organization

- `frontend/src/`: Vue 3 components in `components/`, composables in `composables/`, shared TypeScript modules in `lib/`, styles in `styles/`; entry points `main.ts` and `App.vue` stay at the root. Static illustrations live in `frontend/public/explanations/`.
- `backend/src/main/java/dev/interview/`: Spring Boot modules `account`, `question`, `knowledge`, `publication`, and `shared`. Keep controllers, services, and repositories within their feature module.
- `backend/src/main/resources/`: application configuration and Flyway migrations under `db/migration/`.
- `content/` holds question banks and explanation sources; `scripts/` contains validation and development tools (retired one-off tools removed, recoverable from git history); all explanatory documents live in `docs/`; `deploy/` holds deployment scripts and config only.

## Build and Development Commands

Use Java 17, Maven 3.9+, and Node 24. Run PowerShell scripts from the repository root.

- `.\scripts\start-local.ps1`: build/start local services; open `http://127.0.0.1:5173/#/catalog`. Stop with `.\scripts\stop-local.ps1`.
- In `frontend/`, run `npm ci`, then `npm run dev` for Vite development or `npm run build` for type checking and production output.
- In `backend/`, run `mvn -B package` for the executable JAR.
- Verification runs in CI on every push/PR; the same checks can be run locally (see [testing guide](guide/testing.md)).

## Coding Style & Naming Conventions

Follow Prettier: two-space indentation, single quotes, semicolons, trailing commas, and 100-column width. Run `npm run format:check` or `npm run format` in `frontend/`. Java formatting uses the pinned `prettier-plugin-java`.

Use PascalCase for Vue components and Java classes, camelCase for functions and variables, and `useX.ts` for composables. Name new migrations `V<number>__description.sql`.

## Commit & Pull Request Guidelines

Use concise imperative subjects, optionally scoped, such as `fix(question): preserve search pagination`. Keep commits focused. PRs should explain behavior changes, link relevant issues, and include screenshots for UI changes.

## Configuration & Content Safety

Use `.env.example` for configuration; keep credentials, databases, uploads, and backups untracked. Preserve `content/Java.md` and stable source keys. For content changes, run `node scripts/validate-content.mjs` and `node scripts/validate-explanations.mjs`.
