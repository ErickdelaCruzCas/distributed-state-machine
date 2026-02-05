# Implementation Plan: Distributed State Machine Platform

## Reformulated Phases (Progressive Learning Path)

**Context**: First Scala application - learning progression prioritized over speed.

**Strategy**: Each phase introduces **1 new concept** at a time.

---

### PHASE 0: Project Bootstrap (Scala Fundamentals)
**Goal**: Compile pure Scala code, learn language basics - NO infrastructure yet

**Deliverables**:
- ✅ sbt multi-module project structure:
  ```
  domain/          # Pure Scala (no dependencies)
  effects/         # ZIO basics
  build.sbt        # Module definitions
  ```
- ✅ Domain model: Payment ADTs (pure Scala)
  ```scala
  enum PaymentState:
    case Pending(amount: Money)
    case Authorized(authCode: AuthCode, amount: Money)
    case Captured(txId: TransactionId, amount: Money)
    case Failed(reason: FailureReason)
  ```
- ✅ Pure state transition functions
  ```scala
  def authorize(state: Pending, code: AuthCode): Either[PaymentError, Authorized]
  def capture(state: Authorized): Either[PaymentError, Captured]
  ```
- ✅ ZIO Test setup + domain tests passing
- ✅ Makefile (compile, test, format, clean)
- ✅ Config files: `.gitignore`, `.scalafmt.conf`, `.editorconfig`
- ✅ Documentation: README.md, CLAUDE.md, TRADEOFFS.md

**What's NOT included**:
- ❌ Docker / Docker Compose
- ❌ PostgreSQL
- ❌ Temporal
- ❌ gRPC (yet)

**Learning focus**:
- **Scala 3 syntax**: enums, opaque types, union types
- **ADT modeling**: Make impossible states unrepresentable
- **Refined types (iron)**: Compile-time validation
- **Pure functions**: No side effects in domain
- **Property-based testing**: ScalaCheck + ZIO Test
- **ZIO Test basics**: Assertions, generators, properties
- **sbt basics**: Compile, test, dependencies

**Validation**:
```bash
make compile   # sbt compile → success
make test      # domain tests pass (10+ tests)
make format    # scalafmt applied
```

**Success criteria**:
- ✅ Understand Scala 3 enums vs Java enums
- ✅ Can write exhaustive pattern matching
- ✅ Understand Either[Error, Success]
- ✅ Understand refined types (iron) for validation
- ✅ Can write property-based tests with ScalaCheck
- ✅ Understand union types (`A | B`) for error handling
- ✅ Comfortable with sbt commands
- ✅ 5+ example tests + 3+ property tests passing

---

### PHASE 1.1: In-Memory Workflow + gRPC API (Tagless Final)
**Goal**: End-to-end workflow WITHOUT external dependencies (no DB, no Temporal)

**Deliverables**:
- ✅ `workflow-engine` module:
  - **Tagless Final abstraction** (PaymentService[F[_]])
  - In-memory implementation (ZIO)
  - Test implementation (pure/Id)

  ```scala
  // Tagless Final abstraction - effect-agnostic
  trait PaymentService[F[_]]:
    def initiate(amount: Money, timestamp: Instant): F[PaymentId]
    def authorize(id: PaymentId, code: AuthCode, timestamp: Instant): F[Unit]
    def capture(id: PaymentId, txId: TransactionId, timestamp: Instant): F[Unit]
    def getState(id: PaymentId): F[PaymentState]

  // ZIO implementation (production)
  class ZIOInMemoryPaymentService(
    paymentsRef: Ref[Map[PaymentId, PaymentState]]
  ) extends PaymentService[Task]:

    def initiate(amount: Money, timestamp: Instant): Task[PaymentId] =
      for
        id <- ZIO.succeed(PaymentId.random())
        payment = PaymentState.Pending(id, amount, timestamp)
        _ <- paymentsRef.update(_ + (id -> payment))
      yield id

    def authorize(id: PaymentId, code: AuthCode, timestamp: Instant): Task[Unit] =
      paymentsRef.modify { payments =>
        payments.get(id) match
          case Some(pending: PaymentState.Pending) =>
            val authorized = PaymentState.Authorized(id, pending.amount, code, timestamp)
            ((), payments + (id -> authorized))
          case _ =>
            ((), payments)  // Or throw error
      }

    // ... other methods

  object ZIOInMemoryPaymentService:
    val layer: ZLayer[Any, Nothing, PaymentService[Task]] =
      ZLayer {
        for
          ref <- Ref.make(Map.empty[PaymentId, PaymentState])
        yield new ZIOInMemoryPaymentService(ref)
      }

  // Test implementation (pure, for unit tests)
  class TestPaymentService extends PaymentService[Id]:
    private var payments = Map.empty[PaymentId, PaymentState]

    def initiate(amount: Money, timestamp: Instant): PaymentId =
      val id = PaymentId.random()
      payments = payments + (id -> PaymentState.Pending(id, amount, timestamp))
      id

    // ... pure implementation for testing
  ```
- ✅ `api` module:
  - gRPC service definitions (protobuf)
  - PaymentService implementation
  - 4 endpoints: initiate, authorize, capture, getState
- ✅ ZIO effects with typed errors
- ✅ Integration tests (in-memory, no containers)
- ✅ Demo script: `./demo-payment.sh` (uses grpcurl)

**Learning focus**:
- **Tagless Final pattern**: `F[_]` abstraction for effects
- **ZIO Ref**: Concurrent state management
- **ZIO Layers**: Dependency injection
- **gRPC + Protobuf**: Service definitions
- **ScalaPB**: Code generation from .proto files
- **ZIO error channel**: ZIO[R, E, A] with typed errors
- **Union types in ZIO**: `ZIO[R, PaymentError | InfraError, A]`
- **Testing abstractions**: Pure implementations for unit tests

**Validation**:
```bash
# Terminal 1
sbt "api/run"  # Start gRPC server

# Terminal 2
./demo-payment.sh
# Output:
# ✅ Payment initiated: pay-123
# ✅ Payment authorized
# ✅ Payment captured
# ✅ Final state: Captured
```

**Success criteria**:
- ✅ gRPC server runs locally
- ✅ Can make gRPC calls (grpcurl or client)
- ✅ Payment workflow works end-to-end
- ✅ Understand ZIO Ref for state management
- ✅ Understand Tagless Final abstraction
- ✅ Can test service with pure `Id` implementation
- ✅ Understand ZIO Layers for DI

