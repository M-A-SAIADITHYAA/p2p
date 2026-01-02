# P2P Student Resource Sharing System

A decentralized peer-to-peer file sharing system for students to share study resources (PDFs, notes) without a central server.

## 📌 System Overview

- **Decentralized Architecture**: No central server for file storage
- **Each Peer Acts as Client AND Server**: True P2P design
- **Direct File Transfer**: Files are transferred directly between peers
- **Web-Based UI**: Modern, responsive interface

## 🏗️ Architecture

```
┌─────────────────────────────────────────────────────────────────────┐
│                           PEER NODE                                  │
├─────────────────────────────────────────────────────────────────────┤
│                                                                      │
│   ┌──────────────┐     ┌───────────────┐     ┌───────────────────┐ │
│   │   Web UI     │────▶│  HTTP Server  │────▶│  SharedFileManager│ │
│   │ (Browser)    │     │  (REST API)   │     │  (In-Memory)      │ │
│   └──────────────┘     └───────────────┘     └───────────────────┘ │
│                               │                                      │
│                               ▼                                      │
│                        ┌─────────────┐                              │
│                        │ PeerManager │                              │
│                        │ (In-Memory) │                              │
│                        └─────────────┘                              │
│                               │                                      │
│          ┌────────────────────┼────────────────────┐                │
│          ▼                    ▼                    ▼                │
│   ┌─────────────┐      ┌─────────────┐     ┌─────────────────────┐ │
│   │ PeerServer  │◀────▶│ PeerClient  │────▶│ FileTransferHandler │ │
│   │ (TCP:9001)  │      │ (TCP Out)   │     │ (64KB Chunks)       │ │
│   └─────────────┘      └─────────────┘     └─────────────────────┘ │
│          ▲                    │                                      │
│          │                    ▼                                      │
│          │            ┌───────────────┐                             │
│          └────────────│ OTHER PEERS   │                             │
│                       │  (Network)    │                             │
│                       └───────────────┘                             │
└─────────────────────────────────────────────────────────────────────┘
```

## 📂 Folder Structure

```
p2p-resource-sharing/
├── src/main/java/p2p/
│   ├── PeerNode.java           # Main entry point
│   ├── PeerServer.java         # TCP server for incoming connections
│   ├── PeerClient.java         # TCP client for outgoing connections
│   ├── FileTransferHandler.java # Chunked file transfer (64KB)
│   ├── HttpApiServer.java      # REST API for Web UI
│   ├── PeerManager.java        # Peer discovery & management
│   └── SharedFileManager.java  # Shared file management
├── web/
│   ├── index.html              # Main HTML page
│   ├── styles.css              # Modern dark theme CSS
│   └── app.js                  # Frontend JavaScript
├── shared/                     # Default shared files directory
├── downloads/                  # Downloaded files directory
└── README.md                   # This file
```

## 💻 Communication Model

### Web UI ↔ Backend (HTTP REST)
- **Protocol**: HTTP/1.1
- **Format**: JSON
- **Endpoints**:
  | Endpoint | Method | Description |
  |----------|--------|-------------|
  | `/api/status` | GET | Get peer status |
  | `/api/files` | GET | List local shared files |
  | `/api/upload` | POST | Upload a file to share |
  | `/api/peers` | GET/POST | Get/Add peers |
  | `/api/peer/{ip}/{port}/files` | GET | List files from remote peer |
  | `/api/download` | POST | Download file from remote peer |
  | `/api/downloads` | GET | List downloaded files |

### Peer ↔ Peer (TCP Sockets)
- **Protocol**: Custom TCP protocol
- **Commands**:
  - `PING` → `PONG` (health check)
  - `LIST_FILES` → `OK\nfile1|size1\nfile2|size2\nEND`
  - `GET_FILE filename` → `OK|filename|size|chunks` + chunked data

## 🧠 In-Memory Design Justification

