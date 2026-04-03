# Mock Cadence Sensor - Android BLE Simulator

A modern Android app that simulates a Bluetooth Low Energy (BLE) Cycling Speed and Cadence (CSC) sensor for testing fitness applications.

## Features

- **Material Slider**: Horizontal slider to adjust simulated cadence from 0-150 RPM
- **Real-time Display**: Large center display shows current RPM value
- **BLE Peripheral Mode**: Acts as a standard CSC sensor using Bluetooth SIG protocol
- **Activity Log**: Scrolling log shows connection events and BLE interactions
- **Auto-start**: Automatically begins BLE advertising on launch (with permissions)

## Technical Details

### BLE Implementation

- **Service UUID**: `0x1816` (Cycling Speed and Cadence)
- **Characteristic UUID**: `0x2A5B` (CSC Measurement)
- **Protocol**: Standard Bluetooth SIG CSC Profile
- **Notification Rate**: 1 Hz (updates every second)

### Architecture

- **MVVM Pattern**: Clean separation of concerns
- **ViewBinding**: Type-safe view access
- **LiveData**: Reactive UI updates
- **Coroutines**: Async BLE operations

### Project Structure

```
app/src/main/java/com/networkwire/mockcadence/
├── MainActivity.kt                      # Main UI controller
├── ble/
│   ├── BleCadenceSensor.kt             # BLE GATT server implementation
│   └── CscProfile.kt                    # CSC protocol data formatting
└── viewmodel/
    └── CadenceSensorViewModel.kt       # UI state management
```

## Setup Instructions

### 1. Sync Gradle

After opening the project in Android Studio:
1. Click **File → Sync Project with Gradle Files**
2. Wait for dependencies to download

### 2. Requirements

- Android device with Android 8.0+ (API 26+)
- Bluetooth LE hardware support
- BLE Peripheral mode support (most modern Android devices)

### 3. Permissions

The app will request these permissions on first launch:
- `BLUETOOTH_ADVERTISE` - To advertise as a BLE peripheral
- `BLUETOOTH_CONNECT` - To handle client connections

### 4. Run

1. Connect your Android device via USB (BLE peripheral mode requires physical hardware)
2. Enable USB debugging on your device
3. Click **Run** in Android Studio
4. Grant Bluetooth permissions when prompted

## Usage

1. **Launch App**: BLE advertising starts automatically
2. **Adjust RPM**: Use the circular slider to set desired cadence (0-150 RPM)
3. **Monitor Log**: Watch the activity log for connection events
4. **Connect Client**: From your test device/app, scan for BLE devices named "Mock Cadence"
5. **Read Data**: Your fitness app will receive standard CSC measurement data

## Testing with Other Devices

### iOS/Android Fitness Apps
- Any app supporting standard BLE CSC sensors should work
- Examples: Zwift, TrainerRoad, Wahoo Fitness, etc.

### Testing Tools
- **nRF Connect** (Nordic Semiconductor) - View raw BLE data
- **LightBlue** (iOS) - BLE scanner and inspector

## Status Indicators

- **Red "Not Advertising"**: BLE not started (check permissions)
- **Green "Advertising"**: Ready for connections
- **Blue "Connected"**: Client device connected and receiving data

## Troubleshooting

### Advertising Fails
- Check Bluetooth permissions are granted
- Ensure Bluetooth is enabled on the device
- Verify device supports BLE peripheral mode

### Client Can't Find Sensor
- Ensure advertising is active (green status)
- Try toggling Bluetooth on client device
- Check client app supports standard CSC sensors

### No Data Received
- Verify client has subscribed to notifications
- Check activity log for connection events
- Try adjusting RPM slider to trigger updates

## Development

### Dependencies

- Kotlin 1.9.22
- AndroidX Core KTX
- AndroidX Lifecycle (ViewModel, LiveData)
- Kotlin Coroutines
- CircularSeekBar library (Hannesa2)
- Material Design 3

### Minimum SDK

- **minSdk**: 26 (Android 8.0)
- **targetSdk**: 34

## Notes

- BLE Peripheral mode requires a physical Android device (emulators not supported)
- The simulated data uses cumulative crank revolutions with proper timing
- Notifications are sent every 1 second when a client is subscribed
- Maximum 50 log entries retained to prevent memory issues

## License

This is a testing/development tool. Modify as needed for your use case.
