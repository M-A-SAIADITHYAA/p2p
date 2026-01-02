package p2p;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * PeerManager - Manages known peers in our P2P network
 * 
 * DISTRIBUTED SYSTEMS CONCEPT: Peer Discovery
 * 
 * In a P2P network, peers need to know about each other to share files.
 * This class manages the list of known peers and their status.
 * 
 * IN-MEMORY DESIGN JUSTIFICATION:
 * - Peer availability changes frequently (peers go online/offline)
 * - Status needs to be checked in real-time
 * - No need for persistence - peer list can be rebuilt
 * - Fast access is critical for good user experience
 * 
 * We use ConcurrentHashMap for thread safety as multiple threads
 * may access the peer list simultaneously.
 * 
 * @author P2P Resource Sharing Team
 */
public class PeerManager {
    
    /**
     * Peer information class
     */
    public static class PeerInfo {
        private final String ip;
        private final int port;
        private volatile boolean online;
        private volatile long lastChecked;
        
        public PeerInfo(String ip, int port) {
            this.ip = ip;
            this.port = port;
            this.online = false;
            this.lastChecked = 0;
        }
        
        public String getIp() { return ip; }
        public int getPort() { return port; }
        public boolean isOnline() { return online; }
        public long getLastChecked() { return lastChecked; }
        
        public void setOnline(boolean online) { 
            this.online = online; 
            this.lastChecked = System.currentTimeMillis();
        }
        
        public String getKey() { return ip + ":" + port; }
        
        @Override
        public String toString() {
            return ip + ":" + port + " (" + (online ? "online" : "offline") + ")";
        }
    }
    
    // Thread-safe storage for peers
    // Key: "ip:port" string, Value: PeerInfo object
    private final ConcurrentHashMap<String, PeerInfo> peers;
    
    // Executor for background health checks
    private final ScheduledExecutorService healthChecker;
    
    public PeerManager() {
        this.peers = new ConcurrentHashMap<>();
        this.healthChecker = Executors.newSingleThreadScheduledExecutor();
        
        // Schedule periodic health checks every 30 seconds
        healthChecker.scheduleWithFixedDelay(this::checkAllPeers, 10, 30, TimeUnit.SECONDS);
    }
    
    /**
     * Add a new peer to our known list
     * 
     * @param ip Peer's IP address
     * @param port Peer's TCP port
     * @return true if added, false if already exists
     */
    public boolean addPeer(String ip, int port) {
        String key = ip + ":" + port;
        if (peers.containsKey(key)) {
            return false;
        }
        
        PeerInfo peer = new PeerInfo(ip, port);
        peers.put(key, peer);
        System.out.println("[PeerManager] Added peer: " + key);
        
        // Check if peer is online immediately
        checkPeerAsync(peer);
        
        return true;
    }
    
    /**
     * Remove a peer from our list
     */
    public boolean removePeer(String ip, int port) {
        String key = ip + ":" + port;
        PeerInfo removed = peers.remove(key);
        if (removed != null) {
            System.out.println("[PeerManager] Removed peer: " + key);
            return true;
        }
        return false;
    }
    
    /**
     * Get a specific peer
     */
    public PeerInfo getPeer(String ip, int port) {
        return peers.get(ip + ":" + port);
    }
    
    /**
     * Get all known peers
     */
    public List<PeerInfo> getAllPeers() {
        return new ArrayList<>(peers.values());
    }
    
    /**
     * Get only online peers
     */
    public List<PeerInfo> getOnlinePeers() {
        List<PeerInfo> online = new ArrayList<>();
        for (PeerInfo peer : peers.values()) {
            if (peer.isOnline()) {
                online.add(peer);
            }
        }
        return online;
    }
    
    /**
     * Check if a specific peer is online
     * 
     * FAULT TOLERANCE: This is how we handle peer failures gracefully.
     * Instead of crashing, we mark peers as offline and inform the user.
     */
    public boolean checkPeer(String ip, int port) {
        PeerInfo peer = peers.get(ip + ":" + port);
        if (peer == null) {
            return false;
        }
        
        boolean online = PeerClient.ping(ip, port);
        peer.setOnline(online);
        return online;
    }
    
    /**
     * Check peer status asynchronously
     */
    private void checkPeerAsync(PeerInfo peer) {
        healthChecker.submit(() -> {
            boolean online = PeerClient.ping(peer.getIp(), peer.getPort());
            peer.setOnline(online);
        });
    }
    
    /**
     * Check all peers' status
     * This runs periodically in the background
     */
    private void checkAllPeers() {
        for (PeerInfo peer : peers.values()) {
            try {
                boolean online = PeerClient.ping(peer.getIp(), peer.getPort());
                peer.setOnline(online);
            } catch (Exception e) {
                peer.setOnline(false);
            }
        }
        System.out.println("[PeerManager] Health check complete. " + 
            getOnlinePeers().size() + "/" + peers.size() + " peers online");
    }
    
    /**
     * Load peers from a file (for persistence between restarts)
     * Format: One peer per line as "ip:port"
     */
    public void loadFromFile(String filename) {
        File file = new File(filename);
        if (!file.exists()) {
            return;
        }
        
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("#")) {
                    String[] parts = line.split(":");
                    if (parts.length == 2) {
                        addPeer(parts[0], Integer.parseInt(parts[1]));
                    }
                }
            }
            System.out.println("[PeerManager] Loaded " + peers.size() + " peers from " + filename);
        } catch (IOException e) {
            System.err.println("[PeerManager] Failed to load peers: " + e.getMessage());
        }
    }
    
    /**
     * Save peers to a file
     */
    public void saveToFile(String filename) {
        try (PrintWriter writer = new PrintWriter(new FileWriter(filename))) {
            writer.println("# P2P Peer List");
            writer.println("# Format: ip:port");
            for (PeerInfo peer : peers.values()) {
                writer.println(peer.getIp() + ":" + peer.getPort());
            }
            System.out.println("[PeerManager] Saved " + peers.size() + " peers to " + filename);
        } catch (IOException e) {
            System.err.println("[PeerManager] Failed to save peers: " + e.getMessage());
        }
    }
    
    /**
     * Shutdown the peer manager
     */
    public void shutdown() {
        healthChecker.shutdown();
    }
}
