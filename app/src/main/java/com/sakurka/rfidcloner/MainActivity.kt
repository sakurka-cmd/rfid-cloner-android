package com.sakurka.rfidcloner

import android.app.Activity
import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentTransaction
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.tabs.TabLayout

class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MainActivity"
    }

    // Shared state between fragments
    var driver: UsbSerialDriver7941W? = null
    var lastReadUid: ByteArray? = null
    var lastReadFreq: String? = null
    var cardDump: ByteArray? = null

    private lateinit var usbManager: UsbManager
    private var permissionReceiver: android.content.BroadcastReceiver? = null
    private var deviceReceiver: android.content.BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        usbManager = getSystemService(Context.USB_SERVICE) as UsbManager
        setupNavigation()
        registerUsbReceivers()
        checkUsbDevice()
    }

    private fun setupNavigation() {
        val tabs: TabLayout = findViewById(R.id.tabLayout)

        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                val fragment = when (tab.position) {
                    0 -> DetectFragment()
                    1 -> ReadFragment()
                    2 -> WriteFragment()
                    else -> DetectFragment()
                }
                switchFragment(fragment)
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        // Default tab
        switchFragment(DetectFragment())
    }

    private fun switchFragment(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .setTransition(FragmentTransaction.TRANSIT_FRAGMENT_FADE)
            .commit()
    }

    private fun registerUsbReceivers() {
        permissionReceiver = UsbHelper.createPermissionReceiver(
            onGranted = { device -> connectToDevice(device) },
            onDenied = { Toast.makeText(this, "USB permission denied", Toast.LENGTH_SHORT).show() }
        )

        deviceReceiver = UsbHelper.createDeviceReceiver(
            onAttached = {
                Log.i(TAG, "USB device attached")
                checkUsbDevice()
            },
            onDetached = {
                Log.i(TAG, "USB device detached")
                driver?.close()
                driver = null
                Toast.makeText(this, "7941W disconnected", Toast.LENGTH_SHORT).show()
            }
        )

        UsbHelper.registerReceivers(this, permissionReceiver!!, deviceReceiver!!)
    }

    private fun checkUsbDevice() {
        val device = UsbHelper.findDevice(usbManager)
        if (device != null) {
            Log.i(TAG, "Found 7941W: ${device.deviceName}")
            UsbHelper.requestPermission(this, usbManager, device)
        } else {
            Log.w(TAG, "No 7941W found. Connect via OTG cable.")
            Toast.makeText(this, "Connect 7941W via USB OTG", Toast.LENGTH_LONG).show()
        }
    }

    private fun connectToDevice(device: UsbDevice) {
        try {
            val connection = usbManager.openDevice(device)
            if (connection == null) {
                Toast.makeText(this, "Failed to open USB device", Toast.LENGTH_SHORT).show()
                return
            }

            val drv = UsbSerialDriver7941W(device, connection)
            if (drv.open()) {
                driver?.close()
                driver = drv
                Toast.makeText(this, "7941W connected!", Toast.LENGTH_SHORT).show()
                Log.i(TAG, "7941W connected and ready")
            } else {
                connection.close()
                Toast.makeText(this, "Failed to open serial port", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Connection error", e)
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun updateConnectionStatus(statusText: String) {
        supportFragmentManager.fragments.forEach { fragment ->
            when (fragment) {
                is DetectFragment -> {
                    fragment.view?.findViewById<android.widget.TextView>(R.id.tvStatus)?.text = statusText
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        permissionReceiver?.let { UsbHelper.unregisterReceiver(this, it) }
        deviceReceiver?.let { UsbHelper.unregisterReceiver(this, it) }
        driver?.close()
    }
}
