/**
 * P2P Resource Sharing - Frontend Application
 * 
 * This JavaScript application handles all interactions between
 * the Web UI and the Java backend via REST API calls.
 * 
 * DISTRIBUTED SYSTEMS CONCEPTS DEMONSTRATED:
 * 1. Asynchronous communication with backend
 * 2. Error handling for peer failures
 * 3. Real-time status updates
 * 4. Decentralized architecture awareness
 * 
 * @author P2P Resource Sharing Team
 */

// ===========================================
// Configuration & State
// ===========================================

const API_BASE = ''; // Same origin as the server
const STATE = {
    selectedPeer: null,      // Currently selected peer {ip, port}
    localFiles: [],          // Files shared by this peer
    remoteFiles: [],         // Files from selected peer
    peers: [],               // Known peers
    downloads: [],           // Downloaded files
    isOnline: false          // Backend connection status
};

// ===========================================
// DOM Element References
// ===========================================

const elements = {
    // Status
    peerStatus: document.getElementById('peerStatus'),
    
    // Local files
    localFileCount: document.getElementById('localFileCount'),
    localFileList: document.getElementById('localFileList'),
    uploadArea: document.getElementById('uploadArea'),
    fileInput: document.getElementById('fileInput'),
    uploadProgress: document.getElementById('uploadProgress'),
    uploadProgressFill: document.getElementById('uploadProgressFill'),
    uploadProgressText: document.getElementById('uploadProgressText'),
    
    // Peers
    peerList: document.getElementById('peerList'),
    peerIp: document.getElementById('peerIp'),
    peerPort: document.getElementById('peerPort'),
    addPeerBtn: document.getElementById('addPeerBtn'),
    refreshPeersBtn: document.getElementById('refreshPeersBtn'),
    
    // Remote files
    selectedPeerLabel: document.getElementById('selectedPeerLabel'),
    remoteFileList: document.getElementById('remoteFileList'),
    
    // Downloads
    downloadsList: document.getElementById('downloadsList'),
    refreshDownloadsBtn: document.getElementById('refreshDownloadsBtn'),
    
    // Toast
    toastContainer: document.getElementById('toastContainer')
};

// ===========================================
// API Functions
// ===========================================

/**
 * Make an API request to the backend
 * Handles errors gracefully for fault tolerance
 */
async function apiRequest(endpoint, options = {}) {
    try {
        const response = await fetch(`${API_BASE}${endpoint}`, {
            ...options,
            headers: {
                'Content-Type': 'application/json',
                ...options.headers
            }
        });
        
        if (!response.ok) {
            const error = await response.json().catch(() => ({ error: 'Request failed' }));
            throw new Error(error.error || `HTTP ${response.status}`);
        }
        
        return await response.json();
    } catch (error) {
        console.error(`API Error (${endpoint}):`, error);
        throw error;
    }
}

/**
 * Check backend status and update UI
 */
async function checkStatus() {
    try {
        const status = await apiRequest('/api/status');
        STATE.isOnline = true;
        updateStatusUI(true, `TCP: ${status.tcpPort}`);
        return status;
    } catch (error) {
        STATE.isOnline = false;
        updateStatusUI(false, 'Offline');
        return null;
    }
}

/**
 * Fetch local shared files
 */
async function fetchLocalFiles() {
    try {
        STATE.localFiles = await apiRequest('/api/files');
        renderLocalFiles();
    } catch (error) {
        showToast('Failed to load files', 'error');
    }
}

/**
 * Fetch known peers
 */
async function fetchPeers() {
    try {
        STATE.peers = await apiRequest('/api/peers');
        renderPeers();
    } catch (error) {
        showToast('Failed to load peers', 'error');
    }
}

/**
 * Add a new peer
 */
async function addPeer(ip, port) {
    try {
        await apiRequest('/api/peers', {
            method: 'POST',
            body: JSON.stringify({ ip, port })
        });
        showToast(`Peer ${ip}:${port} added`, 'success');
        await fetchPeers();
    } catch (error) {
        showToast(`Failed to add peer: ${error.message}`, 'error');
    }
}

