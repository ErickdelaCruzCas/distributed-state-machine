# Development Setup Guide

## Prerequisites

### Required

1. **Java 17+**
   ```bash
   # macOS (Homebrew)
   brew install openjdk@17

   # Verify
   java -version
   ```

2. **sbt (Scala Build Tool)**
   ```bash
   # macOS (Homebrew)
   brew install sbt

   # Verify
   sbt --version
   ```

### Optional but Recommended

3. **Scala CLI** (for REPL experiments)
   ```bash
   brew install scala
   ```

4. **Make** (usually pre-installed on macOS/Linux)
   ```bash
   which make
   ```

## Quick Start

### 1. Verify Setup

```bash
./scripts/verify-setup.sh
```

This will check all required tools are installed.

### 2. Compile Project

```bash
# Using Make (recommended)
make compile

# Or directly with sbt
sbt compile
```

**First run will take 2-5 minutes** to download dependencies (ZIO, iron, ScalaCheck, etc.)

### 3. Run Tests

```bash
# Run all tests
make test

# Or with sbt
sbt test

# Run only domain tests
sbt "domain/test"

# Watch mode (re-run on file changes)
sbt ~test
```

### 4. Format Code

```bash
# Format all code
make format

# Check formatting
make format-check
```

## IDE Setup

### IntelliJ IDEA (Recommended for Scala)

1. Install IntelliJ IDEA Community Edition
2. Install Scala plugin: `Preferences → Plugins → Search "Scala" → Install`
3. Open project: `File → Open → select distribuited-state-machine/`
4. Import sbt project when prompted
5. Wait for indexing to complete (~5 minutes first time)

### VS Code with Metals

1. Install VS Code
2. Install Metals extension
3. Open project folder
4. Metals will prompt to import build, click "Import build"

## Project Structure

```
distribuited-state-machine/
├── domain/                    # Pure domain model (Phase 0)
│   ├── src/main/scala/       # Production code
│   │   └── io/statespace/domain/
│   │       ├── model/         # ADTs (Payment, Money, etc.)
│   │       └── transitions/   # Pure state transition functions
│   └── src/test/scala/       # Tests
│       └── io/statespace/domain/
│           ├── PaymentGenerators.scala  # ScalaCheck generators
│           └── PaymentSpec.scala        # Tests (example + property-based)
│
├── effects/                   # Effect algebra (Phase 1+)
├── build.sbt                  # sbt build definition
├── Makefile                   # Common commands
└── scripts/
    └── verify-setup.sh        # Environment check
```

## Common Commands

```bash
# Show all available Make targets
make help

# Compile
make compile

# Run tests
make test

# Format code
make format

# Clean build artifacts
make clean

# Scala REPL with domain module loaded
make console

# Run tests in watch mode
make test-watch
```

## Troubleshooting

### "sbt: command not found"

Install sbt:
```bash
brew install sbt
```

### "java: command not found"

Install Java 17:
```bash
brew install openjdk@17
```

### Compilation is slow

First compilation is slow (downloads dependencies). Subsequent compilations use Zinc incremental compiler and are much faster.

### IntelliJ can't find classes

1. Right-click `build.sbt` → "Reload sbt project"
2. `File → Invalidate Caches → Invalidate and Restart`

### Tests fail with "java.lang.OutOfMemoryError"

Increase sbt memory:
```bash
export SBT_OPTS="-Xmx2G"
sbt test
```

## Next Steps

After successful setup:

1. Read `README.md` for project overview
2. Read `CLAUDE.md` for development guidance
3. Explore `domain/src/main/scala/` to see Scala 3 features
4. Run tests: `make test`
5. Try the REPL: `make console`

## Learning Resources

- **Scala 3 Book**: https://docs.scala-lang.org/scala3/book/introduction.html
- **ZIO Documentation**: https://zio.dev
- **iron (refined types)**: https://github.com/Iltotore/iron
- **ScalaCheck**: https://scalacheck.org

## Phase 0 Success Criteria

- [ ] `make compile` succeeds
- [ ] `make test` passes all tests (7+ example tests, 5+ property tests)
- [ ] `make format` applies scalafmt
- [ ] Understand Scala 3 enums, opaque types, union types
- [ ] Understand refined types (iron)
- [ ] Can write property-based tests with ScalaCheck
