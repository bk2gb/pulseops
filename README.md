# PulseOps
API monitor: scheduled checks, incident detection, uptime and p95 latency.

Needs Java 21, Maven and Docker.

    docker compose up -d
    mvn spring-boot:run

Open http://localhost:8080. Run tests with `mvn test`.

Demo: add https://jsonplaceholder.typicode.com/users (healthy), then a second
monitor on the same URL with expected status 201 to trigger an incident.

## Design decisions
- Incidents open after 3 failures and close after 2 successes, to avoid flapping.
- Single instance only: the scheduler has no distributed lock.
- No authentication. It fetches any URL you enter, so keep it bound to localhost.

## Roadmap
Alerts, response schema change detection, data retention, AI incident summaries.