/**
 * Fetch files from a remote peer
 * Demonstrates fault tolerance - handles offline peers gracefully
 */
async function fetchRemoteFiles(ip, port) {
    try {
        STATE.remoteFiles = await apiRequest(`/api/peer/${ip}/${port}/files`);
        renderRemoteFiles();
    } catch (error) {
        STATE.remoteFiles = [];
        renderRemoteFiles();
        showToast(`Peer offline: ${ip}:${port}`, 'error');
    }
}

/**
 * Upload a file to share
 */
async function uploadFile(file) {
    const formData = new FormData();
    formData.append('file', file);
    
    try {
        showUploadProgress(true, 0, `Uploading ${file.name}...`);
        
        // Use XMLHttpRequest for progress tracking
        const xhr = new XMLHttpRequest();
        
        const promise = new Promise((resolve, reject) => {
            xhr.upload.onprogress = (e) => {
                if (e.lengthComputable) {
                    const percent = Math.round((e.loaded / e.total) * 100);
                    showUploadProgress(true, percent, `Uploading... ${percent}%`);
                }
            };
            
            xhr.onload = () => {
                if (xhr.status >= 200 && xhr.status < 300) {
                    resolve(JSON.parse(xhr.responseText));
                } else {
                    reject(new Error('Upload failed'));
                }
            };
            
            xhr.onerror = () => reject(new Error('Network error'));
        });
        
        xhr.open('POST', `${API_BASE}/api/upload`);
        xhr.send(formData);
        
        const result = await promise;
        showUploadProgress(false);
        showToast(`Uploaded: ${result.file.name}`, 'success');
        await fetchLocalFiles();
        
    } catch (error) {
        showUploadProgress(false);
        showToast(`Upload failed: ${error.message}`, 'error');
    }
}

/**
 * Download a file from a remote peer
 */
async function downloadFile(filename) {
    if (!STATE.selectedPeer) {
        showToast('No peer selected', 'error');
        return;
    }
    
    const { ip, port } = STATE.selectedPeer;
    
    try {
        showToast(`Downloading ${filename}...`, 'info');
        
        await apiRequest('/api/download', {
            method: 'POST',
            body: JSON.stringify({
                peer: `${ip}:${port}`,
                filename
            })
        });
        
        showToast(`Downloaded: ${filename}`, 'success');
        await fetchDownloads();
        
    } catch (error) {
        showToast(`Download failed: ${error.message}`, 'error');
    }
}

/**
 * Fetch downloaded files
 */
async function fetchDownloads() {
    try {
        STATE.downloads = await apiRequest('/api/downloads');
        renderDownloads();
    } catch (error) {
        console.error('Failed to fetch downloads:', error);
    }
}

// ===========================================
// UI Rendering Functions
// ===========================================

/**
 * Update peer status indicator
 */
function updateStatusUI(online, text) {
    const dot = elements.peerStatus.querySelector('.status-dot');
    const label = elements.peerStatus.querySelector('.status-text');
    
    dot.className = `status-dot ${online ? 'online' : 'offline'}`;
    label.textContent = text;
}

/**
 * Render local files list
 */
function renderLocalFiles() {
    elements.localFileCount.textContent = `${STATE.localFiles.length} files`;
    
    if (STATE.localFiles.length === 0) {
        elements.localFileList.innerHTML = `
            <div class="empty-state">
                <span>📁</span>
                <p>No files shared yet</p>
                <p class="hint">Upload files to share with peers</p>
            </div>
        `;
        return;
    }
    
    elements.localFileList.innerHTML = STATE.localFiles.map(file => `
        <div class="file-item">
            <div class="file-info">
                <span class="file-icon">${getFileIcon(file.type)}</span>
                <div class="file-details">
                    <div class="file-name" title="${file.name}">${file.name}</div>
                    <div class="file-meta">
                        <span>${file.sizeFormatted}</span>
                        <span>${file.type}</span>
                    </div>
                </div>
            </div>
        </div>
    `).join('');
}

