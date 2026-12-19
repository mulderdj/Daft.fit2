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
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.ArrayDeque
import java.util.UUID

enum class TrainerMode(val label: String) {
    ERG("ERG"),
    RESISTANCE("Resistance"),
    SLOPE("Slope"),
}

enum class BleSlot {
    TRAINER,
    AUX,
    HR,
}

data class ScannedSensor(
    val address: String,
    val name: String,
    val rssi: Int,
    val isTrainer: Boolean,
    val isHeartRate: Boolean,
    val isPowerMeter: Boolean,
    val isTreadmill: Boolean = false,
    val isRscFootpod: Boolean = false,
    val isCscSensor: Boolean = false,
)

data class BleTelemetry(
    val powerWatts: Int = 0,
    val heartRateBpm: Int = 0,
    val cadenceRpm: Int = 0,
    val speedMps: Double = 0.0,
    val inclinePct: Double = 0.0,
    val runCadenceSpm: Int = 0,
    val strideLengthM: Double = 0.0,
    val lastPacketMs: Long = 0L,
)

data class BleConnectionState(
    val bluetoothAvailable: Boolean = false,
    val isScanning: Boolean = false,
    val scannedDevices: List<ScannedSensor> = emptyList(),
    val trainerName: String? = null,
    val trainerConnected: Boolean = false,
    val treadmillConnected: Boolean = false,
    val ftmsControlGranted: Boolean = false,
    val trainerBatteryPct: Int? = null,
    val auxName: String? = null,
    val auxConnected: Boolean = false,
    val auxBatteryPct: Int? = null,
    val hrName: String? = null,
    val hrConnected: Boolean = false,
    val hrBatteryPct: Int? = null,
    val signalStale: Boolean = false,
    val reconnectAttempts: Int = 0,
    val statusMessage: String? = null,
    val telemetry: BleTelemetry = BleTelemetry(),
)

/**
 * Hardened 3-slot Android Bluetooth LE sensor manager supporting:
 * - Slot 1 (Trainer/Treadmill): FTMS Indoor Bike (0x2AD2) & FTMS Treadmill (0x2ACD) + Control Point (0x2AD9)
 * - Slot 2 (Auxiliary): Cycling Power Meter (0x1818), Running Speed & Cadence footpod (0x1814), or CSC (0x1816)
 * - Slot 3 (Heart Rate): HRM chest/optical strap (0x180D)
 * - Plus Battery Service (0x180F), sequential GATT descriptor queue, bounded exponential backoff reconnect,
 *   and stale-signal watchdog (>5 s without telemetry).
 */
class BleSensorManager(private val context: Context) {
    companion object {
        val SERVICE_FTMS: UUID = UUID.fromString("00001826-0000-1000-8000-00805f9b34fb")
        val SERVICE_CPS: UUID = UUID.fromString("00001818-0000-1000-8000-00805f9b34fb")
        val SERVICE_HRM: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        val SERVICE_RSC: UUID = UUID.fromString("00001814-0000-1000-8000-00805f9b34fb")
        val SERVICE_CSC: UUID = UUID.fromString("00001816-0000-1000-8000-00805f9b34fb")
        val SERVICE_BATTERY: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")

        val CHAR_INDOOR_BIKE_DATA: UUID = UUID.fromString("00002ad2-0000-1000-8000-00805f9b34fb")
        val CHAR_TREADMILL_DATA: UUID = UUID.fromString("00002acd-0000-1000-8000-00805f9b34fb")
        val CHAR_FTMS_CONTROL_POINT: UUID = UUID.fromString("00002ad9-0000-1000-8000-00805f9b34fb")
        val CHAR_CPS_MEASUREMENT: UUID = UUID.fromString("00002a63-0000-1000-8000-00805f9b34fb")
        val CHAR_HRM_MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        val CHAR_RSC_MEASUREMENT: UUID = UUID.fromString("00002a53-0000-1000-8000-00805f9b34fb")
        val CHAR_CSC_MEASUREMENT: UUID = UUID.fromString("00002a5b-0000-1000-8000-00805f9b34fb")
        val CHAR_BATTERY_LEVEL: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        private const val MAX_RECONNECT_ATTEMPTS = 3
        private const val STALE_TIMEOUT_MS = 5_000L
    }