**Update after Phase 1.1**:
- CLAUDE.md: Add run commands, gRPC examples
- README.md: Add in-memory architecture diagram

---

### PHASE 1.2: Add PostgreSQL Persistence
**Goal**: Replace in-memory storage with PostgreSQL - learn DB + ZIO Layers

**Deliverables**:
- ✅ Docker Compose: **PostgreSQL only** (no Temporal yet)
- ✅ `persistence` module:
  - CRUD repository (Quill or Doobie + ZIO)
  - Schema:
    ```sql
    CREATE TABLE payments (
      id UUID PRIMARY KEY,
      state VARCHAR(50) NOT NULL,
      amount DECIMAL(19,4) NOT NULL,
      auth_code VARCHAR(255),
      tx_id VARCHAR(255),
      created_at TIMESTAMPTZ NOT NULL,
      updated_at TIMESTAMPTZ NOT NULL
    );
    ```
  - Migration scripts (Flyway)
- ✅ Replace InMemoryPaymentService → PostgresPaymentService
- ✅ ZIO Layers for dependency injection:
  ```scala
  val dbLayer: ZLayer[Any, Throwable, DataSource]
  val repoLayer: ZLayer[DataSource, Throwable, PaymentRepository]
  val serviceLayer: ZLayer[PaymentRepository, Nothing, PaymentService]
  ```
- ✅ TestContainers integration tests
- ✅ Makefile: `make db-up`, `make db-migrate`, `make db-down`

**Learning focus**:
- Docker Compose basics
- PostgreSQL with Scala (Quill/Doobie)
- ZIO Layers (dependency injection)
- TestContainers for testing
- Database migrations (Flyway)

**Validation**:
```bash
make db-up       # Start PostgreSQL
make db-migrate  # Run migrations
sbt "api/run"    # Start server (now with DB)
./demo-payment.sh # Same demo, but persisted to DB

# Verify in DB
docker exec -it postgres psql -U postgres -d payments -c "SELECT * FROM payments;"
```

**Success criteria**:
- Docker Compose works
- Can query PostgreSQL from app
- Understand ZIO Layers
- Tests with TestContainers pass

**Update after Phase 1.2**:
- CLAUDE.md: Add DB commands, migration guide
- TRADEOFFS.md: Document Quill vs Doobie choice

---

### PHASE 1.3: Add Temporal Orchestration
**Goal**: Replace manual workflow logic with Temporal - learn distributed orchestration

**Deliverables**:
- ✅ Docker Compose: PostgreSQL + **Temporal Server**
- ✅ `temporal-adapter` module:
  - Temporal workflow definition
  ```scala
  @WorkflowInterface
  trait PaymentWorkflow:
    @WorkflowMethod
    def execute(request: InitiatePaymentRequest): PaymentResult

  class PaymentWorkflowImpl extends PaymentWorkflow:
    def execute(request: InitiatePaymentRequest): PaymentResult =
      val authResult = Workflow.executeActivity(authorizeActivity, ...)
      val captureResult = Workflow.executeActivity(captureActivity, ...)
      PaymentResult(...)
  ```
  - Activities (authorize, capture)
  - Temporal client integration
- ✅ `WorkflowEngine` trait abstraction:
  ```scala
  trait WorkflowEngine[F[_]]:
    def executePayment(amount: Money): F[WorkflowId]
    def getWorkflowState(id: WorkflowId): F[PaymentState]
  ```
