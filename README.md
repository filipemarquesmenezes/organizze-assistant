# organizze-assistant

## Context

[**Organizze**](https://www.organizze.com.br/) is a Brazilian personal finance manager used to track accounts, credit cards, categories, income, and expenses. It provides an official [remote MCP server](https://developers.organizze.com.br/remote-mcp.html) (`https://mcp.organizze.com.br/mcp`) protected by OAuth 2.0.

### The problem this project solves

Logging purchases manually from bank/card notifications (SMS, push notifications, email, or automations such as iOS Shortcuts / Tasker) is repetitive and easy to forget. Those notifications arrive as unstructured free text full of promotional noise (e.g., *"Você garantiu 1,3% de cashback! Compra de R$ 22,88 em Uber Uber \* Pending APROVADA."*).

**organizze-assistant** automates that workflow:
- Receives the raw notification text on an open endpoint (`POST /api/expenses`).
- Uses an LLM via **Spring AI** (currently Ollama `qwen3.5:4b`) to clean and interpret the expense (amount, description, date, and whether the purchase was actually approved).
- Creates the expense directly in Organizze via **Remote MCP**, keeping OAuth 2.0 credentials persisted in PostgreSQL so it runs unattended after the initial browser login.

## Architecture

![Organizze Assistant — Architecture Overview](docs/architecture.jpg)

## How it works

1. **One-time Organizze authentication (OAuth 2.0 + DCR + PKCE `S256`):**
   - On first run, open `http://localhost:8080/` and click **Conectar com Organizze**.
   - `GET /oauth/organizze/connect` automatically performs **Dynamic Client Registration (DCR)** with Organizze (if not already stored).
   - Both the DCR client (`mcp_client_registration`) and the OAuth tokens (`oauth2_authorized_client`) are persisted in **PostgreSQL 17** via `JdbcMcpClientRegistrationRepository` and `JdbcOAuth2AuthorizedClientService`.
   - On subsequent requests, `FixedPrincipalMcpHttpRequestCustomizer` attaches the Bearer token and automatically refreshes it using the stored `refresh_token` when expired.

2. **Expense registration with SSE streaming:**
   - `POST /api/expenses` is open (no auth required) and returns `text/event-stream` (`Flux<ServerSentEvent<String>>`).
   - Events streamed in real time:
     - `thinking` — model reasoning (`ReasoningPart`)
     - `tool_call` — calls sent to Organizze MCP tools
     - `tool_result` — responses returned by Organizze MCP tools
     - `content` — final answer
     - `error` / `done` — error or end of stream
   - The page at `http://localhost:8080/` includes a simulator that displays these events live.

## Stack

- Java 25
- Spring Boot 4.2.1 (WebMVC, Security OAuth2 Client, JDBC, Docker Compose)
- Spring AI 2.1.1 (MCP Client Streamable HTTP + Ollama)
- `spring-ai-community/mcp-client-security-spring-boot` 0.1.15
- PostgreSQL 17 (`compose.yaml` + `src/main/resources/schema.sql`)

## Running locally

1. Start PostgreSQL (or let `spring-boot-docker-compose` start it automatically):
   ```bash
   docker compose up -d
   ```
2. Allow loopback redirect URIs for local development and start the application:
   ```bash
   export ORGANIZZE_OAUTH_ALLOW_LOOPBACK=true
   ./gradlew bootRun
   ```
3. Open `http://localhost:8080/`, click **Conectar com Organizze**, and complete the one-time authorization.

## Testing the endpoint

```bash
curl -N -X POST http://localhost:8080/api/expenses \
  -H "Content-Type: text/plain" \
  -H "Accept: text/event-stream" \
  --data-binary $'Você garantiu 1,3% de cashback!\nCompra de R$ 22,88 em Uber Uber * Pending APROVADA.'
```

## Tests

```bash
./gradlew test
```
