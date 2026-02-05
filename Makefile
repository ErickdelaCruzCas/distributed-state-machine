.PHONY: compile test format clean help infra-up infra-down infra-verify infra-logs

help: ## Show this help message
	@echo 'Usage: make [target]'
	@echo ''
	@echo 'Available targets:'
	@awk 'BEGIN {FS = ":.*?## "} /^[a-zA-Z_-]+:.*?## / {printf "  %-15s %s\n", $$1, $$2}' $(MAKEFILE_LIST)

compile: ## Compile all modules
	sbt compile

test: ## Run all tests
	sbt test

format: ## Format code with scalafmt
	sbt scalafmtAll

format-check: ## Check code formatting
	sbt scalafmtCheckAll

clean: ## Clean build artifacts
	sbt clean

console: ## Start Scala REPL with domain module loaded
	sbt "domain/console"

test-domain: ## Run only domain tests
	sbt "domain/test"

test-watch: ## Run tests in watch mode
	sbt ~test

coverage: ## Run tests with coverage report
	sbt clean coverage test coverageReport

# Infrastructure targets (Phase 1+)

infra-up: ## Start infrastructure (PostgreSQL + Temporal)
	docker-compose up -d

infra-down: ## Stop infrastructure
	docker-compose down

infra-verify: ## Verify infrastructure is running correctly
	./scripts/verify-infrastructure.sh

infra-logs: ## Show infrastructure logs
	docker-compose logs -f

infra-restart: ## Restart infrastructure services
	docker-compose restart

infra-clean: ## Stop and remove all data (WARNING: deletes volumes!)
	docker-compose down -v
