# Local407 🎸

[![CI/CD Pipeline](https://github.com/catikate/Local407/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/catikate/Local407/actions/workflows/ci.yml)

REST API and web client for managing rehearsal space scheduling between multiple bands.

## The problem

4 bands sharing 1 rehearsal space. Constant scheduling conflicts, double bookings, frustrated musicians. Built this to solve it.

## Stack

| Layer | Technology |
|---|---|
| Backend | Java 25 + Spring Boot 4 |
| Auth | Spring Security — JWT, BCrypt password hashes |
| Persistence | Spring Data JPA + Hibernate + MySQL 9.5 (H2 for tests) |
| Notifications | Spring Mail — HTML email templates |
| Frontend | React 19 + Vite + Tailwind CSS + Material UI |
| Testing | JUnit 5 + Mockito (249 backend tests), Vitest + Testing Library (97 frontend tests) |
| CI/CD | GitHub Actions + Docker Compose |
| Infrastructure | Gradle + Docker Compose (backend, frontend with nginx, MySQL, phpMyAdmin) |

## Architecture decisions

**Layered architecture with clear separation.** Controllers handle HTTP, services own the business logic, repositories manage data access. This made the codebase easy to test — services are tested in isolation with mocked repositories.

**Custom JWT authentication.** I wrote the JWT filter and token handling myself, using the `jjwt` library to sign and read tokens. This forced a real understanding of how stateless authentication works. The token carries the user ID, and every request checks that the account still exists. The API takes the acting user from the token, not from the request body.

**Approval workflow for full-day rehearsals.** Full-day rehearsals go through a state machine: pending → approved/rejected, decided by the other members of the space. All other bookings are confirmed automatically. Every new booking is first checked for time conflicts: rehearsals against the space, band shows against the band, and personal shows against the person.

**Scheduled tasks for overdue detection.** A Spring `@Scheduled` job runs every day at 10:00, marks loans past their return date as overdue and notifies the people who manage the item once: its owner, or the members of the band that owns it. No manual intervention required. An overdue loan can still be returned.

## Features

- 🔐 **Authentication and permissions** — JWT tokens, BCrypt password hashes, ownership and membership checks
- 📅 **Smart booking** — Reservation system with approval workflows and calendar view
- 🏠 **Spaces** — The admin invites and removes members, and can transfer the role
- 🎸 **Band management** — Create bands in your space and manage their members
- 🎹 **Equipment loans** — Lend gear between users and bands, with overdue detection
- 🔔 **Notifications** — In-app + email alerts for bookings, loans, invitations, and reminders
- ✅ **Tested** — 249 backend tests (services, controllers, security, bookings, loans, demo data) and 97 frontend tests

## Security

- **Passwords** are stored as BCrypt hashes and never included in API responses. They are limited to 72 bytes, the most BCrypt accepts. Accounts created before hashing are converted the first time they log in successfully; until then their password stays in plain text in the database. An old password longer than 72 bytes stays that way until it is changed.
- **Registration** goes only through `/api/auth/register`, which always creates a new account.
- **Sensitive account changes** (email, password, deleting the account) need the current password. A wrong or missing one gets `403` and nothing changes.
- **Tokens** last 10 hours. A missing or invalid token gets `401`; a valid one without permission gets `403`. Changing the password invalidates every earlier token, on all devices, so a stolen token stops working.
- **JWT secret:** the backend does not start with one shorter than 32 characters, or with the public demo one outside the `demo` profile (see [Development setup](#development-setup)).

### Who can do what

A **space** (*local* in the code) is a rehearsal room. Its **admin** is the member who rents it: one per space, and there is no global administrator. People join a space when the admin invites them and they accept, or when the admin adds them. Being in a band never gives access to a space, and a band belongs to one space.

| Resource | Who can see it | Who can change it |
|---|---|---|
| User accounts | Yourself and the people who share a space with you | The account owner |
| Spaces | Any logged-in user | The admin. Any user can create one |
| Space members | Members of the space. Others see the space without its members or the admin's email | The admin adds and removes; members can leave |
| Invitations | Sender and recipient; the space admin | The admin sends; the recipient answers once; sender or admin deletes |
| Bands | Any logged-in user; members only for people in the band's space | Band members and the space admin. Space members create them |
| Equipment | Its managers and members of its spaces | Its managers: the owner, or any member of the owning band |
| Loans | The lender, the borrower (user or band) and the item's managers | The lender and the item's managers. The borrower cannot |
| Bookings | The creator, members of the space and of the band | The creator edits and cancels while a member of the space; the admin can also cancel |
| Approvals | Whoever can see the booking | The member who was asked |
| Notifications | The recipient | The recipient |

Some rules depend on the current data, such as leaving a space or deleting it, and answer `409` with the reason. The full rules and the [known gaps](docs/PERMISSIONS.md#known-gaps) are in [docs/PERMISSIONS.md](docs/PERMISSIONS.md).

## Run it in one command

You only need [Docker](https://docs.docker.com/get-docker/) with Compose v2:

```bash
git clone https://github.com/catikate/Local407.git
cd Local407
docker compose up --build
```

The first build takes a few minutes. When everything is healthy:

| Service | URL |
|---------|-----|
| App (React + nginx) | http://localhost:3000 |
| API (Spring Boot) | http://localhost:8080/api |
| phpMyAdmin | http://localhost:8081 |

Log in with one of the [demo users](#demo-data) below. Stop with `docker compose down`; add `-v` to also delete the database and start from fresh demo data.

The values in `compose.yaml` are demo-only defaults, so no `.env` is needed. To use your own database password, JWT secret or SMTP account, copy `.env.example` to `.env` and edit it.

## Demo data

With the `demo` Spring profile the backend creates sample data on startup. It is idempotent: if the demo users already exist, nothing is created again. `docker compose up` activates this profile by default. When running with `./gradlew bootRun`, use `SPRING_PROFILES_ACTIVE=demo`.

| User | Email | Password | Role in the demo |
|------|-------|----------|------------------|
| Ana García | `ana@local407.demo` | `demo1234` | Admin of the local, lends an amplifier |
| Bruno Martínez | `bruno@local407.demo` | `demo1234` | Member of both bands, owns tomorrow's rehearsal |
| Carla López | `carla@local407.demo` | `demo1234` | Member of Cuerdas Sueltas, borrows the amplifier |

It also creates 1 local (**Local 407**), 2 bands (**Los Reverb**, **Cuerdas Sueltas**), 6 items, 1 confirmed rehearsal (tomorrow, 18:00-20:00) and 1 active loan.

> ⚠️ These credentials are public and for local demos only. To start with an empty database, set `SPRING_PROFILES_ACTIVE=` (empty) in `.env`, or do not use the `demo` profile. With Docker Compose you must then also set your own `JWT_SECRET` in `.env`: the default one is public and only accepted with the `demo` profile.

## Screenshots

Taken from the demo profile (`ana/bruno/carla@local407.demo`), so you can reproduce each screen locally.

### Dashboard
Upcoming rehearsals and notifications. Here Ana has just been told that Carla says she has returned the amp.

![Dashboard](docs/screenshots/dashboard.png)

### Calendar and reservations
![Calendar](docs/screenshots/calendario.png)

### Equipment
What I own, whether it is lent and to whom. Lent items show who has them, even when they never left their space.

![Equipment](docs/screenshots/items.png)

The borrower's view: "Debo devolver" lists what I have borrowed, who to return it to and by when.

![Equipment I have to return](docs/screenshots/items-debo.png)

### Loans
Carla borrowed the amp, so she gets "Ya lo he devuelto" to notify the lender. Only the lender (or an item manager) can close the loan with Devolver.

![Loans](docs/screenshots/prestamos.png)

### Mobile
<img src="docs/screenshots/mobile.png" alt="Loans on mobile" width="320">

## Architecture decisions

**Layered architecture with clear separation.** Controllers handle HTTP, services own the business logic, repositories manage data access. This made the codebase easy to test — services are tested in isolation with mocked repositories.

**Custom JWT authentication.** I wrote the JWT filter and token handling myself, using the `jjwt` library to sign and read tokens. This forced a real understanding of how stateless authentication works. The token carries the user ID, and every request checks that the account still exists. The API takes the acting user from the token, not from the request body.

**Approval workflow for full-day rehearsals.** Full-day rehearsals go through a state machine: pending → approved/rejected, decided by the other members of the space. All other bookings are confirmed automatically. Every new booking is first checked for time conflicts: rehearsals against the space, band shows against the band, and personal shows against the person.

**Scheduled tasks for overdue detection.** A Spring `@Scheduled` job runs every day at 10:00, marks loans past their return date as overdue and notifies the people who manage the item once: its owner, or the members of the band that owns it. No manual intervention required. An overdue loan can still be returned.

## Features

- 🔐 **Authentication and permissions** — JWT tokens, BCrypt password hashes, ownership and membership checks
- 📅 **Smart booking** — Reservation system with approval workflows and calendar view
- 🏠 **Spaces** — The admin invites and removes members, and can transfer the role
- 🎸 **Band management** — Create bands in your space and manage their members
- 🎹 **Equipment loans** — Lend gear between users and bands, with overdue detection
- 🔔 **Notifications** — In-app + email alerts for bookings, loans, invitations, and reminders
- ✅ **Tested** — 249 backend tests (services, controllers, security, bookings, loans, demo data) and 97 frontend tests

## Security

- **Passwords** are stored as BCrypt hashes and never included in API responses. They are limited to 72 bytes, the most BCrypt accepts. Accounts created before hashing are converted the first time they log in successfully; until then their password stays in plain text in the database. An old password longer than 72 bytes stays that way until it is changed.
- **Registration** goes only through `/api/auth/register`, which always creates a new account.
- **Sensitive account changes** (email, password, deleting the account) need the current password. A wrong or missing one gets `403` and nothing changes.
- **Tokens** last 10 hours. A missing or invalid token gets `401`; a valid one without permission gets `403`. Changing the password invalidates every earlier token, on all devices, so a stolen token stops working.
- **JWT secret:** the backend does not start with one shorter than 32 characters, or with the public demo one outside the `demo` profile (see [Development setup](#development-setup)).

### Who can do what

A **space** (*local* in the code) is a rehearsal room. Its **admin** is the member who rents it: one per space, and there is no global administrator. People join a space when the admin invites them and they accept, or when the admin adds them. Being in a band never gives access to a space, and a band belongs to one space.

| Resource | Who can see it | Who can change it |
|---|---|---|
| User accounts | Yourself and the people who share a space with you | The account owner |
| Spaces | Any logged-in user | The admin. Any user can create one |
| Space members | Members of the space. Others see the space without its members or the admin's email | The admin adds and removes; members can leave |
| Invitations | Sender and recipient; the space admin | The admin sends; the recipient answers once; sender or admin deletes |
| Bands | Any logged-in user; members only for people in the band's space | Band members and the space admin. Space members create them |
| Equipment | Its managers and members of its spaces | Its managers: the owner, or any member of the owning band |
| Loans | The lender, the borrower (user or band) and the item's managers | The lender and the item's managers. The borrower cannot |
| Bookings | The creator, members of the space and of the band | The creator edits and cancels while a member of the space; the admin can also cancel |
| Approvals | Whoever can see the booking | The member who was asked |
| Notifications | The recipient | The recipient |

Some rules depend on the current data, such as leaving a space or deleting it, and answer `409` with the reason. The full rules and the [known gaps](docs/PERMISSIONS.md#known-gaps) are in [docs/PERMISSIONS.md](docs/PERMISSIONS.md).

## Run it in one command

You only need [Docker](https://docs.docker.com/get-docker/) with Compose v2:

```bash
git clone https://github.com/catikate/Local407.git
cd Local407
docker compose up --build
```

The first build takes a few minutes. When everything is healthy:

| Service | URL |
|---------|-----|
| App (React + nginx) | http://localhost:3000 |
| API (Spring Boot) | http://localhost:8080/api |
| phpMyAdmin | http://localhost:8081 |

Log in with one of the [demo users](#demo-data) below. Stop with `docker compose down`; add `-v` to also delete the database and start from fresh demo data.

The values in `compose.yaml` are demo-only defaults, so no `.env` is needed. To use your own database password, JWT secret or SMTP account, copy `.env.example` to `.env` and edit it.

## Demo data

With the `demo` Spring profile the backend creates sample data on startup. It is idempotent: if the demo users already exist, nothing is created again. `docker compose up` activates this profile by default. When running with `./gradlew bootRun`, use `SPRING_PROFILES_ACTIVE=demo`.

| User | Email | Password | Role in the demo |
|------|-------|----------|------------------|
| Ana García | `ana@local407.demo` | `demo1234` | Admin of the local, lends an amplifier |
| Bruno Martínez | `bruno@local407.demo` | `demo1234` | Member of both bands, owns tomorrow's rehearsal |
| Carla López | `carla@local407.demo` | `demo1234` | Member of Cuerdas Sueltas, borrows the amplifier |

It also creates 1 local (**Local 407**), 2 bands (**Los Reverb**, **Cuerdas Sueltas**), 6 items, 1 confirmed rehearsal (tomorrow, 18:00-20:00) and 1 active loan.

> ⚠️ These credentials are public and for local demos only. To start with an empty database, set `SPRING_PROFILES_ACTIVE=` (empty) in `.env`, or do not use the `demo` profile. With Docker Compose you must then also set your own `JWT_SECRET` in `.env`: the default one is public and only accepted with the `demo` profile.

## Screenshots

<!-- Replace each placeholder with the real image: save it in docs/screenshots/ and use
     ![Dashboard](docs/screenshots/dashboard.png) -->

| Screen | File |
|--------|------|
| Dashboard | _pending_ `docs/screenshots/dashboard.png` |
| Calendar and reservations | _pending_ `docs/screenshots/calendario.png` |
| Equipment (items) | _pending_ `docs/screenshots/items.png` |
| Loans | _pending_ `docs/screenshots/prestamos.png` |
| Mobile view | _pending_ `docs/screenshots/mobile.png` |

## Architecture

```
src/main/java/com/example/demo/
├── controller/      # 11 REST controllers
├── service/         # Business logic and permission rules (PermisosService)
├── model/           # 10 JPA entities + 6 enums
├── repository/      # Data access with custom queries
├── security/        # JWT filter, auth components
├── config/          # Demo data seeder (profile "demo")
├── dto/             # Request/Response objects
├── exception/       # Custom exceptions
└── scheduler/       # Scheduled tasks (overdue detection)

frontend/src/
├── pages/           # Dashboard, Calendar, Loans, Items, Profile...
├── components/      # Layout (Sidebar, TopBar, BottomNav) + UI system
├── services/        # API client layer
├── context/         # Auth context
├── hooks/           # useAuth, useUnreadNotifications, useInvitacionesPendientes
└── utils/           # Helpers
```

## Development setup

Run the pieces yourself instead of the full compose stack.

### Prerequisites
- Java 25 (Gradle can provision it)
- Node.js 20.19+ (CI uses 22)
- Docker (for MySQL), or your own MySQL 9.5

### Setup

1. **Configure environment**
```bash
cp .env.example .env
# Edit .env: DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET, MAIL_USERNAME, MAIL_PASSWORD
```

`JWT_SECRET` must have at least 32 characters (for example, the output of `openssl rand -base64 48`). The backend does not start with a shorter one, or with the demo key from `compose.yaml` unless the `demo` profile is active.

> ⚠️ Never commit credentials. The `.env` file is gitignored.

**Existing database?** If it was created before direct space membership, run the [one-time update](db/2026-11-direct-membership/README.md) first, or people who only had access through a band lose it. It has been tested on H2, not on MySQL, so back up first.

2. **Start the database and the backend**
```bash
docker compose up -d mysql                    # only MySQL
SPRING_PROFILES_ACTIVE=demo ./gradlew bootRun # Spring Boot on :8080, with demo data
```

3. **Start the frontend**
```bash
cd frontend
cp .env.example .env     # VITE_API_URL=http://localhost:8080/api (must end in /api)
npm install
npm run dev              # Vite on :5173
```

4. **Run tests**
```bash
./gradlew test                  # backend
cd frontend && npx vitest run   # frontend
```

## API Endpoints

Everything except `/api/auth/**` and `/` needs an `Authorization: Bearer <token>` header. See [Who can do what](#who-can-do-what) for permissions.

### Auth
| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/auth/register` | Register new user |
| POST | `/api/auth/login` | Login, returns JWT |

### Spaces and invitations
| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/locales` | List spaces |
| POST | `/api/locales` | Create space; the caller becomes its admin |
| PUT | `/api/locales/{id}/admin/{userId}` | Transfer the admin role to a member |
| POST | `/api/locales/{id}/usuarios/{userId}` | Add a user (admin) |
| DELETE | `/api/locales/{id}/usuarios/{userId}` | Leave, or remove a member |
| POST | `/api/invitaciones` | Invite a user to a space (admin) |
| GET | `/api/invitaciones/recibidas/{userId}` | Invitations received |
| PUT | `/api/invitaciones/{id}` | Accept or reject |

### Bands
| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/bandas` | List all bands |
| POST | `/api/bandas` | Create band |
| POST | `/api/bandas/{id}/miembros/{userId}` | Add a member of the band's space |
| DELETE | `/api/bandas/{id}/miembros/{userId}` | Leave, or remove a member |

### Reservations
| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/reservas` | List the reservations you can see |
| GET | `/api/reservas/usuario/{id}/compartidas` | The same list, used by the web client |
| POST | `/api/reservas` | Create reservation |
| GET | `/api/reservas/usuario/{id}/calendario` | Calendar view |
| PUT | `/api/reservas/aprobaciones/{id}` | Approve/reject |
| DELETE | `/api/reservas/{id}` | Cancel reservation |

### Loans
| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/prestamos` | List loans |
| POST | `/api/prestamos` | Create loan |
| PUT | `/api/prestamos/{id}/devolver` | Return item |
| GET | `/api/prestamos/vencidos` | Overdue loans |

### Notifications
| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/notifications/usuario/{id}` | User notifications |
| GET | `/api/notifications/usuario/{id}/unread/count` | Unread count |
| PATCH | `/api/notifications/usuario/{id}/read-all` | Mark all read |

> This is a selection. The [controllers](src/main/java/com/example/demo/controller/) define the complete list.

### Changes for API clients

Compared with the version before the security update:

**Responses**
- No response includes `contrasenia`, including users nested inside other objects.
- The general lists of reservations, loans, equipment, invitations and space memberships return only what the caller may see. This includes the lists by status, loans by item and overdue loans. Requests for another user's own lists get `403`.
- `/api/reservas/usuario/{id}/compartidas` also returns your own and your bands' bookings that have no space, so `local` can be `null`. It no longer gives access to a space's bookings through band membership alone.

**Status codes**
- `401` without a valid token, `403` without permission.
- `409` when the current data does not allow the change. Most of these answer `{"error": "..."}`.
- Registering an email that is already in use gets `409` instead of `400`.
- Errors such as `400`, `404` and `500` are no longer replaced by an authentication error.

**Requests**
- Removed: `POST /api/usuarios` (use `/api/auth/register`) and `POST /api/bandas/{id}/unirse/{userId}`.
- New: `PUT /api/locales/{id}/admin/{userId}`.
- The server sets who is acting from the token: the creator of a space, band or booking, the lender of a loan and the sender of an invitation. It also decides booking status.
- `PUT /api/usuarios/{id}` changes only `nombre`, `apellido`, `email` and `contrasenia`; omitted fields stay as they are.
- `PUT /api/prestamos/{id}` changes only `fechaDevolucionEsperada`, `estado` and `notas`.
- `PUT /api/invitaciones/{id}` only answers it, with `estado` set to `ACEPTADA` or `RECHAZADA`.
- Updating a space, band or item cannot change a space's admin, a band's members or an item's owner.
- Tokens issued before this change have no user ID and are rejected: log in again.

## Testing

```bash
./gradlew test                       # Run all 249 backend tests
./gradlew test --tests JwtUtilTest   # Run specific test class
cd frontend && npx vitest run        # Run the 97 frontend tests
```

Backend tests cover:
- **Services** (81 tests) — Business logic with mocked repositories
- **Controllers** (27 tests) — Auth and reservations
- **Security** (125 tests) — Passwords, registration, account ownership, permissions, space admin rules, JWT and startup secret checks
- **Bookings over HTTP** (7 tests) — Booking lists and bookings without a band
- **Demo data** (7 tests) — Seeder contents and profile, idempotency and login with the demo users
- **Database update** (1 test) — The direct membership scripts, on H2
- **Application startup** (1 test) — The Spring context loads

## What I Learned

- Designing a relational schema with complex relationships (Users ↔ Bands ↔ Bookings ↔ Loans)
- Implementing JWT authentication with my own Spring Security filter and the `jjwt` library
- Building a full notification system with email integration (Spring Mail + HTML templates)
- Writing meaningful tests that catch real bugs
- Setting up CI/CD that actually runs on every push

---

Built by [Catalina Viscoitaliano](https://github.com/catikate) — Software engineer based in Barcelona.