    private sealed interface GattOp {
        data class EnableNotify(val char: BluetoothGattCharacteristic) : GattOp
        data class ReadChar(val char: BluetoothGattCharacteristic) : GattOp
        data class WriteChar(val char: BluetoothGattCharacteristic, val payload: ByteArray) : GattOp
    }

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(
        BleConnectionState(bluetoothAvailable = adapter?.isEnabled == true),
    )
    val state: StateFlow<BleConnectionState> = _state.asStateFlow()

    private val discoveredDevices = LinkedHashMap<String, BluetoothDevice>()
    private var trainerGatt: BluetoothGatt? = null
    private var auxGatt: BluetoothGatt? = null
    private var hrGatt: BluetoothGatt? = null
    private var ftmsControlPoint: BluetoothGattCharacteristic? = null

    private var userDisconnecting = false
    private val reconnectCounts = mutableMapOf<BleSlot, Int>()
    private val lastWheelRev = mutableMapOf<String, Pair<Long, Int>>()
    private val lastCrankRev = mutableMapOf<String, Pair<Int, Int>>()

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val name = device.name ?: result.scanRecord?.deviceName ?: "BLE Sensor (${address.takeLast(5)})"
            val uuids = result.scanRecord?.serviceUuids?.map { it.uuid }.orEmpty()
            val isFtms = SERVICE_FTMS in uuids
            val looksTreadmill = isFtms && (name.contains("tread", ignoreCase = true) || name.contains("run", ignoreCase = true))
            val isHr = SERVICE_HRM in uuids
            val isPower = SERVICE_CPS in uuids
            val isRsc = SERVICE_RSC in uuids
            val isCsc = SERVICE_CSC in uuids
            discoveredDevices[address] = device
            _state.update { cur ->
                val list = cur.scannedDevices.filterNot { it.address == address } +
                    ScannedSensor(
                        address = address,
                        name = name,
                        rssi = result.rssi,
                        isTrainer = isFtms,
                        isHeartRate = isHr,
                        isPowerMeter = isPower,
                        isTreadmill = looksTreadmill,
                        isRscFootpod = isRsc,
                        isCscSensor = isCsc,
                    )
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
            ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE_RSC)).build(),
            ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE_CSC)).build(),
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
                    statusMessage = "Scanning for FTMS trainers/treadmills, power, RSC/CSC & HR…",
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

    private fun resolveSlot(sensor: ScannedSensor): BleSlot = when {
        sensor.isTrainer || sensor.isTreadmill -> BleSlot.TRAINER
        sensor.isHeartRate && !sensor.isPowerMeter && !sensor.isRscFootpod && !sensor.isCscSensor -> BleSlot.HR
        sensor.isRscFootpod || sensor.isCscSensor -> BleSlot.AUX
        sensor.isPowerMeter && _state.value.trainerConnected -> BleSlot.AUX
        sensor.isPowerMeter -> BleSlot.TRAINER
        else -> BleSlot.AUX
    }

    @SuppressLint("MissingPermission")
    fun connect(sensor: ScannedSensor) {
        stopScan()
        val device = discoveredDevices[sensor.address] ?: return
        userDisconnecting = false
        val slot = resolveSlot(sensor)
        reconnectCounts[slot] = 0
        connectDeviceToSlot(device, sensor, slot)
    }

    @SuppressLint("MissingPermission")
    private fun connectDeviceToSlot(device: BluetoothDevice, sensor: ScannedSensor, slot: BleSlot) {
        val opQueue = ArrayDeque<GattOp>()
        var opInFlight = false

        fun drainQueue(gatt: BluetoothGatt) {
            if (opInFlight) return
            val next = opQueue.poll() ?: return
            opInFlight = true
            when (next) {
                is GattOp.EnableNotify -> {
                    gatt.setCharacteristicNotification(next.char, true)
                    val desc = next.char.getDescriptor(CCCD_UUID)
                    if (desc == null) {
                        opInFlight = false
                        drainQueue(gatt)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(desc)
                    }
                }
                is GattOp.ReadChar -> {
                    if (!gatt.readCharacteristic(next.char)) {
                        opInFlight = false
                        drainQueue(gatt)
                    }
                }
                is GattOp.WriteChar -> {
                    val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeCharacteristic(
                            next.char,
                            next.payload,
                            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
                        ) == BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        next.char.value = next.payload
                        @Suppress("DEPRECATION")
                        gatt.writeCharacteristic(next.char)
                    }
                    if (!ok) {
                        opInFlight = false
                        drainQueue(gatt)
                    }
                }
            }
        }

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    reconnectCounts[slot] = 0
                    gatt.discoverServices()
                    _state.update { cur ->
                        when (slot) {
                            BleSlot.TRAINER -> cur.copy(
                                trainerConnected = true,
                                trainerName = sensor.name,
                                treadmillConnected = sensor.isTreadmill,
                                signalStale = false,
                                reconnectAttempts = 0,
                                statusMessage = "Connected ${sensor.name}",
                            )
                            BleSlot.AUX -> cur.copy(
                                auxConnected = true,
                                auxName = sensor.name,
                                signalStale = false,
                                statusMessage = "Connected ${sensor.name} (Aux)",
                            )
                            BleSlot.HR -> cur.copy(
                                hrConnected = true,
                                hrName = sensor.name,
                                signalStale = false,
                                statusMessage = "Connected ${sensor.name} (HR)",
                            )
                        }
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    gatt.close()
                    when (slot) {
                        BleSlot.TRAINER -> {
                            trainerGatt = null
                            ftmsControlPoint = null
                            _state.update {
                                it.copy(
                                    trainerConnected = false,
                                    treadmillConnected = false,
                                    ftmsControlGranted = false,
                                    trainerName = null,
                                    trainerBatteryPct = null,
                                )
                            }
                        }
                        BleSlot.AUX -> {
                            auxGatt = null
                            _state.update { it.copy(auxConnected = false, auxName = null, auxBatteryPct = null) }
                        }
                        BleSlot.HR -> {
                            hrGatt = null
                            _state.update { it.copy(hrConnected = false, hrName = null, hrBatteryPct = null) }
                        }
                    }
                    if (!userDisconnecting) {
                        val attempt = (reconnectCounts[slot] ?: 0) + 1
                        if (attempt <= MAX_RECONNECT_ATTEMPTS) {
                            reconnectCounts[slot] = attempt
                            val delayMs = 1500L shl (attempt - 1) // 1.5s, 3s, 6s
                            _state.update {
                                it.copy(
                                    reconnectAttempts = attempt,
                                    statusMessage = "Reconnecting ${sensor.name} ($attempt/$MAX_RECONNECT_ATTEMPTS)…",
                                )
                            }
                            mainHandler.postDelayed({
                                if (!userDisconnecting) connectDeviceToSlot(device, sensor, slot)
                            }, delayMs)
                        } else {
                            _state.update { it.copy(statusMessage = "${sensor.name} disconnected") }
                        }
                    }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) return
                val ftms = gatt.getService(SERVICE_FTMS)
                val cps = gatt.getService(SERVICE_CPS)
                val hrm = gatt.getService(SERVICE_HRM)
                val rsc = gatt.getService(SERVICE_RSC)
                val csc = gatt.getService(SERVICE_CSC)
                val battery = gatt.getService(SERVICE_BATTERY)

                ftms?.getCharacteristic(CHAR_INDOOR_BIKE_DATA)?.let {
                    opQueue.add(GattOp.EnableNotify(it))
                }
                ftms?.getCharacteristic(CHAR_TREADMILL_DATA)?.let {
                    _state.update { s -> s.copy(treadmillConnected = true) }
                    opQueue.add(GattOp.EnableNotify(it))
                }
                ftms?.getCharacteristic(CHAR_FTMS_CONTROL_POINT)?.let { cp ->
                    ftmsControlPoint = cp
                    opQueue.add(GattOp.WriteChar(cp, byteArrayOf(0x00))) // Request Control
                }
                cps?.getCharacteristic(CHAR_CPS_MEASUREMENT)?.let {
                    opQueue.add(GattOp.EnableNotify(it))
                }
                hrm?.getCharacteristic(CHAR_HRM_MEASUREMENT)?.let {
                    opQueue.add(GattOp.EnableNotify(it))
                }
                rsc?.getCharacteristic(CHAR_RSC_MEASUREMENT)?.let {
                    opQueue.add(GattOp.EnableNotify(it))
                }
                csc?.getCharacteristic(CHAR_CSC_MEASUREMENT)?.let {
                    opQueue.add(GattOp.EnableNotify(it))
                }
                battery?.getCharacteristic(CHAR_BATTERY_LEVEL)?.let {
                    opQueue.add(GattOp.ReadChar(it))
                }
                drainQueue(gatt)
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                opInFlight = false
                drainQueue(gatt)
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) {
                if (characteristic.uuid == CHAR_FTMS_CONTROL_POINT && status == BluetoothGatt.GATT_SUCCESS) {
                    _state.update { it.copy(ftmsControlGranted = true) }
                }
                opInFlight = false
                drainQueue(gatt)
            }

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == CHAR_BATTERY_LEVEL) {
                    val pct = characteristic.value?.firstOrNull()?.toInt()?.and(0xFF)
                    updateBattery(slot, pct)
                }
                opInFlight = false
                drainQueue(gatt)
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int,
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == CHAR_BATTERY_LEVEL) {
                    val pct = value.firstOrNull()?.toInt()?.and(0xFF)
                    updateBattery(slot, pct)
                }
                opInFlight = false
                drainQueue(gatt)
            }

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                handlePacket(gatt.device.address, characteristic.uuid, characteristic.value ?: return)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                handlePacket(gatt.device.address, characteristic.uuid, value)
            }
        }

        val gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        when (slot) {
            BleSlot.TRAINER -> {
                trainerGatt?.close()
                trainerGatt = gatt
            }
            BleSlot.AUX -> {
                auxGatt?.close()
                auxGatt = gatt
            }
            BleSlot.HR -> {
                hrGatt?.close()
                hrGatt = gatt
            }
        }
    }

    private fun updateBattery(slot: BleSlot, pct: Int?) {
        if (pct == null || pct !in 0..100) return
        _state.update { cur ->
            when (slot) {
                BleSlot.TRAINER -> cur.copy(trainerBatteryPct = pct)
                BleSlot.AUX -> cur.copy(auxBatteryPct = pct)
                BleSlot.HR -> cur.copy(hrBatteryPct = pct)
            }
        }
    }

    fun checkStale(nowMs: Long = System.currentTimeMillis()) {
        val cur = _state.value
        val anyConnected = cur.trainerConnected || cur.auxConnected || cur.hrConnected
        val stale = anyConnected && cur.telemetry.lastPacketMs > 0L &&
            (nowMs - cur.telemetry.lastPacketMs > STALE_TIMEOUT_MS)
        if (cur.signalStale != stale) {
            _state.update { it.copy(signalStale = stale) }
        }
    }

    private fun handlePacket(address: String, uuid: UUID, bytes: ByteArray) {
        val now = System.currentTimeMillis()
        when (uuid) {
            CHAR_HRM_MEASUREMENT -> parseHeartRate(bytes)?.let { hr ->
                _state.update {
                    it.copy(
                        signalStale = false,
                        telemetry = it.telemetry.copy(heartRateBpm = hr, lastPacketMs = now),
                    )
                }
            }
            CHAR_CPS_MEASUREMENT -> parseCyclingPower(bytes)?.let { watts ->
                _state.update {
                    it.copy(
                        signalStale = false,
                        telemetry = it.telemetry.copy(powerWatts = watts, lastPacketMs = now),
                    )
                }
            }
            CHAR_INDOOR_BIKE_DATA -> parseIndoorBikeData(bytes, now)
            CHAR_TREADMILL_DATA -> parseTreadmillData(bytes, now)
            CHAR_RSC_MEASUREMENT -> parseRscData(bytes, now)
            CHAR_CSC_MEASUREMENT -> parseCscData(address, bytes, now)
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

    private fun parseIndoorBikeData(data: ByteArray, nowMs: Long) {
        if (data.size < 4) return
        val flags = (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8)
        var offset = 2
        var speedMps: Double? = null
        var cadence: Int? = null
        var power: Int? = null

        if ((flags and 0x01) == 0 && offset + 2 <= data.size) {
            val raw = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            speedMps = (raw * 0.01) / 3.6
            offset += 2
        }
        if ((flags and 0x02) != 0) offset += 2
        if ((flags and 0x04) != 0 && offset + 2 <= data.size) {
            val raw = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            cadence = raw / 2
            offset += 2
        }
        if ((flags and 0x08) != 0) offset += 2
        if ((flags and 0x10) != 0) offset += 3
        if ((flags and 0x20) != 0) offset += 2
        if ((flags and 0x40) != 0 && offset + 2 <= data.size) {
            val lo = data[offset].toInt() and 0xFF
            val hi = data[offset + 1].toInt()
            power = ((hi shl 8) or lo).coerceAtLeast(0)
        }
        _state.update { cur ->
            cur.copy(
                signalStale = false,
                telemetry = cur.telemetry.copy(
                    powerWatts = power ?: cur.telemetry.powerWatts,
                    cadenceRpm = cadence ?: cur.telemetry.cadenceRpm,
                    speedMps = speedMps ?: cur.telemetry.speedMps,
                    lastPacketMs = nowMs,
                ),
            )
        }
    }

    /**
     * FTMS Treadmill Data (0x2ACD):
     * Bit 0 == 0 => Instantaneous Speed (uint16, 0.01 km/h)
     * Bit 1 => Average Speed (2B)
     * Bit 2 => Total Distance (3B)
     * Bit 3 => Inclination (sint16, 0.1 %) + Ramp Angle Setting (sint16, 0.1 deg)
     */
    private fun parseTreadmillData(data: ByteArray, nowMs: Long) {
        if (data.size < 4) return
        val flags = (data[0].toInt() and 0xFF) or ((data[1].toInt() and 0xFF) shl 8)
        var offset = 2
        var speedMps: Double? = null
        var inclinePct: Double? = null

        if ((flags and 0x01) == 0 && offset + 2 <= data.size) {
            val raw = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            speedMps = (raw * 0.01) / 3.6
            offset += 2
        }
        if ((flags and 0x02) != 0) offset += 2
        if ((flags and 0x04) != 0) offset += 3
        if ((flags and 0x08) != 0 && offset + 4 <= data.size) {
            val lo = data[offset].toInt() and 0xFF
            val hi = data[offset + 1].toInt()
            val rawIncl = (hi shl 8) or lo
            if (rawIncl != 0x7FFF) {
                inclinePct = (rawIncl * 0.1).coerceIn(-10.0, 25.0)
            }
        }
        _state.update { cur ->
            cur.copy(
                signalStale = false,
                telemetry = cur.telemetry.copy(
                    speedMps = speedMps ?: cur.telemetry.speedMps,
                    inclinePct = inclinePct ?: cur.telemetry.inclinePct,
                    lastPacketMs = nowMs,
                ),
            )
        }
    }

    /**
     * Running Speed & Cadence (0x2A53):
     * Byte 0: flags (bit 0 = stride length present)
     * Bytes 1..2: Instantaneous Speed (uint16, 1/256 m/s)
     * Byte 3: Instantaneous Cadence (uint8, strides/min; convert to steps/min if <110)
     * Optional Bytes 4..5: Instantaneous Stride Length (uint16, 0.01 m)
     */
    private fun parseRscData(data: ByteArray, nowMs: Long) {
        if (data.size < 4) return
        val flags = data[0].toInt() and 0xFF
        val speedRaw = (data[1].toInt() and 0xFF) or ((data[2].toInt() and 0xFF) shl 8)
        val speedMps = speedRaw / 256.0
        val rawCad = data[3].toInt() and 0xFF
        val runCadenceSpm = if (rawCad in 45..115) rawCad * 2 else rawCad
        var strideM: Double? = null
        if ((flags and 0x01) != 0 && data.size >= 6) {
            val strideRaw = (data[4].toInt() and 0xFF) or ((data[5].toInt() and 0xFF) shl 8)
            strideM = (strideRaw * 0.01).coerceIn(0.4, 2.6)
        }
        _state.update { cur ->
            cur.copy(
                signalStale = false,
                telemetry = cur.telemetry.copy(
                    speedMps = if (speedMps > 0.1) speedMps else cur.telemetry.speedMps,
                    runCadenceSpm = if (runCadenceSpm > 0) runCadenceSpm else cur.telemetry.runCadenceSpm,
                    strideLengthM = strideM ?: cur.telemetry.strideLengthM,
                    lastPacketMs = nowMs,
                ),
            )
        }
    }

    /**
     * Cycling Speed & Cadence (0x2A5B): computes speed from wheel revs & cadence from crank revs.
     */
    private fun parseCscData(address: String, data: ByteArray, nowMs: Long) {
        if (data.isEmpty()) return
        val flags = data[0].toInt() and 0xFF
        var offset = 1
        var speedMps: Double? = null
        var cadence: Int? = null

        if ((flags and 0x01) != 0 && offset + 6 <= data.size) {
            val wheelRevs = (data[offset].toLong() and 0xFF) or
                ((data[offset + 1].toLong() and 0xFF) shl 8) or
                ((data[offset + 2].toLong() and 0xFF) shl 16) or
                ((data[offset + 3].toLong() and 0xFF) shl 24)
            val wheelTime = (data[offset + 4].toInt() and 0xFF) or ((data[offset + 5].toInt() and 0xFF) shl 8)
            offset += 6
            lastWheelRev[address]?.let { (prevRevs, prevTime) ->
                val dRevs = wheelRevs - prevRevs
                val dTime = (wheelTime - prevTime) and 0xFFFF
                if (dRevs in 1..200 && dTime > 0) {
                    val dtSec = dTime / 1024.0
                    speedMps = (dRevs * 2.105) / dtSec // standard 700x25c wheel circumference
                }
            }
            lastWheelRev[address] = wheelRevs to wheelTime
        }

        if ((flags and 0x02) != 0 && offset + 4 <= data.size) {
            val crankRevs = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            val crankTime = (data[offset + 2].toInt() and 0xFF) or ((data[offset + 3].toInt() and 0xFF) shl 8)
            lastCrankRev[address]?.let { (prevRevs, prevTime) ->
                val dRevs = (crankRevs - prevRevs) and 0xFFFF
                val dTime = (crankTime - prevTime) and 0xFFFF
                if (dRevs in 1..20 && dTime > 0) {
                    val dtSec = dTime / 1024.0
                    cadence = ((dRevs / dtSec) * 60.0).toInt().coerceIn(20, 180)
                }
            }
            lastCrankRev[address] = crankRevs to crankTime
        }

        _state.update { cur ->
            cur.copy(
                signalStale = false,
                telemetry = cur.telemetry.copy(
                    speedMps = speedMps ?: cur.telemetry.speedMps,
                    cadenceRpm = cadence ?: cur.telemetry.cadenceRpm,
                    lastPacketMs = nowMs,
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
                byteArrayOf(
                    0x11,
                    0x00, 0x00,
                    (gradeRaw and 0xFF).toByte(),
                    ((gradeRaw shr 8) and 0xFF).toByte(),
                    40,
                    51,
                )
            }
        }
        writeFtmsCommand(payload)
    }

    /**
     * FTMS Treadmill Control Point commands:
     * 0x02 = Set Target Speed (uint16, 0.01 km/h)
     * 0x03 = Set Target Inclination (sint16, 0.1 %)
     */
    @SuppressLint("MissingPermission")
    fun setTreadmillTarget(speedKmh: Double, inclinePct: Double) {
        val speedRaw = (speedKmh.coerceIn(1.0, 24.0) * 100.0).toInt()
        writeFtmsCommand(byteArrayOf(0x02, (speedRaw and 0xFF).toByte(), ((speedRaw shr 8) and 0xFF).toByte()))
        val inclRaw = (inclinePct.coerceIn(-5.0, 20.0) * 10.0).toInt()
        mainHandler.postDelayed({
            writeFtmsCommand(byteArrayOf(0x03, (inclRaw and 0xFF).toByte(), ((inclRaw shr 8) and 0xFF).toByte()))
        }, 180L)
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
        userDisconnecting = true
        mainHandler.removeCallbacksAndMessages(null)
        stopScan()
        trainerGatt?.disconnect()
        trainerGatt?.close()
        trainerGatt = null
        ftmsControlPoint = null
        auxGatt?.disconnect()
        auxGatt?.close()
        auxGatt = null
        hrGatt?.disconnect()
        hrGatt?.close()
        hrGatt = null
        reconnectCounts.clear()
        _state.update {
            it.copy(
                trainerConnected = false,
                treadmillConnected = false,
                ftmsControlGranted = false,
                trainerName = null,
                trainerBatteryPct = null,
                auxConnected = false,
                auxName = null,
                auxBatteryPct = null,
                hrConnected = false,
                hrName = null,
                hrBatteryPct = null,
                signalStale = false,
                reconnectAttempts = 0,
                telemetry = BleTelemetry(),
            )
        }
    }
}
