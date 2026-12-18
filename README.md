# AssetHub

Asset management for company and IT assets: register, check-out with BAST signing, stock opname with offline QR scanning, depreciation.

- Requirements: [docs/Asset_Management_System_SRS.md](docs/Asset_Management_System_SRS.md)
- Code layout and module rules: [docs/Module_Layout.md](docs/Module_Layout.md)
- Running it in production (deploy, backups, restore, monitoring): [docs/runbook.md](docs/runbook.md)
- Acceptance criteria and where each is tested: [docs/acceptance.md](docs/acceptance.md)

| Folder | Contents |
|--------|----------|
| `backend/` | Spring Boot 4.2 API (Java 21, jOOQ, Flyway, Spring Modulith) |
| `frontend/` | React 19 + Vite SPA / PWA (TanStack Router and Query, Tailwind) |
| `infra/` | Docker Compose, Caddy, Keycloak realm, Postgres init, backups (`infra/backup/`), load test (`infra/loadtest/`) |

## Local development

Needs Docker, JDK 21+ and Node 24+.

```sh
# 1. Postgres, Keycloak (with dev users), object storage, Mailpit
docker compose -f infra/docker-compose.dev.yml up -d

# 2. API on http://localhost:8080 (build runs jOOQ codegen in a throwaway Postgres container)
cd backend && ./mvnw spring-boot:run

# 3. Web app on http://localhost:5173 (proxies /api and /auth)
cd frontend && npm install && npm run dev
```

Dev users, password `dev`: `admin`, `it.manager`, `ga.manager`, `finance`, `dept.head`, `employee`, `auditor`.
Keycloak admin console: http://localhost:8180/auth/admin (admin / admin). Mail: http://localhost:8025.

The dev stack uses host ports 5432, 8180, 7070, 1025 and 8025; stop anything else using them first.

## Common commands

| Task | Command |
|------|---------|
| Backend tests (incl. module boundary check) | `cd backend && ./mvnw verify` |
| Regenerate the typed API client | `cd backend && ./mvnw verify`, then `cd frontend && npm run api:generate` |
| Frontend lint / tests / build | `cd frontend && npm run lint && npm test && npm run build` |
| Browser tests (Playwright; own throwaway stack on ports 25173/28080/28180/25432, removed afterwards) | `cd frontend && npx playwright install chromium --only-shell` once, then `npm run e2e` |
| Load test with 50,000 assets (own throwaway stack, about 10 minutes) | `infra/loadtest/run.sh` |
| Production stack | [docs/runbook.md](docs/runbook.md) |
