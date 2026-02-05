# Technical Decisions & Trade-offs

> Living document tracking key technical decisions, rationale, and accepted trade-offs.
> Updated after each phase completion.

**Last Updated**: Phase 0 - Project Bootstrap

---

## Decision Log

### Build & Tooling

#### sbt over Bazel
**Context**: Need build tool for multi-module Scala 3 project

**Decision**: **sbt**

**Rationale**:
- ✅ Scala ecosystem standard - first-class support, mature tooling
- ✅ Superior IDE integration (IntelliJ, Metals) out of the box
- ✅ Lower learning curve for Scala developers
- ✅ Zinc incremental compilation optimized for Scala
- ✅ Rich plugin ecosystem (scalafmt, protobuf, assembly)

**vs Bazel**:
- ❌ Bazel excels at Google-scale polyglot monorepos (1000+ services)
- ❌ Our project: Scala-focused, <10 modules initially
- ❌ Bazel overhead (WORKSPACE, BUILD files) not justified at our scale
- ❌ Scala support via rules_scala is functional but not as mature

**Trade-offs Accepted**:
- ⚠️ Less hermetic builds than Bazel (mitigate: Docker-based CI, sbt-lock)
- ⚠️ No distributed build caching (not a bottleneck at our scale)
- ⚠️ If we add significant non-JVM components (Rust, Go), may reconsider

**Reconsider if**:
- Project grows to 50+ modules
- Add substantial non-JVM components
- Need build cache sharing across large distributed team

---

### Orchestration & Workflow Engine

#### Temporal.io over Custom Engine
**Context**: Need distributed workflow execution with idempotence, exactly-once semantics, retries, compensations, deterministic replay

**Decision**: **Temporal.io with abstraction layer**

**Rationale**:
- ✅ **Battle-tested at scale**: Netflix, Stripe, Coinbase production usage
- ✅ **Built-in features**: Deterministic replay, durable timers, saga compensations, versioning
- ✅ **Time-to-production**: 6-12 months saved vs building custom
- ✅ **Operational maturity**: Multi-DC replication, Temporal UI, debugging tools
- ✅ **Correctness guarantees**: Exactly-once semantics are notoriously hard to get right

**vs Custom Engine**:
- ❌ Building custom = reinventing distributed consensus, durable execution, event sourcing
- ❌ Operational burden: monitoring, debugging tools, edge case handling
- ❌ Opportunity cost: time better spent on domain-specific value

**Abstraction Strategy**:
```scala
// Domain-independent abstraction
trait WorkflowEngine[F[_]]:
  def execute[S, E, C](workflow: Workflow[S, E, C]): F[WorkflowId]
  def replay[S, E](workflowId: WorkflowId): F[List[E]]

// temporal-adapter module (isolated, swappable)
class TemporalWorkflowEngine extends WorkflowEngine[Task]
```

**Trade-offs Accepted**:
- ⚠️ External dependency (Temporal Server in infrastructure)
- ⚠️ Learning curve (team must understand Temporal concepts)
- ⚠️ Vendor coupling (mitigated by abstraction layer)
- ⚠️ Java SDK (will use Scala wrapper or gRPC directly)

**What We're NOT Doing**:
- ❌ Embedding Temporal SDK in domain model (stays pure)
- ❌ Using Temporal-specific annotations in business logic
- ❌ Letting Temporal concerns leak into domain

**Reconsider if**:
- Temporal licensing changes unfavorably
- Temporal becomes operational bottleneck (unlikely)
- Need workflow semantics incompatible with Temporal (very unlikely)

---

### Persistence & State Management

#### Event Sourcing + Snapshots over CRUD
**Context**: Need to persist workflow state with deterministic replay, auditability, versioning

**Decision**: **Event Sourcing with Snapshotting** (Phase 2)
*Note: Phase 1 MVP uses CRUD, migrate in Phase 2*

**Rationale**:
- ✅ **Deterministic replay**: Core requirement - rebuild any state from t=0
- ✅ **Complete audit trail**: Every state change recorded, immutable
- ✅ **Time travel queries**: "What was payment state at 2026-01-15 14:30?"
- ✅ **Event versioning**: Events immutable, version them explicitly, upcast on read
- ✅ **Debugging**: Replay events in test to reproduce production bugs
- ✅ **Analytics**: Event stream as source for ML/BI pipelines

**Snapshotting for Performance**:
- Snapshot every 100 events (tunable)
- Snapshot on workflow completion
- Keep last 3 snapshots for rollback
- Snapshots = derived data, NOT source of truth

