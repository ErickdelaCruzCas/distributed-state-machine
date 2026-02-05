# Distributed State Machine Platform

> A production-grade platform for defining, executing, and versioning distributed state machines with type-safety, deterministic replay, and first-class observability.

**Built with**: Scala 3 • ZIO 2 • Temporal.io • PostgreSQL • gRPC • OpenTelemetry

---

## Project Status

✅ **Phase 0: Project Bootstrap** (Complete - Ready to compile!)

- [x] sbt multi-module setup (domain + effects)
- [x] Domain model with Scala 3 features (enums, opaque types, refined types)
- [x] Property-based testing with ScalaCheck
- [x] Development scripts (Makefile, verify-setup.sh)
- [ ] Compilation verification (requires sbt installation)

**Next**: Install sbt and run `make compile && make test`

---

## Vision

Build distributed workflows that are:
- **Type-safe**: Impossible states are unrepresentable
- **Deterministic**: 100% reproducible from event history
- **Observable**: Every transition traced, measured, debuggable
- **Resilient**: Automatic retries, compensations, failure recovery

**Use Case**: Payment processing workflow (similar to Stripe, Adyen)
- Initiate payment
- Authorize with payment provider
- Capture funds
- Handle failures & refunds

---

## Architecture (Production-Grade System Design)

```
┌──────────────────────────────────────────────────────────┐
│  gRPC API Layer                                          │
│  ├─ PaymentService (commands)                            │
│  ├─ PaymentQueryService (queries - CQRS)                 │
│  └─ DTOs ↔ Domain mapping                                │
└────────────────┬─────────────────────────────────────────┘
                 │
┌────────────────▼─────────────────────────────────────────┐
│  Workflow Engine (Temporal.io)                           │
│  ├─ Payment Workflow (orchestration)                     │
│  ├─ Saga pattern (compensations)                         │
│  └─ Circuit Breaker (external APIs)                      │
└────────────────┬─────────────────────────────────────────┘
                 │
┌────────────────▼─────────────────────────────────────────┐
│  Domain Model (Pure Scala 3)                             │
│  ├─ States (ADTs with refined types)                     │
│  ├─ Commands                                             │
│  ├─ Events (versioned)                                   │
│  └─ Pure transitions: Command → Event                    │
└────────────────┬─────────────────────────────────────────┘
                 │
    ┌────────────┴────────────┐
    │                         │
    ▼                         ▼
┌───────────────────┐   ┌──────────────────────┐
│  Write Model      │   │  External Services   │
│  (Event Store)    │   │  ┌─────────────────┐ │
│  ┌──────────────┐ │   │  │ Circuit Breaker │ │
│  │ events       │ │   │  │   (Stripe API)  │ │
│  │ snapshots    │ │   │  └─────────────────┘ │
│  │ outbox       │ │   │  ┌─────────────────┐ │
│  └──────────────┘ │   │  │ Bulkhead (10    │ │
│                   │   │  │  concurrent)    │ │
│  Outbox Worker ───┼───┼─→└─────────────────┘ │
│  (publishes to    │   └──────────────────────┘
│   Kafka/SNS)      │
└──────┬────────────┘
       │
       │ Event Stream
       ↓
┌──────────────────────┐
│  Read Models (CQRS)  │
│  ┌────────────────┐  │
│  │ payment_summary│  │  ← Fast queries (10ms)
│  │ (indexed)      │  │
│  └────────────────┘  │
│                      │
│  Projections:        │
│  - By status         │
│  - By date           │
│  - Analytics view    │
└──────────────────────┘
```

**Key Patterns**:
- **CQRS**: Separate write (events) and read (projections) for performance
- **Transactional Outbox**: Guaranteed event delivery to Kafka/SNS
- **Circuit Breaker**: Protect from external service failures (Stripe)
- **Event Sourcing**: Complete audit trail, deterministic replay

---

## Quick Start

**Prerequisites**:
- **JDK 17+**: `brew install openjdk@17`
- **sbt 1.9+**: `brew install sbt`
- (Optional) Scala CLI: `brew install scala`

See [SETUP.md](SETUP.md) for detailed setup instructions.

### 1. Verify Setup

```bash
./scripts/verify-setup.sh
```

### 2. Compile & Test (Phase 0)

```bash
# Compile all modules
make compile
# Or: sbt compile

# Run tests (7+ example tests, 5+ property tests)
make test
# Or: sbt test

# Format code
make format
```

