# Order → Kafka → Notification

An event driven order and notification system demonstrating the transactional outbox pattern, Kafka messaging, and asynchronous email delivery, with retries for temporary Kafka and SMTP failures.

**Tech stack:** Java 17 · Spring Boot 3.5.6 · Kafka · PostgreSQL · Spring Data JPA · Flyway · Maven · Docker Compose

## Architecture & Features

```text
Order API → Order DB + Outbox → Kafka → Notification DB → SMTP / Mailpit
```

- **Transactional outbox:** Orders and events are saved in one transaction. A scheduler within the order service publishes pending events and retries failed sends.
- **Independent services:** Each service owns its PostgreSQL database. The `event-contracts` module defines the shared event contract.
- **Idempotent consumer:** Repeated delivery of an event does not create duplicate notification records.
- **Error handling:** Retry policies handle transient failures; invalid events and messages that exhaust their processing retries go to a dead-letter topic (`DLT`).
- **Asynchronous email delivery:** Email jobs are persisted before sending, with automatic retries and an API to retry failed jobs manually.

Events use **at-least-once delivery**. Notification deduplication does not guarantee exactly-once email delivery: a crash after SMTP accepts an email can result in a duplicate send.

## Quick Start

Requires Docker with Compose and Linux container support. Java and Maven are included in the Docker build.

```shell
docker compose up --build -d
```

| Service | URL |
|---|---|
| Order API | http://localhost:8081 |
| Notification API | http://localhost:8082 |
| Mailpit email viewer | http://localhost:8025 |

Once the services are ready, run the create-order request in [requests.http](requests.http) using IntelliJ's HTTP Client, then view the email in Mailpit. Mailpit captures emails locally rather than delivering them to real inboxes.

| Request | Purpose |
|---|---|
| `POST :8081/api/orders` | Create an order |
| `GET :8081/api/orders/{id}` | Retrieve an order |
| `GET :8082/api/notifications/by-order/{orderId}` | Check the order's email status |
| `POST :8082/api/notifications/{id}/retry` | Retry a `FAILED` email |

Notifications are registered asynchronously, so the notification endpoint may briefly return `404` after an order is created.

## Tests

Requires Java 17 and Maven. Run unit and MVC tests:

```shell
mvn test
```

Run integration tests against PostgreSQL and Kafka using Testcontainers (Docker must be running):

```shell
mvn verify -Pintegration
```

This is a learning project configured for local development. See the [technical guide (Persian)](docs/technical-guide.fa.md) for architecture details, IDE setup, SMTP configuration, and dead-letter inspection.
