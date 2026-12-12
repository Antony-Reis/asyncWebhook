<!--
Descrição para o campo "About" do GitHub:
Projeto de estudo em arquitetura orientada a eventos e microsserviços: plataforma distribuída de entrega de webhooks construída com Java 21, Kotlin, Spring Boot, Apache Kafka, Debezium (CDC / Transactional Outbox), Redis e PostgreSQL.

Topics sugeridos:
java, kotlin, spring-boot, microservices, apache-kafka, debezium, transactional-outbox, cdc, redis, postgresql, webhooks, dlq, study-project
-->

# Mercury — Plataforma Distribuída de Entrega de Webhooks

> **Projeto de estudo** focado na prática de arquitetura de microsserviços orientada a eventos (*Event-Driven Architecture*), consistência distribuída, resiliência e processamento assíncrono no ecossistema Java/Spring.

O **Mercury** simula o núcleo de uma plataforma de disparo de webhooks: clientes cadastram URLs interessadas em determinados tipos de eventos, um serviço recebe e registra esses eventos com garantia transacional, e um motor de processamento realiza o despacho assíncrono com cache, retentativas e tratamento de falhas via *Dead Letter Queue* (DLQ).

---

## Conceitos e Padrões Praticados

Este repositório foi construído para consolidar na prática os seguintes tópicos de engenharia de backend e *System Design*:

- **Microsserviços com Banco de Dados Isolado (*Database per Service*):** três serviços independentes (`endpoint`, `events` e `process`), cada um com sua própria instância PostgreSQL e migrações via Flyway.
- **Transactional Outbox Pattern + CDC (Change Data Capture):** persistência atômica do evento na tabela de domínio (`events`) e na tabela de saída (`outbox_events`), com captura via WAL lógico do PostgreSQL pelo **Debezium** (`EventRouter` SMT) e publicação direta no **Apache Kafka**.
- **Idempotência no Consumo de Eventos:** proteção contra processamento duplicado no consumidor Kafka utilizando chave única (`event_id`) no banco de dados.
- **Cache-Aside com Redis:** cache da lista de URLs inscritas por tipo de evento (TTL de 15 minutos) com *fallback* via chamada HTTP (`RestClient`) ao serviço `endpoint`.
- **Disparo Assíncrono e Paralelo:** envio concorrente de webhooks usando `CompletableFuture` e um `ThreadPoolTaskExecutor` dedicado.
- **Resiliência, Retry com Backoff Exponencial e DLQ:** retentativas automáticas com `Spring Retry` (3 tentativas, atraso inicial de 2s e multiplicador 3x); em caso de esgotamento, o evento falha de forma isolada e é encaminhado ao tópico `event-dlq` para persistência e reprocessamento manual via API REST.
- **Interoperabilidade Java + Kotlin:** uso conjunto de Java 21 e Kotlin (DTOs) no mesmo projeto Maven/Spring Boot.

---

## Arquitetura e Fluxo de Dados