/**
 * Render peers list
 */
function renderPeers() {
    if (STATE.peers.length === 0) {
        elements.peerList.innerHTML = `
            <div class="empty-state">
                <span>👥</span>
                <p>No peers added yet</p>
                <p class="hint">Add a peer to start sharing</p>
            </div>
        `;
        return;
    }
    
    elements.peerList.innerHTML = STATE.peers.map(peer => {
        const isSelected = STATE.selectedPeer && 
            STATE.selectedPeer.ip === peer.ip && 
            STATE.selectedPeer.port === peer.port;
        
        return `
            <div class="peer-item ${isSelected ? 'selected' : ''}" 
                 onclick="selectPeer('${peer.ip}', ${peer.port})">
                <div class="peer-info">
                    <span class="peer-icon">${peer.online ? '🟢' : '🔴'}</span>
                    <span class="peer-address">${peer.ip}:${peer.port}</span>
                </div>
                <span class="peer-status-badge ${peer.online ? 'online' : 'offline'}">
                    ${peer.online ? 'Online' : 'Offline'}
                </span>
            </div>
        `;
    }).join('');
}

/**
 * Render remote files list
 */
function renderRemoteFiles() {
    if (!STATE.selectedPeer) {
        elements.remoteFileList.innerHTML = `
            <div class="empty-state">
                <span>🔍</span>
                <p>Select a peer to browse files</p>
            </div>
        `;
        return;
    }
    
    if (STATE.remoteFiles.length === 0) {
        elements.remoteFileList.innerHTML = `
            <div class="empty-state">
                <span>📭</span>
                <p>No files available</p>
                <p class="hint">This peer has no shared files</p>
            </div>
        `;
        return;
    }
    
    elements.remoteFileList.innerHTML = STATE.remoteFiles.map(file => `
        <div class="file-item">
            <div class="file-info">
                <span class="file-icon">${getFileIcon(file.type)}</span>
                <div class="file-details">
                    <div class="file-name" title="${file.name}">${file.name}</div>
                    <div class="file-meta">
                        <span>${file.sizeFormatted}</span>
                        <span>${file.type}</span>
                    </div>
                </div>
            </div>
            <div class="file-actions">
                <button class="btn btn-primary btn-small" onclick="downloadFile('${file.name}')">
                    ⬇️ Download
                </button>
            </div>
        </div>
    `).join('');
}

/**
 * Render downloads list
 */
function renderDownloads() {
    if (STATE.downloads.length === 0) {
        elements.downloadsList.innerHTML = `
            <div class="empty-state">
                <span>📂</span>
                <p>No downloads yet</p>
            </div>
        `;
        return;
    }
    
    elements.downloadsList.innerHTML = STATE.downloads.map(file => `
        <div class="file-item">
            <div class="file-info">
                <span class="file-icon">${getFileIcon(getFileType(file.name))}</span>
                <div class="file-details">
                    <div class="file-name" title="${file.name}">${file.name}</div>
                    <div class="file-meta">
                        <span>${file.sizeFormatted}</span>
                    </div>
                </div>
            </div>
        </div>
    `).join('');
}

/**
 * Show/hide upload progress
 */
function showUploadProgress(show, percent = 0, text = '') {
    const uploadContent = elements.uploadArea.querySelector('.upload-content');
    
    if (show) {
        uploadContent.style.display = 'none';
        elements.uploadProgress.hidden = false;
        elements.uploadProgressFill.style.width = `${percent}%`;
        elements.uploadProgressText.textContent = text;
    } else {
        uploadContent.style.display = 'flex';
        elements.uploadProgress.hidden = true;
    }
}

/**
 * Show toast notification
 */
function showToast(message, type = 'info') {
    const icons = {
        success: '✅',
        error: '❌',
        info: 'ℹ️'
    };
    
    const toast = document.createElement('div');
    toast.className = `toast ${type}`;
    toast.innerHTML = `
        <span class="toast-icon">${icons[type]}</span>
        <span class="toast-message">${message}</span>
        <button class="toast-close" onclick="this.parentElement.remove()">✕</button>
    `;
    
    elements.toastContainer.appendChild(toast);
    
    // Auto-remove after 5 seconds
    setTimeout(() => {
        if (toast.parentElement) {
            toast.remove();
        }
    }, 5000);
}

