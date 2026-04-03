package com.networkwire.mockcadence.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.networkwire.mockcadence.ble.BleCadenceSensor
import java.text.SimpleDateFormat
import java.util.*

/**
 * ViewModel for managing the cadence sensor simulation state
 */
class CadenceSensorViewModel(application: Application) : AndroidViewModel(application) {
    
    private val bleCadenceSensor = BleCadenceSensor(application)
    
    // LiveData for UI state
    private val _currentRpm = MutableLiveData(0)
    val currentRpm: LiveData<Int> = _currentRpm
    
    private val _isAdvertising = MutableLiveData(false)
    val isAdvertising: LiveData<Boolean> = _isAdvertising
    
    private val _isConnected = MutableLiveData(false)
    val isConnected: LiveData<Boolean> = _isConnected
    
    private val _logMessages = MutableLiveData<String>()
    val logMessages: LiveData<String> = _logMessages
    
    private val logBuilder = StringBuilder()
    private val dateFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    
    init {
        // Setup BLE sensor callbacks
        bleCadenceSensor.onLog = { message ->
            addLog(message)
        }
        
        bleCadenceSensor.onAdvertisingStateChanged = { isAdvertising ->
            _isAdvertising.postValue(isAdvertising)
        }
        
        bleCadenceSensor.onConnectionStateChanged = { isConnected ->
            _isConnected.postValue(isConnected)
        }
        
        addLog("Initialized")
    }
    
    /**
     * Start BLE advertising
     */
    fun startAdvertising() {
        if (!bleCadenceSensor.isAdvertising()) {
            addLog("Starting BLE advertising...")
            bleCadenceSensor.startAdvertising()
        }
    }
    
    /**
     * Stop BLE advertising
     */
    fun stopAdvertising() {
        if (bleCadenceSensor.isAdvertising()) {
            addLog("Stopping BLE advertising...")
            bleCadenceSensor.stopAdvertising()
        }
    }
    
    /**
     * Disconnect all connected clients
     */
    fun disconnectClients() {
        addLog("Disconnecting all clients...")
        bleCadenceSensor.disconnectAll()
    }
    
    /**
     * Update the RPM value
     */
    fun setRpm(rpm: Int) {
        _currentRpm.value = rpm
        bleCadenceSensor.setRpm(rpm)
    }
    
    /**
     * Add a timestamped log message
     */
    private fun addLog(message: String) {
        val timestamp = dateFormat.format(Date())
        val logEntry = "[$timestamp] $message\n"
        
        logBuilder.append(logEntry)
        
        // Keep only last 100 lines to prevent memory issues
        // Use a safer approach to avoid string indexing issues
        try {
            val currentText = logBuilder.toString()
            val lines = currentText.split("\n")
            if (lines.size > 100) {
                logBuilder.clear()
                lines.takeLast(100).forEach { line ->
                    if (line.isNotEmpty()) {
                        logBuilder.append(line).append("\n")
                    }
                }
            }
        } catch (e: Exception) {
            // If there's any issue with log trimming, just reset it
            logBuilder.clear()
            logBuilder.append(logEntry)
        }
        
        _logMessages.postValue(logBuilder.toString())
    }
    
    override fun onCleared() {
        super.onCleared()
        bleCadenceSensor.stopAdvertising()
    }
}
