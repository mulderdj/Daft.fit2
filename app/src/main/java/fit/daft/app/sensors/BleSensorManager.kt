package fit.daft.app.sensors

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

enum class TrainerMode(val label: String) {
    ERG("ERG"),
    RESISTANCE("Resistance"),
    SLOPE("Slope"),
}

data class ScannedSensor(
    val address: String,
    val name: String,
    val rssi: Int,
    val isTrainer: Boolean,
    val isHeartRate: Boolean,
    val isPowerMeter: Boolean,
)

data class BleTelemetry(
    val powerWatts: Int = 0,
    val heartRateBpm: Int = 0,
    val cadenceRpm: Int = 0,
    val speedMps: Double = 0.0,
)

data class BleConnectionState(
    val bluetoothAvailable: Boolean = false,
    val isScanning: Boolean = false,
    val scannedDevices: List<ScannedSensor> = emptyList(),
    val trainerName: String? = null,
    val trainerConnected: Boolean = false,
    val hrName: String? = null,
    val hrConnected: Boolean = false,
    val statusMessage: String? = null,
    val telemetry: BleTelemetry = BleTelemetry(),
)

/**
 * Real Android Bluetooth LE manager supporting FTMS smart trainers (0x1826),
 * Cycling Power meters (0x1818), and Heart Rate straps (0x180D).
 */
