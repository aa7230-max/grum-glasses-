package com.fersaiyan.cyanbridge.grum

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.util.Log
import com.fersaiyan.cyanbridge.devices.DeviceClassifier
import com.fersaiyan.cyanbridge.devices.DeviceProfileStore
import com.fersaiyan.cyanbridge.shared.devices.BleDeviceClassifier
import com.fersaiyan.cyanbridge.shared.devices.DeviceClass
import com.fersaiyan.cyanbridge.shared.devices.DeviceProfile
import com.fersaiyan.cyanbridge.ui.AutoPairManager
import com.oudmon.ble.base.bluetooth.BleOperateManager
import com.oudmon.ble.base.scan.BleScannerHelper
import com.oudmon.ble.base.scan.ScanRecord
import com.oudmon.ble.base.scan.ScanWrapperCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 구름 안경's own scan: find the owner's HeyCyan-protocol glasses (M08T, SKY AG-A1 …), connect to it, and say what happened.
 *
 * The owner asked for this on the home screen (2026-12-13: "내 안경 연결 되어있는지 정확히 스캔하고", before that
 * "구름글레스가 기기인식을 제대로못해"). It uses the same HeyCyan SDK scanner and the same connect path the device
 * picker uses, so a successful connect here is the same GATT link the rest of the app runs on — and nothing reports
 * "연결됨" unless [BleOperateManager.isConnected] says so.
 *
 * Order of attempts:
 * 1. A bonded unit whose name is HeyCyan-protocol glasses (the glasses pair as an audio device, so Android usually
 *    has the bond): connect straight away, no scan.
 * 2. Otherwise scan for up to [SCAN_MS]; the first HeyCyan-family advert wins, then connect to its address.
 * 3. Wait up to [CONNECT_WAIT_MS] for the SDK's link; a timeout leaves a plain reason in [Progress.note].
 */
object GrumQuickScan {
    private const val TAG = "GrumQuickScan"
    private const val SCAN_MS = 15_000L
    private const val CONNECT_WAIT_MS = 22_000L

    /** What the home screen shows: scanning / connecting / found / why it failed. */
    data class Progress(
        val scanning: Boolean = false,
        val connecting: Boolean = false,
        val deviceName: String? = null,
        val note: String? = null,
    )

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    @Volatile private var candidateMac: String? = null
    @Volatile private var candidateName: String? = null
    @Volatile private var candidateRssi: Int = Int.MIN_VALUE

    /** True while a scan or a connect this object started is running. */
    val running: Boolean get() = job?.isActive == true

    /**
     * Scans for and connects to the owner's glasses. The caller has already checked the Bluetooth permissions
     * ([com.fersaiyan.cyanbridge.ui.ensureBluetoothRuntimePermission]).
     */
    fun start(context: Context) {
        val app = context.applicationContext
        if (isLinked()) {
            _progress.value = Progress(note = null)
            return
        }
        job?.cancel()
        candidateMac = null
        candidateName = null
        candidateRssi = Int.MIN_VALUE
        // A manual connect is the user saying "connect": let the background reconnect loop help again.
        AutoPairManager.setAutoReconnectSuppressed(false, reason = "grum_home_scan")
        job = scope.launch {
            val adapter = runCatching { BluetoothAdapter.getDefaultAdapter() }.getOrNull()
            if (adapter == null || !runCatching { adapter.isEnabled }.getOrDefault(false)) {
                _progress.value = Progress(note = "블루투스가 꺼져 있어요. 켜고 다시 눌러 주세요.")
                return@launch
            }
            val bonded = bondedGlasses(adapter)
            if (bonded != null) {
                Log.i(TAG, "Bonded glasses ${bonded.address}; connecting without a scan")
                connect(app, bonded.address, bonded.name)
                return@launch
            }
            _progress.value = Progress(scanning = true)
            startScan(app)
            val found = withTimeoutOrNull(SCAN_MS) {
                while (isActive) {
                    val mac = candidateMac
                    if (mac != null) return@withTimeoutOrNull mac
                    delay(250L)
                }
                null
            }
            stopScan(app)
            if (found == null) {
                _progress.value = Progress(
                    note = "안경을 찾지 못했어요. 안경 전원과 표시등을 확인하고, 다른 안경 앱이 켜져 있으면 끄고 다시 눌러 주세요.",
                )
                return@launch
            }
            connect(app, found, candidateName)
        }
    }

