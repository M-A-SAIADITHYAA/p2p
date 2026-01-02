package p2p;

import java.io.*;
import java.net.*;
import java.util.concurrent.*;

/**
 * PeerServer - TCP Server for handling incoming peer connections
 * 
 * This is the "server" side of each peer in our P2P network.
 * It listens for connections from other peers who want to:
 * 1. List our shared files (LIST_FILES command)
 * 2. Download a file from us (GET_FILE command)
 * 
 * DISTRIBUTED SYSTEMS CONCEPT:
 * In P2P, every node is both client AND server. This class implements
 * the server functionality - accepting requests from other peers.
 * 
 * @author P2P Resource Sharing Team
 */
public class PeerServer implements Runnable {
    
    private final int port;
    private final SharedFileManager fileManager;
    private ServerSocket serverSocket;
    private volatile boolean running = true;
    private ExecutorService threadPool;
    
    // Protocol commands
    public static final String CMD_LIST_FILES = "LIST_FILES";
    public static final String CMD_GET_FILE = "GET_FILE";
    public static final String CMD_PING = "PING";
    public static final String RESP_OK = "OK";
    public static final String RESP_ERROR = "ERROR";
    public static final String RESP_PONG = "PONG";
    
    /**
     * Constructor
     * @param port TCP port to listen on
     * @param fileManager Manager for accessing shared files
     */
    public PeerServer(int port, SharedFileManager fileManager) {
        this.port = port;
        this.fileManager = fileManager;
        // Thread pool for handling multiple concurrent connections
        this.threadPool = Executors.newCachedThreadPool();
    }
    
    /**
     * Main server loop - accepts incoming connections
     */
    @Override
    public void run() {
        try {
            serverSocket = new ServerSocket(port);
            serverSocket.setReuseAddress(true);
            System.out.println("[PeerServer] Listening on port " + port);
            
            while (running) {
                try {
                    // Accept incoming connection (blocking call)
                    Socket clientSocket = serverSocket.accept();
                    System.out.println("[PeerServer] Connection from: " + 
                        clientSocket.getInetAddress().getHostAddress());
                    
                    // Handle each connection in a separate thread
                    // This allows multiple peers to connect simultaneously
                    threadPool.execute(() -> handleClient(clientSocket));
                    
                } catch (SocketException e) {
                    if (running) {
                        System.err.println("[PeerServer] Socket error: " + e.getMessage());
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("[PeerServer] Failed to start: " + e.getMessage());
        }
    }
    
    /**
     * Handle a single client connection
     * Reads commands and responds accordingly
     * 
     * Protocol:
     * - Client sends: COMMAND [args]
     * - Server responds: OK/ERROR followed by data
     */
    private void handleClient(Socket socket) {
        try (
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            OutputStream out = socket.getOutputStream();
            PrintWriter writer = new PrintWriter(out, true)
        ) {
            // Set socket timeout to prevent hanging
            socket.setSoTimeout(30000); // 30 seconds
            
            // Read the command from client
            String command = in.readLine();
            if (command == null || command.isEmpty()) {
                return;
            }
            
            System.out.println("[PeerServer] Received command: " + command);
            
            // Parse and execute command
            if (command.equals(CMD_PING)) {
                // Simple health check - respond with PONG
                writer.println(RESP_PONG);
                
            } else if (command.equals(CMD_LIST_FILES)) {
                // Send list of available files
                handleListFiles(writer);
                
            } else if (command.startsWith(CMD_GET_FILE)) {
                // Extract filename and send the file
                String filename = command.substring(CMD_GET_FILE.length()).trim();
                handleGetFile(filename, out, writer);
                
            } else {
                // Unknown command
                writer.println(RESP_ERROR + " Unknown command: " + command);
            }
            
        } catch (SocketTimeoutException e) {
            System.err.println("[PeerServer] Client timeout");
        } catch (IOException e) {
            System.err.println("[PeerServer] Client error: " + e.getMessage());
        } finally {
            try {
                socket.close();
            } catch (IOException e) {
                // Ignore close errors
            }
        }
    }
    
    /**
     * Handle LIST_FILES command
     * Sends a list of all shared files with their metadata
     * 
     * Response format:
     * OK
     * filename1|size1
     * filename2|size2
     * END
     */
    private void handleListFiles(PrintWriter writer) {
        writer.println(RESP_OK);
        
        for (SharedFileManager.FileInfo file : fileManager.getSharedFiles()) {
            // Send: filename|size
            writer.println(file.getName() + "|" + file.getSize());
        }
        
        writer.println("END");
    }
    
    /**
     * Handle GET_FILE command
     * Sends the requested file in chunks
     * 
     * DISTRIBUTED SYSTEMS CONCEPT: Chunked Transfer
     * Large files are split into smaller chunks (64KB each).
     * This prevents memory issues and allows for:
     * - Progress tracking
     * - Resumable downloads (future enhancement)
     * - Better network utilization
     * 
     * Protocol:
     * 1. Send: OK|filename|filesize|chunkcount
     * 2. Send: [chunk_size as 4-byte int][chunk_data]
     * 3. Repeat step 2 for each chunk
     */
    private void handleGetFile(String filename, OutputStream out, PrintWriter writer) throws IOException {
        File file = fileManager.getFile(filename);
        
        if (file == null || !file.exists()) {
            writer.println(RESP_ERROR + " File not found: " + filename);
            return;
        }
        
        long fileSize = file.length();
        int chunkSize = FileTransferHandler.CHUNK_SIZE;
        int chunkCount = (int) Math.ceil((double) fileSize / chunkSize);
        
        // Send header: OK|filename|size|chunks
        writer.println(RESP_OK + "|" + filename + "|" + fileSize + "|" + chunkCount);
        writer.flush();
        
        // Use FileTransferHandler to send file in chunks
        FileTransferHandler.sendFile(file, out);
        
        System.out.println("[PeerServer] Sent file: " + filename + " (" + fileSize + " bytes)");
    }
    
    /**
     * Stop the server gracefully
     */
    public void stop() {
        running = false;
        threadPool.shutdown();
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException e) {
            // Ignore close errors
        }
        System.out.println("[PeerServer] Stopped");
    }
}