class BleSensorManager(private val context: Context) {
    companion object {
        val SERVICE_FTMS: UUID = UUID.fromString("00001826-0000-1000-8000-00805f9b34fb")
        val SERVICE_CPS: UUID = UUID.fromString("00001818-0000-1000-8000-00805f9b34fb")
        val SERVICE_HRM: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")

        val CHAR_INDOOR_BIKE_DATA: UUID = UUID.fromString("00002ad2-0000-1000-8000-00805f9b34fb")
        val CHAR_FTMS_CONTROL_POINT: UUID = UUID.fromString("00002ad9-0000-1000-8000-00805f9b34fb")
        val CHAR_CPS_MEASUREMENT: UUID = UUID.fromString("00002a63-0000-1000-8000-00805f9b34fb")
        val CHAR_HRM_MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _state = MutableStateFlow(
        BleConnectionState(bluetoothAvailable = adapter?.isEnabled == true),
    )
    val state: StateFlow<BleConnectionState> = _state.asStateFlow()

    private val discoveredDevices = LinkedHashMap<String, BluetoothDevice>()
    private var trainerGatt: BluetoothGatt? = null
    private var ftmsControlPoint: BluetoothGattCharacteristic? = null
    private var hrGatt: BluetoothGatt? = null

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val name = device.name ?: result.scanRecord?.deviceName ?: "BLE Sensor (${address.takeLast(5)})"
            val uuids = result.scanRecord?.serviceUuids?.map { it.uuid }.orEmpty()
            val isTrainer = SERVICE_FTMS in uuids
            val isHr = SERVICE_HRM in uuids
            val isPower = SERVICE_CPS in uuids
            discoveredDevices[address] = device
            _state.update { cur ->
                val list = cur.scannedDevices.filterNot { it.address == address } +
                    ScannedSensor(address, name, result.rssi, isTrainer, isHr, isPower)
                cur.copy(scannedDevices = list.sortedByDescending { it.rssi })
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _state.update { it.copy(isScanning = false, statusMessage = "BLE scan failed (code $errorCode)") }
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _state.update {
                it.copy(
                    bluetoothAvailable = false,
                    isScanning = false,
                    statusMessage = "Bluetooth is unavailable or off — use Simulator mode or enable Bluetooth",
                )
            }
            return
        }
        val scanner = btAdapter.bluetoothLeScanner
        if (scanner == null) {
            _state.update { it.copy(isScanning = false, statusMessage = "BLE scanner unavailable on this device") }
            return
        }
        discoveredDevices.clear()
        val filters = listOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE_FTMS)).build(),
            ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE_CPS)).build(),
            ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE_HRM)).build(),
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        runCatching {
            scanner.startScan(filters, settings, scanCallback)
            _state.update {
                it.copy(
                    bluetoothAvailable = true,
                    isScanning = true,
                    scannedDevices = emptyList(),
                    statusMessage = "Scanning for FTMS trainers, power meters & HR straps…",
                )
            }
        }.onFailure { err ->
            _state.update { it.copy(isScanning = false, statusMessage = err.message ?: "Scan error") }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        _state.update { it.copy(isScanning = false) }
    }

    @SuppressLint("MissingPermission")
    fun connect(sensor: ScannedSensor) {
        stopScan()
        val device = discoveredDevices[sensor.address] ?: return
        val isHrOnly = sensor.isHeartRate && !sensor.isTrainer && !sensor.isPowerMeter

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices()
                    _state.update { cur ->
                        if (isHrOnly) cur.copy(hrConnected = true, hrName = sensor.name, statusMessage = "Connected ${sensor.name}")
                        else cur.copy(trainerConnected = true, trainerName = sensor.name, statusMessage = "Connected ${sensor.name}")
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    gatt.close()
                    if (isHrOnly) {
                        hrGatt = null
                        _state.update { it.copy(hrConnected = false, hrName = null) }
                    } else {
                        trainerGatt = null
                        ftmsControlPoint = null
                        _state.update { it.copy(trainerConnected = false, trainerName = null) }
                    }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) return
                val ftms = gatt.getService(SERVICE_FTMS)
                val cps = gatt.getService(SERVICE_CPS)
                val hrm = gatt.getService(SERVICE_HRM)
                ftms?.getCharacteristic(CHAR_FTMS_CONTROL_POINT)?.let { cp ->
                    ftmsControlPoint = cp
                    writeFtmsCommand(byteArrayOf(0x00)) // Request Control
                }
                ftms?.getCharacteristic(CHAR_INDOOR_BIKE_DATA)?.let { enableNotify(gatt, it) }
                cps?.getCharacteristic(CHAR_CPS_MEASUREMENT)?.let { enableNotify(gatt, it) }
                hrm?.getCharacteristic(CHAR_HRM_MEASUREMENT)?.let { enableNotify(gatt, it) }
            }

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                handlePacket(characteristic.uuid, characteristic.value ?: return)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                handlePacket(characteristic.uuid, value)
            }
        }

        val gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        if (isHrOnly) {
            hrGatt?.close()
            hrGatt = gatt
        } else {
            trainerGatt?.close()
            trainerGatt = gatt
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableNotify(gatt: BluetoothGatt, char: BluetoothGattCharacteristic) {
        gatt.setCharacteristicNotification(char, true)
        val desc = char.getDescriptor(CCCD_UUID) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        } else {
            @Suppress("DEPRECATION")
            desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(desc)
        }
    }

    private fun handlePacket(uuid: UUID, bytes: ByteArray) {
        when (uuid) {
            CHAR_HRM_MEASUREMENT -> parseHeartRate(bytes)?.let { hr ->
                _state.update { it.copy(telemetry = it.telemetry.copy(heartRateBpm = hr)) }
            }
            CHAR_CPS_MEASUREMENT -> parseCyclingPower(bytes)?.let { watts ->
                _state.update { it.copy(telemetry = it.telemetry.copy(powerWatts = watts)) }
            }
            CHAR_INDOOR_BIKE_DATA -> parseIndoorBikeData(bytes)
        }
    }

    private fun parseHeartRate(data: ByteArray): Int? {
        if (data.size < 2) return null
        val flags = data[0].toInt() and 0xFF
        val is16Bit = (flags and 0x01) != 0
        return if (is16Bit && data.size >= 3) {
            (data[1].toInt() and 0xFF) or ((data[2].toInt() and 0xFF) shl 8)
        } else {
            data[1].toInt() and 0xFF
        }
    }

    private fun parseCyclingPower(data: ByteArray): Int? {
        if (data.size < 4) return null
        val lo = data[2].toInt() and 0xFF
        val hi = data[3].toInt()
        return ((hi shl 8) or lo).coerceAtLeast(0)
    }

    private fun parseIndoorBikeData(data: ByteArray) {
        if (data.size < 4) return
        val flags = (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8)
        var offset = 2
        var speedMps: Double? = null
        var cadence: Int? = null
        var power: Int? = null

        // Bit 0 == 0 means Instantaneous Speed is present (uint16, 0.01 km/h)
        if ((flags and 0x01) == 0 && offset + 2 <= data.size) {
            val raw = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            speedMps = (raw * 0.01) / 3.6
            offset += 2
        }
        if ((flags and 0x02) != 0) offset += 2 // Avg speed
        if ((flags and 0x04) != 0 && offset + 2 <= data.size) { // Instantaneous Cadence (0.5 rpm)
            val raw = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            cadence = raw / 2
            offset += 2
        }
        if ((flags and 0x08) != 0) offset += 2 // Avg cadence
        if ((flags and 0x10) != 0) offset += 3 // Total distance
        if ((flags and 0x20) != 0) offset += 2 // Resistance level
        if ((flags and 0x40) != 0 && offset + 2 <= data.size) { // Instantaneous Power (sint16)
            val lo = data[offset].toInt() and 0xFF
            val hi = data[offset + 1].toInt()
            power = ((hi shl 8) or lo).coerceAtLeast(0)
        }
        _state.update { cur ->
            cur.copy(
                telemetry = cur.telemetry.copy(
                    powerWatts = power ?: cur.telemetry.powerWatts,
                    cadenceRpm = cadence ?: cur.telemetry.cadenceRpm,
                    speedMps = speedMps ?: cur.telemetry.speedMps,
                ),
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun setTrainerTarget(mode: TrainerMode, watts: Int, resistancePct: Int, slopePct: Double) {
        val payload = when (mode) {
            TrainerMode.ERG -> {
                val w = watts.coerceIn(0, 2000)
                byteArrayOf(0x05, (w and 0xFF).toByte(), ((w shr 8) and 0xFF).toByte())
            }
            TrainerMode.RESISTANCE -> {
                val r = resistancePct.coerceIn(0, 100)
                byteArrayOf(0x04, r.toByte())
            }
            TrainerMode.SLOPE -> {
                val gradeRaw = (slopePct.coerceIn(-15.0, 20.0) * 100).toInt()
                // FTMS Indoor Bike Simulation (0x11): wind(2), grade(2), crr(1), cw(1)
                byteArrayOf(
                    0x11,
                    0x00, 0x00,
                    (gradeRaw and 0xFF).toByte(),
                    ((gradeRaw shr 8) and 0xFF).toByte(),
                    40, // Crr 0.0040
                    51, // Cw 0.51
                )
            }
        }
        writeFtmsCommand(payload)
    }

    @SuppressLint("MissingPermission")
    private fun writeFtmsCommand(payload: ByteArray) {
        val gatt = trainerGatt ?: return
        val cp = ftmsControlPoint ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(cp, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            cp.value = payload
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(cp)
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnectAll() {
        stopScan()
        trainerGatt?.disconnect()
        trainerGatt?.close()
        trainerGatt = null
        ftmsControlPoint = null
        hrGatt?.disconnect()
        hrGatt?.close()
        hrGatt = null
        _state.update {
            it.copy(
                trainerConnected = false,
                trainerName = null,
                hrConnected = false,
                hrName = null,
                telemetry = BleTelemetry(),
            )
        }
    }
}
