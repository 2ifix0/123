package com.example.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.example.data.models.Device
import com.example.data.models.DiskMetric
import com.example.data.models.OsType
import com.example.data.models.RealtimeMetrics
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val protocol: String,
    val token: String,
    val allowSelfSigned: Boolean,
    val osType: String,
    val osVersion: String,
    val hostname: String,
    val agentVersion: String,
    val isOnline: Boolean,
    val lastSeen: Long,
    val latencyMs: Long,
    val capabilitiesJson: String,
    val permissionsJson: String,
    val lastKnownMetricsJson: String?
) {
    fun toDomain(): Device {
        val caps = Converters.fromStringList(capabilitiesJson)
        val perms = Converters.fromStringList(permissionsJson)
        val metrics = Converters.toMetrics(lastKnownMetricsJson)
        return Device(
            id = id,
            name = name,
            host = host,
            port = port,
            protocol = protocol,
            token = token,
            allowSelfSigned = allowSelfSigned,
            osType = OsType.fromString(osType),
            osVersion = osVersion,
            hostname = hostname,
            agentVersion = agentVersion,
            isOnline = isOnline,
            lastSeen = lastSeen,
            latencyMs = latencyMs,
            capabilities = caps,
            permissions = perms,
            lastKnownMetrics = metrics
        )
    }

    companion object {
        fun fromDomain(device: Device): DeviceEntity {
            return DeviceEntity(
                id = device.id,
                name = device.name,
                host = device.host,
                port = device.port,
                protocol = device.protocol,
                token = device.token,
                allowSelfSigned = device.allowSelfSigned,
                osType = device.osType.name,
                osVersion = device.osVersion,
                hostname = device.hostname,
                agentVersion = device.agentVersion,
                isOnline = device.isOnline,
                lastSeen = device.lastSeen,
                latencyMs = device.latencyMs,
                capabilitiesJson = Converters.fromListString(device.capabilities),
                permissionsJson = Converters.fromListString(device.permissions),
                lastKnownMetricsJson = Converters.fromMetrics(device.lastKnownMetrics)
            )
        }
    }
}

class Converters {
    companion object {
        @TypeConverter
        fun fromStringList(value: String?): List<String> {
            if (value.isNullOrBlank()) return emptyList()
            val list = mutableListOf<String>()
            try {
                val array = JSONArray(value)
                for (i in 0 until array.length()) {
                    list.add(array.getString(i))
                }
            } catch (e: Exception) {
                // fallback
            }
            return list
        }

        @TypeConverter
        fun fromListString(list: List<String>): String {
            val array = JSONArray()
            list.forEach { array.put(it) }
            return array.toString()
        }

        fun toMetrics(json: String?): RealtimeMetrics? {
            if (json.isNullOrBlank()) return null
            return try {
                val obj = JSONObject(json)
                val disksList = mutableListOf<DiskMetric>()
                if (obj.has("disks")) {
                    val arr = obj.getJSONArray("disks")
                    for (i in 0 until arr.length()) {
                        val d = arr.getJSONObject(i)
                        disksList.add(
                            DiskMetric(
                                mount = d.optString("mount", "/"),
                                name = d.optString("name", "Root"),
                                usedBytes = d.optLong("usedBytes", 0L),
                                totalBytes = d.optLong("totalBytes", 0L),
                                percent = d.optDouble("percent", 0.0).toFloat()
                            )
                        )
                    }
                }
                RealtimeMetrics(
                    cpuPercent = obj.optDouble("cpuPercent", 0.0).toFloat(),
                    cpuCores = obj.optInt("cpuCores", 0),
                    cpuFreqMhz = obj.optDouble("cpuFreqMhz", 0.0),
                    cpuTempC = if (obj.has("cpuTempC")) obj.optDouble("cpuTempC").toFloat() else null,
                    ramUsedBytes = obj.optLong("ramUsedBytes", 0L),
                    ramTotalBytes = obj.optLong("ramTotalBytes", 0L),
                    ramPercent = obj.optDouble("ramPercent", 0.0).toFloat(),
                    gpuPercent = if (obj.has("gpuPercent")) obj.optDouble("gpuPercent").toFloat() else null,
                    gpuName = if (obj.has("gpuName")) obj.optString("gpuName") else null,
                    gpuVramUsedBytes = if (obj.has("gpuVramUsedBytes")) obj.optLong("gpuVramUsedBytes") else null,
                    gpuVramTotalBytes = if (obj.has("gpuVramTotalBytes")) obj.optLong("gpuVramTotalBytes") else null,
                    gpuTempC = if (obj.has("gpuTempC")) obj.optDouble("gpuTempC").toFloat() else null,
                    disks = disksList,
                    netRxSecBytes = obj.optLong("netRxSecBytes", 0L),
                    netTxSecBytes = obj.optLong("netTxSecBytes", 0L),
                    uptimeSeconds = obj.optLong("uptimeSeconds", 0L),
                    timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                )
            } catch (e: Exception) {
                null
            }
        }

        fun fromMetrics(metrics: RealtimeMetrics?): String? {
            if (metrics == null) return null
            val obj = JSONObject()
            obj.put("cpuPercent", metrics.cpuPercent.toDouble())
            obj.put("cpuCores", metrics.cpuCores)
            obj.put("cpuFreqMhz", metrics.cpuFreqMhz)
            metrics.cpuTempC?.let { obj.put("cpuTempC", it.toDouble()) }
            obj.put("ramUsedBytes", metrics.ramUsedBytes)
            obj.put("ramTotalBytes", metrics.ramTotalBytes)
            obj.put("ramPercent", metrics.ramPercent.toDouble())
            metrics.gpuPercent?.let { obj.put("gpuPercent", it.toDouble()) }
            metrics.gpuName?.let { obj.put("gpuName", it) }
            metrics.gpuVramUsedBytes?.let { obj.put("gpuVramUsedBytes", it) }
            metrics.gpuVramTotalBytes?.let { obj.put("gpuVramTotalBytes", it) }
            metrics.gpuTempC?.let { obj.put("gpuTempC", it.toDouble()) }
            obj.put("netRxSecBytes", metrics.netRxSecBytes)
            obj.put("netTxSecBytes", metrics.netTxSecBytes)
            obj.put("uptimeSeconds", metrics.uptimeSeconds)
            obj.put("timestamp", metrics.timestamp)

            val disksArr = JSONArray()
            for (d in metrics.disks) {
                val dObj = JSONObject()
                dObj.put("mount", d.mount)
                dObj.put("name", d.name)
                dObj.put("usedBytes", d.usedBytes)
                dObj.put("totalBytes", d.totalBytes)
                dObj.put("percent", d.percent.toDouble())
                disksArr.put(dObj)
            }
            obj.put("disks", disksArr)
            return obj.toString()
        }
    }
}
