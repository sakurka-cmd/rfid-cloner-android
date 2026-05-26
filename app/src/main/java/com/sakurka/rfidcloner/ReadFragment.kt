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
 * Fragment for reading MIFARE Classic 1K sector data.
 * Reads all 16 sectors (64 blocks × 16 bytes = 1024 bytes).
 */
class ReadFragment : Fragment() {

    private lateinit var tvStatus: TextView
    private lateinit var tvProgress: TextView
    private lateinit var tvData: TextView
    private lateinit var btnReadAll: Button

    private val driver: UsbSerialDriver7941W?
        get() = (activity as? MainActivity)?.driver

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_read, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tvStatus = view.findViewById(R.id.tvStatus)
        tvProgress = view.findViewById(R.id.tvProgress)
        tvData = view.findViewById(R.id.tvData)
        btnReadAll = view.findViewById(R.id.btnReadAll)

        btnReadAll.setOnClickListener {
            readAllSectors()
        }
    }

    private fun readAllSectors() {
        val drv = driver ?: run {
            Toast.makeText(context, "7941W not connected", Toast.LENGTH_SHORT).show()
            return
        }

        tvStatus.text = "Reading all sectors..."
        tvProgress.text = "Please wait..."
        tvData.text = ""

        lifecycleScope.launch {
            try {
                val result = drv.readAllSectors()

                withContext(Dispatchers.Main) {
                    if (result.success && result.data.isNotEmpty()) {
                        val totalBlocks = result.data.size / 16
                        tvStatus.text = "Read complete!"
                        tvProgress.text = "$totalBlocks blocks (${result.data.size} bytes)"

                        // Format as hex dump
                        val sb = StringBuilder()
                        for (i in result.data.indices step 16) {
                            val block = i / 16
                            val sector = block / 4
                            val blockInSector = block % 4
                            sb.append("S${sector}B${blockInSector}: ")
                            for (j in i until minOf(i + 16, result.data.size)) {
                                sb.append("%02X ".format(result.data[j]))
                            }
                            sb.append("\n")
                        }
                        tvData.text = sb.toString()

                        // Store dump for writing
                        (activity as? MainActivity)?.cardDump = result.data
                    } else {
                        tvStatus.text = "Read failed"
                        tvProgress.text = "Check card is MIFARE Classic 1K"
                        tvData.text = "Status: 0x${String.format("%02X", result.status)}"
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    tvStatus.text = "Error: ${e.message}"
                }
            }
        }
    }
}
