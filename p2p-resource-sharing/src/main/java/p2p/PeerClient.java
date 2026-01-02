package p2p;

import java.io.*;
import java.net.*;
import java.util.*;

/**
 * PeerClient - TCP Client for connecting to other peers
 * 
 * This is the "client" side of each peer in our P2P network.
 * It connects to other peers to:
 * 1. List their shared files
 * 2. Download files from them
 * 
 * DISTRIBUTED SYSTEMS CONCEPT:
 * Each peer can initiate connections to other peers. This allows
 * any peer to request resources from any other peer - true P2P!
 * 
 * FAULT TOLERANCE:
 * The client handles connection failures gracefully, returning
 * appropriate error messages when a peer is offline.
 * 
 * @author P2P Resource Sharing Team
 */
public class PeerClient {
    
    private static final int CONNECTION_TIMEOUT = 5000;  // 5 seconds
    private static final int READ_TIMEOUT = 30000;       // 30 seconds
    
    /**
     * Ping a peer to check if it's online
     * 
     * @param ip Peer's IP address
     * @param port Peer's TCP port
     * @return true if peer responds, false otherwise
     */
    public static boolean ping(String ip, int port) {
        try (Socket socket = createSocket(ip, port)) {
            PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            
            out.println(PeerServer.CMD_PING);
            String response = in.readLine();
            
            return PeerServer.RESP_PONG.equals(response);
            
        } catch (IOException e) {
            return false;
        }
    }
    
    /**
     * Get list of files available on a remote peer
     * 
     * @param ip Peer's IP address
     * @param port Peer's TCP port
     * @return List of FileInfo objects, or empty list if failed
     */
    public static List<SharedFileManager.FileInfo> listFiles(String ip, int port) throws IOException {
        List<SharedFileManager.FileInfo> files = new ArrayList<>();
        
        try (Socket socket = createSocket(ip, port)) {
            PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            
            // Send LIST_FILES command
            out.println(PeerServer.CMD_LIST_FILES);
            
            // Read response
            String response = in.readLine();
            if (!PeerServer.RESP_OK.equals(response)) {
                throw new IOException("Failed to list files: " + response);
            }
            
            // Read file list until END marker
            String line;
            while ((line = in.readLine()) != null && !line.equals("END")) {
                // Parse: filename|size
                String[] parts = line.split("\\|");
                if (parts.length >= 2) {
                    String name = parts[0];
                    long size = Long.parseLong(parts[1]);
                    files.add(new SharedFileManager.FileInfo(name, size, getFileType(name)));
                }
            }
            
        } catch (ConnectException e) {
            throw new IOException("Peer is offline: " + ip + ":" + port);
        }
        
        return files;
    }
    
    /**
     * Download a file from a remote peer
     * 
     * DISTRIBUTED SYSTEMS CONCEPT: Chunked Transfer
     * Files are received in chunks to handle large files efficiently.
     * Each chunk is written to disk as it arrives, minimizing memory usage.
     * 
     * @param ip Peer's IP address
     * @param port Peer's TCP port
     * @param filename Name of file to download
     * @param downloadDir Directory to save the file
     * @return Path to downloaded file, or null if failed
     */
    public static File downloadFile(String ip, int port, String filename, String downloadDir) throws IOException {
        try (Socket socket = createSocket(ip, port)) {
            PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
            InputStream in = socket.getInputStream();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in));
            
            // Send GET_FILE command
            out.println(PeerServer.CMD_GET_FILE + " " + filename);
            
            // Read header response: OK|filename|size|chunks
            String response = reader.readLine();
            if (response == null || response.startsWith(PeerServer.RESP_ERROR)) {
                throw new IOException("Failed to get file: " + response);
            }
            
            // Parse header
            String[] parts = response.split("\\|");
            if (parts.length < 4 || !parts[0].equals(PeerServer.RESP_OK)) {
                throw new IOException("Invalid response format: " + response);
            }
            
            String receivedFilename = parts[1];
            long fileSize = Long.parseLong(parts[2]);
            int chunkCount = Integer.parseInt(parts[3]);
            
            System.out.println("[PeerClient] Downloading: " + receivedFilename + 
                " (" + fileSize + " bytes, " + chunkCount + " chunks)");
            
            // Create download directory if needed
            File dir = new File(downloadDir);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            
            // Download file
            File outputFile = new File(dir, receivedFilename);
            FileTransferHandler.receiveFile(in, outputFile, fileSize);
            
            System.out.println("[PeerClient] Download complete: " + outputFile.getAbsolutePath());
            return outputFile;
            
        } catch (ConnectException e) {
            throw new IOException("Peer is offline: " + ip + ":" + port);
        }
    }
    
    /**
     * Create a socket with proper timeouts
     * Timeouts are crucial for fault tolerance!
     */
    private static Socket createSocket(String ip, int port) throws IOException {
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(ip, port), CONNECTION_TIMEOUT);
        socket.setSoTimeout(READ_TIMEOUT);
        return socket;
    }
    
    /**
     * Determine file type from extension
     */
    private static String getFileType(String filename) {
        int dotIndex = filename.lastIndexOf('.');
        if (dotIndex > 0) {
            return filename.substring(dotIndex + 1).toUpperCase();
        }
        return "FILE";
    }
}