### 3. Explore Scala 3 Features

```bash
# Start Scala REPL with domain module loaded
make console

# Try it out:
scala> import io.statespace.domain.model.*
scala> val amount = Money.unsafe(100.50)
scala> val id = PaymentId.random()
scala> val pending = PaymentState.Pending(id, amount, java.time.Instant.now())
```

**Note**: Docker Compose, gRPC API, and demo scripts come in Phase 1+

---

## Project Structure

```
distributed-state-machine/
├── domain/                    # Pure domain model (Phase 0)
│   └── Payment ADTs
│
├── effects/                   # Effect algebra (Phase 3)
│   ├── Error hierarchy
│   └── Retry/timeout logic
│
├── persistence/               # Event sourcing (Phase 2)
│   ├── Event store
│   ├── Snapshots
│   └── Replay engine
│
├── workflow-engine/           # Orchestration abstraction (Phase 1)
│   └── WorkflowEngine trait
│
├── temporal-adapter/          # Temporal.io integration (Phase 1)
│   └── TemporalWorkflowEngine
│
├── api/                       # gRPC API (Phase 1)
│   ├── Service definitions
│   └── DTO mappings
│
├── observability/             # Tracing & metrics (Phase 4)
│   └── OpenTelemetry setup
│
├── examples/                  # Reference implementations
│   └── payment-workflow/
│
└── k8s/                       # Kubernetes manifests (Phase 5)
    ├── deployment.yaml
    └── service.yaml
```

---

## Development Workflow

### Running Locally

```bash
# Start dependencies
docker-compose up -d postgres temporal

# Compile + watch for changes
sbt ~compile

# Run tests in watch mode
sbt ~test

# Format code
sbt scalafmtAll

# Check formatting
sbt scalafmtCheckAll
```

### Database Migrations (Phase 2+)

```bash
# Run migrations
sbt "persistence/run migrate"

# Rollback last migration
sbt "persistence/run rollback"
```

### Temporal UI (Phase 1+)

Access Temporal Web UI: http://localhost:8233

- View workflow executions
- Inspect event history
- Debug failures

---

## Testing Strategy

### Unit Tests (Phase 0+)
```bash
sbt "domain/test"  # Pure domain logic
```

### Property-Based Tests (Phase 2+)
```bash
sbt "persistence/test"  # Replay determinism
```

### Integration Tests (Phase 3+)
```bash
sbt "it:test"  # TestContainers + real DBs
```

### Performance Benchmarks (Phase 4+)
```bash
sbt "benchmarks/jmh:run"
```

---

## Key Design Decisions

| Decision | Choice | Rationale |
|----------|--------|-----------|
| **Build Tool** | sbt | Scala ecosystem standard, better IDE integration |
| **Orchestration** | Temporal.io | Production-proven, vs building custom |
| **Persistence** | Event Sourcing + Snapshots | Deterministic replay, audit trail |
| **API** | gRPC | Type-safe, high performance |
| **Effects** | ZIO 2 | Batteries-included, great error handling |
| **Database** | PostgreSQL | JSONB for events, ACID guarantees |

See [TRADEOFFS.md](TRADEOFFS.md) for detailed rationale and trade-off analysis.

---

## Roadmap

- **Phase 0**: Project setup, Docker Compose, domain model ✅ (Current)
- **Phase 1.1**: End-to-end MVP (in-memory workflow + gRPC)
- **Phase 1.2**: PostgreSQL persistence (CRUD)
- **Phase 1.3**: Temporal orchestration
- **Phase 2**: Event sourcing + CQRS + Transactional Outbox
- **Phase 3**: Resilience patterns (Circuit Breaker, Bulkhead, Saga)
- **Phase 4**: Observability (OpenTelemetry, metrics, CI/CD)
- **Phase 5**: Kubernetes + Terraform (GKE deployment)

---

## Performance Targets (Phase 4+)

- **Latency**: p99 < 100ms per state transition
- **Throughput**: 1,000+ workflows/sec per node
- **Replay**: < 1s for 1,000 events (with snapshots)
- **Availability**: 99.9% uptime

---

## Contributing

See [TRADEOFFS.md](TRADEOFFS.md) for technical decisions and [CLAUDE.md](CLAUDE.md) for development guidance.

---

## License

MIT License - see LICENSE file

---

## Contact

For questions or feedback, open an issue on GitHub.
