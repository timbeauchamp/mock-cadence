package com.networkwire.mockcadence.ble

import android.bluetooth.*
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.ParcelUuid
import android.util.Log
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

/**
 * BLE Peripheral implementation for simulating a Cycling Speed and Cadence sensor
 */
class BleCadenceSensor(private val context: Context) {
    
    companion object {
        private const val TAG = "BleCadenceSensor"
        private const val NOTIFICATION_INTERVAL_MS = 250L // Send notifications every 250ms (4Hz)
    }
    
    private val bluetoothManager: BluetoothManager = 
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter
    private var bluetoothLeAdvertiser: BluetoothLeAdvertiser? = null
    private var bluetoothGattServer: BluetoothGattServer? = null
    
    private val connectedDevices = ConcurrentHashMap<String, BluetoothDevice>()
    private val notificationEnabledDevices = ConcurrentHashMap<String, Boolean>()
    
    private var currentRpm: Int = 0
    private var isAdvertising = false
    private var notificationJob: Job? = null
    
    var onLog: ((String) -> Unit)? = null
    var onConnectionStateChanged: ((Boolean) -> Unit)? = null
    var onAdvertisingStateChanged: ((Boolean) -> Unit)? = null
    
    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            Log.i(TAG, "BLE Advertising started successfully")
            isAdvertising = true
            onLog?.invoke("BLE Advertising started")
            onAdvertisingStateChanged?.invoke(true)
        }
        
        override fun onStartFailure(errorCode: Int) {
            val errorMsg = when (errorCode) {
                ADVERTISE_FAILED_DATA_TOO_LARGE -> "Data too large"
                ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "Too many advertisers"
                ADVERTISE_FAILED_ALREADY_STARTED -> "Already started"
                ADVERTISE_FAILED_INTERNAL_ERROR -> "Internal error"
                ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "Feature unsupported"
                else -> "Unknown error: $errorCode"
            }
            Log.e(TAG, "BLE Advertising failed: $errorMsg")
            isAdvertising = false
            onLog?.invoke("BLE Advertising failed: $errorMsg")
            onAdvertisingStateChanged?.invoke(false)
        }
    }
    
    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice?, status: Int, newState: Int) {
            device?.let {
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        Log.i(TAG, "Device connected: ${it.address}")
                        connectedDevices[it.address] = it
                        onLog?.invoke("Client connected: ${it.address}")
                        onConnectionStateChanged?.invoke(true)
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        Log.i(TAG, "Device disconnected: ${it.address}")
                        connectedDevices.remove(it.address)
                        notificationEnabledDevices.remove(it.address)
                        onLog?.invoke("Client disconnected: ${it.address}")
                        if (connectedDevices.isEmpty()) {
                            onConnectionStateChanged?.invoke(false)
                        }
                    }
                }
            }
        }
        
        override fun onCharacteristicReadRequest(
            device: BluetoothDevice?,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic?
        ) {
            device?.let {
                when (characteristic?.uuid) {
                    CscProfile.CSC_MEASUREMENT_CHARACTERISTIC_UUID -> {
                        val data = CscProfile.generateCscMeasurement(currentRpm)
                        bluetoothGattServer?.sendResponse(it, requestId, BluetoothGatt.GATT_SUCCESS, offset, data)
                        onLog?.invoke("Read request: CSC Measurement")
                    }
                    CscProfile.CSC_FEATURE_CHARACTERISTIC_UUID -> {
                        val data = CscProfile.generateCscFeature()
                        bluetoothGattServer?.sendResponse(it, requestId, BluetoothGatt.GATT_SUCCESS, offset, data)
                        onLog?.invoke("Read request: CSC Feature")
                    }
                    else -> {
                        bluetoothGattServer?.sendResponse(it, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                    }
                }
            }
        }
        
        override fun onDescriptorWriteRequest(
            device: BluetoothDevice?,
            requestId: Int,
            descriptor: BluetoothGattDescriptor?,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?
        ) {
            device?.let {
                if (descriptor?.uuid == CscProfile.CLIENT_CHARACTERISTIC_CONFIG_UUID) {
                    val enabled = value?.let { v ->
                        v.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } ?: false
                    
                    notificationEnabledDevices[it.address] = enabled
                    
                    if (responseNeeded) {
                        bluetoothGattServer?.sendResponse(it, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
                    }
                    
                    val status = if (enabled) "enabled" else "disabled"
                    onLog?.invoke("Notifications $status for ${it.address}")
                    
                    // Start notification job if we have any enabled devices
                    if (enabled) {
                        if (notificationJob == null || notificationJob?.isActive == false) {
                            onLog?.invoke("Starting notification loop...")
                            startNotifications()
                        }
                    } else {
                        // Check if we should stop notifications
                        if (notificationEnabledDevices.isEmpty() || !notificationEnabledDevices.values.any { it }) {
                            onLog?.invoke("No devices subscribed, stopping notifications")
                            stopNotifications()
                        }
                    }
                } else {
                    if (responseNeeded) {
                        bluetoothGattServer?.sendResponse(it, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                    }
                }
            }
        }
    }
    
    /**
     * Start advertising the CSC service
     */
    fun startAdvertising(): Boolean {
        if (!checkBluetoothSupport()) {
            onLog?.invoke("Bluetooth not supported on this device")
            return false
        }
        
        if (isAdvertising) {
            onLog?.invoke("Already advertising")
            return true
        }
        
        // Reset CSC measurement state
        CscProfile.reset()
        
        bluetoothLeAdvertiser = bluetoothAdapter?.bluetoothLeAdvertiser
        if (bluetoothLeAdvertiser == null) {
            onLog?.invoke("BLE Advertising not supported")
            return false
        }
        
        setupGattServer()
        
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setConnectable(true)
            .setTimeout(0)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .build()
        
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .addServiceUuid(ParcelUuid(CscProfile.CSC_SERVICE_UUID))
            .build()
        
        try {
            bluetoothLeAdvertiser?.startAdvertising(settings, data, advertiseCallback)
            return true
        } catch (e: SecurityException) {
            onLog?.invoke("Permission denied: ${e.message}")
            return false
        }
    }
    
    /**
     * Stop advertising
     */
    fun stopAdvertising() {
        if (isAdvertising) {
            try {
                bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
                isAdvertising = false
                onLog?.invoke("BLE Advertising stopped")
                onAdvertisingStateChanged?.invoke(false)
            } catch (e: SecurityException) {
                onLog?.invoke("Permission denied when stopping: ${e.message}")
            }
        }
        
        stopNotifications()
        bluetoothGattServer?.close()
        bluetoothGattServer = null
        connectedDevices.clear()
        notificationEnabledDevices.clear()
        onConnectionStateChanged?.invoke(false)
    }
    
    /**
     * Disconnect all connected clients
     */
    fun disconnectAll() {
        try {
            val deviceCount = connectedDevices.size
            connectedDevices.values.forEach { device ->
                bluetoothGattServer?.cancelConnection(device)
                onLog?.invoke("Disconnecting ${device.address}")
            }
            
            if (deviceCount > 0) {
                onLog?.invoke("Disconnected $deviceCount device(s)")
                
                // Stop advertising temporarily to prevent immediate reconnection
                if (isAdvertising) {
                    onLog?.invoke("Stopping advertising to prevent auto-reconnect...")
                    try {
                        bluetoothLeAdvertiser?.stopAdvertising(advertiseCallback)
                    } catch (e: SecurityException) {
                        onLog?.invoke("Permission denied when stopping advertising: ${e.message}")
                    }
                    
                    // Restart advertising after 2 seconds
                    CoroutineScope(Dispatchers.Main).launch {
                        delay(2000)
                        if (!isAdvertising) {
                            onLog?.invoke("Restarting advertising...")
                            startAdvertising()
                        }
                    }
                }
            }
        } catch (e: SecurityException) {
            onLog?.invoke("Permission denied when disconnecting: ${e.message}")
        }
    }
    
    /**
     * Update the simulated RPM value
     */
    fun setRpm(rpm: Int) {
        currentRpm = rpm
        onLog?.invoke("RPM updated: $rpm")
    }
    
    /**
     * Check if device supports BLE peripheral mode
     */
    private fun checkBluetoothSupport(): Boolean {
        return bluetoothAdapter != null && 
               bluetoothAdapter.isMultipleAdvertisementSupported
    }
    
    /**
     * Setup the GATT server with CSC service
     */
    private fun setupGattServer() {
        try {
            bluetoothGattServer = bluetoothManager.openGattServer(context, gattServerCallback)
            
            // Create CSC Service
            val service = BluetoothGattService(
                CscProfile.CSC_SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY
            )
            
            // CSC Measurement Characteristic
            val measurementCharacteristic = BluetoothGattCharacteristic(
                CscProfile.CSC_MEASUREMENT_CHARACTERISTIC_UUID,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
            
            // Add Client Characteristic Configuration Descriptor for notifications
            val configDescriptor = BluetoothGattDescriptor(
                CscProfile.CLIENT_CHARACTERISTIC_CONFIG_UUID,
                BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE
            )
            measurementCharacteristic.addDescriptor(configDescriptor)
            
            // CSC Feature Characteristic
            val featureCharacteristic = BluetoothGattCharacteristic(
                CscProfile.CSC_FEATURE_CHARACTERISTIC_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
            
            service.addCharacteristic(measurementCharacteristic)
            service.addCharacteristic(featureCharacteristic)
            
            bluetoothGattServer?.addService(service)
            
            onLog?.invoke("GATT Server configured")
        } catch (e: SecurityException) {
            onLog?.invoke("Permission denied when setting up GATT: ${e.message}")
        }
    }
    
    /**
     * Start periodic notifications to connected devices
     */
    private fun startNotifications() {
        // Cancel existing job if any
        notificationJob?.cancel()
        
        notificationJob = CoroutineScope(Dispatchers.IO).launch {
            onLog?.invoke("Notification loop started")
            while (isActive) {
                delay(NOTIFICATION_INTERVAL_MS)
                sendNotifications()
            }
            onLog?.invoke("Notification loop stopped")
        }
    }
    
    /**
     * Stop periodic notifications
     */
    private fun stopNotifications() {
        notificationJob?.cancel()
        notificationJob = null
    }
    
    /**
     * Send CSC measurement notifications to all subscribed devices
     */
    private fun sendNotifications() {
        if (notificationEnabledDevices.isEmpty()) {
            onLog?.invoke("No enabled devices, stopping notification loop")
            stopNotifications()
            return
        }
        
        val data = CscProfile.generateCscMeasurement(currentRpm)
        val service = bluetoothGattServer?.getService(CscProfile.CSC_SERVICE_UUID)
        val characteristic = service?.getCharacteristic(CscProfile.CSC_MEASUREMENT_CHARACTERISTIC_UUID)
        
        if (characteristic == null) {
            onLog?.invoke("ERROR: Characteristic not found!")
            return
        }
        
        characteristic.value = data
        
        var sentCount = 0
        notificationEnabledDevices.keys.forEach { address ->
            connectedDevices[address]?.let { device ->
                try {
                    val success = bluetoothGattServer?.notifyCharacteristicChanged(device, characteristic, false)
                    if (success == true) {
                        sentCount++
                    } else {
                        onLog?.invoke("Failed to send notification to $address")
                    }
                } catch (e: SecurityException) {
                    onLog?.invoke("Permission denied when sending notification: ${e.message}")
                } catch (e: Exception) {
                    onLog?.invoke("Error sending notification: ${e.message}")
                }
            }
        }
        
        // Log frequently to verify it's running
        onLog?.invoke("Sent notification to $sentCount device(s), RPM: $currentRpm")
    }
    
    fun isAdvertising(): Boolean = isAdvertising
    
    fun hasConnectedDevices(): Boolean = connectedDevices.isNotEmpty()
}
