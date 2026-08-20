package com.example.ui.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.database.AppDatabase
import com.example.core.database.DeviceRepository
import com.example.core.network.LanScanner
import com.example.data.models.Device
import com.example.data.models.LanDiscoveredAgent
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DeviceListViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getInstance(application)
    val repository = DeviceRepository(database.deviceDao(), application)
    private val lanScanner = LanScanner(application)

    val devices: StateFlow<List<Device>> = repository.allDevices
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _discoveredAgents = MutableStateFlow<List<LanDiscoveredAgent>>(emptyList())
    val discoveredAgents: StateFlow<List<LanDiscoveredAgent>> = _discoveredAgents.asStateFlow()

    private val _isScanningLan = MutableStateFlow(false)
    val isScanningLan: StateFlow<Boolean> = _isScanningLan.asStateFlow()

    private var scanJob: Job? = null

    fun refreshAll() {
        viewModelScope.launch {
            _isRefreshing.value = true
            val currentList = devices.value
            currentList.forEach { device ->
                repository.pingDevice(device)
            }
            _isRefreshing.value = false
        }
    }

    fun startLanScan() {
        scanJob?.cancel()
        _isScanningLan.value = true
        scanJob = viewModelScope.launch {
            lanScanner.scanLocalNetwork().collect { agents ->
                _discoveredAgents.value = agents
            }
            _isScanningLan.value = false
        }
    }

    fun deleteDevice(deviceId: String) {
        viewModelScope.launch {
            repository.deleteDevice(deviceId)
        }
    }
}