- ✅ Temporal UI access (http://localhost:8233)
- ✅ Migration: PostgresPaymentService → TemporalPaymentService
- ✅ Tests with Temporal TestServer

**Learning focus**:
- Temporal concepts (workflows, activities, workers)
- Temporal Java SDK with Scala
- Durable execution semantics
- Temporal UI for debugging
- Why Temporal vs manual orchestration

**Validation**:
```bash
make temporal-up  # Start PostgreSQL + Temporal
sbt "api/run"     # Start server with Temporal

./demo-payment.sh
# Same workflow, but orchestrated by Temporal

# Open Temporal UI
open http://localhost:8233
# See workflow execution, event history
```

**Success criteria**:
- Temporal Server runs
- Can see workflows in Temporal UI
- Workflow executes successfully
- Understand Temporal workflow vs activity
- Can debug workflow in UI

**Update after Phase 1.3**:
- CLAUDE.md: Add Temporal commands, workflow debugging
- TRADEOFFS.md: Document why Temporal (vs manual orchestration)
- README.md: Update architecture with Temporal

---

---

### PHASE 2: Event Sourcing + CQRS + Outbox Pattern
**Goal**: Production-grade event sourcing with CQRS read models and guaranteed event delivery

**Deliverables**:

#### 2.1: Event Sourcing Foundation
- ✅ Migrate from state table to event log
- ✅ Event store implementation (append-only events table)
- ✅ Replay engine (events → current state)
- ✅ Event versioning infrastructure
- ✅ Snapshot optimization
- ✅ Migration script: CRUD data → events

#### 2.2: CQRS (Command Query Responsibility Segregation)
**Problem**: Queries on event store are slow (need to replay all events)

**Solution**: Separate write model (events) from read models (projections)

```scala
// Write side (events)
trait EventStore:
  def append(event: PaymentEvent): Task[SequenceNumber]
  def getEvents(workflowId: WorkflowId): Task[List[PaymentEvent]]

// Read side (projections)
trait PaymentQueryService:
  def getById(id: PaymentId): Task[Option[PaymentSummary]]
  def getPendingPayments(since: Instant): Task[List[PaymentSummary]]
  def getByStatus(status: PaymentStatus): Task[List[PaymentSummary]]

// Read model
case class PaymentSummary(
  id: PaymentId,
  status: PaymentStatus,  // Pending | Authorized | Captured
  amount: Money,
  createdAt: Instant,
  updatedAt: Instant
)

// Projection builder (event consumer)
trait PaymentProjection:
  def handle(event: PaymentEvent): Task[Unit]

class PaymentSummaryProjection(repo: ReadModelRepository) extends PaymentProjection:
  def handle(event: PaymentEvent): Task[Unit] = event match
    case PaymentInitiated(id, amount, timestamp) =>
      repo.upsert(PaymentSummary(id, Pending, amount, timestamp, timestamp))

    case PaymentAuthorized(id, _, timestamp) =>
      repo.updateStatus(id, Authorized, timestamp)

    case PaymentCaptured(id, _, timestamp) =>
      repo.updateStatus(id, Captured, timestamp)
```

**Database schema**:
```sql
-- Write model (events)
CREATE TABLE events (
  sequence_number BIGSERIAL PRIMARY KEY,
  workflow_id UUID NOT NULL,
  event_type VARCHAR(255) NOT NULL,
  event_version INT NOT NULL,
  payload JSONB NOT NULL,
  metadata JSONB NOT NULL,
  timestamp TIMESTAMPTZ NOT NULL,
  correlation_id UUID NOT NULL
);

CREATE INDEX idx_events_workflow_id ON events(workflow_id);
CREATE INDEX idx_events_timestamp ON events(timestamp);

-- Write model (snapshots)
CREATE TABLE snapshots (
  workflow_id UUID PRIMARY KEY,
  sequence_number BIGINT NOT NULL,
  state JSONB NOT NULL,
  created_at TIMESTAMPTZ NOT NULL
);

-- Read model (projection - optimized for queries)
CREATE TABLE payment_summary (
  id UUID PRIMARY KEY,
  status VARCHAR(50) NOT NULL,
  amount DECIMAL(19,4) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_payment_status ON payment_summary(status);
CREATE INDEX idx_payment_created_at ON payment_summary(created_at);
CREATE INDEX idx_payment_updated_at ON payment_summary(updated_at);
```

#### 2.3: Transactional Outbox Pattern
**Problem**: Dual-write (write to DB + publish to Kafka) can lose events if Kafka fails

**Solution**: Write event + outbox entry in SINGLE transaction, background worker publishes

```sql
-- Outbox table (guarantees event delivery)
CREATE TABLE outbox (
  id BIGSERIAL PRIMARY KEY,
  event_id BIGINT NOT NULL REFERENCES events(sequence_number),
  event_type VARCHAR(255) NOT NULL,
  payload JSONB NOT NULL,
  published BOOLEAN DEFAULT FALSE,
  published_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_outbox_unpublished ON outbox (created_at)
  WHERE published = FALSE;
```

```scala
// Append event + outbox in single transaction
def appendEventWithOutbox(event: PaymentEvent): Task[Unit] =
  transactionally {
    for
      seqNum <- eventStore.append(event)
      _      <- readModelRepo.updateProjection(event)  // Update read model
      _      <- outbox.insert(OutboxEntry(
                  eventId = seqNum,
                  eventType = event.getClass.getSimpleName,
                  payload = event.toJson,
                  published = false
                ))
    yield ()
  }

// Outbox worker (Temporal workflow or background ZIO fiber)
def outboxWorker: Task[Unit] =
  Schedule.spaced(1.second).forever {
    for
      pending <- outbox.fetchUnpublished(limit = 100)
      _ <- ZIO.foreachPar(pending) { entry =>
            kafkaProducer.publish(entry.payload)
              .retry(Schedule.exponential(100.millis) && Schedule.recurs(5))
              .flatMap(_ => outbox.markPublished(entry.id))
              .catchAll(err =>
                // Log error, will retry in next iteration
                ZIO.logError(s"Failed to publish outbox entry ${entry.id}: $err")
              )
          }
    yield ()
  }
```

**Architecture**:
```
Command → Event Store (write) ──┐
                                 ├─ Single Transaction (ACID)
          Read Model (update) ───┤
                                 │
          Outbox (insert) ───────┘
                ↓
      Outbox Worker (polling)
                ↓
      Kafka/SNS (publish)
                ↓
      External Consumers (analytics, webhooks)
```

**Property tests**:
```scala
// Deterministic replay
property("replay is deterministic") =
  forAll(genEventSequence) { events =>
    val state1 = replay(events)
    val state2 = replay(events)
    state1 == state2
  }

// CQRS eventual consistency
property("read model eventually consistent with events") =
  forAll(genPaymentEvents) { events =>
    for
      _ <- events.traverse(appendEventWithOutbox)
      _ <- ZIO.sleep(100.millis)  // Wait for projection
      readModel <- queryService.getById(events.head.paymentId)
      eventState = replay(events)
    yield readModel.status == eventState.status
  }

// Outbox guarantees
property("all events eventually published") =
  forAll(genEventSequence) { events =>
    for
      _ <- events.traverse(appendEventWithOutbox)
      _ <- outboxWorker.fork  // Start worker
      _ <- eventually(timeout = 5.seconds) {
            outbox.countUnpublished.map(_ == 0)
          }
    yield true
  }
```

**Validation**:
- ✅ Replay test: Insert events manually, rebuild state
- ✅ Versioning test: V1 event → upcast to V2
- ✅ Performance: Replay 10k events < 5s (with snapshots)
- ✅ CQRS: Query 10k payments by status < 100ms (vs 5s+ with event replay)
- ✅ Outbox: Kill Kafka, verify events eventually published after recovery
- ✅ Property tests pass (determinism, consistency, delivery guarantees)

**Learning focus**:
- **Event sourcing**: Events as source of truth
- **CQRS**: Separate read/write models for performance
- **Transactional Outbox**: Guaranteed event delivery (at-least-once)
- **Eventual consistency**: Read models may lag behind writes
- **Event versioning + upcasting**: Schema evolution
- **Snapshot optimization**: Performance at scale
- **Property-based testing**: Laws and invariants

**Update after Phase 2**:
- CLAUDE.md: Add event schema, CQRS architecture, outbox worker commands
- TRADEOFFS.md: Document CQRS trade-offs, outbox pattern rationale
- README.md: Add CQRS architecture diagram

---

### PHASE 3: Production Hardening (Resilience Patterns)
**Goal**: Handle failures, retries, compensations, circuit breakers - learn production-grade resilience

**Deliverables**:

#### 3.1: Error Algebra with Union Types
  ```scala
  // Business errors (expected)
  enum PaymentError:
    case InsufficientFunds(required: Money, available: Money)
    case InvalidCard(reason: String)
    case FraudDetected(riskScore: Double)

  // Technical errors (infrastructure)
  enum InfraError:
    case DatabaseUnavailable(cause: Throwable)
    case NetworkTimeout(endpoint: String, duration: Duration)
    case TemporalWorkerDown(workerId: String)

  // Combined error type using Scala 3 union types
  type WorkflowError = PaymentError | InfraError

  // Service signature with union types
  trait PaymentService[F[_]]:
    def executePayment(amount: Money): F[Either[WorkflowError, PaymentId]]

    // Or using ZIO's error channel:
    // def executePayment(amount: Money): ZIO[Env, WorkflowError, PaymentId]
  ```

#### 3.2: Smart Retry Policies
```scala
val retryPolicy = Schedule.exponentialBackoff(100.millis, 2.0) &&
                  Schedule.recurs(5)

// Retry only on technical errors, fail fast on business errors
def smartRetry[R, A](
  io: ZIO[R, WorkflowError, A]
): ZIO[R, WorkflowError, A] =
  io.retryWhile {
    case _: InfraError => true  // Retry infrastructure failures
    case _: PaymentError => false  // Don't retry business logic failures
  }
```

#### 3.3: Circuit Breaker + Bulkhead (External Dependencies)
**Problem**: External service (Stripe API) failures cause cascading failures in our system

**Solution**: Circuit Breaker pattern + Bulkhead isolation

```scala
import zio.resilience.*

// Circuit Breaker configuration
val stripeCircuitBreaker = CircuitBreaker.make(
  trippingStrategy = CircuitBreaker.TrippingStrategy.failureRate(
    failureRateThreshold = 0.5,  // Open if 50%+ failures
    minimumThroughput = 10       // Need 10 calls to evaluate
  ),
  resetPolicy = Schedule.exponential(1.second, max = 60.seconds)
)

// Bulkhead (limit concurrent calls to external service)
val stripeBulkhead = Bulkhead.make(maxConcurrent = 10)

// Stripe client with resilience
trait StripeClient:
  def authorizePayment(
    paymentId: PaymentId,
    amount: Money
  ): Task[AuthCode]

class ResilientStripeClient(
  rawClient: StripeClient,
  circuitBreaker: CircuitBreaker,
  bulkhead: Bulkhead
) extends StripeClient:

  def authorizePayment(paymentId: PaymentId, amount: Money): Task[AuthCode] =
    val rawCall = rawClient.authorizePayment(paymentId, amount)

    rawCall
      .timeout(5.seconds)  // Individual request timeout
      .retry(
        Schedule.exponential(100.millis) &&
        Schedule.recurs(3)
      )
      .bulkhead(bulkhead)
      .circuitBreaker(circuitBreaker)
      .catchAll {
        case _: CircuitBreakerOpen =>
          // Circuit is open, fail fast
          ZIO.fail(PaymentProviderUnavailable("Stripe circuit breaker open"))

        case _: BulkheadRejection =>
          // Too many concurrent requests
          ZIO.fail(TooManyRequests("Stripe bulkhead full"))

        case ex: TimeoutException =>
          ZIO.fail(PaymentProviderTimeout("Stripe timeout", ex))
      }
```

**Architecture**:
```
Payment Service
    ↓
Circuit Breaker (Stripe)
  State: CLOSED → OPEN → HALF_OPEN
  Failure threshold: 50%
  Reset after: 30s
    ↓
Bulkhead (max 10 concurrent)
    ↓
Stripe API
```

**Observability**:
```scala
// Metrics
circuitBreakerState.set(circuitBreaker.state)  // CLOSED/OPEN/HALF_OPEN
bulkheadUtilization.set(bulkhead.currentCount / bulkhead.maxConcurrent)
stripeApiFailureRate.increment()
```

#### 3.4: Saga Pattern for Compensations
```scala
// Saga orchestrator
def paymentSaga(amount: Money): ZIO[Env, WorkflowError, PaymentId] =
  for
    // Step 1: Reserve funds
    paymentId <- reserveFunds(amount)
                   .onError(_ => ZIO.logError(s"Failed to reserve funds"))

    // Step 2: Authorize with Stripe
    authCode <- authorizeWithStripe(paymentId, amount)
                  .onError(_ =>
                    // Compensate: release reserved funds
                    releaseFunds(paymentId).orDie
                  )

    // Step 3: Capture payment
    _ <- capturePayment(paymentId, authCode)
           .onError(_ =>
             // Compensate: refund via Stripe + release funds
             (refundStripe(authCode) *> releaseFunds(paymentId)).orDie
           )
  yield paymentId
```

#### 3.5: Chaos Engineering / Failure Injection
```scala
// Failure injection for testing
trait FailureInjector:
  def maybeInjectFailure[A](operation: Task[A]): Task[A]

class ChaosFailureInjector(failureRate: Double) extends FailureInjector:
  def maybeInjectFailure[A](operation: Task[A]): Task[A] =
    Random.nextDouble.flatMap { random =>
      if random < failureRate then
        ZIO.fail(new RuntimeException("Injected chaos failure"))
      else
        operation
    }

// Tests
test("payment survives database failures") {
  val chaosDb = new ChaosFailureInjector(failureRate = 0.3)

  // Run 100 payments with 30% DB failure rate
  // Should eventually succeed via retries
  val results = ZIO.collectAll(
    List.fill(100)(processPaymentWithRetry(Money.unsafe(100)))
  )

  results.map(_.count(_.isSuccess) should be > 90)
}
```

#### 3.6: TestContainers Integration Tests
```scala
// Integration test with real PostgreSQL + Temporal
object PaymentIntegrationSpec extends ZIOSpecDefault:

  val postgresContainer = PostgreSQLContainer.Def().start()
  val temporalContainer = GenericContainer.Def("temporalio/auto-setup:latest").start()

  test("full payment workflow with database failures") {
    for
      // Start containers
      postgres <- ZIO.service[PostgreSQLContainer]
      temporal <- ZIO.service[TemporalContainer]

      // Initialize services
      service <- PaymentService.make

      // Execute payment
      paymentId <- service.initiatePayment(Money.unsafe(100))

      // CHAOS: Kill postgres mid-transaction
      _ <- ZIO.succeed(postgres.stop())
      _ <- ZIO.sleep(1.second)
      _ <- ZIO.succeed(postgres.start())

      // Should recover and complete
      _ <- eventually(timeout = 30.seconds) {
            service.getPaymentStatus(paymentId).map(_ == Captured)
          }
    yield assertTrue(true)
  }
```

**Validation**:
- ✅ Circuit breaker: Stripe down → circuit opens → fail fast
- ✅ Bulkhead: 100 concurrent requests → only 10 to Stripe, 90 rejected
- ✅ Retry: Transient DB failure → retries succeed
- ✅ Saga: Payment authorization fails → funds released (compensation)
- ✅ Chaos: Kill Postgres mid-workflow → Temporal recovers, workflow completes
- ✅ Property tests: Retries eventually succeed for transient failures

**Learning focus**:
- **Union types for errors**: Smart retry based on error type
- **Circuit Breaker**: Prevent cascading failures
- **Bulkhead**: Resource isolation
- **Saga pattern**: Compensating transactions
- **Chaos engineering**: Proactive failure testing
- **TestContainers**: Real infrastructure in tests

**Validation**:
- Test: Kill postgres mid-transaction → retry succeeds
- Test: Temporal worker restart → workflow resumes
- Test: Payment fails → automatic refund compensation

**Learning focus**:
- Error modeling (business vs technical errors)
- ZIO retry policies
- Saga pattern for compensations
- Chaos engineering basics
- TestContainers for failure testing

**Update after Phase 3**:
- CLAUDE.md: Add error handling patterns, failure testing
- TRADEOFFS.md: Document retry/compensation strategies
- README.md: Add resilience guarantees

---

### PHASE 4: Observability & CI/CD
**Goal**: Observable system + automated pipeline - learn monitoring & automation

**Deliverables**:
- OpenTelemetry integration (traces + metrics)
- Structured logging with correlation IDs
- Prometheus metrics endpoint
- Grafana dashboard (basic)
- GitHub Actions pipeline:
  - Lint (scalafmt check)
  - Test (unit + integration with testcontainers)
  - Build Docker image
  - Push to registry (GitHub Container Registry)
- Performance benchmarks (JMH)

**Metrics**:
- `payment_state_transitions_total{from, to}`
- `payment_duration_seconds{state}`
- `payment_errors_total{error_type}`

**Validation**:
- Trigger payment → see trace in Jaeger
- Check metrics in Prometheus
- GitHub PR → CI runs automatically

**Learning focus**:
- OpenTelemetry (traces, metrics, logs)
- Prometheus + Grafana
- GitHub Actions (CI/CD)
- Performance benchmarking (JMH)
- SLOs and monitoring

**Update after Phase 4**:
- CLAUDE.md: Add observability setup, CI commands, metrics guide
- TRADEOFFS.md: Document monitoring tool choices
- README.md: Add monitoring + CI/CD section

---

### PHASE 5: Kubernetes & GKE Deployment (with Terraform)
**Goal**: Production deployment to GKE - learn cloud-native deployment + Infrastructure as Code

**Deliverables**:

#### 5.1: Terraform Infrastructure
- ✅ `terraform/` directory structure:
  ```
  terraform/
  ├── environments/
  │   ├── dev/
  │   │   ├── main.tf
  │   │   ├── variables.tf
  │   │   └── terraform.tfvars
  │   └── prod/
  ├── modules/
  │   ├── gke-cluster/
  │   ├── cloudsql/
  │   ├── vpc/
  │   └── iam/
  └── README.md
  ```
- ✅ GKE cluster creation:
  - Node pools (with autoscaling)
  - VPC network
  - Firewall rules
- ✅ CloudSQL PostgreSQL instance:
  - High availability (multi-zone)
  - Automated backups
  - Private IP
- ✅ IAM roles and service accounts:
  - Workload Identity for pods
  - Least privilege access
- ✅ Cloud Storage buckets (for backups, logs)
- ✅ Load balancer + static IP
- ✅ Terraform state backend (GCS)

#### 5.2: Kubernetes Manifests + Helm
- ✅ Kubernetes manifests:
  - Deployment (payment-service, replicas: 3)
  - Service (ClusterIP + LoadBalancer)
  - ConfigMap (app config)
  - Secret (DB credentials via Workload Identity)
  - HorizontalPodAutoscaler
  - PodDisruptionBudget
- ✅ Helm chart (`helm/payment-service/`):
  - Chart.yaml
  - values.yaml (dev, prod)
  - Templates (deployment, service, ingress)
- ✅ Temporal deployment options:
  - Option A: Temporal Cloud (managed, recommended)
  - Option B: Self-hosted via Helm chart
- ✅ Ingress with TLS:
  - Cert-manager for Let's Encrypt
  - HTTPS termination
  - gRPC routing
- ✅ Monitoring stack:
  - Prometheus (metrics)
  - Grafana (dashboards)
  - Loki (logs - optional)

#### 5.3: CI/CD Integration
- ✅ GitHub Actions workflow for Terraform:
  ```yaml
  terraform-plan:   # On PR
  terraform-apply:  # On merge to main
  ```
- ✅ GitHub Actions workflow for K8s deploy:
  ```yaml
  build-image → push-to-gcr → helm-upgrade
  ```
- ✅ Blue/Green or Canary deployment strategy

**Infrastructure Architecture**:
```
GCP Project
├── VPC Network (terraform-managed)
│   ├── GKE Cluster
│   │   ├── payment-service (3 replicas, HPA)
│   │   ├── temporal-workers (if self-hosted)
│   │   ├── prometheus
│   │   └── grafana
│   └── CloudSQL PostgreSQL (private IP, HA)
├── Cloud Storage (backups, logs)
├── Load Balancer (static IP, TLS)
└── IAM (service accounts, workload identity)
```

**Terraform Workflow**:
```bash
# Initialize Terraform
cd terraform/environments/dev
terraform init

# Plan changes
terraform plan

# Apply infrastructure
terraform apply

# Get GKE credentials
gcloud container clusters get-credentials payment-cluster --region us-central1

# Deploy application with Helm
helm upgrade --install payment-service ../../helm/payment-service \
  -f values-dev.yaml
```

**Validation**:
```bash
# Infrastructure provisioned
terraform output  # See cluster endpoint, DB connection

# Deploy to GKE
kubectl get pods -n payment-system  # All running

# Hit public endpoint
grpcurl -d '{"amount": 100}' \
  payments.yourdomain.com:443 \
  payment.v1.PaymentService/InitiatePayment

# Scale test
hey -n 10000 -c 100 https://payments.yourdomain.com/health

# Verify autoscaling
kubectl get hpa -n payment-system
```

**Learning focus**:
- **Terraform basics**: Resources, modules, state management
- **GCP services**: GKE, CloudSQL, VPC, IAM
- **Kubernetes fundamentals**: Pods, Deployments, Services, Ingress
- **Helm charts**: Templating, values, releases
- **Workload Identity**: Secure pod authentication to GCP services
- **Infrastructure as Code**: Declarative infrastructure, drift detection
- **Production deployment**: Rolling updates, health checks, autoscaling

**Cost considerations**:
- GKE cluster: ~$150-300/month (3 nodes, e2-standard-4)
- CloudSQL: ~$100-200/month (db-n1-standard-2, HA)
- Load Balancer: ~$20/month
- **Total**: ~$300-500/month (dev environment)
- **Optimization**: Use smaller instances for dev, autoscaling for prod

**Update after Phase 5**:
- CLAUDE.md: Add Terraform commands, K8s deployment guide, troubleshooting
- TRADEOFFS.md: Document Terraform vs Pulumi, GCP vs AWS, CloudSQL vs self-hosted
- README.md: Add production architecture diagram, cost estimates

---

## Progressive Learning Path Summary

| Phase | New Concept | Complexity | Prerequisites |
|-------|-------------|------------|---------------|
| **0** | Scala 3 + sbt | Low | None - start here |
| **1.1** | ZIO + gRPC | Medium | Phase 0 |
| **1.2** | PostgreSQL + Layers | Medium | Phase 1.1 |
| **1.3** | Temporal | High | Phase 1.2 |
| **2** | Event Sourcing | High | Phase 1.3 |
| **3** | Error Handling | Medium | Phase 2 |
| **4** | Observability | Medium | Phase 3 |
| **5** | Terraform + K8s | High | Phase 4 |

**Key principle**: Master each concept before adding the next.

---

## Critical Files (per phase)

**Phase 0**:
- `build.sbt` - Multi-module setup
- `project/plugins.sbt` - sbt plugins
- `domain/src/main/scala/io/statespace/domain/model/Payment.scala` - ADTs
- `domain/src/main/scala/io/statespace/domain/transitions/PaymentTransitions.scala` - Pure functions
- `domain/src/test/scala/io/statespace/domain/PaymentSpec.scala` - Domain tests
- `Makefile` - Developer commands

**Phase 1.1**:
- `workflow-engine/src/main/scala/io/statespace/workflow/InMemoryPaymentService.scala` - In-memory storage
- `api/src/main/protobuf/payment.proto` - gRPC definitions
- `api/src/main/scala/io/statespace/api/grpc/PaymentServiceImpl.scala` - gRPC server
- `demo-payment.sh` - Demo script

**Phase 1.2**:
- `docker-compose.yml` - PostgreSQL
- `persistence/src/main/resources/db/migration/V1__create_payments.sql` - Flyway migration
- `persistence/src/main/scala/io/statespace/persistence/PaymentRepository.scala` - CRUD repo
- `workflow-engine/src/main/scala/io/statespace/workflow/PostgresPaymentService.scala` - DB-backed service

**Phase 1.3**:
- `docker-compose.yml` - Add Temporal
- `temporal-adapter/src/main/scala/io/statespace/temporal/PaymentWorkflow.scala` - Temporal workflow
- `temporal-adapter/src/main/scala/io/statespace/temporal/PaymentActivities.scala` - Activities
- `workflow-engine/src/main/scala/io/statespace/workflow/api/WorkflowEngine.scala` - Abstraction

**Phase 2**:
- `persistence/src/main/scala/io/statespace/persistence/EventStore.scala` - Event sourcing
- `persistence/src/main/scala/io/statespace/persistence/replay/ReplayEngine.scala` - Deterministic replay
- `persistence/src/main/scala/io/statespace/persistence/projections/PaymentProjection.scala` - CQRS read model
- `persistence/src/main/scala/io/statespace/persistence/outbox/OutboxWorker.scala` - Transactional outbox
- `persistence/src/main/resources/db/migration/V3__create_payment_summary.sql` - Read model schema
- `persistence/src/main/resources/db/migration/V4__create_outbox.sql` - Outbox schema

**Phase 3**:
- `effects/src/main/scala/io/statespace/effects/errors/Errors.scala` - Error algebra
- `effects/src/main/scala/io/statespace/effects/resilience/CircuitBreaker.scala` - Circuit breaker
- `effects/src/main/scala/io/statespace/effects/resilience/Bulkhead.scala` - Bulkhead pattern
- `effects/src/main/scala/io/statespace/effects/capabilities/Retry.scala` - Smart retry
- `effects/src/main/scala/io/statespace/effects/saga/PaymentSaga.scala` - Saga orchestration

**Phase 4**:
- `.github/workflows/ci.yml`
- `observability/src/main/scala/io/statespace/observability/tracing/Tracing.scala`

**Phase 5**:
- `terraform/environments/dev/main.tf` - GKE + CloudSQL infrastructure
- `terraform/modules/gke-cluster/main.tf` - Reusable GKE module
- `k8s/deployment.yaml` - Kubernetes manifests
- `helm/payment-service/Chart.yaml` - Helm chart
- `.github/workflows/terraform.yml` - Terraform CI/CD
- `.github/workflows/deploy-k8s.yml` - K8s deployment pipeline

---

## What Changes from Original Plan

**Original Plan** (too aggressive for first Scala app):
- Phase 0: Everything at once (sbt + Docker + PostgreSQL + Temporal)
- Phase 1: Complete MVP with all infrastructure

**New Plan** (progressive learning):
- Phase 0: Scala only (no infrastructure)
- Phase 1.1: + gRPC (in-memory)
- Phase 1.2: + PostgreSQL
- Phase 1.3: + Temporal

**Why This is Better**:
- ✅ **Learn one thing at a time**: Scala → ZIO → DB → Temporal
- ✅ **Working demo at each phase**: Can show progress incrementally
- ✅ **Less overwhelming**: Each phase is achievable in 1-3 days
- ✅ **Better understanding**: Master foundations before complexity
- ✅ **Easier debugging**: Know what broke (only 1 new thing per phase)

**Trade-offs**:
- ⚠️ More phases = more updates to docs
- ⚠️ Some throwaway code (in-memory → DB → Temporal)
- ⚠️ BUT: Worth it for learning and confidence

---

## Documentation Strategy

**3 Core Files** (simplified from original 5+ ADR files):

1. **README.md**: User-facing - architecture overview, quick start, roadmap
2. **CLAUDE.md**: Developer-facing - commands, conventions, module rules (updated each phase)
3. **TRADEOFFS.md**: Decision log - technical choices, rationale, trade-offs (updated each phase)

**Why this structure**:
- ✅ Single source of truth per concern
- ✅ Low maintenance overhead
- ✅ No duplication between docs
- ✅ Easy to keep in sync

**Update discipline**:
- After Phase 0: ✅ All three initialized
- After Phase 1: Update CLAUDE.md (API usage), TRADEOFFS.md (API decisions)
- After Phase 2: Update CLAUDE.md (replay commands), TRADEOFFS.md (event sourcing validation)
- After Phase 3: Update CLAUDE.md (error patterns), TRADEOFFS.md (resilience metrics)
- After Phase 4: Update CLAUDE.md (observability, CI), TRADEOFFS.md (tooling choices)
- After Phase 5: Update CLAUDE.md (K8s deployment), TRADEOFFS.md (cloud provider choice)

---

## Phase 0 Implementation Plan (Next Steps)

### Step 1: Initialize sbt Project
```bash
# Create project structure
mkdir -p domain/src/{main,test}/scala/io/statespace/domain/{model,transitions}
mkdir -p effects/src/{main,test}/scala/io/statespace/effects
mkdir -p project

# Create build.sbt
# Create project/build.properties
# Create project/plugins.sbt
```

### Step 2: Configure sbt Multi-Module
`build.sbt`:
```scala
ThisBuild / version := "0.1.0-SNAPSHOT"
ThisBuild / scalaVersion := "3.3.1"

lazy val root = (project in file("."))
  .aggregate(domain, effects)

lazy val domain = (project in file("domain"))
  .settings(
    name := "domain",
    libraryDependencies ++= Seq(
      // Refined types for compile-time validation (Scala 3)
      "io.github.iltotore" %% "iron" % "2.3.0",
      "io.github.iltotore" %% "iron-zio" % "2.3.0",

      // Testing
      "dev.zio" %% "zio-test" % "2.0.19" % Test,
      "dev.zio" %% "zio-test-sbt" % "2.0.19" % Test,
      "dev.zio" %% "zio-test-scalacheck" % "2.0.19" % Test,
      "org.scalacheck" %% "scalacheck" % "1.17.0" % Test
    )
  )

lazy val effects = (project in file("effects"))
  .dependsOn(domain)
  .settings(
    name := "effects",
    libraryDependencies ++= Seq(
      "dev.zio" %% "zio" % "2.0.19"
    )
  )
```

### Step 3: Create Domain Model (with Scala 3 Advanced Features)
`domain/src/main/scala/io/statespace/domain/model/Payment.scala`:
```scala
package io.statespace.domain.model

import java.util.UUID
import java.time.Instant
import io.github.iltotore.iron.*
import io.github.iltotore.iron.constraint.numeric.*
import io.github.iltotore.iron.constraint.string.*

// Refined types for compile-time validation
type PositiveDecimal = BigDecimal :| Positive
type NonEmptyString = String :| MinLength[1]

// Value objects with refined types
opaque type PaymentId = UUID
object PaymentId:
  def apply(uuid: UUID): PaymentId = uuid
  def random(): PaymentId = UUID.randomUUID()
  extension (id: PaymentId) def value: UUID = id

opaque type Money = PositiveDecimal
object Money:
  // Smart constructor with validation
  def apply(amount: BigDecimal): Either[String, Money] =
    amount.refineEither[Positive].left.map(_ => "Amount must be positive")

  // Unsafe constructor for compile-time known values
  def unsafe(amount: Double): Money =
    amount.asInstanceOf[Money]

  extension (m: Money)
    def value: BigDecimal = m
    def +(other: Money): Money = (m.value + other.value).asInstanceOf[Money]

// Non-empty strings
opaque type AuthCode = NonEmptyString
object AuthCode:
  def apply(value: String): Either[String, AuthCode] =
    value.refineEither[MinLength[1]].left.map(_ => "AuthCode cannot be empty")
  extension (code: AuthCode) def value: String = code

opaque type TransactionId = NonEmptyString
object TransactionId:
  def apply(value: String): Either[String, TransactionId] =
    value.refineEither[MinLength[1]].left.map(_ => "TransactionId cannot be empty")
  extension (id: TransactionId) def value: String = id

// States
enum PaymentState:
  case Pending(id: PaymentId, amount: Money, createdAt: Instant)
  case Authorized(id: PaymentId, amount: Money, authCode: AuthCode, authorizedAt: Instant)
  case Captured(id: PaymentId, amount: Money, txId: TransactionId, capturedAt: Instant)
  case Failed(id: PaymentId, reason: FailureReason, failedAt: Instant)

  // Extractors for common fields
  def id: PaymentId = this match
    case Pending(id, _, _) => id
    case Authorized(id, _, _, _) => id
    case Captured(id, _, _, _) => id
    case Failed(id, _, _) => id

  def amount: Option[Money] = this match
    case Pending(_, amount, _) => Some(amount)
    case Authorized(_, amount, _, _) => Some(amount)
    case Captured(_, amount, _, _) => Some(amount)
    case Failed(_, _, _) => None

// Business errors (expected failures)
enum FailureReason:
  case InsufficientFunds
  case InvalidCard
  case FraudDetected
  case NetworkError

// Domain errors using Scala 3 union types
enum PaymentError:
  case InvalidAmount(amount: BigDecimal)
  case InvalidTransition(from: String, to: String)
  case PaymentNotFound(id: PaymentId)
  case InvalidAuthCode(code: String)
  case InvalidTransactionId(id: String)

// Type alias for common error combinations (Scala 3 union types)
type DomainError = PaymentError
type ValidationError = PaymentError.InvalidAmount | PaymentError.InvalidAuthCode | PaymentError.InvalidTransactionId
```

### Step 4: Create Pure Transitions
`domain/src/main/scala/io/statespace/domain/transitions/PaymentTransitions.scala`:
```scala
package io.statespace.domain.transitions

import io.statespace.domain.model.*
import java.time.Instant

object PaymentTransitions:

  def authorize(
    state: PaymentState.Pending,
    authCode: AuthCode,
    timestamp: Instant
  ): Either[PaymentError, PaymentState.Authorized] =
    Right(PaymentState.Authorized(state.id, state.amount, authCode, timestamp))

  def capture(
    state: PaymentState.Authorized,
    txId: TransactionId,
    timestamp: Instant
  ): Either[PaymentError, PaymentState.Captured] =
    Right(PaymentState.Captured(state.id, state.amount, txId, timestamp))

  def fail(
    state: PaymentState,
    reason: FailureReason,
    timestamp: Instant
  ): PaymentState.Failed =
    val id = state match
      case s: PaymentState.Pending => s.id
      case s: PaymentState.Authorized => s.id
      case s: PaymentState.Captured => s.id
      case s: PaymentState.Failed => s.id
    PaymentState.Failed(id, reason, timestamp)
```

### Step 5: Write Tests (Example-Based + Property-Based)
`domain/src/test/scala/io/statespace/domain/PaymentSpec.scala`:
```scala
package io.statespace.domain

import zio.test.*
import zio.test.scalacheck.*
import org.scalacheck.{Gen, Arbitrary}
import io.statespace.domain.model.*
import io.statespace.domain.transitions.*
import java.time.Instant
import java.util.UUID

object PaymentGenerators:
  // Generators for property-based testing
  val genPositiveMoney: Gen[Money] =
    Gen.chooseNum(0.01, 1000000.0).map(d => Money.unsafe(d))

  val genPaymentId: Gen[PaymentId] =
    Gen.uuid.map(PaymentId.apply)

  val genAuthCode: Gen[AuthCode] =
    Gen.alphaNumStr.suchThat(_.nonEmpty).map(s => AuthCode(s).toOption.get)

  val genTransactionId: Gen[TransactionId] =
    Gen.alphaNumStr.suchThat(_.nonEmpty).map(s => TransactionId(s).toOption.get)

  val genInstant: Gen[Instant] =
    Gen.const(Instant.now())

  val genPendingPayment: Gen[PaymentState.Pending] = for
    id     <- genPaymentId
    amount <- genPositiveMoney
    time   <- genInstant
  yield PaymentState.Pending(id, amount, time)

  val genAuthorizedPayment: Gen[PaymentState.Authorized] = for
    id       <- genPaymentId
    amount   <- genPositiveMoney
    authCode <- genAuthCode
    time     <- genInstant
  yield PaymentState.Authorized(id, amount, authCode, time)

object PaymentSpec extends ZIOSpecDefault:
  import PaymentGenerators.*

  def spec = suite("PaymentTransitions")(

    // Example-based tests
    suite("Example-based tests")(
      test("authorize pending payment") {
        val amount = Money.unsafe(100.00)
        val pending = PaymentState.Pending(PaymentId.random(), amount, Instant.now())
        val authCode = AuthCode("auth-123").toOption.get

        val result = PaymentTransitions.authorize(pending, authCode, Instant.now())

        assertTrue(result.isRight)
      },

      test("capture authorized payment") {
        val amount = Money.unsafe(100.00)
        val authorized = PaymentState.Authorized(
          PaymentId.random(),
          amount,
          AuthCode("auth-123").toOption.get,
          Instant.now()
        )
        val txId = TransactionId("tx-456").toOption.get

        val result = PaymentTransitions.capture(authorized, txId, Instant.now())

        assertTrue(result.isRight)
      },

      test("cannot authorize non-pending payment") {
        val amount = Money.unsafe(100.00)
        val authorized = PaymentState.Authorized(
          PaymentId.random(),
          amount,
          AuthCode("auth-123").toOption.get,
          Instant.now()
        )
        val authCode = AuthCode("auth-456").toOption.get

        // This should be a type error, but for example:
        // PaymentTransitions.authorize(authorized, authCode, Instant.now())
        // Won't compile! Type safety wins.

        assertTrue(true)  // Type system prevents this
      }
    ),

    // Property-based tests
    suite("Property-based tests")(
      test("authorizing any pending payment always succeeds") {
        check(genPendingPayment, genAuthCode, genInstant) { (pending, authCode, timestamp) =>
          val result = PaymentTransitions.authorize(pending, authCode, timestamp)
          assertTrue(result.isRight)
        }
      },

      test("captured payment has same amount as pending") {
        check(genPendingPayment, genAuthCode, genTransactionId, genInstant) {
          (pending, authCode, txId, timestamp) =>
            val authorized = PaymentTransitions.authorize(pending, authCode, timestamp).toOption.get
            val captured = PaymentTransitions.capture(authorized, txId, timestamp).toOption.get

            assertTrue(captured.amount == pending.amount)
        }
      },

      test("payment id is preserved through all transitions") {
        check(genPendingPayment, genAuthCode, genTransactionId, genInstant) {
          (pending, authCode, txId, timestamp) =>
            val authorized = PaymentTransitions.authorize(pending, authCode, timestamp).toOption.get
            val captured = PaymentTransitions.capture(authorized, txId, timestamp).toOption.get

            assertTrue(
              pending.id == authorized.id &&
              authorized.id == captured.id
            )
        }
      },

      test("Money addition is associative") {
        check(genPositiveMoney, genPositiveMoney, genPositiveMoney) { (a, b, c) =>
          assertTrue((a + b) + c == a + (b + c))
        }
      }
    )
  )
```

### Step 6: Create Config Files

`.gitignore`:
```
target/
.bsp/
.idea/
*.class
*.log
.metals/
.vscode/
```

`.scalafmt.conf`:
```
version = "3.7.17"
runner.dialect = scala3
maxColumn = 120
```

`Makefile`:
```makefile
.PHONY: compile test format clean

compile:
	sbt compile

test:
	sbt test

format:
	sbt scalafmtAll

clean:
	sbt clean
```

### Step 7: Verify Everything Works
```bash
make compile  # Should succeed
make test     # Should pass
make format   # Should format code
```

---

## Success Criteria for Phase 0

**Compilation & Tests**:
- [ ] `sbt compile` succeeds with zero errors
- [ ] `sbt test` passes 5+ example tests
- [ ] `sbt test` passes 3+ property-based tests
- [ ] `make format` applies scalafmt

**Scala 3 Understanding**:
- [ ] Understand Scala 3 enums vs Java enums
- [ ] Understand opaque types vs case classes
- [ ] Understand union types (`A | B`) for error handling
- [ ] Understand refined types (iron) for compile-time validation
- [ ] Can write exhaustive pattern matching
- [ ] Understand pure functions vs side effects

**Testing Understanding**:
- [ ] Can write ScalaCheck generators
- [ ] Can write property-based tests
- [ ] Understand difference: example tests vs property tests
- [ ] Can use `check` with multiple generators

**Domain Completeness**:
- [ ] Domain model complete: States, Errors, Transitions
- [ ] All value objects use refined types
- [ ] All errors use union types
- [ ] All transitions are pure functions

**Documentation**:
- [ ] CLAUDE.md updated with Phase 0 learnings
- [ ] TRADEOFFS.md updated with Scala 3 choices

**Time estimate**: 2-3 days (learning Scala 3 advanced features + property testing)

---

## After Phase 0 Completion

Update documentation:
1. **CLAUDE.md**: Confirm Phase 0 complete, add build commands
2. **TRADEOFFS.md**: Add "Why Scala 3" section
3. **README.md**: Update status to Phase 1.1

Then proceed to Phase 1.1 (In-Memory Workflow + gRPC).
