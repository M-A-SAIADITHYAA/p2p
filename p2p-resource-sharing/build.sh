#!/bin/bash
# ===========================================
# P2P Resource Sharing - Build Script
# ===========================================

echo "╔══════════════════════════════════════════════════════════════╗"
echo "║       P2P Student Resource Sharing - Build Script            ║"
echo "╚══════════════════════════════════════════════════════════════╝"

# Navigate to project root
cd "$(dirname "$0")"

# Create output directory
echo "Creating output directory..."
mkdir -p out

# Compile Java files
echo "Compiling Java files..."
javac -d out src/main/java/p2p/*.java

if [ $? -eq 0 ]; then
    echo "✅ Build successful!"
    echo ""
    echo "To run the application:"
    echo "  ./run.sh [http-port] [tcp-port] [shared-dir]"
    echo ""
    echo "Example:"
    echo "  ./run.sh 8001 9001 shared_a"
else
    echo "❌ Build failed!"
    exit 1
fi
