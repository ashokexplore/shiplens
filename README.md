# ShipLens

**See what your team shipped — straight from Git history.**

ShipLens is a local-first web app that reads the history of any Git repository and turns it into
a clear delivery showcase: every deployment (a change merged into the main branch), what it
changed, and the business value behind it. It is deterministic and rule-based — no AI, no
external services, and it never writes to your repositories.

[![CI](https://github.com/ashokexplore/shiplens/actions/workflows/ci.yaml/badge.svg)](https://github.com/ashokexplore/shiplens/actions/workflows/ci.yaml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

## Features

- **Delivery dashboard** — every merge into the main branch, told as a short story built from
  its merge description and commit messages, grouped by business theme (new capabilities,
  security, modernization, performance, quality, knowledge).
- **Effort by category** — how work split between features, fixes, refactoring, tests, docs
  and more, over the last 30 to 365 days or a custom range.
- **Hotspots** — the files and components that change most often.
- **Releases** — tagged releases are picked up automatically (`v1.2.3`, `release-2026.11`, …);
  tags are optional.
- **Any repository** — a local clone (read-only) or a GitHub / GitHub Enterprise link. Group
  several repositories under one application to see them together.
- **Editable rules** — categorization keywords live in the database and can be changed from
  the UI, then re-applied to history.
- **Private by design** — listens on `127.0.0.1` only; tokens are held in memory, never stored.

## Tech stack

| Part | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4, JGit, Flyway, PostgreSQL |
| Frontend | Angular 20, Angular Material 3 (light and dark themes) |
| Tests | JUnit 5, embedded PostgreSQL (no Docker needed), ArchUnit |

## Quick start (demo mode, no database needed)

Requires **JDK 21** and **Node.js 20+**. Demo mode runs the real application on a throw-away
embedded PostgreSQL and scans a generated sample repository.

```bash
cd frontend && npm install && npm run build && cd ..
cd backend && ./gradlew runDemo
```

Open <http://127.0.0.1:8080> and pick application **SHOP01**.

## Run against your own repositories

1. Create a PostgreSQL database (any recent version; tested with 14):

   ```bash
   createdb shiplens
   ```

2. Build the UI, then start the backend:

   ```bash
   cd frontend && npm install && npm run build && cd ..
   export SHIPLENS_DB_PASSWORD='<your database password>'
   cd backend && ./gradlew bootRun
   ```

3. Open <http://127.0.0.1:8080>, create an application, add a repository (a local folder or a
   GitHub link) and start a scan.

### Configuration

All settings come from environment variables.

| Variable | Default | Purpose |
|---|---|---|
| `SHIPLENS_DB_URL` | `jdbc:postgresql://localhost:5432/shiplens` | Database connection |
| `SHIPLENS_DB_USER` | `shiplens` | Database user |
| `SHIPLENS_DB_PASSWORD` | *(empty)* | Database password |
| `SHIPLENS_ALLOWED_ROOTS` | *(any folder)* | Comma-separated folders that may contain registered repositories |
| `SHIPLENS_GIT_HOSTS` | `github.com` | Hosts repositories may be fetched from by link (add your GitHub Enterprise host) |
| `SHIPLENS_CACHE_DIR` | `~/.shiplens/repositories` | Where fetched history is cached |
| `SHIPLENS_ALLOWED_HOSTS` | `localhost,127.0.0.1,[::1]` | Host names the app answers to |
| `SHIPLENS_SIGN_ON_WINDOW` | `true` | Whether "Sign in" opens Git Credential Manager's window |

### Private repositories

Register a repository by its link and sign in from the **Repositories** page. ShipLens uses
[Git Credential Manager](https://github.com/git-ecosystem/git-credential-manager) when it is
installed (it reuses an existing Git sign-in), or accepts a read-only access token — for GitHub,
a fine-grained token with *Contents: read-only*. The token is kept in memory only: never written
to the database, a file, a log or an API response.

> Behind a TLS-inspecting proxy on Windows, start the JVM with
> `-Djavax.net.ssl.trustStoreType=Windows-ROOT` so it trusts the Windows certificate store.

## Docker

```bash
docker build -t shiplens .
docker run -p 8080:8080 \
  -e SHIPLENS_DB_URL=jdbc:postgresql://host.docker.internal:5432/shiplens \
  -e SHIPLENS_DB_USER=shiplens -e SHIPLENS_DB_PASSWORD=secret \
  -e SHIPLENS_ALLOWED_HOSTS=localhost \
  shiplens
```

The container uses the `prod` profile (binds `0.0.0.0`, secure cookies, token sign-in only).
ShipLens has no login of its own — put it behind an authenticating reverse proxy before exposing
it to other people.

## Development

```bash
# Backend tests (start their own embedded PostgreSQL)
cd backend && ./gradlew test

# UI dev server on :4200, proxying /api to the backend on :8080
cd frontend && npm start
```

### Project layout

```
backend/    Spring Boot application, one package per bounded context:
            portfolio (applications & repositories), scanning (JGit), analytics
            (categorization, effort, hotspots), intelligence (delivery showcase), shared
frontend/   Angular UI: Applications, Dashboard, Repositories, Categorization rules
```

## REST API

The API lives under `http://127.0.0.1:8080/api/v1`; the OpenAPI document is at `/v3/api-docs`.

1. `POST /applications` — register an application (`appCode`, `name`, `businessArea`).
2. `POST /applications/{appCode}/repositories` — add a local clone (`localPath`, `branchName`) or
   a remote link (`remoteUrl`, `branchName`).
3. `POST /repositories/{id}/scans` with `{"scanType":"FULL"}` or `{"scanType":"INCREMENTAL"}`;
   poll `GET /scans/{id}` until `COMPLETED`.
4. `GET /applications/{appCode}/showcase?window=LAST_90_DAYS` — the delivery showcase.
5. `GET /applications/{appCode}/effort?window=LAST_90_DAYS` — effort by category.
6. `GET /repositories/{id}/hotspots?window=LAST_90_DAYS` — ranked hotspots.
7. `GET /rules`, `POST /rules/reclassify` — categorization rules.
8. Git host sign-in: `GET /git-hosts`, `PUT|DELETE /git-hosts/{host}/sign-in`,
   `POST /git-hosts/{host}/sign-in/window`.

## Security

ShipLens is built for one person on one computer.

- Listens on `127.0.0.1` only by default; requests to unknown host names are refused (blocks
  DNS rebinding).
- State-changing requests from other sites are refused (`Origin` / `Sec-Fetch-Site` checks).
- Strict content security policy, no framing, no sniffing, no referrer; API responses are not
  cached.
- Error responses are RFC 7807 problem documents with no stack traces or SQL.
- Remote links that embed credentials are refused, redirects are not followed, and only hosts in
  `SHIPLENS_GIT_HOSTS` are ever contacted.

Found a vulnerability? Please open a private security advisory on GitHub rather than a public
issue.

## Contributing

Issues and pull requests are welcome. Please run `./gradlew check` (backend) and
`npm run build` (frontend) before opening a pull request.

## License

[MIT](LICENSE)
