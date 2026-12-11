# url-shortener

A small URL shortener backend built with **Java 21 + Spring Boot 4** — a
learning project for backend fundamentals: REST APIs, JPA persistence,
validation, and testing.

Shorten a long URL into a short code, redirect to the original on visit, and
track click counts.

## Stack

- Java 21, Spring Boot 4.0.0
- Spring Web MVC, Spring Data JPA
- PostgreSQL (runtime, via Docker Compose)
- H2 in-memory (tests)
- Maven wrapper — no system Maven or JDK install needed beyond `JAVA_HOME`

## API

Base URL: `http://localhost:8080`

### Shorten a URL

```bash
curl -X POST http://localhost:8080/api/urls \
  -H 'Content-Type: application/json' \
  -d '{"url": "https://www.example.com/some/very/long/path?with=params"}'
```

```json
{
  "code": "aB3x9Qz",
  "shortUrl": "http://localhost:8080/aB3x9Qz",
  "originalUrl": "https://www.example.com/some/very/long/path?with=params"
}
```

Only `http://` and `https://` URLs are accepted; anything else returns `400`.
URLs pointing at this service itself are also rejected — shortening one of
our own short links would redirect in a loop.

### Custom code and expiry

```bash
curl -X POST http://localhost:8080/api/urls \
  -H 'Content-Type: application/json' \
  -d '{"url": "https://www.example.com/some/very/long/path", "customCode": "my-link", "expiresInDays": 30}'
```

- `customCode` (optional): 3–30 characters of letters, digits, `-` or `_`.
  Taken codes return `409`, invalid ones `400`.
- `expiresInDays` (optional): the link stops redirecting after that many
  days; expired links return `404`. Non-positive values return `400`.

### Update a link's expiry

```bash
curl -X PATCH http://localhost:8080/api/urls/aB3x9Qz \
  -H 'Content-Type: application/json' \
  -d '{"expiresInDays": 30}'
```

Moves a link's expiry to 30 days from now and returns its stats.
`expiresInDays: null` clears the expiry so the link never expires.
Non-positive values return `400`, unknown codes `404`.

### Deactivate a link

```bash
curl -X POST http://localhost:8080/api/urls/aB3x9Qz/deactivate
```

Stops a link redirecting immediately and returns its stats. Unknown codes
return `404`. Deactivated links are removed by the nightly expired-link
cleanup.

### Delete a short link

```bash
curl -X DELETE http://localhost:8080/api/urls/aB3x9Qz
```

Returns `204 No Content`; unknown codes return `404`.

### Purge expired links

```bash
curl -X DELETE http://localhost:8080/api/urls/expired
```

Deletes every link past its expiry and returns how many were removed:

```json
{ "deleted": 3 }
```

### Visit a short link

```bash
curl -i http://localhost:8080/aB3x9Qz
```

Returns `302 Found` with a `Location` header pointing at the original URL,
and increments the click count. Unknown codes return `404`.

### Stats for a code

```bash
curl http://localhost:8080/api/urls/aB3x9Qz/stats
```

```json
{
  "code": "aB3x9Qz",
  "originalUrl": "https://www.example.com/some/very/long/path?with=params",
  "clickCount": 3,
  "createdAt": "2026-12-08T03:00:00Z",
  "lastClickedAt": "2026-12-09T10:30:00Z",
  "expiresAt": null
}
```

`expiresAt` is `null` for links that never expire, and `lastClickedAt` is
`null` until the first visit.

### List short links

```bash
curl "http://localhost:8080/api/urls?page=0&size=20"
```

Returns the newest links first, paginated (`page` is 0-based, `size`
defaults to 20 and caps at 100; invalid values return `400`):

```json
{
  "links": [ { "code": "aB3x9Qz", "...": "..." } ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

### Most-clicked links

```bash
curl "http://localhost:8080/api/urls/top?limit=10"
```

Returns the most-clicked links first as a plain JSON array of stats objects
(the same shape as the stats endpoint). `limit` defaults to 10 and caps at
100; invalid values return `400`.

### Search short links

```bash
curl "http://localhost:8080/api/urls/search?q=example"
```

Returns links whose code or original URL contains the query
(case-insensitive), newest first, in the same paginated shape as the list
endpoint. An empty query returns `400`.

## Run locally

Prerequisites: a JDK 21 (e.g. Amazon Corretto 21) and Docker for Postgres.

```bash
# 1. Copy the example env file and set a local Postgres password
cp .env.example .env

# 2. Start PostgreSQL
docker compose up -d

# 3. Run the app (uses JAVA_HOME if set, otherwise the JDK on PATH)
export JAVA_HOME=/path/to/jdk-21
DB_PASS=$(grep POSTGRES_PASSWORD .env | cut -d= -f2) ./mvnw spring-boot:run
```

The app listens on port `8080` and connects to Postgres at
`localhost:5432/urlshortener` by default. Override with environment variables:

| Variable  | Default                                            |
|-----------|----------------------------------------------------|
| `DB_URL`  | `jdbc:postgresql://localhost:5432/urlshortener`     |
| `DB_USER` | `shortener`                                        |
| `DB_PASS` | *(none — must be set, matching `POSTGRES_PASSWORD` in `.env`)* |
| `APP_BASE_URL` | `http://localhost:8080`                       |

## Test

Tests run against an in-memory H2 database — no Postgres needed.

```bash
./mvnw test
```

## How it works

- Short codes are random 7-character base62 strings (`a-zA-Z0-9`), generated
  with `SecureRandom`. On a collision the service retries with a fresh code
  (up to 10 attempts) before giving up.
- Every redirect increments the click count for that code.
- URLs are validated before storing: they must parse as a URI with an
  `http` or `https` scheme and a host.
- Expired links stop redirecting (404) and are deleted by a scheduled job
  that runs at 3 AM every night, so the table does not grow forever.
