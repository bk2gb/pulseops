# PulseOps

API monitor with scheduled checks, incident detection, uptime and p95 latency.
Built with Spring Boot, MySQL and Java 21.

![PulseOps dashboard](docs/dashboard.png)

## Run it

You only need Docker. Run these from the project folder, which must be named `pulseops`.

Start MySQL (allow about 30 seconds before the next step):

```bash
docker compose up -d
```

Run the tests:

```bash
docker run --rm -v "$PWD":/app -v pulseops-m2:/root/.m2 -w /app \
  maven:3.9-eclipse-temurin-21 mvn test
```

Start the app:

```bash
docker run --rm -it --network pulseops_default -p 127.0.0.1:8080:8080 \
  -v "$PWD":/app -v pulseops-m2:/root/.m2 -w /app \
  -e SPRING_DATASOURCE_URL=jdbc:mysql://mysql:3306/pulseops \
  -e SERVER_ADDRESS=0.0.0.0 \
  maven:3.9-eclipse-temurin-21 mvn spring-boot:run
```

Open http://localhost:8080. Press Ctrl+C to stop the app, then `docker compose stop` to stop MySQL.

## Try an incident

| Name | URL | Every (s) | Timeout (ms) | Expect |
|---|---|---|---|---|
| Users API | https://jsonplaceholder.typicode.com/users | 30 | 3000 | 200 |
| Failing demo | https://jsonplaceholder.typicode.com/users | 10 | 3000 | 201 |

The second monitor opens an incident after about 30 to 45 seconds.

To view incidents in the database:

```bash
docker exec -it pulseops-mysql-1 mysql -uroot -plocaldev pulseops -e "SELECT * FROM incident;"
```

## Design decisions

- Incidents open after 3 failures and close after 2 successes, to avoid flapping.
- Single instance only: the scheduler has no distributed lock.
- No authentication, and it fetches any URL you enter, so keep it on localhost.
- The database password is for local development only.

## Roadmap

Incident timeline, alerts, response schema change detection, data retention, AI incident summaries.
