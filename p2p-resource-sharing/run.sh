#!/bin/bash
# ===========================================
# P2P Resource Sharing - Run Script
# ===========================================

# Navigate to project root
cd "$(dirname "$0")"

# Default values
HTTP_PORT=${1:-8001}
TCP_PORT=${2:-9001}
SHARED_DIR=${3:-shared}
DOWNLOAD_DIR=${4:-downloads}

# Check if compiled
if [ ! -d "out" ] || [ -z "$(ls -A out 2>/dev/null)" ]; then
    echo "Application not compiled. Running build.sh first..."
    ./build.sh
    if [ $? -ne 0 ]; then
        exit 1
    fi
fi

# Create directories
mkdir -p "$SHARED_DIR"
mkdir -p "$DOWNLOAD_DIR"

# Run the peer
echo "Starting peer..."
java -cp out p2p.PeerNode \
    --http-port=$HTTP_PORT \
    --tcp-port=$TCP_PORT \
    --shared-dir=$SHARED_DIR \
    --download-dir=$DOWNLOAD_DIR
