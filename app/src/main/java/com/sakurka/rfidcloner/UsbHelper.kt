package com.sakurka.rfidcloner

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log

/**
 * Helper for USB device detection and permission handling.
 * Finds 7941W module by VID/PID and requests USB permission.
 */
object UsbHelper {

    private const val TAG = "UsbHelper"

    // 7941W Vendor/Product IDs (CH340 USB-Serial chip commonly used)
    // VID: 0x1A86 (WCH) or 0x10C4 (Silicon Labs CP210x) or 0x2341 (Arduino-like)
    // PID varies — we match by class
    private const val ACTION_USB_PERMISSION = "com.sakurka.rfidcloner.USB_PERMISSION"

    // Known VID/PID pairs for 7941W (with common USB-serial bridges)
    private val DEVICE_FILTERS = listOf(
        Pair(0x1A86, 0x7523),  // CH340
        Pair(0x10C4, 0xEA60),  // CP2102
        Pair(0x0403, 0x6001),  // FT232
        Pair(0x2341, 0x0043),  // Arduino-like
        Pair(0x239A, 0x800B),  // Adafruit
    )

    /**
     * Find connected 7941W-compatible USB device.
     */
    fun findDevice(usbManager: UsbManager): UsbDevice? {
        val devices = usbManager.deviceList
        for (device in devices.values) {
            // Try matching by VID/PID
            for ((vid, pid) in DEVICE_FILTERS) {
                if (device.vendorId == vid && device.productId == pid) {
                    Log.i(TAG, "Found 7941W by VID/PID: ${device.deviceName}")
                    return device
                }
            }
        }
        // If no VID/PID match, try USB class (CDC serial: class 2)
        for (device in devices.values) {
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass == 2) { // CDC
                    Log.i(TAG, "Found CDC serial device: ${device.deviceName}")
                    return device
                }
            }
        }
        Log.w(TAG, "No 7941W device found. Connected devices: ${devices.keys}")
        return null
    }

    /**
     * Request USB permission for a device.
     */
    fun requestPermission(context: Context, usbManager: UsbManager, device: UsbDevice) {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val permissionIntent = PendingIntent.getBroadcast(
            context, 0,
            Intent(ACTION_USB_PERMISSION),
            flags
        )
        usbManager.requestPermission(device, permissionIntent)
    }

    /**
     * Create BroadcastReceiver for USB permission result.
     */
    fun createPermissionReceiver(
        onGranted: (UsbDevice) -> Unit,
        onDenied: () -> Unit
    ): BroadcastReceiver {
        return object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    ACTION_USB_PERMISSION -> {
                        val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                        if (granted && device != null) {
                            Log.i(TAG, "USB permission granted: ${device.deviceName}")
                            onGranted(device)
                        } else {
                            Log.w(TAG, "USB permission denied")
                            onDenied()
                        }
                    }
                }
            }
        }
    }

    /**
     * Register USB device attached/detached receiver.
     */
    fun createDeviceReceiver(
        onAttached: () -> Unit,
        onDetached: () -> Unit
    ): BroadcastReceiver {
        return object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> onAttached()
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> onDetached()
                }
            }
        }
    }

    fun registerReceivers(
        context: Context,
        permissionReceiver: BroadcastReceiver,
        deviceReceiver: BroadcastReceiver
    ) {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(permissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(permissionReceiver, filter)
        }
    }

    fun unregisterReceiver(context: Context, receiver: BroadcastReceiver) {
        try {
            context.unregisterReceiver(receiver)
        } catch (e: IllegalArgumentException) {
            // Already unregistered
        }
    }
}