| Component | Data Structure | Why In-Memory? |
|-----------|----------------|----------------|
| PeerManager | `ConcurrentHashMap<String, PeerInfo>` | Peers are dynamic; fast lookup needed for real-time status |
| SharedFileManager | `HashMap<String, FileInfo>` | Metadata only; actual files on disk; refreshed on demand |
| Active Transfers | Session-based tracking | Transient state; no persistence needed |
| Peer Status | Volatile boolean | Changes frequently; outdated quickly |

**Key Benefits**:
- **Low Latency**: No database round-trips
- **Simplicity**: No external dependencies
- **Appropriate for P2P**: Peer state is inherently transient
- **Memory Efficient**: Only metadata stored, not file contents

## 🚀 Steps to Run

### Prerequisites
- Java 11 or higher
- Modern web browser

### 1. Compile the Java Code

```bash
cd p2p-resource-sharing

# Create output directory
mkdir -p out

# Compile all Java files
javac -d out src/main/java/p2p/*.java
```

### 2. Run First Peer (Peer A)

```bash
# Create shared directory for Peer A
mkdir -p shared_a downloads_a

# Start Peer A
java -cp out p2p.PeerNode --http-port=8001 --tcp-port=9001 --shared-dir=shared_a --download-dir=downloads_a
```

### 3. Run Second Peer (Peer B) - New Terminal

```bash
cd p2p-resource-sharing

# Create shared directory for Peer B
mkdir -p shared_b downloads_b

# Start Peer B
java -cp out p2p.PeerNode --http-port=8002 --tcp-port=9002 --shared-dir=shared_b --download-dir=downloads_b
```

### 4. Access Web UI

- **Peer A**: Open http://localhost:8001 in browser
- **Peer B**: Open http://localhost:8002 in browser

### 5. Demo Flow

1. **On Peer A's Web UI**:
   - Upload a file (drag & drop or click)
   - File appears in "My Shared Files"

2. **On Peer B's Web UI**:
   - Add Peer A: IP=`localhost`, Port=`9001`
   - Click on Peer A in the peers list
   - See Peer A's files in "Remote Files"
   - Click "Download" on any file

3. **Verify**:
   - Downloaded file appears in Peer B's "Downloads" section
   - Check `downloads_b/` folder for the actual file

## 🛡️ Fault Tolerance

The system handles peer failures gracefully:

1. **Connection Timeout**: 5-second connection timeout prevents hanging
2. **Read Timeout**: 30-second read timeout for slow transfers
3. **Health Checks**: Automatic peer status checking every 30 seconds
4. **Offline Detection**: UI shows "Peer offline" when connection fails
5. **Graceful Errors**: User-friendly error messages

## 📋 Demo Explanation

### What This System Demonstrates

1. **Decentralized Architecture**
   - No single point of failure
   - Each peer is self-sufficient
   - Files stored locally at each peer

2. **Peer Discovery**
   - Manual peer addition (IP:Port)
   - Could be extended to use multicast/broadcast

3. **Direct P2P Transfer**
   - Files go directly peer-to-peer
   - No central server bottleneck

4. **Chunked Transfer**
   - 64KB chunks for large files
   - Memory-efficient streaming

5. **Real-time Status**
   - Live peer online/offline status
   - In-memory state management

### Learning Outcomes

- TCP Socket Programming in Java
- REST API design with embedded HTTP server
- In-memory data structure design for distributed systems
- Fault tolerance patterns (timeouts, health checks)
- Separation of concerns (Client/Server/Handler pattern)

## 🔧 Command-Line Options

```
java p2p.PeerNode [options]

Options:
  --http-port=PORT     HTTP port for Web UI (default: 8001)
  --tcp-port=PORT      TCP port for peer connections (default: 9001)
  --shared-dir=DIR     Directory for shared files (default: shared)
  --download-dir=DIR   Directory for downloads (default: downloads)
  --help, -h           Show help message
```

## 👥 Authors

P2P Resource Sharing Team - Distributed Systems Course

---

**Note**: This is an educational project demonstrating P2P concepts. For production use, additional security measures (encryption, authentication) would be required.
