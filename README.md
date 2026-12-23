# organizze-assistant

## Context

[**Organizze**](https://www.organizze.com.br/) is a Brazilian personal finance manager used to track accounts, credit cards, categories, income, and expenses. It provides an official [remote MCP server](https://developers.organizze.com.br/remote-mcp.html) (`https://mcp.organizze.com.br/mcp`) protected by OAuth 2.0.

### The problem this project solves

Logging purchases manually from bank/card notifications (SMS, push notifications, email, or automations such as iOS Shortcuts / Tasker) is repetitive and easy to forget. Those notifications arrive as unstructured free text full of promotional noise (e.g., *"Você garantiu 1,3% de cashback! Compra de R$ 22,88 em Uber Uber \* Pending APROVADA."*).

**organizze-assistant** automates that workflow:
- Receives the raw notification text on an open endpoint (`POST /api/expenses`).
- Uses an LLM via **Spring AI** (Google Gemini, default `gemini-2.5-flash`) to clean and interpret the expense (amount, description, date, and whether the purchase was actually approved).
- Creates the expense directly in Organizze via **Remote MCP**, keeping OAuth 2.0 credentials persisted in PostgreSQL so it runs unattended after the initial browser login.

## Architecture

![Organizze Assistant — Architecture Overview](docs/architecture.jpg)

## How it works

1. **One-time Organizze authentication (OAuth 2.0 + DCR + PKCE `S256`):**
   - On first run, open `/` in your browser and click **Conectar com Organizze**.
   - `GET /oauth/organizze/connect` automatically performs **Dynamic Client Registration (DCR)** with Organizze (if not already stored).
   - Both the DCR client (`mcp_client_registration`) and the OAuth tokens (`oauth2_authorized_client`) are persisted in **PostgreSQL 17** via `JdbcMcpClientRegistrationRepository` and `JdbcOAuth2AuthorizedClientService`.
   - On subsequent requests, `FixedPrincipalMcpHttpRequestCustomizer` attaches the Bearer token and automatically refreshes it using the stored `refresh_token` when expired.

2. **Expense registration:**
   - `POST /api/expenses` is open (no auth required) and streams LLM thinking, MCP tool calls/results, and the final confirmation over **Server-Sent Events** (`text/event-stream`).
   - The page at `/` includes a simulator that renders the live stream (Thinking, Tool calls, and final result) directly in the browser.

## Stack

- Java 25
- Spring Boot 4.2.1 (WebMVC, Security OAuth2 Client, JDBC, Actuator, Docker Compose)
- Spring AI 2.1.1 (MCP Client Streamable HTTP + Google GenAI / Gemini)
- `spring-ai-community/mcp-client-security-spring-boot` 0.1.15
- PostgreSQL 17 (`compose.yaml` + `src/main/resources/schema.sql`)

## Environment variables

See [`.env.example`](.env.example) for a complete template:

| Variable | Required | Default | Description |
| --- | --- | --- | --- |
| `GEMINI_API_KEY` | Yes | — | Google AI Studio API key for Gemini |
| `GEMINI_MODEL` | No | `gemini-2.5-flash` | Gemini model ID |
| `POSTGRES_URL` | Yes (cloud) | `jdbc:postgresql://localhost:5432/organizze` | JDBC URL for PostgreSQL |
| `POSTGRES_USER` | Yes (cloud) | `organizze` | PostgreSQL username |
| `POSTGRES_PASSWORD` | Yes (cloud) | `organizze` | PostgreSQL password |
| `ORGANIZZE_OAUTH_REDIRECT_URI` | Yes (cloud) | `http://localhost:8080/login/oauth2/code/organizze` | Public HTTPS OAuth callback URL |
| `ORGANIZZE_OAUTH_ALLOW_LOOPBACK` | No | `false` | Set `true` only for local `localhost` development |
| `PORT` | No | `8080` | HTTP server port |

## Running locally

1. Start PostgreSQL (or let `spring-boot-docker-compose` start it automatically):
   ```bash
   docker compose up -d
   ```
2. Export your Gemini API key, allow loopback redirect URIs for local development, and start the application:
   ```bash
   export GEMINI_API_KEY="your-gemini-api-key"
   export ORGANIZZE_OAUTH_ALLOW_LOOPBACK=true
   ./gradlew bootRun
   ```
3. Open `http://localhost:8080/`, click **Conectar com Organizze**, and complete the one-time authorization.

## Running in the cloud (Docker)

The repository includes a multi-stage [`Dockerfile`](Dockerfile) ready for Cloud Run, Railway, Render, Fly.io, or any container platform:

```bash
docker build -t organizze-assistant .
docker run -p 8080:8080 \
  -e GEMINI_API_KEY="your-gemini-api-key" \
  -e POSTGRES_URL="jdbc:postgresql://<host>:5432/<db>?sslmode=require" \
  -e POSTGRES_USER="<user>" \
  -e POSTGRES_PASSWORD="<password>" \
  -e ORGANIZZE_OAUTH_REDIRECT_URI="https://<your-domain>/login/oauth2/code/organizze" \
  organizze-assistant
```

- Health check endpoint: `GET /actuator/health` (liveness/readiness probes enabled).
- Reverse-proxy TLS headers (`X-Forwarded-*`) are enabled via `server.forward-headers-strategy=framework`.
- After deploying, open `https://<your-domain>/` once and click **Conectar com Organizze** to persist the OAuth 2.0 tokens in PostgreSQL.

## Testing the endpoint

```bash
curl -X POST http://localhost:8080/api/expenses \
  -H "Content-Type: text/plain" \
  --data-binary $'Você garantiu 1,3% de cashback!\nCompra de R$ 22,88 em Uber Uber * Pending APROVADA.'
```

## Tests

```bash
./gradlew test
```
