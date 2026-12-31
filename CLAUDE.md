# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

AddressBook is a per-user contacts CRUD demo. It began in ~2010 as a JSF app (RichFaces + IceFaces
frontends on a shared `be-core`) and was **modernized to a single-module Spring Boot 4.2 / Java 21
application** with server-rendered Thymeleaf + Bootstrap/jQuery/DataTables. Code, comments, and UI
text are in Spanish. There is no ORM — persistence is plain `JdbcTemplate` against MySQL 9, always over TLS.

## Architecture

Single Maven module, base package `org.sanmarcux.addressbook`:

- **`domain/`** — `Contacto` (avatar is `byte[]`, has Bean Validation annotations) and `Usuario`
  (`Role` = `ADMIN`/`USER`).
- **`repository/`** — `@Repository` classes using `JdbcTemplate`.
  - `ContactoRepository` holds all SQL. `findPage/countVisible/countFiltered` implement **DataTables
    server-side pagination** (LIMIT/OFFSET + `LIKE` search + whitelisted ORDER BY column) — this is
    the fix for the ~30k-row performance problem. `generarCodigo()` reimplements the old MySQL
    `sp_genera_codigo()` stored function in Java. The ADMIN-vs-USER visibility filter
    (`WHERE usu_id = ?` for everyone except ADMIN) lives in `where(...)`. Rows map to `Contacto` by name
    (`con_id` → `conId`), so renaming a column or a property leaves that field empty without an error.
  - `UsuarioRepository` loads by username and updates `last_login`.
- **`service/ContactoService`** — `@Service`/`@Transactional`. Orchestrates the repository and
  **enforces ownership**: a USER may only read/edit/delete their own contacts (`assertOwnership`);
  ADMIN is unrestricted. Also preserves the existing avatar on update when no new file is uploaded.
- **`security/`** — Spring Security form login.
  - `MySqlPasswordEncoder` reproduces MySQL's old `PASSWORD()` (`*SHA1(SHA1(pwd))`). This is
    **compatibility-critical**: it authenticates against the hashes already stored in the DB. Do not
    change the hashing without a data migration — `MySqlPasswordEncoderTest` pins the two seeded hashes.
  - `AppUserPrincipal` (a `UserDetails` carrying `usuId` + `role`), `AppUserDetailsService`,
    `SecurityConfig` (form login at `/login`, everything else authenticated; Spring builds the
    authentication provider from the `UserDetailsService` and `PasswordEncoder` beans),
    `LoginSuccessListener` (updates `last_login` on successful auth).
- **`web/`** — `AuthController` (`/login`, `/` → `/contactos`), `ContactoController` (list page +
  `/contactos/data` JSON endpoint for DataTables + new/edit/save/delete), `AvatarController`
  (`GET /contactos/{id}/avatar`, streams the BLOB or a default PNG).
- **Views** — `src/main/resources/templates/` (`login.html`, `contactos/lista.html`, `contactos/form.html`,
  shared `fragments/layout.html`). Bootstrap/jQuery/DataTables come from **webjars** (`/webjars/...`).
  In inlined `<script th:inline="javascript">`, avoid a literal `[[` (e.g. write `[ [2,'asc'] ]`) — it
  collides with Thymeleaf's `[[...]]` inline-expression syntax.

Controllers get the current user via `@AuthenticationPrincipal AppUserPrincipal` and pass it into the
service, which is where authorization is applied.

## Build, run, test

Java 21, Maven. Config (datasource, port, multipart limits) is in `src/main/resources/application.yml`.
The database password is **not** there: it is `DB_PASSWORD`, read from `.env` (git-ignored, copy
`.env.example`) or from the environment, which wins. Without it the app does not start. Never write it in a
committed file.

```sh
mvn -B verify                 # full build + tests + jacoco
mvn spring-boot:run           # run on http://localhost:8287
mvn test -Dtest=MySqlPasswordEncoderTest # single test class
```

- **Unit tests always run**: `MySqlPasswordEncoderTest` (pins the seeded password hashes)
  and `ContactoControllerWebTest` (`@WebMvcTest` + Spring Security test; injects an `AppUserPrincipal`
  via `SecurityMockMvcRequestPostProcessors.user(...)`).
- **`ContactoRepositoryDbTest`** is a `@SpringBootTest` against **Testcontainers MySQL 9**. It is
  annotated `@Testcontainers(disabledWithoutDocker = true)`, so it runs in CI (Docker present) and is
  skipped automatically otherwise. The container is built from the real scripts (`schema.sql`, `data.sql`,
  `user.sql`), refuses connections without TLS, and the test connects with the app's own account. So a
  query that needs a privilege `user.sql` does not grant, or a script MySQL 9 rejects, fails here.
  `userManagesOnlyOwnContacts` goes through the whole app over HTTP (login, list, save, delete).
  `CHANGE_ME` is the placeholder password in `user.sql`, not a real one.