**vs State-Based (CRUD)**:
- ❌ CRUD loses history - can't rebuild past states
- ❌ No deterministic replay
- ❌ No audit trail
- ❌ Can't debug historical issues

**Event Schema Design**:
```scala
// Versioned envelope
sealed trait EventEnvelope:
  def version: EventVersion
  def timestamp: Instant
  def correlationId: CorrelationId

// Domain events with versioning
sealed trait PaymentEvent extends EventEnvelope
object PaymentEvent:
  case class Authorized(authCode: AuthCode, amount: Money) // v1
  case class AuthorizedV2(authCode: AuthCode, amount: Money, riskScore: Double) // v2

// Upcasting for backward compatibility
trait EventUpcaster[From, To]:
  def upcast(event: From): To
```

**Storage: PostgreSQL JSONB**:
```sql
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
```

**Why NOT Kafka/EventStoreDB**:
- PostgreSQL sufficient for our scale
- JSONB gives schema flexibility
- ACID guarantees
- Reduces operational complexity
- Can add Kafka later for streaming if needed

**Why JSON over Avro/Protobuf**:
- ✅ Human-readable in database (easier debugging)
- ✅ Schema evolution via versioning + upcasting
- ⚠️ Slightly larger storage (acceptable trade-off)

**Trade-offs Accepted**:
- ⚠️ **Complexity**: Event sourcing has steeper learning curve than CRUD
- ⚠️ **Storage growth**: Append-only log grows unbounded (mitigate: archive to cold storage)
- ⚠️ **Developer mindset shift**: Think in events, not CRUD operations
- ⚠️ **Eventual consistency**: CQRS read models may lag (acceptable for our use case)

**Determinism Guarantees**:
```scala
// ❌ NON-DETERMINISTIC - breaks replay
def createPayment(amount: Money): PaymentCreated =
  PaymentCreated(UUID.randomUUID(), amount, Instant.now())

// ✅ DETERMINISTIC - inject all externalities
def createPayment(id: PaymentId, amount: Money, timestamp: Instant): PaymentCreated =
  PaymentCreated(id, amount, timestamp)
```

**Reconsider if**:
- Storage costs become prohibitive (implement archival)
- Replay performance degrades (more aggressive snapshotting)
- Event schema migrations become unmanageable (consider Avro with schema registry)

---

### API Layer

#### gRPC over REST
**Context**: External API for payment workflows

**Decision**: **gRPC** (HTTP/2 + Protobuf)

**Rationale**:
- ✅ **Type-safe contracts**: Protobuf schemas compiled to Scala types
- ✅ **High performance**: Binary serialization, HTTP/2 multiplexing
- ✅ **Strong tooling**: Code generation, client libraries
- ✅ **Streaming**: Bidirectional streaming if needed later
- ✅ **Cross-language**: Clients in any language

**vs REST**:
- ❌ REST lacks type-safe contracts (OpenAPI helps but not enforced)
- ❌ JSON overhead (larger payloads, parsing cost)
- ❌ HTTP/1.1 head-of-line blocking

**Trade-offs Accepted**:
- ⚠️ Less browser-friendly (no direct JS fetch calls)
- ⚠️ Steeper learning curve for developers unfamiliar with gRPC
- ⚠️ Debugging requires tools (grpcurl, Postman)

**If web UI needed later**: Add HTTP/REST façade (grpc-gateway or manual mapping)

---

### Infrastructure as Code

#### Terraform over Pulumi / Manual kubectl
**Context**: Need to provision GKE cluster, CloudSQL, networking, IAM for production deployment

**Decision**: **Terraform**

**Rationale**:
- ✅ **Industry standard**: HashiCorp Terraform - most widely adopted IaC tool
- ✅ **Mature GCP provider**: Excellent support for GKE, CloudSQL, VPC, IAM
- ✅ **Declarative**: Describe desired state, Terraform handles how to get there
- ✅ **State management**: Remote state in GCS, locking, drift detection
- ✅ **Modularity**: Reusable modules for GKE, CloudSQL, VPC
- ✅ **Community**: Huge ecosystem, examples, modules (Terraform Registry)
- ✅ **Multi-cloud**: If we expand to AWS/Azure later, same tool

**vs Pulumi**:
- Pulumi allows TypeScript/Python/Go for IaC (code > config)
- Pulumi is newer, less ecosystem maturity
- Pulumi state management can be complex
- For pure GCP deployment, Terraform's HCL is simpler

