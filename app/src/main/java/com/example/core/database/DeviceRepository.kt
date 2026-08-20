package com.example.core.database

import android.content.Context
import com.example.core.network.MyOsApiClient
import com.example.core.network.MyOsWebSocketClient
import com.example.core.network.NetworkResult
import com.example.data.models.Device
import com.example.data.models.OsType
import com.example.data.models.RealtimeMetrics
import com.example.data.models.SystemInfoResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

class DeviceRepository(
    private val deviceDao: DeviceDao,
    private val context: Context
) {
    val allDevices: Flow<List<Device>> = deviceDao.getAllDevices().map { entities ->
        entities.map { it.toDomain() }
    }

    fun observeDevice(id: String): Flow<Device?> = deviceDao.observeDeviceById(id).map { it?.toDomain() }

    suspend fun getDevice(id: String): Device? = withContext(Dispatchers.IO) {
        deviceDao.getDeviceById(id)?.toDomain()
    }

    fun getApiClient(device: Device): MyOsApiClient {
        return MyOsApiClient(
            baseUrl = device.baseUrl,
            token = device.token,
            allowSelfSigned = device.allowSelfSigned
        )
    }

    fun getWebSocketClient(device: Device, scope: CoroutineScope): MyOsWebSocketClient {
        return MyOsWebSocketClient(
            wsBaseUrl = device.wsUrl,
            token = device.token,
            allowSelfSigned = device.allowSelfSigned,
            scope = scope
        )
    }

    suspend fun pairAndAddDevice(
        host: String,
        port: Int,
        protocol: String,
        token: String,
        allowSelfSigned: Boolean,
        customName: String? = null
    ): NetworkResult<Device> = withContext(Dispatchers.IO) {
        val baseUrl = "$protocol://$host:$port"
        val client = MyOsApiClient(baseUrl, token, allowSelfSigned)

        // 1. Handshake with System Info
        when (val infoResult = client.getSystemInfo()) {
            is NetworkResult.Success -> {
                val info = infoResult.data
                val deviceId = if (info.id.isNotBlank()) info.id else UUID.randomUUID().toString()
                val finalName = if (!customName.isNullOrBlank()) customName else if (info.name.isNotBlank()) info.name else info.hostname.ifBlank { "Host-$host" }

                // 2. Fetch initial metrics snapshot if possible
                val metrics = when (val mResult = client.getMetrics()) {
                    is NetworkResult.Success -> mResult.data
                    else -> null
                }

                val device = Device(
                    id = deviceId,
                    name = finalName,
                    host = host,
                    port = port,
                    protocol = protocol,
                    token = token,
                    allowSelfSigned = allowSelfSigned,
                    osType = OsType.fromString(info.os),
                    osVersion = info.osVersion,
                    hostname = info.hostname,
                    agentVersion = info.agentVersion,
                    isOnline = true,
                    lastSeen = System.currentTimeMillis(),
                    latencyMs = 15L,
                    capabilities = info.capabilities,
                    permissions = info.permissions,
                    lastKnownMetrics = metrics
                )

                deviceDao.insertOrUpdate(DeviceEntity.fromDomain(device))
                NetworkResult.Success(device)
            }
            is NetworkResult.Error -> {
                NetworkResult.Error(
                    message = "Pairing failed: ${infoResult.message}",
                    cause = infoResult.cause,
                    statusCode = infoResult.statusCode
                )
            }
            is NetworkResult.Loading -> NetworkResult.Loading
        }
    }

    suspend fun pingDevice(device: Device): Boolean = withContext(Dispatchers.IO) {
        val client = getApiClient(device)
        when (val result = client.ping()) {
            is NetworkResult.Success -> {
                val latency = result.data
                val now = System.currentTimeMillis()
                // Update metrics if online
                val metrics = when (val mResult = client.getMetrics()) {
                    is NetworkResult.Success -> mResult.data
                    else -> device.lastKnownMetrics
                }
                deviceDao.updateMetricsAndStatus(
                    id = device.id,
                    isOnline = true,
                    latencyMs = latency,
                    lastSeen = now,
                    metricsJson = Converters.fromMetrics(metrics)
                )
                true
            }
            is NetworkResult.Error -> {
                deviceDao.updateStatus(
                    id = device.id,
                    isOnline = false,
                    latencyMs = -1L,
                    lastSeen = device.lastSeen
                )
                false
            }
            is NetworkResult.Loading -> false
        }
    }

    suspend fun updateDeviceMetrics(deviceId: String, metrics: RealtimeMetrics) = withContext(Dispatchers.IO) {
        deviceDao.updateMetricsAndStatus(
            id = deviceId,
            isOnline = true,
            latencyMs = 10L,
            lastSeen = System.currentTimeMillis(),
            metricsJson = Converters.fromMetrics(metrics)
        )
    }

    suspend fun deleteDevice(deviceId: String) = withContext(Dispatchers.IO) {
        deviceDao.deleteById(deviceId)
    }
}
