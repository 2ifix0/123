package com.example.core.network

import android.content.Context
import android.net.wifi.WifiManager
import com.example.data.models.LanDiscoveredAgent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

class LanScanner(private val context: Context) {

    fun scanLocalNetwork(port: Int = 8443): Flow<List<LanDiscoveredAgent>> = flow {
        val discovered = ConcurrentHashMap<String, LanDiscoveredAgent>()
        emit(emptyList())

        // 1. Try UDP broadcast listening for MyOS announcement packets
        try {
            val udpJob = withContext(Dispatchers.IO) {
                val socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    soTimeout = 2000
                    bind(InetSocketAddress(8443))
                }
                try {
                    val buffer = ByteArray(1024)
                    val packet = DatagramPacket(buffer, buffer.size)
                    val endTime = System.currentTimeMillis() + 1500
                    while (System.currentTimeMillis() < endTime) {
                        try {
                            socket.receive(packet)
                            val message = String(packet.data, 0, packet.length)
                            val obj = JSONObject(message)
                            val agent = LanDiscoveredAgent(
                                name = obj.optString("name", "MyOS Host"),
                                host = packet.address.hostAddress ?: "",
                                port = obj.optInt("port", port),
                                protocol = obj.optString("protocol", "https"),
                                os = obj.optString("os", "Linux/Windows"),
                                agentVersion = obj.optString("version", "1.0.0")
                            )
                            if (agent.host.isNotBlank()) {
                                discovered[agent.host] = agent
                            }
                        } catch (e: Exception) {
                            // Timeout or socket error
                            break
                        }
                    }
                } finally {
                    socket.close()
                }
            }
        } catch (e: Exception) {
            // Ignore UDP bind errors
        }

        emit(discovered.values.toList())

        // 2. Active subnet probe for responding agents
        val subnet = getLocalSubnetPrefix()
        if (subnet != null) {
            coroutineScope {
                val tasks = (1..254).map { hostNum ->
                    async(Dispatchers.IO) {
                        val host = "$subnet.$hostNum"
                        if (isPortOpen(host, port, 400)) {
                            // Verify agent endpoint
                            val client = MyOsApiClient(
                                baseUrl = "https://$host:$port",
                                token = "",
                                allowSelfSigned = true
                            )
                            val pingResult = client.ping()
                            if (pingResult is NetworkResult.Success) {
                                val infoResult = client.getSystemInfo()
                                val name = if (infoResult is NetworkResult.Success) infoResult.data.name else "MyOS Agent ($host)"
                                val os = if (infoResult is NetworkResult.Success) infoResult.data.os else "Unknown"
                                val agent = LanDiscoveredAgent(
                                    name = name,
                                    host = host,
                                    port = port,
                                    protocol = "https",
                                    os = os
                                )
                                discovered[host] = agent
                            }
                        }
                    }
                }
                tasks.awaitAll()
            }
            emit(discovered.values.toList())
        }
    }.flowOn(Dispatchers.IO)

    private fun isPortOpen(host: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun getLocalSubnetPrefix(): String? {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ip = wifiManager?.connectionInfo?.ipAddress ?: 0
            if (ip == 0) return null
            val ipStr = String.format(
                "%d.%d.%d",
                (ip and 0xff),
                (ip shr 8 and 0xff),
                (ip shr 16 and 0xff)
            )
            ipStr
        } catch (e: Exception) {
            null
        }
    }
}
