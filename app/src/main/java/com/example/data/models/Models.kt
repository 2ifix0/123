package com.example.data.models

enum class OsType(val displayName: String) {
    WINDOWS("Windows"),
    LINUX("Linux"),
    FEDORA("Fedora"),
    MACOS("macOS"),
    SERVER("Server"),
    UNKNOWN("Unknown OS");

    companion object {
        fun fromString(str: String?): OsType {
            if (str == null) return UNKNOWN
            val s = str.lowercase()
            return when {
                s.contains("win") -> WINDOWS
                s.contains("fedora") -> FEDORA
                s.contains("server") -> SERVER
                s.contains("linux") || s.contains("ubuntu") || s.contains("debian") || s.contains("arch") -> LINUX
                s.contains("mac") || s.contains("darwin") -> MACOS
                else -> UNKNOWN
            }
        }
    }
}

object DeviceCapabilities {
    const val SYSTEM_INFO = "systemInfo"
    const val MONITORING = "monitoring"
    const val POWER = "power"
    const val PROCESSES = "processes"
    const val APPLICATIONS = "applications"
    const val FILES = "files"
    const val TERMINAL = "terminal"
    const val NETWORK = "network"
    const val VPN = "vpn"
    const val SCREENSHOT = "screenshot"
    const val CLIPBOARD = "clipboard"
    const val SERVICES = "services"
    const val DOCKER = "docker"
    const val LOGS = "logs"
    const val AI_DIAGNOSTICS = "aiDiagnostics"
}

data class Device(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 8443,
    val protocol: String = "https", // "http" or "https"
    val token: String = "",
    val allowSelfSigned: Boolean = true,
    val osType: OsType = OsType.UNKNOWN,
    val osVersion: String = "",
    val hostname: String = "",
    val agentVersion: String = "",
    val isOnline: Boolean = false,
    val lastSeen: Long = 0L,
    val latencyMs: Long = -1L,
    val capabilities: List<String> = emptyList(),
    val permissions: List<String> = emptyList(),
    val lastKnownMetrics: RealtimeMetrics? = null
) {
    val baseUrl: String
        get() = "$protocol://$host:$port"

    val wsUrl: String
        get() = "${if (protocol == "https") "wss" else "ws"}://$host:$port"

    fun hasCapability(capability: String): Boolean {
        return capabilities.isEmpty() || capabilities.contains(capability)
    }

    fun hasPermission(permission: String): Boolean {
        return permissions.isEmpty() || permissions.contains(permission)
    }
}

data class DiskMetric(
    val mount: String,
    val name: String,
    val usedBytes: Long,
    val totalBytes: Long,
    val percent: Float
)

data class RealtimeMetrics(
    val cpuPercent: Float = 0f,
    val cpuCores: Int = 0,
    val cpuFreqMhz: Double = 0.0,
    val cpuTempC: Float? = null,
    val ramUsedBytes: Long = 0L,
    val ramTotalBytes: Long = 0L,
    val ramPercent: Float = 0f,
    val gpuPercent: Float? = null,
    val gpuName: String? = null,
    val gpuVramUsedBytes: Long? = null,
    val gpuVramTotalBytes: Long? = null,
    val gpuTempC: Float? = null,
    val disks: List<DiskMetric> = emptyList(),
    val netRxSecBytes: Long = 0L,
    val netTxSecBytes: Long = 0L,
    val uptimeSeconds: Long = 0L,
    val timestamp: Long = System.currentTimeMillis()
)

data class SystemInfoResponse(
    val id: String = "",
    val name: String = "",
    val hostname: String = "",
    val os: String = "",
    val osVersion: String = "",
    val agentVersion: String = "1.0.0",
    val cpuModel: String = "",
    val cpuCores: Int = 0,
    val totalRamBytes: Long = 0L,
    val gpuModel: String? = null,
    val capabilities: List<String> = emptyList(),
    val permissions: List<String> = emptyList()
)

data class ProcessItem(
    val pid: Int,
    val name: String,
    val user: String = "system",
    val cpuPercent: Float = 0f,
    val memoryBytes: Long = 0L,
    val status: String = "running"
)

data class FileItem(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val sizeBytes: Long = 0L,
    val modifiedAt: Long = 0L,
    val permissions: String = "rw-r--r--"
)

data class ApplicationItem(
    val id: String,
    val name: String,
    val execPath: String = "",
    val iconUrl: String? = null,
    val category: String = "General",
    val isRunning: Boolean = false
)

data class NetworkInterfaceInfo(
    val name: String,
    val ipV4: String? = null,
    val ipV6: String? = null,
    val mac: String? = null,
    val isUp: Boolean = true,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L
)

data class VpnStatusInfo(
    val isConnected: Boolean,
    val provider: String = "WireGuard",
    val serverName: String = "",
    val ipAddress: String = "",
    val latencyMs: Long = 0L,
    val uptimeSeconds: Long = 0L,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L
)

data class ServiceItem(
    val name: String,
    val description: String = "",
    val state: String = "unknown", // "active", "running", "stopped", "failed"
    val isEnabled: Boolean = false
)

data class DockerContainer(
    val id: String,
    val name: String,
    val image: String,
    val state: String, // "running", "exited", "paused"
    val status: String,
    val ports: String = ""
)

data class LogEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val level: String = "INFO",
    val tag: String = "System",
    val message: String
)

data class PairingPayload(
    val server: String,
    val deviceId: String? = null,
    val token: String = "",
    val name: String? = null,
    val allowSelfSigned: Boolean? = true,
    val protocol: String? = null,
    val version: String? = null
)

data class LanDiscoveredAgent(
    val name: String,
    val host: String,
    val port: Int,
    val protocol: String = "https",
    val os: String = "Unknown",
    val agentVersion: String = "1.0.0"
)
