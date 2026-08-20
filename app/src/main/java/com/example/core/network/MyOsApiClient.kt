package com.example.core.network

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.data.models.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class MyOsApiClient(
    private val baseUrl: String,
    private val token: String,
    private val allowSelfSigned: Boolean = true
) {
    private val client: OkHttpClient by lazy {
        val builder = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val orig = chain.request()
                val requestBuilder = orig.newBuilder()
                    .header("Accept", "application/json")
                    .header("User-Agent", "MyOS-Android-ControlCenter/1.0")

                if (token.isNotBlank()) {
                    requestBuilder.header("Authorization", "Bearer $token")
                }
                chain.proceed(requestBuilder.build())
            }

        TlsHelper.configureSsl(builder, allowSelfSigned).build()
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun ping(): NetworkResult<Long> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/ping")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val latency = System.currentTimeMillis() - start
                    NetworkResult.Success(latency)
                } else {
                    NetworkResult.Error("Agent responded with HTTP ${response.code}: ${response.message}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getSystemInfo(): NetworkResult<SystemInfoResponse> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/system/info")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error(
                        "Failed to get system info: HTTP ${response.code} ${response.message}",
                        statusCode = response.code
                    )
                }
                val bodyStr = response.body?.string() ?: ""
                val obj = JSONObject(bodyStr)

                val capsList = mutableListOf<String>()
                if (obj.has("capabilities")) {
                    val arr = obj.getJSONArray("capabilities")
                    for (i in 0 until arr.length()) capsList.add(arr.getString(i))
                }

                val permsList = mutableListOf<String>()
                if (obj.has("permissions")) {
                    val arr = obj.getJSONArray("permissions")
                    for (i in 0 until arr.length()) permsList.add(arr.getString(i))
                }

                val info = SystemInfoResponse(
                    id = obj.optString("id", obj.optString("deviceId", "")),
                    name = obj.optString("name", obj.optString("hostname", "Host")),
                    hostname = obj.optString("hostname", ""),
                    os = obj.optString("os", "Unknown"),
                    osVersion = obj.optString("osVersion", ""),
                    agentVersion = obj.optString("agentVersion", "1.0.0"),
                    cpuModel = obj.optString("cpuModel", "CPU"),
                    cpuCores = obj.optInt("cpuCores", 4),
                    totalRamBytes = obj.optLong("totalRamBytes", obj.optLong("ramTotalBytes", 0L)),
                    gpuModel = if (obj.has("gpuModel")) obj.optString("gpuModel") else null,
                    capabilities = capsList,
                    permissions = permsList
                )
                NetworkResult.Success(info)
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getMetrics(): NetworkResult<RealtimeMetrics> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/system/metrics")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error(
                        "Failed to get metrics: HTTP ${response.code}",
                        statusCode = response.code
                    )
                }
                val bodyStr = response.body?.string() ?: "{}"
                val obj = JSONObject(bodyStr)

                val disks = mutableListOf<DiskMetric>()
                if (obj.has("disks")) {
                    val arr = obj.getJSONArray("disks")
                    for (i in 0 until arr.length()) {
                        val d = arr.getJSONObject(i)
                        disks.add(
                            DiskMetric(
                                mount = d.optString("mount", "/"),
                                name = d.optString("name", d.optString("mount", "Disk")),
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
                NetworkResult.Success(metrics)
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun sendPowerAction(action: String): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("action", action).toString()
            val request = Request.Builder()
                .url("$baseUrl/api/v1/power/$action")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NetworkResult.Success("Action '$action' executed successfully.")
                } else {
                    NetworkResult.Error("Power command failed: HTTP ${response.code} ${response.message}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getProcesses(): NetworkResult<List<ProcessItem>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/processes")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error("Failed to fetch processes: HTTP ${response.code}", statusCode = response.code)
                }
                val bodyStr = response.body?.string() ?: "[]"
                val list = mutableListOf<ProcessItem>()
                val arr = if (bodyStr.trim().startsWith("[")) JSONArray(bodyStr) else JSONObject(bodyStr).optJSONArray("processes") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val p = arr.getJSONObject(i)
                    list.add(
                        ProcessItem(
                            pid = p.optInt("pid", 0),
                            name = p.optString("name", "Unknown"),
                            user = p.optString("user", "user"),
                            cpuPercent = p.optDouble("cpuPercent", p.optDouble("cpu", 0.0)).toFloat(),
                            memoryBytes = p.optLong("memoryBytes", p.optLong("ram", 0L)),
                            status = p.optString("status", "running")
                        )
                    )
                }
                NetworkResult.Success(list)
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun killProcess(pid: Int, force: Boolean = false): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("pid", pid).put("force", force).toString()
            val request = Request.Builder()
                .url("$baseUrl/api/v1/processes/$pid/kill")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NetworkResult.Success("Process $pid terminated.")
                } else {
                    NetworkResult.Error("Failed to terminate process: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getApplications(): NetworkResult<List<ApplicationItem>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/applications")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error("Failed to get applications: HTTP ${response.code}", statusCode = response.code)
                }
                val bodyStr = response.body?.string() ?: "[]"
                val list = mutableListOf<ApplicationItem>()
                val arr = if (bodyStr.trim().startsWith("[")) JSONArray(bodyStr) else JSONObject(bodyStr).optJSONArray("applications") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val a = arr.getJSONObject(i)
                    list.add(
                        ApplicationItem(
                            id = a.optString("id", i.toString()),
                            name = a.optString("name", "Application"),
                            execPath = a.optString("execPath", a.optString("path", "")),
                            iconUrl = if (a.has("iconUrl")) a.optString("iconUrl") else null,
                            category = a.optString("category", "General"),
                            isRunning = a.optBoolean("isRunning", false)
                        )
                    )
                }
                NetworkResult.Success(list)
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun launchApplication(appId: String): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("id", appId).toString()
            val request = Request.Builder()
                .url("$baseUrl/api/v1/applications/$appId/launch")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NetworkResult.Success("Application launched.")
                } else {
                    NetworkResult.Error("Launch failed: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun listFiles(path: String = "/"): NetworkResult<List<FileItem>> = withContext(Dispatchers.IO) {
        try {
            val encodedPath = java.net.URLEncoder.encode(path, "UTF-8")
            val request = Request.Builder()
                .url("$baseUrl/api/v1/files?path=$encodedPath")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error("Failed to list files: HTTP ${response.code}", statusCode = response.code)
                }
                val bodyStr = response.body?.string() ?: "[]"
                val list = mutableListOf<FileItem>()
                val arr = if (bodyStr.trim().startsWith("[")) JSONArray(bodyStr) else JSONObject(bodyStr).optJSONArray("files") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val f = arr.getJSONObject(i)
                    list.add(
                        FileItem(
                            name = f.optString("name", "file"),
                            path = f.optString("path", "$path/${f.optString("name")}"),
                            isDir = f.optBoolean("isDir", f.optBoolean("directory", false)),
                            sizeBytes = f.optLong("sizeBytes", f.optLong("size", 0L)),
                            modifiedAt = f.optLong("modifiedAt", System.currentTimeMillis()),
                            permissions = f.optString("permissions", "rw-r--r--")
                        )
                    )
                }
                NetworkResult.Success(list.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() })))
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun createDirectory(parentPath: String, dirName: String): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("path", parentPath).put("name", dirName).toString()
            val request = Request.Builder()
                .url("$baseUrl/api/v1/files/mkdir")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NetworkResult.Success("Directory created.")
                } else {
                    NetworkResult.Error("Directory creation failed: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun deleteFile(path: String): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("path", path).toString()
            val request = Request.Builder()
                .url("$baseUrl/api/v1/files/delete")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NetworkResult.Success("Deleted successfully.")
                } else {
                    NetworkResult.Error("Delete failed: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun renameFile(oldPath: String, newPath: String): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("oldPath", oldPath).put("newPath", newPath).toString()
            val request = Request.Builder()
                .url("$baseUrl/api/v1/files/rename")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NetworkResult.Success("Renamed successfully.")
                } else {
                    NetworkResult.Error("Rename failed: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun readFileText(path: String): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val encodedPath = java.net.URLEncoder.encode(path, "UTF-8")
            val request = Request.Builder()
                .url("$baseUrl/api/v1/files/read?path=$encodedPath")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val content = response.body?.string() ?: ""
                    NetworkResult.Success(content)
                } else {
                    NetworkResult.Error("Failed to read file: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun writeFileText(path: String, content: String): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("path", path).put("content", content).toString()
            val request = Request.Builder()
                .url("$baseUrl/api/v1/files/write")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NetworkResult.Success("File saved successfully.")
                } else {
                    NetworkResult.Error("Save failed: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getNetworkInfo(): NetworkResult<List<NetworkInterfaceInfo>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/network")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error("Failed to fetch network info: HTTP ${response.code}", statusCode = response.code)
                }
                val bodyStr = response.body?.string() ?: "[]"
                val list = mutableListOf<NetworkInterfaceInfo>()
                val arr = if (bodyStr.trim().startsWith("[")) JSONArray(bodyStr) else JSONObject(bodyStr).optJSONArray("interfaces") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val n = arr.getJSONObject(i)
                    list.add(
                        NetworkInterfaceInfo(
                            name = n.optString("name", "eth0"),
                            ipV4 = if (n.has("ipV4")) n.optString("ipV4") else (if (n.has("ipv4")) n.optString("ipv4") else null),
                            ipV6 = if (n.has("ipV6")) n.optString("ipV6") else (if (n.has("ipv6")) n.optString("ipv6") else null),
                            mac = if (n.has("mac")) n.optString("mac") else null,
                            isUp = n.optBoolean("isUp", n.optBoolean("up", true)),
                            rxBytes = n.optLong("rxBytes", 0L),
                            txBytes = n.optLong("txBytes", 0L)
                        )
                    )
                }
                NetworkResult.Success(list)
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getVpnStatus(): NetworkResult<VpnStatusInfo> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/vpn/status")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error("Failed to fetch VPN status: HTTP ${response.code}", statusCode = response.code)
                }
                val bodyStr = response.body?.string() ?: "{}"
                val obj = JSONObject(bodyStr)
                val vpn = VpnStatusInfo(
                    isConnected = obj.optBoolean("isConnected", obj.optBoolean("connected", false)),
                    provider = obj.optString("provider", obj.optString("protocol", "WireGuard")),
                    serverName = obj.optString("serverName", obj.optString("server", "")),
                    ipAddress = obj.optString("ipAddress", obj.optString("ip", "")),
                    latencyMs = obj.optLong("latencyMs", obj.optLong("latency", 0L)),
                    uptimeSeconds = obj.optLong("uptimeSeconds", 0L),
                    rxBytes = obj.optLong("rxBytes", 0L),
                    txBytes = obj.optLong("txBytes", 0L)
                )
                NetworkResult.Success(vpn)
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun controlVpn(action: String, profileName: String = ""): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("action", action).put("profile", profileName).toString()
            val request = Request.Builder()
                .url("$baseUrl/api/v1/vpn/$action")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NetworkResult.Success("VPN $action requested.")
                } else {
                    NetworkResult.Error("VPN control failed: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getScreenshot(): NetworkResult<Bitmap> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/screenshot")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error("Screenshot failed: HTTP ${response.code}", statusCode = response.code)
                }
                val bytes = response.body?.bytes()
                if (bytes == null || bytes.isEmpty()) {
                    return@withContext NetworkResult.Error("Received empty screenshot buffer")
                }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp != null) {
                    NetworkResult.Success(bmp)
                } else {
                    NetworkResult.Error("Failed to decode screenshot image data")
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getClipboard(): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/clipboard")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val bodyStr = response.body?.string() ?: ""
                    val text = if (bodyStr.trim().startsWith("{")) {
                        JSONObject(bodyStr).optString("text", "")
                    } else bodyStr
                    NetworkResult.Success(text)
                } else {
                    NetworkResult.Error("Clipboard read failed: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun setClipboard(text: String): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("text", text).toString()
            val request = Request.Builder()
                .url("$baseUrl/api/v1/clipboard")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NetworkResult.Success("Clipboard updated.")
                } else {
                    NetworkResult.Error("Clipboard update failed: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getServices(): NetworkResult<List<ServiceItem>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/services")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error("Failed to get services: HTTP ${response.code}", statusCode = response.code)
                }
                val bodyStr = response.body?.string() ?: "[]"
                val list = mutableListOf<ServiceItem>()
                val arr = if (bodyStr.trim().startsWith("[")) JSONArray(bodyStr) else JSONObject(bodyStr).optJSONArray("services") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val s = arr.getJSONObject(i)
                    list.add(
                        ServiceItem(
                            name = s.optString("name", "service"),
                            description = s.optString("description", ""),
                            state = s.optString("state", "active"),
                            isEnabled = s.optBoolean("isEnabled", s.optBoolean("enabled", true))
                        )
                    )
                }
                NetworkResult.Success(list)
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun controlService(name: String, action: String): NetworkResult<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("name", name).put("action", action).toString()
            val request = Request.Builder()
                .url("$baseUrl/api/v1/services/$name/$action")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NetworkResult.Success("Service $name $action completed.")
                } else {
                    NetworkResult.Error("Service action failed: HTTP ${response.code}", statusCode = response.code)
                }
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getDockerContainers(): NetworkResult<List<DockerContainer>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/docker/containers")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error("Docker endpoint failed: HTTP ${response.code}", statusCode = response.code)
                }
                val bodyStr = response.body?.string() ?: "[]"
                val list = mutableListOf<DockerContainer>()
                val arr = if (bodyStr.trim().startsWith("[")) JSONArray(bodyStr) else JSONObject(bodyStr).optJSONArray("containers") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val d = arr.getJSONObject(i)
                    list.add(
                        DockerContainer(
                            id = d.optString("id", ""),
                            name = d.optString("name", "container"),
                            image = d.optString("image", ""),
                            state = d.optString("state", "running"),
                            status = d.optString("status", "Up"),
                            ports = d.optString("ports", "")
                        )
                    )
                }
                NetworkResult.Success(list)
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    suspend fun getLogs(): NetworkResult<List<LogEntry>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/logs")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext NetworkResult.Error("Failed to fetch logs: HTTP ${response.code}", statusCode = response.code)
                }
                val bodyStr = response.body?.string() ?: "[]"
                val list = mutableListOf<LogEntry>()
                val arr = if (bodyStr.trim().startsWith("[")) JSONArray(bodyStr) else JSONObject(bodyStr).optJSONArray("logs") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val l = arr.getJSONObject(i)
                    list.add(
                        LogEntry(
                            timestamp = l.optLong("timestamp", System.currentTimeMillis()),
                            level = l.optString("level", "INFO"),
                            tag = l.optString("tag", "Agent"),
                            message = l.optString("message", "")
                        )
                    )
                }
                NetworkResult.Success(list)
            }
        } catch (e: Exception) {
            mapExceptionToError(e)
        }
    }

    private fun <T> mapExceptionToError(e: Exception): NetworkResult<T> {
        val msg = when {
            e is java.net.ConnectException -> "Connection failed: The computer is offline or port is closed."
            e is java.net.SocketTimeoutException -> "Connection timed out: The computer did not respond."
            e is java.net.UnknownHostException -> "Host resolution failed: Unknown address '${e.message}'."
            e is javax.net.ssl.SSLHandshakeException -> "TLS certificate validation failed: Check self-signed toggle or CA certificate."
            e is javax.net.ssl.SSLException -> "Secure connection error: ${e.localizedMessage}"
            e is IOException -> "Network I/O error: ${e.localizedMessage ?: "Device unreachable"}"
            else -> "Unexpected error: ${e.localizedMessage ?: e.javaClass.simpleName}"
        }
        return NetworkResult.Error(msg, cause = e)
    }
}
