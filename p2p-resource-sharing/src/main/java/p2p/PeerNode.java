package p2p;

/**
 * PeerNode - Main entry point for the P2P Resource Sharing System
 * 
 * This class initializes and coordinates all components of a peer node:
 * - HTTP Server for REST API (Web UI communication)
 * - TCP Server for peer-to-peer file transfers
 * - Peer Manager for tracking other peers
 * - Shared File Manager for local file management
 * 
 * Each peer acts as both client AND server - this is the essence of P2P!
 * 
 * Usage: java p2p.PeerNode --http-port=8001 --tcp-port=9001 --shared-dir=shared_a
 * 
 * @author P2P Resource Sharing Team
 */
public class PeerNode {
    
    // Configuration for this peer
    private final int httpPort;      // Port for Web UI REST API
    private final int tcpPort;       // Port for peer-to-peer TCP connections
    private final String sharedDir;  // Directory containing files to share
    private final String downloadDir; // Directory for downloaded files
    
    // Core components
    private PeerServer peerServer;           // Handles incoming peer connections
    private HttpApiServer httpApiServer;     // Handles Web UI requests
    private PeerManager peerManager;         // Manages known peers
    private SharedFileManager fileManager;   // Manages shared files
    
    /**
     * Constructor - Sets up the peer with specified configuration
     */
    public PeerNode(int httpPort, int tcpPort, String sharedDir, String downloadDir) {
        this.httpPort = httpPort;
        this.tcpPort = tcpPort;
        this.sharedDir = sharedDir;
        this.downloadDir = downloadDir;
        
        System.out.println("╔══════════════════════════════════════════════════════════════╗");
        System.out.println("║       P2P Student Resource Sharing System - Peer Node        ║");
        System.out.println("╠══════════════════════════════════════════════════════════════╣");
        System.out.printf("║  HTTP Port: %-50d║%n", httpPort);
        System.out.printf("║  TCP Port:  %-50d║%n", tcpPort);
        System.out.printf("║  Shared:    %-50s║%n", sharedDir);
        System.out.printf("║  Downloads: %-50s║%n", downloadDir);
        System.out.println("╚══════════════════════════════════════════════════════════════╝");
    }
    
    /**
     * Start all peer services
     * This method brings the peer online and ready for file sharing
     */
    public void start() {
        try {
            // Initialize managers (in-memory data structures)
            peerManager = new PeerManager();
            fileManager = new SharedFileManager(sharedDir);
            
            // Start the TCP server for peer connections
            // This allows other peers to connect and request files
            peerServer = new PeerServer(tcpPort, fileManager);
            Thread serverThread = new Thread(peerServer);
            serverThread.setDaemon(true);
            serverThread.start();
            System.out.println("✓ PeerServer started on TCP port " + tcpPort);
            
            // Start the HTTP server for Web UI
            // This allows the browser to interact with our peer
            httpApiServer = new HttpApiServer(httpPort, tcpPort, peerManager, fileManager, downloadDir);
            httpApiServer.start();
            System.out.println("✓ HTTP API Server started on port " + httpPort);
            
            System.out.println("\n★ Peer is ONLINE and ready for file sharing!");
            System.out.println("  Open http://localhost:" + httpPort + " in your browser");
            System.out.println("\nPress Ctrl+C to shutdown...\n");
            
            // Keep the main thread alive
            Thread.currentThread().join();
            
        } catch (Exception e) {
            System.err.println("✗ Failed to start peer: " + e.getMessage());
            e.printStackTrace();
            shutdown();
        }
    }
    
    /**
     * Gracefully shutdown all services
     */
    public void shutdown() {
        System.out.println("\nShutting down peer...");
        if (peerServer != null) peerServer.stop();
        if (httpApiServer != null) httpApiServer.stop();
        System.out.println("Peer shutdown complete.");
    }
    
    /**
     * Main method - Entry point
     * Parses command line arguments and starts the peer
     */
    public static void main(String[] args) {
        // Default configuration
        int httpPort = 8001;
        int tcpPort = 9001;
        String sharedDir = "shared";
        String downloadDir = "downloads";
        
        // Parse command line arguments
        for (String arg : args) {
            if (arg.startsWith("--http-port=")) {
                httpPort = Integer.parseInt(arg.substring(12));
            } else if (arg.startsWith("--tcp-port=")) {
                tcpPort = Integer.parseInt(arg.substring(11));
            } else if (arg.startsWith("--shared-dir=")) {
                sharedDir = arg.substring(13);
            } else if (arg.startsWith("--download-dir=")) {
                downloadDir = arg.substring(15);
            } else if (arg.equals("--help") || arg.equals("-h")) {
                printHelp();
                return;
            }
        }
        
        // Create and start the peer node
        PeerNode peer = new PeerNode(httpPort, tcpPort, sharedDir, downloadDir);
        
        // Add shutdown hook for graceful termination
        Runtime.getRuntime().addShutdownHook(new Thread(peer::shutdown));
        
        peer.start();
    }
    
    /**
     * Print help information
     */
    private static void printHelp() {
        System.out.println("P2P Student Resource Sharing System");
        System.out.println("\nUsage: java p2p.PeerNode [options]");
        System.out.println("\nOptions:");
        System.out.println("  --http-port=PORT     HTTP port for Web UI (default: 8001)");
        System.out.println("  --tcp-port=PORT      TCP port for peer connections (default: 9001)");
        System.out.println("  --shared-dir=DIR     Directory for shared files (default: shared)");
        System.out.println("  --download-dir=DIR   Directory for downloads (default: downloads)");
        System.out.println("  --help, -h           Show this help message");
        System.out.println("\nExample:");
        System.out.println("  java p2p.PeerNode --http-port=8001 --tcp-port=9001 --shared-dir=shared_a");
    }
}