![Diagrama de Arquitetura do Mercury](https://github.com/Antony-Reis/asyncWebhook/blob/main/docs/v2.png)

<!-- Substitua o caminho acima pela URL ou caminho relativo da sua imagem da arquitetura -->

---

## Estrutura do Projeto

```text
mercury/
├── docker-compose.yml              # Infraestrutura: 3x PostgreSQL, Redis, Kafka (KRaft) e Debezium
├── .env.example                    # Variáveis de ambiente padrão para infraestrutura e serviços
├── endpoint/                       # Microsserviço de cadastro e gerenciamento de webhooks (porta 8081)
├── events/                         # Microsserviço de ingestão de eventos + Outbox + config Debezium (porta 8082)
└── process/                        # Microsserviço consumidor, despacho paralelo, cache e DLQ (porta 8083)
```

---

## Stack Tecnológica

| Categoria | Tecnologias |
| :--- | :--- |
| **Linguagens** | Java 21, Kotlin 2.4 |
| **Framework** | Spring Boot 4.1 (Web MVC, Data JPA, Validation, Kafka, Data Redis, Spring Retry) |
| **Mensageria & CDC** | Apache Kafka (modo KRaft), Debezium Connect 2.7 (`pgoutput` + `EventRouter`) |
| **Bancos de Dados & Cache** | PostgreSQL 16 (3 instâncias isoladas), Redis 7, Flyway |
| **Infraestrutura & Build** | Docker, Docker Compose, Maven Wrapper (`mvnw`) |
| **Testes** | JUnit 5, Spring Boot Test (testes unitários, conectividade e CDC) |

---

## Como Executar Localmente

### Pré-requisitos

- **Java 21** (JDK)
- **Docker** e **Docker Compose**
- `curl` (ou Insomnia/Postman) para registrar o conector Debezium e testar os endpoints

### 1. Configurar variáveis de ambiente

Copie o arquivo de exemplo na raiz do projeto:

```bash
cp .env.example .env
```

### 2. Subir a infraestrutura com Docker Compose

```bash
docker compose up -d
```

Isso iniciará os containers: `postgres-endpoint` (`5432`), `postgres-events` (`5433` com `wal_level=logical`), `postgres-process` (`5434`), `redis` (`6379`), `kafka` (`9092`) e `debezium` (`8084`).

### 3. Iniciar os microsserviços

Em três terminais separados, execute cada serviço (o Flyway aplicará as migrações automaticamente na subida):

```bash
# Terminal 1 — Endpoint Service (porta 8081)
cd endpoint
./mvnw spring-boot:run

# Terminal 2 — Events Service (porta 8082)
cd events
./mvnw spring-boot:run

# Terminal 3 — Process Service (porta 8083)
cd process
./mvnw spring-boot:run
```

> No Windows, utilize `.\mvnw.cmd spring-boot:run`.

### 4. Registrar o conector Debezium

Com o serviço `events` já iniciado (tabelas criadas) e o Debezium pronto na porta `8084`, registre o conector PostgreSQL:

```bash
curl -X POST http://localhost:8084/connectors \
  -H "Content-Type: application/json" \
  -d @events/debezium-postgres-connector.json
```

Para verificar o status do conector:

```bash
curl http://localhost:8084/connectors/events-postgres-connector/status
```

---

## Principais Endpoints

### Endpoint Service (`http://localhost:8081/v1/endpoints`)

| Método | Rota | Descrição |
| :--- | :--- | :--- |
| `POST` | `/v1/endpoints` | Cadastra um novo endpoint de webhook e seus eventos inscritos |
| `GET` | `/v1/endpoints` | Lista endpoints paginados (aceita `?active=true\|false`) |
| `GET` | `/v1/endpoints/trash` | Lista endpoints na lixeira (*soft delete*) |
| `GET` | `/v1/endpoints/{id}` | Busca endpoint por ID |
| `GET` | `/v1/endpoints/by-event/{event}` | Retorna apenas as URLs ativas inscritas em um evento |
| `PUT` | `/v1/endpoints/{id}` | Atualiza dados de um endpoint |
| `DELETE` | `/v1/endpoints/{id}` | Move para a lixeira se ativo; remove permanentemente se já estiver na lixeira |
| `PATCH` | `/v1/endpoints/{id}/restore` | Restaura um endpoint da lixeira |
| `DELETE` | `/v1/endpoints/{id}/hard` | Exclusão permanente direta |

### Events Service (`http://localhost:8082/v1/events`)

| Método | Rota | Descrição |
| :--- | :--- | :--- |
| `POST` | `/v1/events` | Registra um novo evento e grava na tabela `outbox_events` na mesma transação |
| `GET` | `/v1/events` | Lista eventos paginados (aceita `?eventType=...&page=0&size=20`) |
| `GET` | `/v1/events/{id}` | Busca evento por UUID |

### Process Service — DLQ (`http://localhost:8083/api/dlq`)

| Método | Rota | Descrição |
| :--- | :--- | :--- |
| `GET` | `/api/dlq` | Lista eventos na DLQ com paginação e filtros (`status`, `processId`, `url`, `type`, `failedAtStart`, `failedAtEnd`) |
| `POST` | `/api/dlq/{id}/retry` | Reenvia um registro específico da DLQ para o tópico de retry (`eventDLQ-retry`) |
| `POST` | `/api/dlq/retry` | Reenvia em lote todos os registros pendentes (`TO_PROCESS`) da DLQ |

---

## Testes

Cada microsserviço possui sua própria suíte de testes automatizados (serviços, controllers, banco de dados, retry e CDC):

```bash
cd endpoint && ./mvnw test
cd events && ./mvnw test
cd process && ./mvnw test
```