    fun cancel(context: Context) {
        job?.cancel()
        job = null
        runCatching { BleScannerHelper.getInstance().stopScan(context.applicationContext) }
        _progress.value = Progress()
    }

    private suspend fun connect(context: Context, mac: String, name: String?) {
        _progress.value = Progress(connecting = true, deviceName = name)
        runCatching {
            DeviceProfileStore.saveLastSelected(
                context,
                DeviceProfile(
                    macAddress = mac,
                    advertisedName = name.orEmpty(),
                    detectedClass = DeviceClass.HEY_CYAN,
                    selectedClass = DeviceClass.HEY_CYAN,
                    userOverridden = false,
                ),
            )
        }.onFailure { Log.w(TAG, "Could not save the glasses profile", it) }
        runCatching {
            BleOperateManager.getInstance().reConnectMac = mac
        }
        runCatching { BleOperateManager.getInstance().connectDirectly(mac) }
            .onFailure { Log.w(TAG, "connectDirectly failed", it) }
        val linked = withTimeoutOrNull(CONNECT_WAIT_MS) {
            while (isActive) {
                if (isLinked()) return@withTimeoutOrNull true
                delay(400L)
            }
            false
        } ?: false
        _progress.value = if (linked) {
            Progress(deviceName = name)
        } else {
            Progress(
                deviceName = name,
                note = "안경에 붙지 못했어요. 안경 전원을 껐다 켜고 다시 시도해 주세요.",
            )
        }
    }

    /** The SDK's real link: the same flag every other screen reads. */
    fun isLinked(): Boolean = runCatching { BleOperateManager.getInstance().isConnected }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private fun bondedGlasses(adapter: BluetoothAdapter): BluetoothDevice? {
        val bonded = runCatching { adapter.bondedDevices }.getOrNull() ?: return null
        return bonded.firstOrNull { device ->
            val name = runCatching { device.name }.getOrNull()
            BleDeviceClassifier.isBondedGlassesName(name) &&
                BleDeviceClassifier.guessDeviceClass(name) == DeviceClass.HEY_CYAN
        }
    }

    private fun startScan(context: Context) {
        runCatching {
            BleScannerHelper.getInstance().reSetCallback()
            BleScannerHelper.getInstance().scanDevice(context, null, scanCallback)
        }.onFailure {
            Log.w(TAG, "Scan did not start", it)
            _progress.value = Progress(note = "스캔을 시작하지 못했어요. 블루투스 권한을 확인해 주세요.")
            job?.cancel()
        }
    }

    private fun stopScan(context: Context) {
        runCatching { BleScannerHelper.getInstance().stopScan(context) }
    }

    private val scanCallback = object : ScanWrapperCallback {
        override fun onStart() = Unit

        override fun onStop() = Unit

        @SuppressLint("MissingPermission")
        override fun onLeScan(device: BluetoothDevice?, rssi: Int, scanRecord: ByteArray?) {
            val mac = device?.address ?: return
            if (mac.equals(candidateMac, ignoreCase = true) && rssi > candidateRssi) candidateRssi = rssi
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(TAG, "Scan failed: $errorCode")
        }

        override fun onBatchScanResults(results: MutableList<android.bluetooth.le.ScanResult>?) = Unit

        @SuppressLint("MissingPermission")
        override fun onParsedData(device: BluetoothDevice?, scanRecord: ScanRecord?) {
            val bluetoothDevice = device ?: return
            val address = runCatching { bluetoothDevice.address }.getOrNull() ?: return
            if (candidateMac != null) return
            val name = runCatching { scanRecord?.deviceName ?: bluetoothDevice.name }.getOrNull()
            val detected = runCatching {
                DeviceClassifier.guessDeviceClass(
                    advertisedName = name,
                    serviceUuids = scanRecord?.serviceUuids.orEmpty(),
                    macAddress = address,
                )
            }.getOrDefault(DeviceClass.UNKNOWN)
            if (detected != DeviceClass.HEY_CYAN) return
            candidateMac = address
            candidateName = name
            Log.i(TAG, "Found HeyCyan-protocol glasses ${name.orEmpty()} ($address)")
        }
    }
}
