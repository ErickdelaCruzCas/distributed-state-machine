#!/bin/bash

# Verify infrastructure is running and accessible
# Part of Phase 1.1: Infrastructure Setup

set -e

echo "🔍 Verifying infrastructure setup..."
echo ""

# Colors for output
GREEN='\033[0;32m'
RED='\033[0;31m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

# Check if Docker is running
echo -n "Checking Docker... "
if ! docker info > /dev/null 2>&1; then
    echo -e "${RED}✗${NC} Docker is not running"
    echo "Please start Docker Desktop and try again"
    exit 1
fi
echo -e "${GREEN}✓${NC} Docker is running"

# Check if docker-compose.yml exists
echo -n "Checking docker-compose.yml... "
if [ ! -f "docker-compose.yml" ]; then
    echo -e "${RED}✗${NC} docker-compose.yml not found"
    exit 1
fi
echo -e "${GREEN}✓${NC} Found"

# Start services if not already running
echo ""
echo "Starting services (this may take a minute on first run)..."
docker-compose up -d

# Wait for services to be healthy
echo ""
echo "Waiting for services to be ready..."

# Wait for PostgreSQL
echo -n "Waiting for PostgreSQL... "
MAX_RETRIES=30
RETRY_COUNT=0
until docker-compose exec -T postgres pg_isready -U payment_user -d payment_workflows > /dev/null 2>&1; do
    RETRY_COUNT=$((RETRY_COUNT + 1))
    if [ $RETRY_COUNT -ge $MAX_RETRIES ]; then
        echo -e "${RED}✗${NC} Timeout waiting for PostgreSQL"
        docker-compose logs postgres
        exit 1
    fi
    sleep 1
done
echo -e "${GREEN}✓${NC} Ready"

# Verify PostgreSQL connection and test data
echo -n "Verifying PostgreSQL connection... "
if docker-compose exec -T postgres psql -U payment_user -d payment_workflows -c "SELECT COUNT(*) FROM payments;" > /dev/null 2>&1; then
    echo -e "${GREEN}✓${NC} Connected"

    # Show test data
    echo -n "Checking test data... "
    COUNT=$(docker-compose exec -T postgres psql -U payment_user -d payment_workflows -t -c "SELECT COUNT(*) FROM payments;" | tr -d ' \n')
    if [ "$COUNT" -ge "2" ]; then
        echo -e "${GREEN}✓${NC} Found $COUNT test payments"
    else
        echo -e "${YELLOW}⚠${NC}  Expected at least 2 test payments, found $COUNT"
    fi
else
    echo -e "${RED}✗${NC} Failed to connect"
    docker-compose logs postgres
    exit 1
fi

# Wait for Temporal
echo -n "Waiting for Temporal server... "
RETRY_COUNT=0
MAX_RETRIES=60
until docker-compose exec -T temporal tctl --address temporal:7233 cluster health 2>/dev/null | grep -q "SERVING"; do
    RETRY_COUNT=$((RETRY_COUNT + 1))
    if [ $RETRY_COUNT -ge $MAX_RETRIES ]; then
        echo -e "${RED}✗${NC} Timeout waiting for Temporal"
        docker-compose logs temporal
        exit 1
    fi
    sleep 1
done
echo -e "${GREEN}✓${NC} Ready"

# Verify Temporal namespaces
echo -n "Verifying Temporal default namespace... "
if docker-compose exec -T temporal tctl --address temporal:7233 --namespace default namespace describe > /dev/null 2>&1; then
    echo -e "${GREEN}✓${NC} Available"
else
    echo -e "${YELLOW}⚠${NC}  Namespace not found, registering..."
    docker-compose exec -T temporal tctl --address temporal:7233 --namespace default namespace register
fi

echo ""
echo -e "${GREEN}✅ Infrastructure verification complete!${NC}"
echo ""
echo "Services running:"
echo "  📊 PostgreSQL:    localhost:5432"
echo "     Database:      payment_workflows"
echo "     User:          payment_user"
echo "     Password:      payment_pass"
echo ""
echo "  ⏱️  Temporal:      localhost:7233 (gRPC)"
echo "  🌐 Temporal UI:   http://localhost:8080"
echo "     (alternative)  http://localhost:8233"
echo ""
echo "Quick commands:"
echo "  View logs:        docker-compose logs -f"
echo "  Stop services:    docker-compose down"
echo "  Restart:          docker-compose restart"
echo "  Clean shutdown:   docker-compose down -v  (removes data!)"
echo ""
echo "Next steps:"
echo "  1. Open Temporal UI: http://localhost:8080"
echo "  2. Test PostgreSQL:   docker-compose exec postgres psql -U payment_user -d payment_workflows"
echo "  3. Proceed to Phase 1.2: Persistence Module"
