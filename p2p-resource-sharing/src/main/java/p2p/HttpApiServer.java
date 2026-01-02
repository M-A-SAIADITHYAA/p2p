package p2p;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * HttpApiServer - REST API Server for Web UI communication
 * 
 * This server exposes HTTP endpoints that the Web UI uses to:
 * - Upload files to share
 * - View local and remote files
 * - Manage peers
 * - Download files from other peers
 * 
 * Uses Java's built-in com.sun.net.httpserver (no external dependencies!)
 * 
 * COMMUNICATION MODEL: RESTful HTTP
 * - Simple request/response pattern
 * - JSON for data exchange
 * - Stateless design
 * 
 * @author P2P Resource Sharing Team
 */
public class HttpApiServer {
    
    private final int httpPort;
    private final int tcpPort;
    private final PeerManager peerManager;
    private final SharedFileManager fileManager;
    private final String downloadDir;
    private HttpServer server;
    
    public HttpApiServer(int httpPort, int tcpPort, PeerManager peerManager, 
                         SharedFileManager fileManager, String downloadDir) {
        this.httpPort = httpPort;
        this.tcpPort = tcpPort;
        this.peerManager = peerManager;
        this.fileManager = fileManager;
        this.downloadDir = downloadDir;
    }
    
    /**
     * Start the HTTP server
     */
    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(httpPort), 0);
        
        // API Endpoints
        server.createContext("/api/status", this::handleStatus);
        server.createContext("/api/files", this::handleLocalFiles);
        server.createContext("/api/peers", this::handlePeers);
        server.createContext("/api/peer/", this::handleRemotePeer);
        server.createContext("/api/upload", this::handleUpload);
        server.createContext("/api/download", this::handleDownload);
        server.createContext("/api/downloads", this::handleDownloadsList);
        
        // Serve static files (Web UI)
        server.createContext("/", this::handleStaticFiles);
        
        server.setExecutor(null); // Use default executor
        server.start();
        
        System.out.println("[HttpApiServer] Started on port " + httpPort);
    }
    
    /**
     * Stop the HTTP server
     */
    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }
    
    /**
     * GET /api/status - Get peer status information
     */
    private void handleStatus(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        
        if ("OPTIONS".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        
        String json = String.format(
            "{\"httpPort\":%d,\"tcpPort\":%d,\"sharedDir\":\"%s\",\"fileCount\":%d,\"peerCount\":%d}",
            httpPort, tcpPort, 
            escapeJson(fileManager.getSharedDirectoryPath()),
            fileManager.getSharedFiles().size(),
            peerManager.getAllPeers().size()
        );
        
        sendJson(exchange, 200, json);
    }
    
    /**
     * GET /api/files - List local shared files
     */
    private void handleLocalFiles(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        
        if ("OPTIONS".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        
        StringBuilder json = new StringBuilder("[");
        boolean first = true;
        
        for (SharedFileManager.FileInfo file : fileManager.getSharedFiles()) {
            if (!first) json.append(",");
            first = false;
            json.append(String.format(
                "{\"name\":\"%s\",\"size\":%d,\"sizeFormatted\":\"%s\",\"type\":\"%s\"}",
                escapeJson(file.getName()),
                file.getSize(),
                escapeJson(file.getSizeFormatted()),
                escapeJson(file.getType())
            ));
        }
        
        json.append("]");
        sendJson(exchange, 200, json.toString());
    }
    
    /**
     * GET/POST /api/peers - Get or add peers
     */
    private void handlePeers(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        
        String method = exchange.getRequestMethod();
        
        if ("OPTIONS".equals(method)) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        
        if ("GET".equals(method)) {
            // Return list of known peers
            StringBuilder json = new StringBuilder("[");
            boolean first = true;
            
            for (PeerManager.PeerInfo peer : peerManager.getAllPeers()) {
                if (!first) json.append(",");
                first = false;
                json.append(String.format(
                    "{\"ip\":\"%s\",\"port\":%d,\"online\":%b}",
                    escapeJson(peer.getIp()),
                    peer.getPort(),
                    peer.isOnline()
                ));
            }
            
            json.append("]");
            sendJson(exchange, 200, json.toString());
            
        } else if ("POST".equals(method)) {
            // Add a new peer
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            
            // Simple JSON parsing (ip and port)
            String ip = extractJsonValue(body, "ip");
            String portStr = extractJsonValue(body, "port");
            
            if (ip == null || portStr == null) {
                sendJson(exchange, 400, "{\"error\":\"Missing ip or port\"}");
                return;
            }
            
            try {
                int port = Integer.parseInt(portStr);
                boolean added = peerManager.addPeer(ip, port);
                
                if (added) {
                    sendJson(exchange, 201, "{\"success\":true,\"message\":\"Peer added\"}");
                } else {
                    sendJson(exchange, 200, "{\"success\":false,\"message\":\"Peer already exists\"}");
                }
            } catch (NumberFormatException e) {
                sendJson(exchange, 400, "{\"error\":\"Invalid port number\"}");
            }
            
        } else if ("DELETE".equals(method)) {
            // Remove a peer
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String ip = extractJsonValue(body, "ip");
            String portStr = extractJsonValue(body, "port");
            
            if (ip != null && portStr != null) {
                int port = Integer.parseInt(portStr);
                peerManager.removePeer(ip, port);
                sendJson(exchange, 200, "{\"success\":true}");
            } else {
                sendJson(exchange, 400, "{\"error\":\"Missing ip or port\"}");
            }
        }
    }
    
    /**
     * GET /api/peer/{ip}/{port}/files - List files from a remote peer
     */
    private void handleRemotePeer(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        
        if ("OPTIONS".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        
        // Parse path: /api/peer/{ip}/{port}/files
        String path = exchange.getRequestURI().getPath();
        String[] parts = path.split("/");
        
        if (parts.length < 5) {
            sendJson(exchange, 400, "{\"error\":\"Invalid path format\"}");
            return;
        }
        
        String ip = parts[3];
        int port;
        try {
            port = Integer.parseInt(parts[4]);
        } catch (NumberFormatException e) {
            sendJson(exchange, 400, "{\"error\":\"Invalid port\"}");
            return;
        }
        
        // Get files from remote peer
        try {
            List<SharedFileManager.FileInfo> files = PeerClient.listFiles(ip, port);
            
            StringBuilder json = new StringBuilder("[");
            boolean first = true;
            
            for (SharedFileManager.FileInfo file : files) {
                if (!first) json.append(",");
                first = false;
                json.append(String.format(
                    "{\"name\":\"%s\",\"size\":%d,\"sizeFormatted\":\"%s\",\"type\":\"%s\"}",
                    escapeJson(file.getName()),
                    file.getSize(),
                    escapeJson(file.getSizeFormatted()),
                    escapeJson(file.getType())
                ));
            }
            
            json.append("]");
            sendJson(exchange, 200, json.toString());
            
        } catch (IOException e) {
            // FAULT TOLERANCE: Handle peer offline gracefully
            sendJson(exchange, 503, "{\"error\":\"Peer is offline or unreachable: " + 
                escapeJson(e.getMessage()) + "\"}");
        }
    }
    
    /**
     * POST /api/upload - Upload a file to share
     * Handles multipart/form-data file uploads
     */
    private void handleUpload(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        
        if ("OPTIONS".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        
        if (!"POST".equals(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        
        // Parse multipart form data
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.contains("multipart/form-data")) {
            sendJson(exchange, 400, "{\"error\":\"Expected multipart/form-data\"}");
            return;
        }
        
        // Extract boundary
        String boundary = extractBoundary(contentType);
        if (boundary == null) {
            sendJson(exchange, 400, "{\"error\":\"Missing boundary in Content-Type\"}");
            return;
        }
        
        try {
            // Parse multipart data
            MultipartParser parser = new MultipartParser(exchange.getRequestBody(), boundary);
            MultipartParser.Part filePart = parser.findPart("file");
            
            if (filePart == null) {
                sendJson(exchange, 400, "{\"error\":\"No file part found\"}");
                return;
            }
            
            String filename = filePart.getFilename();
            if (filename == null || filename.isEmpty()) {
                sendJson(exchange, 400, "{\"error\":\"No filename specified\"}");
                return;
            }
            
            // Save file
            SharedFileManager.FileInfo info = fileManager.addFile(filename, 
                new ByteArrayInputStream(filePart.getData()));
            
            sendJson(exchange, 200, String.format(
                "{\"success\":true,\"file\":{\"name\":\"%s\",\"size\":%d,\"sizeFormatted\":\"%s\"}}",
                escapeJson(info.getName()),
                info.getSize(),
                escapeJson(info.getSizeFormatted())
            ));
            
        } catch (Exception e) {
            sendJson(exchange, 500, "{\"error\":\"Upload failed: " + escapeJson(e.getMessage()) + "\"}");
        }
    }
    
    /**
     * POST /api/download - Download a file from a remote peer
     */
    private void handleDownload(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        
        if ("OPTIONS".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        
        if (!"POST".equals(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        
        // Parse request body
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String peerAddress = extractJsonValue(body, "peer");
        String filename = extractJsonValue(body, "filename");
        
        if (peerAddress == null || filename == null) {
            sendJson(exchange, 400, "{\"error\":\"Missing peer or filename\"}");
            return;
        }
        
        // Parse peer address
        String[] parts = peerAddress.split(":");
        if (parts.length != 2) {
            sendJson(exchange, 400, "{\"error\":\"Invalid peer address format (use ip:port)\"}");
            return;
        }
        
        String ip = parts[0];
        int port;
        try {
            port = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            sendJson(exchange, 400, "{\"error\":\"Invalid port number\"}");
            return;
        }
        
        // Download file
        try {
            File downloaded = PeerClient.downloadFile(ip, port, filename, downloadDir);
            
            sendJson(exchange, 200, String.format(
                "{\"success\":true,\"file\":\"%s\",\"path\":\"%s\"}",
                escapeJson(filename),
                escapeJson(downloaded.getAbsolutePath())
            ));
            
        } catch (IOException e) {
            sendJson(exchange, 503, "{\"error\":\"Download failed: " + escapeJson(e.getMessage()) + "\"}");
        }
    }
    
    /**
     * GET /api/downloads - List downloaded files
     */
    private void handleDownloadsList(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        
        if ("OPTIONS".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        
        File dir = new File(downloadDir);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        
        StringBuilder json = new StringBuilder("[");
        boolean first = true;
        
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile()) {
                    if (!first) json.append(",");
                    first = false;
                    json.append(String.format(
                        "{\"name\":\"%s\",\"size\":%d,\"sizeFormatted\":\"%s\"}",
                        escapeJson(file.getName()),
                        file.length(),
                        escapeJson(FileTransferHandler.formatSize(file.length()))
                    ));
                }
            }
        }
        
        json.append("]");
        sendJson(exchange, 200, json.toString());
    }
    
    /**
     * Serve static files (Web UI)
     */
    private void handleStaticFiles(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        
        // Default to index.html
        if (path.equals("/")) {
            path = "/index.html";
        }
        
        // Security: prevent directory traversal
        if (path.contains("..")) {
            exchange.sendResponseHeaders(403, -1);
            return;
        }
        
        // Try to load from web directory
        File webDir = new File("web");
        File file = new File(webDir, path);
        
        if (!file.exists() || !file.isFile()) {
            exchange.sendResponseHeaders(404, -1);
            return;
        }
        
        // Determine content type
        String contentType = getContentType(path);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        
        // Send file
        byte[] content = java.nio.file.Files.readAllBytes(file.toPath());
        exchange.sendResponseHeaders(200, content.length);
        exchange.getResponseBody().write(content);
        exchange.getResponseBody().close();
    }
    
    // ============ Helper Methods ============
    
    private void addCorsHeaders(HttpExchange exchange) {
        Headers headers = exchange.getResponseHeaders();
        headers.add("Access-Control-Allow-Origin", "*");
        headers.add("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
        headers.add("Access-Control-Allow-Headers", "Content-Type");
    }
    
    private void sendJson(HttpExchange exchange, int statusCode, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.getResponseBody().close();
    }
    
    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
    
    private String extractJsonValue(String json, String key) {
        // Simple JSON value extraction (for basic cases)
        String search = "\"" + key + "\"";
        int keyIndex = json.indexOf(search);
        if (keyIndex < 0) return null;
        
        int colonIndex = json.indexOf(':', keyIndex);
        if (colonIndex < 0) return null;
        
        // Skip whitespace
        int valueStart = colonIndex + 1;
        while (valueStart < json.length() && Character.isWhitespace(json.charAt(valueStart))) {
            valueStart++;
        }
        
        if (valueStart >= json.length()) return null;
        
        char firstChar = json.charAt(valueStart);
        
        if (firstChar == '"') {
            // String value
            int valueEnd = json.indexOf('"', valueStart + 1);
            if (valueEnd < 0) return null;
            return json.substring(valueStart + 1, valueEnd);
        } else {
            // Number or boolean
            int valueEnd = valueStart;
            while (valueEnd < json.length() && 
                   !Character.isWhitespace(json.charAt(valueEnd)) &&
                   json.charAt(valueEnd) != ',' && 
                   json.charAt(valueEnd) != '}') {
                valueEnd++;
            }
            return json.substring(valueStart, valueEnd);
        }
    }
    
    private String extractBoundary(String contentType) {
        String[] parts = contentType.split(";");
        for (String part : parts) {
            part = part.trim();
            if (part.startsWith("boundary=")) {
                String boundary = part.substring(9);
                // Remove quotes if present
                if (boundary.startsWith("\"") && boundary.endsWith("\"")) {
                    boundary = boundary.substring(1, boundary.length() - 1);
                }
                return boundary;
            }
        }
        return null;
    }
    
    private String getContentType(String path) {
        if (path.endsWith(".html")) return "text/html";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".js")) return "application/javascript";
        if (path.endsWith(".json")) return "application/json";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".jpg") || path.endsWith(".jpeg")) return "image/jpeg";
        if (path.endsWith(".gif")) return "image/gif";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".ico")) return "image/x-icon";
        return "application/octet-stream";
    }
    
    /**
     * Simple multipart form data parser
     */
    private static class MultipartParser {
        private final byte[] data;
        private final String boundary;
        
        static class Part {
            private String name;
            private String filename;
            private byte[] data;
            
            public String getName() { return name; }
            public String getFilename() { return filename; }
            public byte[] getData() { return data; }
        }
        
        public MultipartParser(InputStream input, String boundary) throws IOException {
            this.data = input.readAllBytes();
            this.boundary = "--" + boundary;
        }
        
        public Part findPart(String name) {
            String content = new String(data, StandardCharsets.ISO_8859_1);
            String[] parts = content.split(boundary);
            
            for (String partStr : parts) {
                if (partStr.contains("name=\"" + name + "\"")) {
                    Part part = new Part();
                    part.name = name;
                    
                    // Extract filename if present
                    int filenameStart = partStr.indexOf("filename=\"");
                    if (filenameStart >= 0) {
                        filenameStart += 10;
                        int filenameEnd = partStr.indexOf("\"", filenameStart);
                        if (filenameEnd > filenameStart) {
                            part.filename = partStr.substring(filenameStart, filenameEnd);
                        }
                    }
                    
                    // Find the data after double CRLF
                    int dataStart = partStr.indexOf("\r\n\r\n");
                    if (dataStart < 0) {
                        dataStart = partStr.indexOf("\n\n");
                        if (dataStart >= 0) dataStart += 2;
                    } else {
                        dataStart += 4;
                    }
                    
                    if (dataStart >= 0) {
                        String dataStr = partStr.substring(dataStart);
                        // Remove trailing boundary marker
                        if (dataStr.endsWith("\r\n")) {
                            dataStr = dataStr.substring(0, dataStr.length() - 2);
                        } else if (dataStr.endsWith("\n")) {
                            dataStr = dataStr.substring(0, dataStr.length() - 1);
                        }
                        if (dataStr.endsWith("--")) {
                            dataStr = dataStr.substring(0, dataStr.length() - 2);
                        }
                        if (dataStr.endsWith("\r\n")) {
                            dataStr = dataStr.substring(0, dataStr.length() - 2);
                        }
                        part.data = dataStr.getBytes(StandardCharsets.ISO_8859_1);
                    }
                    
                    return part;
                }
            }
            
            return null;
        }
    }
}
