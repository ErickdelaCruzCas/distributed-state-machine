# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

**Distributed State Machine Platform**: Production-grade system for defining, executing, and versioning distributed state machines using Scala 3 as a modeling language.

**Current Phase**: Phase 0 - Project Bootstrap (✅ Code complete, awaiting compilation)

**Stack**: Scala 3 • ZIO 2 • Temporal.io • PostgreSQL • gRPC • OpenTelemetry

**Use Case**: Payment processing workflow (Stripe/Adyen-like) - initiate, authorize, capture, with automatic compensations.

## Development Commands

### Setup (Phase 0)

```bash
# Verify environment
./scripts/verify-setup.sh

# Install prerequisites (macOS)
brew install openjdk@17 sbt
```

### Daily Development

```bash
# Compile all modules
make compile        # or: sbt compile

# Run tests
make test           # or: sbt test

# Run specific module tests
sbt "domain/test"

# Format code (ALWAYS before committing)
make format         # or: sbt scalafmtAll

# Check formatting
make format-check   # or: sbt scalafmtCheckAll

# Watch mode (re-compile on changes)
sbt ~compile

# Watch mode (re-test on changes)
make test-watch     # or: sbt ~test
```

### Phase-Specific Commands

**Phase 0** (current):
- `make compile` - Compile Scala code
- `make test` - Run domain tests (example + property-based)
- `make console` - Scala REPL with domain loaded

**Phase 1.1+** (future):
- `docker-compose up -d` - Start infrastructure
- `sbt "api/run"` - Start gRPC server
- `./demo-payment.sh` - Run end-to-end demo

### Project Structure

```
distributed-state-machine/
├── domain/              # Pure domain model (NO dependencies, not even ZIO)
├── effects/             # Error algebra, retry/timeout logic (ZIO-based)
├── persistence/         # Event store, snapshots, replay engine
├── workflow-engine/     # WorkflowEngine trait (orchestration abstraction)
├── temporal-adapter/    # Temporal.io implementation
├── api/                 # gRPC API layer
├── observability/       # OpenTelemetry, metrics, structured logging
├── examples/            # Reference implementations (payment-workflow)
└── docs/                # ADRs, architecture documentation
```

## Architecture Principles

### 1. Type Safety First
- **Impossible states are unrepresentable**: Use ADTs (enums, sealed traits) for states
- **No stringly-typed fields**: `PaymentState.Authorized(authCode)` not `Payment(status = "authorized")`
- **Exhaustive pattern matching**: Compiler enforces handling all cases

### 2. Pure Logic, Isolated Effects
- **Domain module**: 100% pure, no ZIO, no IO, no side effects
- **Effects module**: Abstracts ZIO, error handling, retries, timeouts
- **Separation**: Business logic independent of infrastructure

### 3. Deterministic Replay
- **Event Sourcing**: Append-only event log (Phase 2)
- **No randomness in domain logic**: Inject UUIDs, timestamps from outside
- **Replay contract**: Same events → same state, always

### 4. Observability by Design
- **Correlation IDs**: Every request tracked end-to-end
- **Structured logging**: JSON logs with context
- **Traces per transition**: OpenTelemetry spans (Phase 4)

## Module Dependency Rules

**STRICT unidirectional dependencies**:

```
domain (zero dependencies)
  ↑
effects (depends on: domain)
  ↑
persistence (depends on: domain, effects)
  ↑
workflow-engine (depends on: domain, effects)
  ↑
temporal-adapter (depends on: workflow-engine) ← ISOLATED, swappable
  ↑
api (depends on: domain, workflow-engine)
  ↑
observability (depends on: all above, non-invasive)
```

**NEVER**:
- `domain` importing ZIO, Temporal, PostgreSQL drivers
- `temporal-adapter` leaking into domain model
- Circular dependencies between modules

## Key Design Decisions

See [TRADEOFFS.md](TRADEOFFS.md) for detailed rationales:

- **sbt over Bazel**: Scala ecosystem fit, better IDE integration
- **Temporal.io over custom engine**: Time-to-production, battle-tested at scale
- **Event sourcing + snapshots**: Deterministic replay, complete audit trail

## Phase-by-Phase Implementation

### Phase 0: Project Bootstrap (Current)
- Setup sbt multi-module project
- Docker Compose: PostgreSQL + Temporal
- Basic domain model (Payment ADTs)
- Development scripts

### Phase 1: MVP - End-to-End Payment Workflow
- Payment workflow: Pending → Authorized → Captured
- Simple CRUD persistence (NOT event sourcing yet)
- gRPC API (3 endpoints)
- Temporal workflow integration
- **Demo**: `./demo-payment.sh`

### Phase 2: Event Sourcing Migration
- Replace CRUD with event log
- Replay engine (events → current state)
- Event versioning + upcasting
- Snapshots for performance

### Phase 3: Production Hardening
- Error algebra (BusinessError | TechnicalError)
- Retry policies, timeouts, compensations
- Failure injection tests
- TestContainers integration tests

### Phase 4: Observability & CI/CD
- OpenTelemetry (traces + metrics)
- Grafana dashboards
- GitHub Actions CI pipeline
- Performance benchmarks

### Phase 5: Kubernetes & GKE Deployment
- K8s manifests + Helm charts
- CloudSQL or in-cluster PostgreSQL
- Ingress, autoscaling
- Production deployment guide

