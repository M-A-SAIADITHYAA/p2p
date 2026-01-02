package p2p;

import java.io.*;

/**
 * FileTransferHandler - Handles chunked file transfer between peers
 * 
 * DISTRIBUTED SYSTEMS CONCEPT: Chunked Transfer
 * 
 * Why chunk files?
 * 1. MEMORY EFFICIENCY: Don't load entire large files into memory
 * 2. NETWORK UTILIZATION: Send data as it's read from disk
 * 3. PROGRESS TRACKING: Can report progress after each chunk
 * 4. RESUMABILITY: (Future) Can resume from last successful chunk
 * 5. ERROR DETECTION: Can validate each chunk independently
 * 
 * Protocol:
 * - Each chunk is prefixed with its size (4-byte int)
 * - Receiver reads size, then reads exactly that many bytes
 * - Last chunk may be smaller than CHUNK_SIZE
 * 
 * @author P2P Resource Sharing Team
 */
public class FileTransferHandler {
    
    // 64KB chunks - good balance between network efficiency and memory usage
    public static final int CHUNK_SIZE = 64 * 1024;
    
    /**
     * Send a file in chunks over a stream
     * 
     * Protocol:
     * 1. For each chunk: send [size:4bytes][data:size bytes]
     * 2. Final chunk: send [0:4bytes] to mark end
     * 
     * @param file The file to send
     * @param out Output stream to write to
     */
    public static void sendFile(File file, OutputStream out) throws IOException {
        DataOutputStream dataOut = new DataOutputStream(out);
        byte[] buffer = new byte[CHUNK_SIZE];
        long totalSent = 0;
        long fileSize = file.length();
        
        try (FileInputStream fis = new FileInputStream(file)) {
            int bytesRead;
            
            while ((bytesRead = fis.read(buffer)) > 0) {
                // Send chunk size followed by chunk data
                dataOut.writeInt(bytesRead);
                dataOut.write(buffer, 0, bytesRead);
                dataOut.flush();
                
                totalSent += bytesRead;
                
                // Progress logging (every 1MB)
                if (totalSent % (1024 * 1024) < CHUNK_SIZE) {
                    int percent = (int) ((totalSent * 100) / fileSize);
                    System.out.println("[FileTransfer] Sent: " + percent + "% (" + 
                        formatSize(totalSent) + " / " + formatSize(fileSize) + ")");
                }
            }
            
            // Send end marker (size = 0)
            dataOut.writeInt(0);
            dataOut.flush();
        }
        
        System.out.println("[FileTransfer] Transfer complete: " + formatSize(totalSent));
    }
    
    /**
     * Receive a file in chunks from a stream
     * 
     * Protocol:
     * 1. Read chunk size (4 bytes)
     * 2. If size > 0, read that many bytes and write to file
     * 3. If size = 0, transfer is complete
     * 
     * @param in Input stream to read from
     * @param outputFile File to write to
     * @param expectedSize Expected total file size (for validation)
     */
    public static void receiveFile(InputStream in, File outputFile, long expectedSize) throws IOException {
        DataInputStream dataIn = new DataInputStream(in);
        byte[] buffer = new byte[CHUNK_SIZE];
        long totalReceived = 0;
        
        try (FileOutputStream fos = new FileOutputStream(outputFile)) {
            while (true) {
                // Read chunk size
                int chunkSize = dataIn.readInt();
                
                // Check for end marker
                if (chunkSize == 0) {
                    break;
                }
                
                // Read chunk data
                int bytesRead = 0;
                while (bytesRead < chunkSize) {
                    int read = dataIn.read(buffer, 0, Math.min(chunkSize - bytesRead, buffer.length));
                    if (read < 0) {
                        throw new IOException("Unexpected end of stream");
                    }
                    fos.write(buffer, 0, read);
                    bytesRead += read;
                    totalReceived += read;
                }
                
                // Progress logging (every 1MB)
                if (totalReceived % (1024 * 1024) < CHUNK_SIZE && expectedSize > 0) {
                    int percent = (int) ((totalReceived * 100) / expectedSize);
                    System.out.println("[FileTransfer] Received: " + percent + "% (" + 
                        formatSize(totalReceived) + " / " + formatSize(expectedSize) + ")");
                }
            }
        }
        
        System.out.println("[FileTransfer] Received complete: " + formatSize(totalReceived));
        
        // Validate file size
        if (expectedSize > 0 && totalReceived != expectedSize) {
            System.err.println("[FileTransfer] WARNING: Size mismatch! Expected " + 
                expectedSize + " but received " + totalReceived);
        }
    }
    
    /**
     * Format file size for human-readable display
     * e.g., 1500000 -> "1.43 MB"
     */
    public static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.2f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format("%.2f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }
}
