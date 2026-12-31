package com.example.data.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.domain.DetectedUsbDevice
import com.example.domain.DeviceProtocol
import com.example.domain.DiscoveredWifiDevice
import com.example.domain.HostCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Coordinates real Android USB Host device detection (ADB & Fastboot interfaces),
 * permission broadcasts, and NSD/mDNS discovery for wireless ADB endpoints.
 */
class UsbDeviceCoordinator(private val context: Context) {

    private val usbManager: UsbManager? = context.getSystemService(UsbManager::class.java)
    private val nsdManager: NsdManager? = context.getSystemService(NsdManager::class.java)

    private val _usbDevices = MutableStateFlow<List<DetectedUsbDevice>>(emptyList())
    val usbDevices: StateFlow<List<DetectedUsbDevice>> = _usbDevices.asStateFlow()

    private val _wifiDevices = MutableStateFlow<List<DiscoveredWifiDevice>>(emptyList())
    val wifiDevices: StateFlow<List<DiscoveredWifiDevice>> = _wifiDevices.asStateFlow()

    private val _isScanningWifi = MutableStateFlow(false)
    val isScanningWifi: StateFlow<Boolean> = _isScanningWifi.asStateFlow()

    private var permissionCallback: ((DetectedUsbDevice, Boolean) -> Unit)? = null
    private var receiverRegistered = false
    private val activeDiscoveryListeners = mutableListOf<NsdManager.DiscoveryListener>()

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val device = extractUsbDevice(intent)
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    refreshUsbDevices()
                    if (device != null) {
                        val mapped = _usbDevices.value.firstOrNull { it.deviceName == device.deviceName }
                        if (mapped != null) {
                            permissionCallback?.invoke(mapped, granted)
                        }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_DEVICE_DETACHED,
                -> {
                    refreshUsbDevices()
                }
            }
        }
    }

    fun startMonitoring() {
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_USB_PERMISSION)
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            }
            ContextCompat.registerReceiver(
                context,
                usbReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
        refreshUsbDevices()
    }

    fun stopMonitoring() {
        stopWifiDiscovery()
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(usbReceiver) }
            receiverRegistered = false
        }
    }

    fun getHostCapabilities(): HostCapabilities {
        val supportsHost = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        return HostCapabilities(
            supportsUsbHost = supportsHost,
            androidVersion = Build.VERSION.RELEASE ?: "—",
            sdkInt = Build.VERSION.SDK_INT,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            primaryAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "—",
        )
    }

    fun refreshUsbDevices(): List<DetectedUsbDevice> {
        val manager = usbManager ?: return emptyList()
        val list = manager.deviceList.values.mapNotNull { device ->
            mapUsbDevice(device, manager.hasPermission(device))
        }
        _usbDevices.value = list
        return list
    }

    fun requestPermission(
        target: DetectedUsbDevice,
        onResult: (DetectedUsbDevice, Boolean) -> Unit,
    ) {
        val manager = usbManager ?: return
        val usbDevice = manager.deviceList.values.firstOrNull { it.deviceName == target.deviceName } ?: return
        if (manager.hasPermission(usbDevice)) {
            onResult(target.copy(hasPermission = true), true)
            return
        }
        permissionCallback = onResult
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pi = PendingIntent.getBroadcast(
            context,
            0,
            Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
            flags,
        )
        manager.requestPermission(usbDevice, pi)
    }

    fun openDeviceConnection(
        target: DetectedUsbDevice,
    ): Quadruple<UsbDevice, UsbDeviceConnection, UsbInterface, DeviceProtocol>? {
        val manager = usbManager ?: return null
        val device = manager.deviceList.values.firstOrNull { it.deviceName == target.deviceName } ?: return null
        if (!manager.hasPermission(device)) return null
        if (target.interfaceIndex !in 0 until device.interfaceCount) return null
        val usbInterface = device.getInterface(target.interfaceIndex)
        val connection = manager.openDevice(device) ?: return null
        return Quadruple(device, connection, usbInterface, target.protocol)
    }

    fun startWifiDiscovery() {
        val nsd = nsdManager ?: return
        stopWifiDiscovery()
        _wifiDevices.value = emptyList()
        _isScanningWifi.value = true

        val serviceTypes = listOf("_adb._tcp.", "_adb-tls-connect._tcp.")
        serviceTypes.forEach { type ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        nsd.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val hostAddr = info.host?.hostAddress ?: return
                                val entry = DiscoveredWifiDevice(
                                    serviceName = info.serviceName,
                                    serviceType = type,
                                    host = hostAddr,
                                    port = info.port,
                                )
                                _wifiDevices.update { current ->
                                    if (current.any { it.host == entry.host && it.port == entry.port }) {
                                        current
                                    } else {
                                        current + entry
                                    }
                                }
                            }
                        })
                    }
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    _isScanningWifi.value = false
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            activeDiscoveryListeners.add(listener)
            runCatching {
                nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
            }.onFailure {
                _isScanningWifi.value = false
            }
        }
    }

    fun stopWifiDiscovery() {
        val nsd = nsdManager
        activeDiscoveryListeners.forEach { listener ->
            runCatching { nsd?.stopServiceDiscovery(listener) }
        }
        activeDiscoveryListeners.clear()
        _isScanningWifi.value = false
    }

    private fun mapUsbDevice(device: UsbDevice, hasPermission: Boolean): DetectedUsbDevice? {
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            val protocol = when {
                intf.interfaceClass == 0xFF && intf.interfaceSubclass == 0x42 && intf.interfaceProtocol == 0x01 ->
                    DeviceProtocol.ADB_USB
                intf.interfaceClass == 0xFF && intf.interfaceSubclass == 0x42 && intf.interfaceProtocol == 0x03 ->
                    DeviceProtocol.FASTBOOT_USB
                else -> continue
            }
            var inAddr = -1
            var outAddr = -1
            for (e in 0 until intf.endpointCount) {
                val ep = intf.getEndpoint(e)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN) inAddr = ep.address
                    else outAddr = ep.address
                }
            }
            return DetectedUsbDevice(
                deviceName = device.deviceName,
                vendorId = device.vendorId,
                productId = device.productId,
                productName = runCatching { device.productName.orEmpty() }.getOrDefault(""),
                manufacturerName = runCatching { device.manufacturerName.orEmpty() }.getOrDefault(""),
                serialNumber = if (hasPermission) runCatching { device.serialNumber.orEmpty() }.getOrDefault("") else "",
                protocol = protocol,
                hasPermission = hasPermission,
                interfaceIndex = i,
                endpointInAddress = inAddr,
                endpointOutAddress = outAddr,
            )
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun extractUsbDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    companion object {
        const val ACTION_USB_PERMISSION = "com.aistudio.droidlibre.USB_PERMISSION"
    }
}