## Code Style Conventions

### Scala 3 Idioms
```scala
// ✅ Use enums for ADTs
enum PaymentState:
  case Pending(amount: Money)
  case Authorized(authCode: AuthCode, amount: Money)
  case Captured(txId: TxId, amount: Money)

// ✅ Use given/using for implicits
given CanEqual[PaymentId, PaymentId] = CanEqual.derived

// ✅ Extension methods
extension (s: PaymentState.Pending)
  def authorize(code: AuthCode): PaymentState.Authorized =
    PaymentState.Authorized(code, s.amount)
```

### Domain Modeling
```scala
// ❌ BAD - mutable, nullable, stringly-typed
case class Payment(
  var status: String,
  var amount: Double,
  authCode: String = null
)

// ✅ GOOD - immutable, typed, impossible states eliminated
enum PaymentState:
  case Pending(amount: Money)
  case Authorized(authCode: AuthCode, amount: Money)
  // authCode is ONLY present when Authorized
```

### Determinism
```scala
// ❌ BAD - non-deterministic
def initiate(amount: Money): PaymentEvent =
  PaymentInitiated(UUID.randomUUID(), amount, Instant.now())

// ✅ GOOD - deterministic (inject externalities)
def initiate(id: PaymentId, amount: Money, timestamp: Instant): PaymentEvent =
  PaymentInitiated(id, amount, timestamp)
```

## Testing Approach

### Unit Tests (Pure Domain)
- Test domain logic in isolation
- No mocks needed (pure functions)
- QuickCheck properties: `forAll { ... }`

### Property Tests (Replay)
```scala
property("replay is deterministic") =
  forAll(genEventSequence) { events =>
    val state1 = replay(events)
    val state2 = replay(events)
    state1 == state2
  }
```

### Integration Tests (TestContainers)
- Real PostgreSQL via TestContainers
- Real Temporal TestServer
- Failure injection (kill DB mid-transaction)

## Common Tasks

### Add a New State to Payment Workflow
1. Update `domain/model/PaymentState.scala` (add enum case)
2. Update transitions in `domain/transitions/PaymentTransitions.scala`
3. Add event in `domain/model/PaymentEvent.scala`
4. Update tests in `domain/test/.../PaymentSpec.scala`
5. Ensure exhaustive pattern matching (compiler will complain if missed)

### Add a New Workflow (e.g., OrderWorkflow)
1. Create `domain/model/OrderState.scala`, `OrderCommand.scala`, `OrderEvent.scala`
2. Create `domain/transitions/OrderTransitions.scala`
3. Create `temporal-adapter/.../OrderWorkflow.scala`
4. Add gRPC service in `api/grpc/OrderService.scala`
5. Add example in `examples/order-workflow/`

### Debug a Failed Workflow
1. Go to Temporal UI: http://localhost:8233
2. Find workflow by ID
3. Inspect event history
4. Check correlation ID in logs: `grep "correlation_id=abc-123" logs/app.log`
5. Replay locally: `sbt "persistence/run replay --workflow-id=xyz"`

## What NOT to Do

- ❌ **Never** add side effects in `domain` module
- ❌ **Never** use `var`, mutable collections in domain model
- ❌ **Never** use strings for states (`"pending"`, `"authorized"`)
- ❌ **Never** create UUIDs, timestamps inside domain logic
- ❌ **Never** couple domain model to Temporal SDK types
- ❌ **Never** use `.get` on Option (use pattern matching or `.fold`)

## Observability (Phase 4+)

### Structured Logging
```scala
log.info(
  "Payment authorized",
  "workflow_id" -> workflowId,
  "correlation_id" -> correlationId,
  "payment_id" -> paymentId.value,
  "amount" -> amount.value
)
```

### Metrics
- `payment_state_transitions_total{from="pending", to="authorized"}`
- `payment_duration_seconds{state="authorized"}`
- `payment_errors_total{error_type="InsufficientFunds"}`

### Tracing
- Every state transition = OpenTelemetry span
- `WorkflowId` propagated as trace ID

## Infrastructure (Phase 1+)

### Docker Compose
```bash
# Start all services
docker-compose up -d

# Check logs
docker-compose logs -f payment-service

# Restart a service
docker-compose restart temporal
```

### Temporal Server
- **UI**: http://localhost:8233
- **gRPC**: localhost:7233
- **Namespace**: `default`

### PostgreSQL
- **Host**: localhost:5432
- **Database**: `payment_workflows`
- **User**: `postgres`
- **Password**: (see `.env` file)

## Deployment (Phase 5+)

### Kubernetes
```bash
# Deploy to GKE
kubectl apply -k k8s/

# Check status
kubectl get pods -n payment-system

# View logs
kubectl logs -f deployment/payment-service -n payment-system
```

## Resources

- **Temporal Docs**: https://docs.temporal.io
- **ZIO Docs**: https://zio.dev
- **Scala 3 Book**: https://docs.scala-lang.org/scala3/book/introduction.html

## Updating This File

**IMPORTANT**: Update CLAUDE.md after EACH phase completion:
- Phase 0: Add build/run commands ✅
- Phase 1: Add API usage, demo script
- Phase 2: Add event sourcing commands, replay guide
- Phase 3: Add failure testing approach
- Phase 4: Add observability commands, CI pipeline
- Phase 5: Add K8s deployment guide