**vs Manual kubectl + gcloud**:
- ❌ Imperative, error-prone
- ❌ No state tracking
- ❌ Not reproducible
- ❌ Drift is undetectable

**vs Google Cloud Deployment Manager**:
- ❌ GCP-specific (vendor lock-in)
- ❌ Smaller community vs Terraform
- ❌ Less flexible than Terraform

**Trade-offs Accepted**:
- ⚠️ HCL is another language to learn (but simple, declarative)
- ⚠️ Terraform state must be managed carefully (use GCS backend)
- ⚠️ Breaking changes between Terraform versions (pin versions)

**Terraform Structure**:
```
terraform/
├── environments/       # Per-environment configs
│   ├── dev/
│   └── prod/
└── modules/            # Reusable modules
    ├── gke-cluster/
    ├── cloudsql/
    └── vpc/
```

**Reconsider if**:
- Team strongly prefers general-purpose language over HCL (consider Pulumi)
- Need complex imperative logic in infrastructure code (unlikely)

---

### Effect System

#### ZIO 2 over Cats Effect
**Context**: Need effect system for async, concurrency, error handling

**Decision**: **ZIO 2**

**Rationale**:
- ✅ **Batteries-included**: Built-in retry, timeout, resource management, testing
- ✅ **Typed errors**: `ZIO[R, E, A]` separates business errors (E) from defects
- ✅ **Excellent test support**: TestClock, TestRandom for deterministic tests
- ✅ **ZIO ecosystem**: zio-json, zio-logging, zio-config
- ✅ **Great documentation**: Learning resources, examples

**vs Cats Effect**:
- CE is more minimalist, composable with Typelevel ecosystem
- CE has wider adoption in some communities
- ZIO more opinionated, but provides more out-of-the-box

**Trade-off**: ZIO is batteries-included vs CE minimalism. We prioritize productivity.

---

## System Design Patterns

### CQRS (Command Query Responsibility Segregation)

#### Context
Event sourcing queries are slow - need to replay all events to answer "show me all pending payments from last week"

#### Decision
**Separate write model (events) from read models (materialized views)**

#### Rationale
**Write Model**:
- Event store (append-only)
- Source of truth
- Optimized for writes

**Read Models (Projections)**:
- Materialized views (payment_summary table)
- Denormalized, indexed for queries
- Eventually consistent
- Can have multiple read models for different use cases

**Example**:
```sql
-- Read model: optimized for queries
SELECT * FROM payment_summary
WHERE status = 'Pending'
  AND created_at > NOW() - INTERVAL '7 days';
-- Fast: 10ms (indexed query)

-- vs Event sourcing without CQRS:
-- Replay ALL payment events from last 7 days
-- Slow: 5000ms+ (need to reconstruct state for each payment)
```

**Trade-offs Accepted**:
- ✅ **100x faster queries** (indexed materialized views)
- ✅ Multiple read models for different use cases (search, analytics, dashboards)
- ✅ Read models can use different storage (Postgres, Redis, Elasticsearch)
- ⚠️ **Eventual consistency**: Read model lags behind writes (acceptable for most use cases)
- ⚠️ **More complexity**: Need projection builders, handle event ordering
- ⚠️ **More storage**: Events + read models (vs just events)

**When to use**:
- ✅ Event sourcing with complex queries
- ✅ Need low-latency reads
- ✅ Analytics/reporting requirements

**When NOT to use**:
- ❌ Simple CRUD applications
- ❌ Can't tolerate eventual consistency
- ❌ Team unfamiliar with event-driven architecture

---

### Transactional Outbox Pattern

#### Context
Need to write event to DB AND publish to Kafka - dual-write problem can lose events

#### Decision
**Write event + outbox entry in SINGLE transaction, background worker publishes**

#### Rationale
**Dual-Write Problem**:
```scala
// ❌ Can lose events if Kafka publish fails after DB commit
def processPayment(): Task[Unit] =
  for
    _ <- db.insert(event)        // Commit
    _ <- kafka.publish(event)    // FAILS - event lost!
  yield ()
```

**Outbox Solution**:
```scala
// ✅ Single transaction = atomic
def processPayment(): Task[Unit] =
  db.transaction {
    for
      _ <- db.insertEvent(event)
      _ <- db.insertOutbox(event)  // Same transaction
    yield ()
  }

// Background worker polls outbox
def worker = outbox.fetchUnpublished()
  .flatMap(kafka.publish)
  .flatMap(outbox.markPublished)
```

