#!/usr/bin/env bash

set -e

echo "🔍 Verifying development environment setup..."
echo ""

# Check Java
echo -n "Checking Java... "
if command -v java &> /dev/null; then
    JAVA_VERSION=$(java -version 2>&1 | head -n 1 | cut -d'"' -f2)
    echo "✅ Java $JAVA_VERSION"
else
    echo "❌ Java not found"
    echo "   Install Java 17+: brew install openjdk@17"
    exit 1
fi

# Check sbt
echo -n "Checking sbt... "
if command -v sbt &> /dev/null; then
    SBT_VERSION=$(sbt --version 2>&1 | grep "sbt version" | cut -d' ' -f4)
    echo "✅ sbt $SBT_VERSION"
else
    echo "❌ sbt not found"
    echo "   Install sbt: brew install sbt"
    exit 1
fi

# Check Scala
echo -n "Checking Scala... "
if command -v scala &> /dev/null; then
    SCALA_VERSION=$(scala -version 2>&1 | cut -d' ' -f5)
    echo "✅ Scala $SCALA_VERSION"
else
    echo "⚠️  Scala CLI not found (optional)"
    echo "   sbt will download Scala 3.3.1 automatically"
fi

# Check Make
echo -n "Checking Make... "
if command -v make &> /dev/null; then
    echo "✅ Make available"
else
    echo "⚠️  Make not found (optional, but recommended)"
fi

echo ""
echo "🎉 Environment check complete!"
echo ""
echo "Next steps:"
echo "  1. Run 'sbt compile' to download dependencies and compile"
echo "  2. Run 'sbt test' to run tests"
echo "  3. Or use 'make compile' and 'make test'"
