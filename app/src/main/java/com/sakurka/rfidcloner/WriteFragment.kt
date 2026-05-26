package com.sakurka.rfidcloner

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fragment for writing/cloning cards.
 *
 * 13.56 MHz: Write UID to CUID card
 * 125 kHz:   Write EM4100 ID to T5577 card
 */
class WriteFragment : Fragment() {

    private lateinit var tvStatus: TextView
    private lateinit var tvSourceUid: TextView
    private lateinit var tvTargetFreq: TextView
    private lateinit var btnWriteUid: Button
    private lateinit var btnWriteT5577: Button
    private lateinit var btnWriteAllSectors: Button

    private val driver: UsbSerialDriver7941W?
        get() = (activity as? MainActivity)?.driver

    private val mainActivity: MainActivity?
        get() = activity as? MainActivity

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_write, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tvStatus = view.findViewById(R.id.tvStatus)
        tvSourceUid = view.findViewById(R.id.tvSourceUid)
        tvTargetFreq = view.findViewById(R.id.tvTargetFreq)
        btnWriteUid = view.findViewById(R.id.btnWriteUid)
        btnWriteT5577 = view.findViewById(R.id.btnWriteT5577)
        btnWriteAllSectors = view.findViewById(R.id.btnWriteAllSectors)

        btnWriteUid.setOnClickListener { writeUidToCUID() }
        btnWriteT5577.setOnClickListener { writeT5577() }
        btnWriteAllSectors.setOnClickListener { writeAllSectors() }

        updateSourceInfo()
    }

    override fun onResume() {
        super.onResume()
        updateSourceInfo()
    }

    private fun updateSourceInfo() {
        val uid = mainActivity?.lastReadUid
        val freq = mainActivity?.lastReadFreq
        if (uid != null && uid.isNotEmpty()) {
            tvSourceUid.text = "Source UID: ${uid.joinToString(":") { "%02X".format(it) }}"
            tvTargetFreq.text = "Frequency: ${freq ?: "?"} kHz"
        } else {
            tvSourceUid.text = "No card read yet"
            tvTargetFreq.text = "Go to DETECT first"
        }
    }

    private fun writeUidToCUID() {
        val drv = driver ?: run {
            Toast.makeText(context, "7941W not connected", Toast.LENGTH_SHORT).show()
            return
        }

        val uid = mainActivity?.lastReadUid
        if (uid == null || uid.size != 4) {
            Toast.makeText(context, "Need 4-byte UID. Read card first in DETECT.", Toast.LENGTH_SHORT).show()
            return
        }

        tvStatus.text = "Writing UID to CUID card..."
        tvStatus.text = "Apply CUID card to 7941W"

        lifecycleScope.launch {
            try {
                val result = drv.writeUid13MHz(uid)

                withContext(Dispatchers.Main) {
                    if (result.success) {
                        tvStatus.text = "UID written successfully!"
                        Toast.makeText(context, "Clone done!", Toast.LENGTH_LONG).show()
                    } else {
                        tvStatus.text = "Write failed. Is it a CUID card?"
                        Toast.makeText(context, "Write failed", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    tvStatus.text = "Error: ${e.message}"
                }
            }
        }
    }

    private fun writeT5577() {
        val drv = driver ?: run {
            Toast.makeText(context, "7941W not connected", Toast.LENGTH_SHORT).show()
            return
        }

        val uid = mainActivity?.lastReadUid
        if (uid == null || uid.isEmpty()) {
            Toast.makeText(context, "Read EM4100 card first in DETECT.", Toast.LENGTH_SHORT).show()
            return
        }

        tvStatus.text = "Writing ID to T5577 card..."
        tvStatus.text = "Apply T5577 card to 7941W"

        lifecycleScope.launch {
            try {
                val result = drv.writeT5577(uid)

                withContext(Dispatchers.Main) {
                    if (result.success) {
                        tvStatus.text = "T5577 written successfully!"
                        Toast.makeText(context, "125 kHz clone done!", Toast.LENGTH_LONG).show()
                    } else {
                        tvStatus.text = "Write failed. Is it a T5577 card?"
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    tvStatus.text = "Error: ${e.message}"
                }
            }
        }
    }

    private fun writeAllSectors() {
        val drv = driver ?: run {
            Toast.makeText(context, "7941W not connected", Toast.LENGTH_SHORT).show()
            return
        }

        val dump = mainActivity?.cardDump
        if (dump == null || dump.isEmpty()) {
            Toast.makeText(context, "Read MIFARE 1K first in READ tab.", Toast.LENGTH_SHORT).show()
            return
        }

        tvStatus.text = "Writing full sector dump to CUID..."
        tvStatus.text = "Apply CUID card (MIFARE 1K) to 7941W"

        lifecycleScope.launch {
            try {
                // Write sector by sector
                var successCount = 0
                for (sector in 0 until 16) {
                    val sectorData = dump.copyOfRange(sector * 64, minOf((sector + 1) * 64, dump.size))
                    val result = drv.sendCommand(
                        UsbSerialDriver7941W.CMD_WRITE_SECTOR,
                        byteArrayOf(sector.toByte()) + sectorData
                    )
                    if (result.success) successCount++

                    withContext(Dispatchers.Main) {
                        tvStatus.text = "Writing sector $sector/15 ($successCount OK)"
                    }
                }

                withContext(Dispatchers.Main) {
                    tvStatus.text = "Write complete: $successCount/16 sectors"
                    Toast.makeText(context, "$successCount/16 sectors written", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    tvStatus.text = "Error: ${e.message}"
                }
            }
        }
    }
}