**Trade-offs Accepted**:
- ✅ **Guaranteed delivery**: Events never lost (at-least-once semantics)
- ✅ **Atomicity**: Event + outbox in single transaction
- ✅ **Resilience**: If Kafka down, events queue up in outbox
- ⚠️ **Eventual consistency**: Lag between write and publish
- ⚠️ **Possible duplicates**: Need idempotent consumers
- ⚠️ **Operational overhead**: Outbox worker monitoring, lag alerts

**When to use**:
- ✅ Publishing events to external systems (Kafka, SNS, webhooks)
- ✅ Need guaranteed delivery
- ✅ Event-driven architecture

**When NOT to use**:
- ❌ Don't need external event publishing
- ❌ Can tolerate event loss (logging, metrics)

---

### Circuit Breaker + Bulkhead

#### Context
External dependency (Stripe API) failures cause cascading failures - timeout 30s * 1000 requests = system saturated

#### Decision
**Circuit Breaker + Bulkhead isolation for external dependencies**

#### Rationale
**Problem without Circuit Breaker**:
- Stripe down → all payment requests timeout (30s)
- 1000 concurrent requests * 30s = 30,000 thread-seconds wasted
- Thread pool exhausted → entire service down
- Cascading failure

**Circuit Breaker Solution**:
```
States: CLOSED → OPEN → HALF_OPEN

CLOSED: Normal operation, track failure rate
OPEN: Fail fast (don't call Stripe), return error immediately
HALF_OPEN: Try 1 request to test if Stripe recovered
```

**Bulkhead Solution**:
- Limit concurrent calls to Stripe (e.g., max 10)
- Isolate Stripe failures from rest of system
- Other operations continue working

**Trade-offs Accepted**:
- ✅ **Prevent cascading failures**: Fail fast when dependency down
- ✅ **Resource isolation**: Bulkhead limits concurrent calls
- ✅ **Auto-recovery**: Circuit auto-closes after reset period
- ✅ **Observability**: Circuit state = clear signal of dependency health
- ⚠️ **False positives**: May reject valid requests when circuit open
- ⚠️ **Configuration tuning**: Need to tune thresholds (failure rate, timeout, reset period)

**When to use**:
- ✅ Calling external APIs (payment providers, fraud detection, etc.)
- ✅ Network calls with potential failures
- ✅ Protect from cascading failures

**When NOT to use**:
- ❌ Internal, reliable services
- ❌ Database calls (use connection pooling + timeouts instead)

**Recommended thresholds**:
- Failure rate: 50% (open circuit if 50%+ failures)
- Minimum throughput: 10 (need 10 calls to evaluate)
- Timeout: 5s (per request)
- Reset period: 30s (try to close circuit after 30s)
- Bulkhead: 10-20 concurrent calls (depends on SLA)

---

## Phase-Specific Decisions

### Phase 0: Bootstrap

**Docker Compose over Kubernetes initially**:
- ✅ Faster local development iteration
- ✅ Lower barrier to entry
- ✅ Sufficient for Phases 0-4
- Phase 5: Migrate to K8s for production

**Scala 3 over Scala 2**:
- ✅ Modern syntax (enums, fewer implicits, cleaner)
- ✅ Better type inference
- ✅ Future-proof (Scala 2 in maintenance mode)
- ⚠️ Some libraries still Scala 2 only (mitigate: check compatibility)

---

### Phase 1: MVP

**CRUD before Event Sourcing**:
- ✅ Ship working demo faster
- ✅ Learn domain before committing to event schema
- ⚠️ Migration cost in Phase 2 (acceptable - learning > premature optimization)