## Database

MySQL 9 (`mysql:9.7.4.1`) on `localhost:3314/address_book`; see README for the container, the scripts and
their order. Scripts in `data/`: `address_book_backup/schema.sql` (hand-maintained, `utf8mb4`; **drops and
recreates the tables**), then `address_book_backup/data.sql` (30 contacts, 2 users), then `user.sql`.
`routines.sql` and `address_book_full_mysql57.sql` are historical; nothing loads them.

- The app has its own account, `addressbook`: `SELECT, INSERT, UPDATE, DELETE` on `address_book` only, and
  `REQUIRE SSL`. Never use `root` in the app. It has no DDL rights, so schema changes are run as root and
  written in `schema.sql`. In a `GRANT`, `_` is a wildcard, hence `` `address\_book` ``.
- Every JDBC URL uses `sslMode=REQUIRED`; never `useSSL=false` or `allowPublicKeyRetrieval=true`.
- Default logins: `admin`/`4dm1n` (ADMIN), `cesardl`/`123456` (USER).

Passwords are stored as `*SHA1(SHA1(pwd))`. **MySQL removed the `PASSWORD()` function in 8.0**, so never seed
users with `PASSWORD(...)`; use `MySqlPasswordEncoder.encode` or literal `*HASH` values.

## Deployment

- **Docker**: the multi-stage `Dockerfile` builds the jar without tests, so run `mvn verify` first. Run it with
  `--env-file .env -p 127.0.0.1:8287:8080`. The image sets the port, the bind address, the time zone and the
  JDBC URL (`host.docker.internal:3314`) as environment variables, which win over `application.yml`. If you
  change the JDBC URL in one, change it in the other. No `--restart` policy: it is started on demand.
- **`mvn spring-boot:run` or the IDE** uses the same port, 8287, on `127.0.0.1` only. Stop the container first.
- **HTTPS**: `https://addressbook.lab.cesardl.dev`, private to the owner's Tailscale network, through an Nginx
  gateway kept outside this repository. The gateway expects port 8287; change both together.
- **No context path**: the app is served from `/`, which redirects to `/contactos`. Keep links as `@{/...}`.
- `server.forward-headers-strategy=native` tells the app that the request came over HTTPS: the session cookie is
  `Secure`, and any absolute URL it builds starts with `https://`.
  It trusts `X-Forwarded-*` from private addresses, so never publish the port beyond `127.0.0.1`.

## Versions to keep aligned

- MySQL in `ContactoRepositoryDbTest` ↔ the local server.
- Java in `pom.xml` ↔ both `FROM` lines in `Dockerfile` ↔ `build.yml`.
- Spring Boot ↔ the version `sakila-jee` uses (4.2.1). It manages the versions of Connector/J and
  Testcontainers, so don't set them in `pom.xml`. Testcontainers must stay on 2.x: the default server config of
  1.20.3 has an option that MySQL 9.7 rejects.
- webjar versions in `pom.xml` ↔ the `/webjars/...` paths in `fragments/layout.html`. The paths carry the
  version, so no webjars locator is needed.

Spring Boot 4 names that differ from most examples: `spring-boot-starter-webmvc` (not `-web`), one test starter
per module (`spring-boot-starter-webmvc-test`, `spring-boot-starter-security-test`), `@MockitoBean` (not
`@MockBean`), and `@WebMvcTest` in `org.springframework.boot.webmvc.test.autoconfigure`.

## CI

`.github/workflows/build.yml` runs on pushes to `master`, on pull requests and on demand:

- **build**: `mvn clean verify` on Temurin 21 (Docker is available on GitHub-hosted runners, so the
  Testcontainers test runs there), then `mvn sonar:sonar` to SonarQube Cloud. The analysis is skipped when the
  `SONAR_TOKEN` repository secret is missing, as on fork and Dependabot pull requests.
- **dependency-graph** (pushes only): submits the resolved Maven tree, so Dependabot covers transitive
  dependencies.

Sonar is configured by the `sonar.*` properties in `pom.xml` (organization `cesardl-github`, project key
`org.sanmarcux.samples.address-book`); there is no `sonar-project.properties`. SonarQube Cloud's Automatic
Analysis must stay off for this project, or CI analysis is rejected. There is no automatic deployment.
