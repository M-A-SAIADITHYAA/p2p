package p2p;

import java.io.*;
import java.util.*;

/**
 * SharedFileManager - Manages files shared by this peer
 * 
 * IN-MEMORY DESIGN JUSTIFICATION:
 * - File metadata is cached in memory for fast access
 * - Actual files remain on disk (no duplication)
 * - Metadata is refreshed when files change
 * - Small memory footprint (just metadata, not file contents)
 * 
 * This class scans the shared directory and maintains a list
 * of available files with their metadata (name, size, type).
 * 
 * @author P2P Resource Sharing Team
 */
public class SharedFileManager {
    
    /**
     * File information class
     */
    public static class FileInfo {
        private final String name;
        private final long size;
        private final String type;
        
        public FileInfo(String name, long size, String type) {
            this.name = name;
            this.size = size;
            this.type = type;
        }
        
        public String getName() { return name; }
        public long getSize() { return size; }
        public String getType() { return type; }
        
        public String getSizeFormatted() {
            return FileTransferHandler.formatSize(size);
        }
        
        @Override
        public String toString() {
            return name + " (" + getSizeFormatted() + ")";
        }
    }
    
    private final File sharedDirectory;
    private final Map<String, FileInfo> fileCache;
    
    /**
     * Constructor
     * @param dirPath Path to the shared files directory
     */
    public SharedFileManager(String dirPath) {
        this.sharedDirectory = new File(dirPath);
        this.fileCache = new HashMap<>();
        
        // Create directory if it doesn't exist
        if (!sharedDirectory.exists()) {
            sharedDirectory.mkdirs();
            System.out.println("[SharedFileManager] Created directory: " + sharedDirectory.getAbsolutePath());
        }
        
        // Initial scan
        refreshFileList();
    }
    
    /**
     * Scan directory and update file cache
     * Call this when files are added/removed
     */
    public synchronized void refreshFileList() {
        fileCache.clear();
        
        File[] files = sharedDirectory.listFiles();
        if (files == null) {
            return;
        }
        
        for (File file : files) {
            if (file.isFile()) {
                String name = file.getName();
                long size = file.length();
                String type = getFileType(name);
                fileCache.put(name, new FileInfo(name, size, type));
            }
        }
        
        System.out.println("[SharedFileManager] Found " + fileCache.size() + 
            " files in " + sharedDirectory.getPath());
    }
    
    /**
     * Get list of all shared files
     */
    public synchronized List<FileInfo> getSharedFiles() {
        // Refresh before returning (could optimize with file watcher)
        refreshFileList();
        return new ArrayList<>(fileCache.values());
    }
    
    /**
     * Get a specific file by name
     * @return File object or null if not found
     */
    public File getFile(String filename) {
        // Security: Prevent directory traversal attacks
        if (filename.contains("..") || filename.contains("/") || filename.contains("\\")) {
            System.err.println("[SharedFileManager] Invalid filename (path traversal attempt): " + filename);
            return null;
        }
        
        File file = new File(sharedDirectory, filename);
        if (file.exists() && file.isFile()) {
            return file;
        }
        return null;
    }
    
    /**
     * Add a file to the shared directory
     * Used by the upload API
     * 
     * @param filename Name of the file
     * @param inputStream File content stream
     * @return FileInfo of the added file
     */
    public FileInfo addFile(String filename, InputStream inputStream) throws IOException {
        // Security: sanitize filename
        filename = sanitizeFilename(filename);
        
        File outputFile = new File(sharedDirectory, filename);
        
        // Copy input stream to file
        try (FileOutputStream fos = new FileOutputStream(outputFile)) {
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                fos.write(buffer, 0, bytesRead);
            }
        }
        
        // Create and cache file info
        FileInfo info = new FileInfo(filename, outputFile.length(), getFileType(filename));
        synchronized (this) {
            fileCache.put(filename, info);
        }
        
        System.out.println("[SharedFileManager] Added file: " + info);
        return info;
    }
    
    /**
     * Remove a file from the shared directory
     */
    public boolean removeFile(String filename) {
        File file = getFile(filename);
        if (file != null && file.delete()) {
            synchronized (this) {
                fileCache.remove(filename);
            }
            System.out.println("[SharedFileManager] Removed file: " + filename);
            return true;
        }
        return false;
    }
    
    /**
     * Get the shared directory path
     */
    public String getSharedDirectoryPath() {
        return sharedDirectory.getAbsolutePath();
    }
    
    /**
     * Determine file type from extension
     */
    private String getFileType(String filename) {
        int dotIndex = filename.lastIndexOf('.');
        if (dotIndex > 0 && dotIndex < filename.length() - 1) {
            return filename.substring(dotIndex + 1).toUpperCase();
        }
        return "FILE";
    }
    
    /**
     * Sanitize filename to prevent security issues
     */
    private String sanitizeFilename(String filename) {
        // Remove path components
        int lastSlash = Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\'));
        if (lastSlash >= 0) {
            filename = filename.substring(lastSlash + 1);
        }
        
        // Remove dangerous characters
        filename = filename.replaceAll("[^a-zA-Z0-9._-]", "_");
        
        // Limit length
        if (filename.length() > 200) {
            String ext = "";
            int dot = filename.lastIndexOf('.');
            if (dot > 0) {
                ext = filename.substring(dot);
            }
            filename = filename.substring(0, 200 - ext.length()) + ext;
        }
        
        return filename;
    }
}