// ===========================================
// Helper Functions
// ===========================================

/**
 * Get file icon based on type
 */
function getFileIcon(type) {
    const icons = {
        'PDF': '📕',
        'DOC': '📘',
        'DOCX': '📘',
        'TXT': '📝',
        'JPG': '🖼️',
        'JPEG': '🖼️',
        'PNG': '🖼️',
        'GIF': '🖼️',
        'ZIP': '📦',
        'RAR': '📦',
        'MP3': '🎵',
        'MP4': '🎬',
        'XLS': '📊',
        'XLSX': '📊',
        'PPT': '📙',
        'PPTX': '📙'
    };
    return icons[type] || '📄';
}

/**
 * Get file type from filename
 */
function getFileType(filename) {
    const dot = filename.lastIndexOf('.');
    return dot > 0 ? filename.substring(dot + 1).toUpperCase() : 'FILE';
}

/**
 * Select a peer to view their files
 */
function selectPeer(ip, port) {
    STATE.selectedPeer = { ip, port };
    elements.selectedPeerLabel.textContent = `${ip}:${port}`;
    renderPeers();
    fetchRemoteFiles(ip, port);
}

// ===========================================
// Event Handlers
// ===========================================

// File upload - click
elements.uploadArea.addEventListener('click', () => {
    elements.fileInput.click();
});

// File upload - file selected
elements.fileInput.addEventListener('change', async (e) => {
    const files = e.target.files;
    for (const file of files) {
        await uploadFile(file);
    }
    elements.fileInput.value = '';
});

// File upload - drag & drop
elements.uploadArea.addEventListener('dragover', (e) => {
    e.preventDefault();
    elements.uploadArea.classList.add('dragover');
});

elements.uploadArea.addEventListener('dragleave', () => {
    elements.uploadArea.classList.remove('dragover');
});

elements.uploadArea.addEventListener('drop', async (e) => {
    e.preventDefault();
    elements.uploadArea.classList.remove('dragover');
    
    const files = e.dataTransfer.files;
    for (const file of files) {
        await uploadFile(file);
    }
});

// Add peer
elements.addPeerBtn.addEventListener('click', () => {
    const ip = elements.peerIp.value.trim();
    const port = parseInt(elements.peerPort.value);
    
    if (!ip) {
        showToast('Please enter IP address', 'error');
        return;
    }
    
    if (!port || port < 1 || port > 65535) {
        showToast('Please enter valid port (1-65535)', 'error');
        return;
    }
    
    addPeer(ip, port);
});

// Enter key to add peer
elements.peerPort.addEventListener('keypress', (e) => {
    if (e.key === 'Enter') {
        elements.addPeerBtn.click();
    }
});

// Refresh buttons
elements.refreshPeersBtn.addEventListener('click', () => {
    elements.refreshPeersBtn.querySelector('span').classList.add('spinning');
    fetchPeers().finally(() => {
        elements.refreshPeersBtn.querySelector('span').classList.remove('spinning');
    });
});

elements.refreshDownloadsBtn.addEventListener('click', () => {
    elements.refreshDownloadsBtn.querySelector('span').classList.add('spinning');
    fetchDownloads().finally(() => {
        elements.refreshDownloadsBtn.querySelector('span').classList.remove('spinning');
    });
});

// ===========================================
// Initialization
// ===========================================

async function init() {
    console.log('🚀 P2P Resource Sharing - Initializing...');
    
    // Check backend status
    await checkStatus();
    
    // Load initial data
    await Promise.all([
        fetchLocalFiles(),
        fetchPeers(),
        fetchDownloads()
    ]);
    
    // Periodic status check every 10 seconds
    setInterval(checkStatus, 10000);
    
    console.log('✅ P2P Resource Sharing - Ready!');
}

// Start the app
init();
