# Mock Cadence Sensor - Version 1.1 Update

## Changes Made

### 1. Fixed RPM Calculation Issues ✅

**Problem:** The RPM readings on the receiving device (Garmin Trax) were showing incorrect values - anywhere from 0.5x to 2.5x the actual set RPM, with occasional spikes to hundreds of thousands.

**Root Cause:** The original implementation was calculating cumulative crank revolutions incorrectly:
- Used absolute system time instead of delta between measurements
- Didn't properly track state between notifications
- The time resolution calculation was wrong

**Solution:** Completely rewrote the CSC measurement generation in `CscProfile.kt`:
- Added stateful tracking of cumulative revolutions and event time
- Calculate revolution deltas based on elapsed time and current RPM
- Properly implement the CSC protocol's cumulative nature
- Reset state when advertising starts to avoid accumulated errors
- Use proper 1/1024 second resolution for event timing

**Technical Details:**
```kotlin
// Old approach (incorrect):
val totalRevolutions = (secondsElapsed * rpm / 60).toInt()

// New approach (correct):
val revolutionsSinceLastUpdate = (rpm * elapsedSeconds / 60.0).toInt()
cumulativeRevolutions = (cumulativeRevolutions + revolutionsSinceLastUpdate) and 0xFFFF
```

The receiving device calculates RPM by looking at the **delta** in cumulative revolutions and event time between consecutive notifications. Our fix now properly provides incremental data.

### 2. Added Disconnect Button ✅

**Added Features:**
- New "Disconnect All" button in the UI
- Button is disabled when no clients connected
- Button is enabled (blue) when clients are connected
- Clicking disconnects all connected BLE clients
- Logs the disconnection action

**Implementation:**
- Added `disconnectAll()` method to `BleCadenceSensor`
- Added `disconnectClients()` method to ViewModel
- Added button to UI layout
- Wired button to ViewModel in MainActivity
- Button state updates automatically based on connection status

## Testing Instructions

1. **Install the updated APK** on your Android device
2. **Test RPM Accuracy:**
   - Set mock app to 60 RPM
   - Connect from Garmin Trax
   - Verify receiving device shows ~60 RPM (should be very close now)
   - Try different RPM values (30, 90, 120)
   - Verify readings are accurate across the range

3. **Test Disconnect Button:**
   - Connect from Garmin Trax
   - Verify "Disconnect All" button becomes enabled (blue)
   - Click the button
   - Verify connection drops on both devices
   - Check activity log shows disconnection message

## Expected Behavior

- **RPM should now match** within ±1-2 RPM between mock app and receiver
- **No more wild spikes** when changing RPM values
- **Stable readings** at all RPM levels (0-150)
- **Clean disconnects** when button is pressed

## Files Changed

1. `app/src/main/java/com/networkwire/mockcadence/ble/CscProfile.kt`
   - Complete rewrite of measurement calculation
   - Added state tracking
   - Added reset() method

2. `app/src/main/java/com/networkwire/mockcadence/ble/BleCadenceSensor.kt`
   - Call CscProfile.reset() when starting advertising
   - Added disconnectAll() method

3. `app/src/main/java/com/networkwire/mockcadence/viewmodel/CadenceSensorViewModel.kt`
   - Added disconnectClients() method

4. `app/src/main/res/layout/activity_main.xml`
   - Added Disconnect All button

5. `app/src/main/java/com/networkwire/mockcadence/MainActivity.kt`
   - Wire up disconnect button
   - Enable/disable button based on connection state

## Build Info

- **APK Size:** 5.6 MB
- **Build Date:** Jan 29, 2026
- **MD5:** 02bd2a9f66b4a2ab4447a8b9a46fa371
- **Min SDK:** 26 (Android 8.0)
- **Target SDK:** 34

## Notes

- The deprecation warnings in the build are for old Bluetooth APIs but don't affect functionality
- The app uses standard CSC protocol - should work with any compliant fitness device
- State is automatically reset when starting advertising to ensure clean measurements
