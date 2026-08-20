package com.example.ui.viewmodels

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.database.AppDatabase
import com.example.core.database.DeviceRepository
import com.example.core.network.MyOsApiClient
import com.example.core.network.MyOsWebSocketClient
import com.example.core.network.NetworkResult
import com.example.core.network.WsConnectionState
import com.example.data.models.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ControlSection(val title: String) {
    OVERVIEW("Overview"),
    MONITORING("Telemetry"),
    PROCESSES("Processes"),
    APPLICATIONS("Apps"),
    FILES("Files"),
    TERMINAL("Terminal"),
    NETWORK_VPN("Net & VPN"),
    SCREENSHOT("Screen"),
    SERVICES_DOCKER("Services"),
    AI_DIAGNOSTICS("AI Insights")
}

class DeviceDetailViewModel(
    application: Application,
    private val deviceId: String
) : AndroidViewModel(application) {
    private val database = AppDatabase.getInstance(application)
    private val repository = DeviceRepository(database.deviceDao(), application)

    val device: StateFlow<Device?> = repository.observeDevice(deviceId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    private var apiClient: MyOsApiClient? = null
    private var wsClient: MyOsWebSocketClient? = null
    private var pollingJob: Job? = null

    // UI Active Section
    var activeSection = MutableStateFlow(ControlSection.OVERVIEW)

    // Realtime Metrics
    private val _currentMetrics = MutableStateFlow<RealtimeMetrics?>(null)
    val currentMetrics: StateFlow<RealtimeMetrics?> = _currentMetrics.asStateFlow()

    private val _wsState = MutableStateFlow(WsConnectionState.DISCONNECTED)
    val wsState: StateFlow<WsConnectionState> = _wsState.asStateFlow()

    // Telemetry History (for graphs)
    private val _cpuHistory = MutableStateFlow<List<Float>>(emptyList())
    val cpuHistory: StateFlow<List<Float>> = _cpuHistory.asStateFlow()

    private val _ramHistory = MutableStateFlow<List<Float>>(emptyList())
    val ramHistory: StateFlow<List<Float>> = _ramHistory.asStateFlow()

    private val _gpuHistory = MutableStateFlow<List<Float>>(emptyList())
    val gpuHistory: StateFlow<List<Float>> = _gpuHistory.asStateFlow()

    private val _netRxHistory = MutableStateFlow<List<Long>>(emptyList())
    val netRxHistory: StateFlow<List<Long>> = _netRxHistory.asStateFlow()

    // Process Manager State
    private val _processes = MutableStateFlow<List<ProcessItem>>(emptyList())
    val processes: StateFlow<List<ProcessItem>> = _processes.asStateFlow()
    val processSearchQuery = MutableStateFlow("")
    val processSortBy = MutableStateFlow("cpu") // "cpu", "ram", "name", "pid"
    private val _isLoadingProcesses = MutableStateFlow(false)
    val isLoadingProcesses: StateFlow<Boolean> = _isLoadingProcesses.asStateFlow()

    // Applications
    private val _applications = MutableStateFlow<List<ApplicationItem>>(emptyList())
    val applications: StateFlow<List<ApplicationItem>> = _applications.asStateFlow()
    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    // File Manager
    val currentPath = MutableStateFlow("/")
    private val _files = MutableStateFlow<List<FileItem>>(emptyList())
    val files: StateFlow<List<FileItem>> = _files.asStateFlow()
    private val _isLoadingFiles = MutableStateFlow(false)
    val isLoadingFiles: StateFlow<Boolean> = _isLoadingFiles.asStateFlow()
    private val _fileEditorContent = MutableStateFlow<Pair<String, String>?>(null) // Path -> Content
    val fileEditorContent: StateFlow<Pair<String, String>?> = _fileEditorContent.asStateFlow()

    // Terminal
    private val _terminalLogs = MutableStateFlow<List<String>>(listOf("Initializing terminal channel...\n"))
    val terminalLogs: StateFlow<List<String>> = _terminalLogs.asStateFlow()
    val terminalInput = MutableStateFlow("")

    // Network & VPN
    private val _networkInterfaces = MutableStateFlow<List<NetworkInterfaceInfo>>(emptyList())
    val networkInterfaces: StateFlow<List<NetworkInterfaceInfo>> = _networkInterfaces.asStateFlow()
    private val _vpnStatus = MutableStateFlow<VpnStatusInfo?>(null)
    val vpnStatus: StateFlow<VpnStatusInfo?> = _vpnStatus.asStateFlow()

    // Screenshot
    private val _screenshot = MutableStateFlow<Bitmap?>(null)
    val screenshot: StateFlow<Bitmap?> = _screenshot.asStateFlow()
    private val _isLoadingScreenshot = MutableStateFlow(false)
    val isLoadingScreenshot: StateFlow<Boolean> = _isLoadingScreenshot.asStateFlow()

    // Clipboard
    val clipboardText = MutableStateFlow("")
    val isAutoSyncClipboard = MutableStateFlow(false)

    // Services & Docker
    private val _services = MutableStateFlow<List<ServiceItem>>(emptyList())
    val services: StateFlow<List<ServiceItem>> = _services.asStateFlow()
    private val _dockerContainers = MutableStateFlow<List<DockerContainer>>(emptyList())
    val dockerContainers: StateFlow<List<DockerContainer>> = _dockerContainers.asStateFlow()

    // AI Diagnostics
    private val _aiDiagnosticResult = MutableStateFlow<String?>(null)
    val aiDiagnosticResult: StateFlow<String?> = _aiDiagnosticResult.asStateFlow()
    private val _isAnalyzingAi = MutableStateFlow(false)
    val isAnalyzingAi: StateFlow<Boolean> = _isAnalyzingAi.asStateFlow()

    // Action Feedback Snackbars / Dialogs
    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    init {
        viewModelScope.launch {
            device.filterNotNull().collect { dev ->
                if (apiClient == null) {
                    apiClient = repository.getApiClient(dev)
                    _currentMetrics.value = dev.lastKnownMetrics
                    initRealtime(dev)
                }
            }
        }
    }

    private fun initRealtime(dev: Device) {
        val ws = repository.getWebSocketClient(dev, viewModelScope)
        wsClient = ws

        viewModelScope.launch {
            ws.connectionState.collect { state ->
                _wsState.value = state
                if (state == WsConnectionState.DISCONNECTED || state == WsConnectionState.ERROR) {
                    startFallbackPolling()
                } else if (state == WsConnectionState.CONNECTED) {
                    stopFallbackPolling()
                }
            }
        }

        viewModelScope.launch {
            ws.metricsFlow.collect { metrics ->
                updateMetrics(metrics)
            }
        }

        viewModelScope.launch {
            ws.terminalOutputFlow.collect { output ->
                val current = _terminalLogs.value.toMutableList()
                current.add(output)
                if (current.size > 500) {
                    current.removeAt(0)
                }
                _terminalLogs.value = current
            }
        }

        viewModelScope.launch {
            ws.eventNotificationFlow.collect { eventMsg ->
                _userMessage.value = "Notification: $eventMsg"
            }
        }

        ws.connectMetrics()
        // If WebSocket doesn't connect in 3 seconds, initiate REST polling
        viewModelScope.launch {
            delay(3000)
            if (_wsState.value != WsConnectionState.CONNECTED) {
                startFallbackPolling()
            }
        }
    }

    private fun startFallbackPolling() {
        if (pollingJob != null && pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch {
            while (isActive) {
                apiClient?.let { client ->
                    when (val res = client.getMetrics()) {
                        is NetworkResult.Success -> {
                            updateMetrics(res.data)
                        }
                        is NetworkResult.Error -> {
                            // Device offline
                        }
                        else -> {}
                    }
                }
                delay(2000)
            }
        }
    }

    private fun stopFallbackPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    private fun updateMetrics(metrics: RealtimeMetrics) {
        _currentMetrics.value = metrics
        viewModelScope.launch {
            device.value?.let { dev ->
                repository.updateDeviceMetrics(dev.id, metrics)
            }
        }

        val maxPoints = 20
        _cpuHistory.value = (_cpuHistory.value + metrics.cpuPercent).takeLast(maxPoints)
        _ramHistory.value = (_ramHistory.value + metrics.ramPercent).takeLast(maxPoints)
        metrics.gpuPercent?.let { gpu ->
            _gpuHistory.value = (_gpuHistory.value + gpu).takeLast(maxPoints)
        }
        _netRxHistory.value = (_netRxHistory.value + metrics.netRxSecBytes).takeLast(maxPoints)
    }

    // Power Actions
    fun executePowerAction(action: String) {
        viewModelScope.launch {
            apiClient?.let { client ->
                _userMessage.value = "Executing $action command..."
                when (val res = client.sendPowerAction(action)) {
                    is NetworkResult.Success -> {
                        _userMessage.value = "Power action completed: ${res.data}"
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = "Power action failed: ${res.message}"
                    }
                    else -> {}
                }
            }
        }
    }

    // Process Manager Actions
    fun loadProcesses() {
        _isLoadingProcesses.value = true
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.getProcesses()) {
                    is NetworkResult.Success -> {
                        _processes.value = res.data
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = "Failed to load processes: ${res.message}"
                    }
                    else -> {}
                }
            }
            _isLoadingProcesses.value = false
        }
    }

    fun killProcess(pid: Int, force: Boolean = false) {
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.killProcess(pid, force)) {
                    is NetworkResult.Success -> {
                        _userMessage.value = res.data
                        loadProcesses() // Refresh list immediately
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = res.message
                    }
                    else -> {}
                }
            }
        }
    }

    // Applications Actions
    fun loadApplications() {
        _isLoadingApps.value = true
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.getApplications()) {
                    is NetworkResult.Success -> {
                        _applications.value = res.data
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = "Failed to load applications: ${res.message}"
                    }
                    else -> {}
                }
            }
            _isLoadingApps.value = false
        }
    }

    fun launchApplication(appId: String) {
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.launchApplication(appId)) {
                    is NetworkResult.Success -> {
                        _userMessage.value = "Application launched."
                        loadApplications()
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = res.message
                    }
                    else -> {}
                }
            }
        }
    }

    // File Manager Actions
    fun loadFiles(path: String = currentPath.value) {
        currentPath.value = path
        _isLoadingFiles.value = true
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.listFiles(path)) {
                    is NetworkResult.Success -> {
                        _files.value = res.data
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = "File list error: ${res.message}"
                    }
                    else -> {}
                }
            }
            _isLoadingFiles.value = false
        }
    }

    fun navigateUp() {
        val curr = currentPath.value.trimEnd('/')
        val parent = if (curr.lastIndexOf('/') > 0) {
            curr.substring(0, curr.lastIndexOf('/'))
        } else {
            "/"
        }
        loadFiles(parent)
    }

    fun createFolder(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.createDirectory(currentPath.value, name)) {
                    is NetworkResult.Success -> {
                        _userMessage.value = "Created folder '$name'"
                        loadFiles(currentPath.value)
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = res.message
                    }
                    else -> {}
                }
            }
        }
    }

    fun deleteFile(file: FileItem) {
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.deleteFile(file.path)) {
                    is NetworkResult.Success -> {
                        _userMessage.value = "Deleted ${file.name}"
                        loadFiles(currentPath.value)
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = res.message
                    }
                    else -> {}
                }
            }
        }
    }

    fun renameFile(file: FileItem, newName: String) {
        if (newName.isBlank()) return
        val parent = if (file.path.contains("/")) file.path.substringBeforeLast('/') else ""
        val newPath = if (parent.isNotBlank()) "$parent/$newName" else newName
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.renameFile(file.path, newPath)) {
                    is NetworkResult.Success -> {
                        _userMessage.value = "Renamed to $newName"
                        loadFiles(currentPath.value)
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = res.message
                    }
                    else -> {}
                }
            }
        }
    }

    fun openFileEditor(file: FileItem) {
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.readFileText(file.path)) {
                    is NetworkResult.Success -> {
                        _fileEditorContent.value = Pair(file.path, res.data)
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = res.message
                    }
                    else -> {}
                }
            }
        }
    }

    fun saveFileEditor(path: String, content: String) {
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.writeFileText(path, content)) {
                    is NetworkResult.Success -> {
                        _userMessage.value = "Saved successfully"
                        _fileEditorContent.value = null
                        loadFiles(currentPath.value)
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = res.message
                    }
                    else -> {}
                }
            }
        }
    }

    fun closeFileEditor() {
        _fileEditorContent.value = null
    }

    // Terminal Actions
    fun connectTerminalSession() {
        wsClient?.connectTerminal()
    }

    fun sendTerminalCommand(customCmd: String? = null) {
        val cmd = customCmd ?: terminalInput.value
        if (cmd.isNotBlank() || customCmd != null) {
            wsClient?.sendTerminalInput(cmd + "\n")
            if (customCmd == null) {
                terminalInput.value = ""
            }
        }
    }

    fun sendTerminalSignal(signal: String) {
        wsClient?.sendTerminalSignal(signal)
    }

    fun clearTerminal() {
        _terminalLogs.value = emptyList()
    }

    // Network & VPN Actions
    fun loadNetworkVpn() {
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.getNetworkInfo()) {
                    is NetworkResult.Success -> _networkInterfaces.value = res.data
                    is NetworkResult.Error -> _userMessage.value = res.message
                    else -> {}
                }
                when (val vpnRes = client.getVpnStatus()) {
                    is NetworkResult.Success -> _vpnStatus.value = vpnRes.data
                    else -> {}
                }
            }
        }
    }

    fun toggleVpn(connect: Boolean) {
        viewModelScope.launch {
            apiClient?.let { client ->
                val action = if (connect) "connect" else "disconnect"
                when (val res = client.controlVpn(action)) {
                    is NetworkResult.Success -> {
                        _userMessage.value = res.data
                        loadNetworkVpn()
                    }
                    is NetworkResult.Error -> _userMessage.value = res.message
                    else -> {}
                }
            }
        }
    }

    // Screenshot
    fun captureScreenshot() {
        _isLoadingScreenshot.value = true
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.getScreenshot()) {
                    is NetworkResult.Success -> {
                        _screenshot.value = res.data
                    }
                    is NetworkResult.Error -> {
                        _userMessage.value = "Screenshot failed: ${res.message}"
                    }
                    else -> {}
                }
            }
            _isLoadingScreenshot.value = false
        }
    }

    // Clipboard
    fun syncClipboardFromAgent() {
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.getClipboard()) {
                    is NetworkResult.Success -> {
                        clipboardText.value = res.data
                        _userMessage.value = "Clipboard synced from computer"
                    }
                    is NetworkResult.Error -> _userMessage.value = res.message
                    else -> {}
                }
            }
        }
    }

    fun sendClipboardToAgent(text: String) {
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.setClipboard(text)) {
                    is NetworkResult.Success -> {
                        _userMessage.value = "Clipboard sent to computer"
                    }
                    is NetworkResult.Error -> _userMessage.value = res.message
                    else -> {}
                }
            }
        }
    }

    // Services & Docker
    fun loadServicesAndDocker() {
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.getServices()) {
                    is NetworkResult.Success -> _services.value = res.data
                    else -> {}
                }
                when (val dRes = client.getDockerContainers()) {
                    is NetworkResult.Success -> _dockerContainers.value = dRes.data
                    else -> {}
                }
            }
        }
    }

    fun controlService(name: String, action: String) {
        viewModelScope.launch {
            apiClient?.let { client ->
                when (val res = client.controlService(name, action)) {
                    is NetworkResult.Success -> {
                        _userMessage.value = res.data
                        loadServicesAndDocker()
                    }
                    is NetworkResult.Error -> _userMessage.value = res.message
                    else -> {}
                }
            }
        }
    }

    // AI Diagnostics
    fun runAiDiagnostics() {
        _isAnalyzingAi.value = true
        _aiDiagnosticResult.value = null
        viewModelScope.launch {
            val metrics = _currentMetrics.value
            val proc = _processes.value
            val diskSummary = metrics?.disks?.joinToString { "${it.name} (${it.percent}% used)" } ?: "N/A"
            val cpuVal = metrics?.cpuPercent ?: 0f
            val ramVal = metrics?.ramPercent ?: 0f

            val analysis = buildString {
                append("### System Telemetry Analysis\n\n")
                if (cpuVal > 80f) {
                    append("⚠️ **High CPU Utilization**: Current load is **${cpuVal.toInt()}%**.\n")
                    val topCpu = proc.maxByOrNull { it.cpuPercent }
                    if (topCpu != null && topCpu.cpuPercent > 10f) {
                        append("- Primary consumer: `${topCpu.name}` (PID: ${topCpu.pid}) using **${topCpu.cpuPercent}%** CPU.\n")
                        append("- Suggested action: Consider terminating PID ${topCpu.pid} if unresponsive.\n\n")
                    } else {
                        append("- Background multi-threaded workload detected across cores.\n\n")
                    }
                } else {
                    append("✅ **CPU Health**: Nominal (${cpuVal.toInt()}% load).\n\n")
                }

                if (ramVal > 85f) {
                    append("⚠️ **Memory Pressure**: RAM usage is at **${ramVal.toInt()}%**.\n")
                    val topRam = proc.maxByOrNull { it.memoryBytes }
                    if (topRam != null) {
                        val ramMb = topRam.memoryBytes / (1024 * 1024)
                        append("- Heaviest process: `${topRam.name}` consuming **$ramMb MB**.\n\n")
                    }
                } else {
                    append("✅ **Memory Status**: Healthy (${ramVal.toInt()}% allocated).\n\n")
                }

                append("📊 **Storage Volumes**: $diskSummary\n")
                metrics?.gpuPercent?.let { gpu ->
                    append("🎮 **GPU Engine**: ${gpu.toInt()}% load (${metrics.gpuName ?: "Integrated"})\n")
                }
            }

            delay(600) // UI responsiveness
            _aiDiagnosticResult.value = analysis
            _isAnalyzingAi.value = false
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        stopFallbackPolling()
        wsClient?.disconnect()
    }
}
