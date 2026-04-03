package com.networkwire.mockcadence.ble

import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Cycling Speed and Cadence (CSC) Service Profile
 * Based on Bluetooth SIG specification
 * 
 * IMPLEMENTATION: Time-between-edges approach to avoid aliasing at low RPM
 */
object CscProfile {
    private const val TAG = "CscProfile_DEBUG"
    
    // Standard Bluetooth SIG UUIDs
    val CSC_SERVICE_UUID: UUID = UUID.fromString("00001816-0000-1000-8000-00805f9b34fb")
    val CSC_MEASUREMENT_CHARACTERISTIC_UUID: UUID = UUID.fromString("00002a5b-0000-1000-8000-00805f9b34fb")
    val CSC_FEATURE_CHARACTERISTIC_UUID: UUID = UUID.fromString("00002a5c-0000-1000-8000-00805f9b34fb")
    val CLIENT_CHARACTERISTIC_CONFIG_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    
    // CSC Flags
    const val FLAG_WHEEL_REVOLUTION_DATA_PRESENT = 0x01
    const val FLAG_CRANK_REVOLUTION_DATA_PRESENT = 0x02
    
    // CSC Feature flags - indicates what this sensor supports
    const val FEATURE_WHEEL_REVOLUTION_DATA_SUPPORTED = 0x01
    const val FEATURE_CRANK_REVOLUTION_DATA_SUPPORTED = 0x02
    const val FEATURE_MULTIPLE_SENSOR_LOCATIONS_SUPPORTED = 0x04
    
    // Track state between measurements
    private var cumulativeRevolutions: Int = 0
    private var lastCrankEventTime1024: Int = 0  // Time of last crank event in 1/1024 sec
    private var startTimeMs: Long = 0
    private var nextEventDueTimeMs: Long = 0  // When the next crank revolution is due
    private var currentRpm: Int = 0
    
    /**
     * Reset the measurement state (call when starting advertising)
     */
    fun reset() {
        // #region agent log
        Log.d(TAG, "[H1][reset:entry] prevRevs=$cumulativeRevolutions, prevEventTime=$lastCrankEventTime1024")
        // #endregion
        
        cumulativeRevolutions = 0
        lastCrankEventTime1024 = 0
        startTimeMs = System.currentTimeMillis()
        nextEventDueTimeMs = startTimeMs
        currentRpm = 0
        
        // #region agent log
        Log.d(TAG, "[H1][reset:exit] startTimeMs=$startTimeMs, nextEventDueTimeMs=$nextEventDueTimeMs")
        // #endregion
    }
    
    /**
     * Update the current RPM
     */
    fun setRpm(rpm: Int) {
        // #region agent log
        if (rpm != currentRpm) {
            Log.d(TAG, "[H4][setRpm] oldRpm=$currentRpm, newRpm=$rpm, currentRevs=$cumulativeRevolutions, nextEventDue=$nextEventDueTimeMs")
        }
        // #endregion
        currentRpm = rpm
    }
    
    /**
     * Generates CSC Measurement characteristic data
     * Uses time-between-edges approach to eliminate aliasing at low RPM
     * @param rpm Current RPM (cadence)
     * @return ByteArray containing the CSC measurement packet
     */
    fun generateCscMeasurement(rpm: Int): ByteArray {
        setRpm(rpm)
        
        val currentTimeMs = System.currentTimeMillis()
        
        // #region agent log
        Log.d(TAG, "[H2][genCsc:entry] rpm=$rpm, currentTime=$currentTimeMs, nextEventDue=$nextEventDueTimeMs, revsBefore=$cumulativeRevolutions")
        // #endregion
        
        // Calculate how long each revolution should take in milliseconds
        val msPerRevolution = if (rpm > 0) {
            (60.0 * 1000.0) / rpm
        } else {
            Double.MAX_VALUE  // No revolutions if RPM is 0
        }
        
        var eventsProcessed = 0
        
        // Process any crank events that should have occurred
        while (rpm > 0 && currentTimeMs >= nextEventDueTimeMs) {
            // A crank revolution just completed!
            cumulativeRevolutions = (cumulativeRevolutions + 1) and 0xFFFF
            
            // Calculate event time in 1/1024 second resolution
            val elapsedSinceStart = (nextEventDueTimeMs - startTimeMs) / 1000.0
            lastCrankEventTime1024 = (elapsedSinceStart * 1024.0).toInt() and 0xFFFF
            
            // #region agent log
            Log.d(TAG, "[H2][genCsc:event] revolution=$cumulativeRevolutions, eventTimeMs=$nextEventDueTimeMs, eventTime1024=$lastCrankEventTime1024, elapsedSec=$elapsedSinceStart")
            // #endregion
            
            // Schedule next event
            nextEventDueTimeMs += msPerRevolution.toLong()
            eventsProcessed++
            
            // Safety: prevent infinite loop
            if (eventsProcessed > 100) {
                // #region agent log
                Log.e(TAG, "[H5][genCsc:overflow] eventsProcessed=$eventsProcessed, rpm=$rpm, msPerRev=$msPerRevolution")
                // #endregion
                nextEventDueTimeMs = currentTimeMs
                break
            }
        }
        
        // If RPM changed to 0 or we're just starting, reset next event time
        if (rpm == 0) {
            nextEventDueTimeMs = currentTimeMs
        } else if (nextEventDueTimeMs < currentTimeMs - msPerRevolution.toLong()) {
            // If we're way behind (RPM just increased), catch up
            nextEventDueTimeMs = currentTimeMs
            // #region agent log
            Log.d(TAG, "[H4][genCsc:catchup] rpm=$rpm, resetTo=$currentTimeMs")
            // #endregion
        }
        
        // Build the measurement packet
        val buffer = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
        
        // Flags byte - only crank revolution data present
        buffer.put(FLAG_CRANK_REVOLUTION_DATA_PRESENT.toByte())
        
        // Cumulative Crank Revolutions (uint16)
        buffer.putShort(cumulativeRevolutions.toShort())
        
        // Last Crank Event Time (uint16) - in 1/1024 second resolution
        buffer.putShort(lastCrankEventTime1024.toShort())
        
        // #region agent log
        Log.d(TAG, "[H3][genCsc:exit] rpm=$rpm, totalRevs=$cumulativeRevolutions, eventTime1024=$lastCrankEventTime1024, eventsProcessed=$eventsProcessed, nextEventIn=${nextEventDueTimeMs - currentTimeMs}ms")
        // #endregion
        
        return buffer.array()
    }
    
    /**
     * Generates CSC Feature characteristic data
     * Indicates this sensor supports crank revolution data
     */
    fun generateCscFeature(): ByteArray {
        // We only support crank revolution data (cadence)
        return byteArrayOf(FEATURE_CRANK_REVOLUTION_DATA_SUPPORTED.toByte(), 0x00)
    }
}