**Simple error handling (fail-fast)**:
- ✅ Defer complex retry/compensation to Phase 3
- ✅ Focus on happy path first
- ⚠️ Not production-ready yet (that's Phase 3)

---

### Phase 4: Observability & CI/CD

**CI/CD in Phase 4, not Phase 0**:
- ✅ Avoid upfront overhead when code is unstable
- ✅ Add automation when features solidify
- ⚠️ Discipline required to avoid bad habits early

**GitHub Actions over CircleCI/GitLab**:
- ✅ Integrated with GitHub repo
- ✅ Generous free tier
- ✅ Good Scala/sbt support

---

### Phase 5: Kubernetes Deployment

**GKE over EKS/AKS**:
- GKE (Google Kubernetes Engine) chosen
- **Why**: Best Kubernetes experience (Google invented K8s), Autopilot mode, Workload Identity, integrated with CloudSQL
- **vs EKS**: AWS has better overall ecosystem, but GKE superior for K8s-native apps
- **vs AKS**: Azure less popular for startups, GKE more mature

**CloudSQL vs In-Cluster PostgreSQL**:
- **CloudSQL (Managed)** chosen
- **Why**:
  - ✅ Automated backups, point-in-time recovery
  - ✅ High availability (multi-zone replication)
  - ✅ Automatic patching, security updates
  - ✅ No ops burden (vs managing StatefulSets, PVs)
  - ✅ Private IP connection from GKE (Workload Identity)
- **vs In-cluster**:
  - In-cluster cheaper (~$50/month vs ~$150/month)
  - But: More operational complexity, risk of data loss
  - **Trade-off**: Pay for reliability and less ops work

**Temporal Deployment**:
- **Temporal Cloud (managed)** recommended for production
- **Why**:
  - ✅ No operational burden
  - ✅ Multi-region, highly available
  - ✅ Automatic scaling
  - ✅ ~$200/month (cheaper than self-hosting + ops time)
- **Alternative**: Self-hosted Temporal via Helm chart (dev/testing only)

---

## Non-Decisions (Explicitly Deferred)

### NOT Doing (Scope Control)

**Multi-tenancy**:
- Out of scope - single tenant for simplicity
- Reconsider if: SaaS offering required

**GraphQL API**:
- gRPC sufficient, GraphQL adds complexity
- Reconsider if: Public API with diverse client needs

**Real-time Streaming**:
- Event-driven, not real-time streaming
- Reconsider if: Sub-second latency requirements

**Custom Temporal UI**:
- Temporal's UI is sufficient
- Reconsider if: White-label requirements

**CQRS Read Models** (Phase 1-2):
- Defer until performance requires it
- Event sourcing write model sufficient initially

---

## Metrics & Validation

### How We Validate Decisions

**Phase 1**:
- Demo runs end-to-end (initiate → authorize → capture)
- Can onboard new developer in <1 hour

**Phase 2**:
- Replay 10k events in <5s
- Event schema v1 → v2 migration works

**Phase 3**:
- Kill PostgreSQL mid-transaction → retry succeeds
- Temporal worker restart → workflow resumes

**Phase 4**:
- Payment workflow traced end-to-end in Jaeger
- CI pipeline runs in <5 minutes

**Phase 5**:
- Deploy to GKE succeeds
- 100 req/s sustained load test passes

---

## Comparison with Alternatives

### What a Traditional Approach Would Look Like

**Typical fintech payment service**:
```
Spring Boot + MySQL
  ↓
REST API with JSON
  ↓
status VARCHAR(50) -- "pending", "authorized", etc.
  ↓
Lost history, no replay, stringly-typed, no audit trail
```

**Our approach**:
```
Scala 3 + ZIO + PostgreSQL Event Store
  ↓
gRPC API with Protobuf
  ↓
enum PaymentState -- type-safe, impossible states unrepresentable
  ↓
Complete history, deterministic replay, audit trail
```

**Benefits Over Traditional**:
- ✅ Type safety prevents entire classes of bugs
- ✅ Event sourcing enables time travel, debugging
- ✅ Temporal handles distributed orchestration (vs manual retry logic)
- ✅ Deterministic replay = confidence in correctness

**Costs Over Traditional**:
- ⚠️ Steeper learning curve (Scala 3, ZIO, event sourcing)
- ⚠️ More upfront design (ADTs, event schemas)
- ⚠️ Operational complexity (Temporal Server)

**Verdict**: Trade short-term simplicity for long-term correctness, maintainability, auditability.

---

## Decision Criteria Framework

When making future decisions, prioritize:

1. **Correctness** > Convenience
2. **Type safety** > Runtime checks
3. **Simplicity** > Features (avoid over-engineering)
4. **Production-proven** > Bleeding edge
5. **Operational simplicity** > Theoretical elegance

---

## Update History

- **2026-02-02**: Phase 0 - Initial decisions (build tool, orchestration, persistence strategy)
- **TBD**: Phase 1 - API, error handling (basic)
- **TBD**: Phase 2 - Event sourcing migration, replay validation
- **TBD**: Phase 3 - Production hardening, retry policies
- **TBD**: Phase 4 - Observability, CI/CD
- **TBD**: Phase 5 - K8s deployment, cloud provider choice
