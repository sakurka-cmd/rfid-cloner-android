package com.sakurka.rfidcloner

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * USB Serial driver for 7941W RFID module.
 *
 * Supports CH340, CP210x, FT232, and generic CDC-ACM serial bridges.
 * Works with the 7941W UART protocol:
 *
 * Sending:    AB BA [ADDR] [CMD] [LEN] [DATA...] [XOR] [CMD^0x80]
 * Receiving:  CD DC [ADDR] [CMD] [LEN] [DATA...] [XOR] [CMD^0x80]
 *
 * Commands:
 *   0x10 - Read UID (13.56 MHz)
 *   0x11 - Write UID (13.56 MHz, 4 bytes)
 *   0x12 - Read sector
 *   0x13 - Write sector
 *   0x14 - Modify password
 *   0x15 - Read ID (125 kHz)
 *   0x16 - Write T5577 (125 kHz)
 *   0x17 - Read all sectors (MIFARE 1K)
 *
 * Returns:
 *   0x81 - Success
 *   0x80 - Failure
 */
class UsbSerialDriver7941W(
    private val device: UsbDevice,
    private val connection: UsbDeviceConnection
) {
    companion object {
        private const val TAG = "UsbSerial7941W"
        private const val DEFAULT_BAUD = 9600
        private const val READ_TIMEOUT = 3000
        private const val WRITE_TIMEOUT = 1000

        // Protocol constants
        const val HEADER_TX = byteArrayOf(0xAB.toByte(), 0xBA.toByte())  // Send header
        const val HEADER_RX = byteArrayOf(0xCD.toByte(), 0xDC.toByte())  // Receive header
        const val DEFAULT_ADDR: Byte = 0x00

        // Commands (7941W)
        const val CMD_READ_UID_13MHz: Byte = 0x10    // Read UID (MIFARE/NTAG)
        const val CMD_WRITE_UID_13MHz: Byte = 0x11   // Write UID (4 bytes)
        const val CMD_READ_SECTOR: Byte = 0x12       // Read specified sector
        const val CMD_WRITE_SECTOR: Byte = 0x13      // Write specified sector
        const val CMD_MODIFY_PASSWORD: Byte = 0x14   // Modify key A/B
        const val CMD_READ_ID_125kHz: Byte = 0x15    // Read ID (EM4100)
        const val CMD_WRITE_T5577: Byte = 0x16      // Write T5577
        const val CMD_READ_ALL_SECTORS: Byte = 0x17 // Read all sectors (MIFARE 1K)

        // Response status
        const val STATUS_SUCCESS: Byte = 0x81.toByte()
        const val STATUS_FAILURE: Byte = 0x80.toByte()
    }

    private var endpointIn: UsbEndpoint? = null
    private var endpointOut: UsbEndpoint? = null
    private var interfaceClaimed = false
    private var serialPort: SerialPort? = null

    /**
     * Result of a 7941W command.
     */
    data class CommandResult(
        val success: Boolean,
        val status: Byte,
        val data: ByteArray
    ) {
        val uid: String get() = data.joinToString(":") { "%02X".format(it) }
    }

    /**
     * Card info read from 7941W.
     */
    data class CardInfo(
        val frequency: String,   // "13.56 MHz" or "125 kHz"
        val type: String,        // "MIFARE Classic 1K", "EM4100", etc.
        val uid: String,         // Hex UID string
        val readOk: Boolean,
        val cloneOk: Boolean,
        val raw: CommandResult?
    )

    /**
     * Open the USB serial connection.
     */
    fun open(): Boolean {
        // Try to find a serial interface
        for (i in 0 until device.interfaceCount) {
            val usbInterface = device.getInterface(i)

            // CDC-ACM (class 2) or vendor-specific (class 255)
            if (usbInterface.interfaceClass == 2 || usbInterface.interfaceClass == 0xFF) {
                if (connection.claimInterface(usbInterface, true)) {
                    Log.i(TAG, "Claimed interface $i (class=${usbInterface.interfaceClass})")
                    interfaceClaimed = true

                    // Find endpoints
                    for (j in 0 until usbInterface.endpointCount) {
                        val ep = usbInterface.getEndpoint(j)
                        when {
                            ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK && ep.direction == UsbConstants.USB_DIR_IN -> {
                                endpointIn = ep
                                Log.i(TAG, "  Bulk IN: ${ep.address}")
                            }
                            ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK && ep.direction == UsbConstants.USB_DIR_OUT -> {
                                endpointOut = ep
                                Log.i(TAG, "  Bulk OUT: ${ep.address}")
                            }
                            ep.type == UsbConstants.USB_ENDPOINT_XFER_INT && ep.direction == UsbConstants.USB_DIR_IN -> {
                                // Interrupt IN — some chips use this
                                if (endpointIn == null) endpointIn = ep
                                Log.i(TAG, "  Interrupt IN: ${ep.address}")
                            }
                        }
                    }

                    if (endpointIn != null && endpointOut != null) {
                        return true
                    }

                    // Try with only IN endpoint (some CDC chips)
                    if (endpointIn != null) {
                        Log.w(TAG, "Only IN endpoint found, trying anyway")
                        return true
                    }
                }
            }
        }

        Log.e(TAG, "No suitable interface found. Interfaces: ${device.interfaceCount}")
        // Fallback: try raw bulk transfer on interface 0
        return tryRawInterface()
    }

    private fun tryRawInterface(): Boolean {
        try {
            val iface = device.getInterface(0)
            if (connection.claimInterface(iface, true)) {
                interfaceClaimed = true
                for (j in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(j)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_IN) endpointIn = ep
                        else endpointOut = ep
                    }
                }
                return endpointIn != null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Raw interface failed", e)
        }
        return false
    }

    /**
     * Close the USB serial connection.
     */
    fun close() {
        try {
            serialPort?.close()
            if (interfaceClaimed) {
                device.getInterface(0)?.let { connection.releaseInterface(it) }
                interfaceClaimed = false
            }
            connection.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing", e)
        }
    }

    /**
     * Calculate XOR checksum for 7941W protocol.
     */
    private fun xorCheck(bytes: ByteArray): Byte {
        var xor: Byte = 0
        for (b in bytes) xor = (xor.toInt() xor b.toInt()).toByte()
        return xor
    }

    /**
     * Build a 7941W command packet.
     */
    private fun buildPacket(command: Byte, data: ByteArray = byteArrayOf()): ByteArray {
        val len = data.size.toByte()
        // XOR of: ADDR + CMD + LEN + DATA
        val xorBytes = byteArrayOf(DEFAULT_ADDR, command, len) + data
        val xor = xorCheck(xorBytes)

        return HEADER_TX + byteArrayOf(DEFAULT_ADDR, command, len) + data + byteArrayOf(xor)
    }

    /**
     * Send command and read response.
     */
    suspend fun sendCommand(command: Byte, data: ByteArray = byteArrayOf()): CommandResult =
        withContext(Dispatchers.IO) {
            val packet = buildPacket(command, data)
            Log.d(TAG, "TX: ${packet.joinToString(" ") { "%02X".format(it) }}")

            // Send
            val out = endpointOut
            if (out != null) {
                val written = connection.bulkTransfer(out, packet, packet.size, WRITE_TIMEOUT)
                if (written < 0) {
                    Log.e(TAG, "USB write failed")
                    return@withContext CommandResult(false, STATUS_FAILURE, byteArrayOf())
                }
            } else {
                Log.e(TAG, "No OUT endpoint")
                return@withContext CommandResult(false, STATUS_FAILURE, byteArrayOf())
            }

            // Read response
            delay(100) // 7941W needs a small delay
            val rxBuffer = ByteArray(512)
            val inEp = endpointIn
            if (inEp == null) {
                return@withContext CommandResult(false, STATUS_FAILURE, byteArrayOf())
            }
            val read = connection.bulkTransfer(inEp, rxBuffer, rxBuffer.size, READ_TIMEOUT)

            if (read < 0) {
                Log.e(TAG, "USB read failed")
                return@withContext CommandResult(false, STATUS_FAILURE, byteArrayOf())
            }

            val response = rxBuffer.copyOfRange(0, read)
            Log.d(TAG, "RX (${read} bytes): ${response.joinToString(" ") { "%02X".format(it) }}")

            // Parse response: CD DC ADDR CMD LEN DATA... XOR
            if (read < 7) {
                Log.w(TAG, "Response too short: $read bytes")
                return@withContext CommandResult(false, STATUS_FAILURE, response)
            }

            // Verify header CD DC
            if (response[0].toInt() and 0xFF != 0xCD || response[1].toInt() and 0xFF != 0xDC) {
                Log.w(TAG, "Invalid header: ${response[0]} ${response[1]}")
                // Try to find header in response
                val idx = response.indexOf(0xCD.toByte())
                if (idx >= 0 && idx + 1 < read && response[idx + 1] == 0xDC.toByte()) {
                    return@withContext parseResponse(response.copyOfRange(idx, read))
                }
                return@withContext CommandResult(false, STATUS_FAILURE, response)
            }

            return@withContext parseResponse(response)
        }

    private fun parseResponse(response: ByteArray): CommandResult {
        // CD DC ADDR CMD LEN DATA... XOR
        val status = response[3] // Command response: 0x81=ok, 0x80=fail
        val dataLen = response[4].toInt() and 0xFF
        val data = if (dataLen > 0 && response.size >= 6 + dataLen) {
            response.copyOfRange(5, 5 + dataLen)
        } else {
            byteArrayOf()
        }

        return CommandResult(
            success = status == STATUS_SUCCESS,
            status = status,
            data = data
        )
    }

    // ===================== HIGH-LEVEL API =====================

    /**
     * Read UID from 13.56 MHz card (MIFARE/NTAG).
     */
    suspend fun readUid13MHz(): CommandResult {
        return sendCommand(CMD_READ_UID_13MHz)
    }

    /**
     * Write UID to 13.56 MHz card (UID-changeable card like CUID).
     * uidBytes: 4-byte UID
     */
    suspend fun writeUid13MHz(uidBytes: ByteArray): CommandResult {
        require(uidBytes.size == 4) { "UID must be exactly 4 bytes" }
        return sendCommand(CMD_WRITE_UID_13MHz, uidBytes)
    }

    /**
     * Read all sectors from MIFARE Classic 1K card.
     * Returns up to 64 blocks × 16 bytes = 1024 bytes.
     */
    suspend fun readAllSectors(): CommandResult {
        return sendCommand(CMD_READ_ALL_SECTORS)
    }

    /**
     * Read ID from 125 kHz card (EM4100).
     */
    suspend fun readId125kHz(): CommandResult {
        return sendCommand(CMD_READ_ID_125kHz)
    }

    /**
     * Write ID to T5577 card (125 kHz clone).
     * idBytes: ID bytes from EM4100 card
     */
    suspend fun writeT5577(idBytes: ByteArray): CommandResult {
        return sendCommand(CMD_WRITE_T5577, idBytes)
    }

    /**
     * Detect card type from UID response data.
     */
    fun identifyCardType(result: CommandResult): CardInfo {
        if (!result.success || result.data.isEmpty()) {
            return CardInfo("—", "No card", "—", false, false, result)
        }

        val uid = result.uid
        val data = result.data

        // Heuristic: EM4100 returns typically 2-5 bytes in ID format
        // MIFARE returns 4 or 7 byte UID
        return when {
            data.size >= 4 && data.size <= 7 -> {
                // Likely 13.56 MHz MIFARE/NTAG
                val type = when (data.size) {
                    4 -> "MIFARE Classic 1K/4K or NTAG"
                    7 -> "MIFARE Ultralight or NTAG"
                    else -> "MIFARE / NTAG"
                }
                CardInfo("13.56 MHz", type, uid, true, true, result)
            }
            data.size >= 2 && data.size <= 5 -> {
                // Could be 125 kHz EM4100 (2-5 byte ID)
                CardInfo("125 kHz", "EM4100", uid, true, true, result)
            }
            else -> {
                CardInfo("?", "Unknown (${data.size} bytes)", uid, false, false, result)
            }
        }
    }
}

// Missing USB constants for compatibility
object UsbConstants {
    const val USB_DIR_IN = 0x80
    const val USB_DIR_OUT = 0x00
    const val USB_ENDPOINT_XFER_BULK = 2
    const val USB_ENDPOINT_XFER_INT = 3
    const val USB_ENDPOINT_XFER_CONTROL = 0
}
