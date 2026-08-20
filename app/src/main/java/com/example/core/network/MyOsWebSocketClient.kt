package com.example.core.network

import com.example.data.models.DiskMetric
import com.example.data.models.RealtimeMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class WsConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR
}

class MyOsWebSocketClient(
    private val wsBaseUrl: String,
    private val token: String,
    private val allowSelfSigned: Boolean = true,
    private val scope: CoroutineScope
) {
    private val client: OkHttpClient by lazy {
        val builder = OkHttpClient.Builder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(5, TimeUnit.SECONDS)

        TlsHelper.configureSsl(builder, allowSelfSigned).build()
    }

    private var metricsSocket: WebSocket? = null
    private var terminalSocket: WebSocket? = null

    private val _connectionState = MutableStateFlow(WsConnectionState.DISCONNECTED)
    val connectionState: StateFlow<WsConnectionState> = _connectionState.asStateFlow()

    private val _metricsFlow = MutableSharedFlow<RealtimeMetrics>(extraBufferCapacity = 64)
    val metricsFlow: SharedFlow<RealtimeMetrics> = _metricsFlow.asSharedFlow()

    private val _terminalOutputFlow = MutableSharedFlow<String>(extraBufferCapacity = 256)
    val terminalOutputFlow: SharedFlow<String> = _terminalOutputFlow.asSharedFlow()

    private val _eventNotificationFlow = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val eventNotificationFlow: SharedFlow<String> = _eventNotificationFlow.asSharedFlow()

    fun connectMetrics() {
        if (_connectionState.value == WsConnectionState.CONNECTED) return

        _connectionState.value = WsConnectionState.CONNECTING
        val tokenParam = if (token.isNotBlank()) "?token=$token" else ""
        val request = Request.Builder()
            .url("$wsBaseUrl/api/v1/ws/metrics$tokenParam")
            .build()

        metricsSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connectionState.value = WsConnectionState.CONNECTED
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val obj = JSONObject(text)
                    val type = obj.optString("type", "metrics")
                    if (type == "metrics" || obj.has("cpuPercent") || obj.has("cpu")) {
                        val disks = mutableListOf<DiskMetric>()
                        if (obj.has("disks")) {
                            val arr = obj.getJSONArray("disks")
                            for (i in 0 until arr.length()) {
                                val d = arr.getJSONObject(i)
                                disks.add(
                                    DiskMetric(
                                        mount = d.optString("mount", "/"),
                                        name = d.optString("name", "Disk"),
                                        usedBytes = d.optLong("usedBytes", 0L),
                                        totalBytes = d.optLong("totalBytes", 0L),
                                        percent = d.optDouble("percent", 0.0).toFloat()
                                    )
                                )
                            }
                        }

                        val metrics = RealtimeMetrics(
                            cpuPercent = obj.optDouble("cpuPercent", obj.optDouble("cpu", 0.0)).toFloat(),
                            cpuCores = obj.optInt("cpuCores", 0),
                            cpuFreqMhz = obj.optDouble("cpuFreqMhz", 0.0),
                            cpuTempC = if (obj.has("cpuTempC")) obj.optDouble("cpuTempC").toFloat() else null,
                            ramUsedBytes = obj.optLong("ramUsedBytes", 0L),
                            ramTotalBytes = obj.optLong("ramTotalBytes", 0L),
                            ramPercent = obj.optDouble("ramPercent", obj.optDouble("ram", 0.0)).toFloat(),
                            gpuPercent = if (obj.has("gpuPercent")) obj.optDouble("gpuPercent").toFloat() else (if (obj.has("gpu")) obj.optDouble("gpu").toFloat() else null),
                            gpuName = if (obj.has("gpuName")) obj.optString("gpuName") else null,
                            gpuVramUsedBytes = if (obj.has("gpuVramUsedBytes")) obj.optLong("gpuVramUsedBytes") else null,
                            gpuVramTotalBytes = if (obj.has("gpuVramTotalBytes")) obj.optLong("gpuVramTotalBytes") else null,
                            gpuTempC = if (obj.has("gpuTempC")) obj.optDouble("gpuTempC").toFloat() else null,
                            disks = disks,
                            netRxSecBytes = obj.optLong("netRxSecBytes", obj.optLong("rxRate", 0L)),
                            netTxSecBytes = obj.optLong("netTxSecBytes", obj.optLong("txRate", 0L)),
                            uptimeSeconds = obj.optLong("uptimeSeconds", 0L),
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                        )
                        scope.launch(Dispatchers.Default) {
                            _metricsFlow.emit(metrics)
                        }
                    } else if (type == "notification" || type == "event") {
                        val msg = obj.optString("message", text)
                        scope.launch(Dispatchers.Default) {
                            _eventNotificationFlow.emit(msg)
                        }
                    }
                } catch (e: Exception) {
                    // Ignore parse errors on ping packets
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _connectionState.value = WsConnectionState.DISCONNECTED
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _connectionState.value = WsConnectionState.RECONNECTING
            }
        })
    }

    fun connectTerminal() {
        val tokenParam = if (token.isNotBlank()) "?token=$token" else ""
        val request = Request.Builder()
            .url("$wsBaseUrl/api/v1/ws/terminal$tokenParam")
            .build()

        terminalSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                scope.launch(Dispatchers.Default) {
                    _terminalOutputFlow.emit("\r\n\u001b[32m[Connected to Agent Terminal Session]\u001b[0m\r\n")
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                scope.launch(Dispatchers.Default) {
                    try {
                        val obj = JSONObject(text)
                        val data = obj.optString("data", obj.optString("output", text))
                        _terminalOutputFlow.emit(data)
                    } catch (e: Exception) {
                        _terminalOutputFlow.emit(text)
                    }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                scope.launch(Dispatchers.Default) {
                    _terminalOutputFlow.emit("\r\n\u001b[33m[Terminal connection closed: $reason]\u001b[0m\r\n")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                scope.launch(Dispatchers.Default) {
                    _terminalOutputFlow.emit("\r\n\u001b[31m[Terminal connection failed: ${t.localizedMessage}]\u001b[0m\r\n")
                }
            }
        })
    }

    fun sendTerminalInput(input: String) {
        val payload = JSONObject().put("type", "input").put("data", input).toString()
        terminalSocket?.send(payload)
    }

    fun sendTerminalSignal(signal: String) {
        val payload = JSONObject().put("type", "signal").put("data", signal).toString()
        terminalSocket?.send(payload)
    }

    fun sendTerminalResize(cols: Int, rows: Int) {
        val payload = JSONObject().put("type", "resize").put("cols", cols).put("rows", rows).toString()
        terminalSocket?.send(payload)
    }

    fun disconnect() {
        metricsSocket?.close(1000, "Client disconnect")
        metricsSocket = null
        terminalSocket?.close(1000, "Client disconnect")
        terminalSocket = null
        _connectionState.value = WsConnectionState.DISCONNECTED
    }
}
