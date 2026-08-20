package com.example.ui.viewmodels

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.database.AppDatabase
import com.example.core.database.DeviceRepository
import com.example.core.network.LanScanner
import com.example.core.network.NetworkResult
import com.example.data.models.Device
import com.example.data.models.LanDiscoveredAgent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class AddDeviceTab {
    MANUAL,
    QR_SCAN,
    LAN_DISCOVERY
}

class AddDeviceViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getInstance(application)
    private val repository = DeviceRepository(database.deviceDao(), application)
    private val lanScanner = LanScanner(application)

    var currentTab = MutableStateFlow(AddDeviceTab.MANUAL)

    var host = MutableStateFlow("")
    var port = MutableStateFlow("8443")
    var protocol = MutableStateFlow("https")
    var token = MutableStateFlow("")
    var customName = MutableStateFlow("")
    var allowSelfSigned = MutableStateFlow(true)
    var rawQrInput = MutableStateFlow("")

    private val _isPairing = MutableStateFlow(false)
    val isPairing: StateFlow<Boolean> = _isPairing.asStateFlow()

    private val _pairingError = MutableStateFlow<String?>(null)
    val pairingError: StateFlow<String?> = _pairingError.asStateFlow()

    private val _pairedSuccess = MutableStateFlow<Device?>(null)
    val pairedSuccess: StateFlow<Device?> = _pairedSuccess.asStateFlow()

    private val _discoveredAgents = MutableStateFlow<List<LanDiscoveredAgent>>(emptyList())
    val discoveredAgents: StateFlow<List<LanDiscoveredAgent>> = _discoveredAgents.asStateFlow()

    private val _isScanningLan = MutableStateFlow(false)
    val isScanningLan: StateFlow<Boolean> = _isScanningLan.asStateFlow()

    fun selectLanAgent(agent: LanDiscoveredAgent) {
        host.value = agent.host
        port.value = agent.port.toString()
        protocol.value = agent.protocol
        if (customName.value.isBlank()) {
            customName.value = agent.name
        }
        currentTab.value = AddDeviceTab.MANUAL
    }

    fun parseAndApplyQrData(qrContent: String) {
        rawQrInput.value = qrContent
        _pairingError.value = null
        try {
            val parsed = com.example.core.utils.QrCodeHelper.parseQrString(qrContent)
            applyParsedQr(parsed)
        } catch (e: Exception) {
            _pairingError.value = "Could not parse QR format: ${e.localizedMessage}"
        }
    }

    fun applyParsedQr(parsed: com.example.core.utils.ParsedQrResult) {
        if (parsed.host.isNotBlank()) host.value = parsed.host
        if (parsed.port.isNotBlank()) port.value = parsed.port
        if (parsed.protocol.isNotBlank()) protocol.value = parsed.protocol
        if (parsed.token.isNotBlank()) token.value = parsed.token
        if (parsed.name.isNotBlank()) customName.value = parsed.name
        allowSelfSigned.value = parsed.allowSelfSigned
    }

    fun startLanScan() {
        _isScanningLan.value = true
        viewModelScope.launch {
            lanScanner.scanLocalNetwork().collect { agents ->
                _discoveredAgents.value = agents
            }
            _isScanningLan.value = false
        }
    }

    fun executePairing() {
        val trimmedHost = host.value.trim().removePrefix("http://").removePrefix("https://").removeSuffix("/")
        val portInt = port.value.trim().toIntOrNull() ?: 8443
        val proto = protocol.value.trim()
        val tok = token.value.trim()
        val name = customName.value.trim()

        if (trimmedHost.isBlank()) {
            _pairingError.value = "Please enter a valid IP address or hostname."
            return
        }

        _isPairing.value = true
        _pairingError.value = null

        viewModelScope.launch {
            val result = repository.pairAndAddDevice(
                host = trimmedHost,
                port = portInt,
                protocol = proto,
                token = tok,
                allowSelfSigned = allowSelfSigned.value,
                customName = name.ifBlank { null }
            )

            _isPairing.value = false
            when (result) {
                is NetworkResult.Success -> {
                    _pairedSuccess.value = result.data
                }
                is NetworkResult.Error -> {
                    _pairingError.value = result.message
                }
                is NetworkResult.Loading -> {}
            }
        }
    }

    fun clearSuccess() {
        _pairedSuccess.value = null
    }
}
