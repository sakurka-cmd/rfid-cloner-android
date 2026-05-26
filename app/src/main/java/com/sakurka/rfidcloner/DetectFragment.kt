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
 * Fragment for detecting card type and reading UID.
 * Supports both 13.56 MHz (MIFARE) and 125 kHz (EM4100).
 */
class DetectFragment : Fragment() {

    private lateinit var tvStatus: TextView
    private lateinit var tvCardType: TextView
    private lateinit var tvUid: TextView
    private lateinit var tvFrequency: TextView
    private lateinit var tvReadStatus: TextView
    private lateinit var tvCloneStatus: TextView
    private lateinit var btnRead13MHz: Button
    private lateinit var btnRead125kHz: Button

    private val driver: UsbSerialDriver7941W?
        get() = (activity as? MainActivity)?.driver

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_detect, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tvStatus = view.findViewById(R.id.tvStatus)
        tvCardType = view.findViewById(R.id.tvCardType)
        tvUid = view.findViewById(R.id.tvUid)
        tvFrequency = view.findViewById(R.id.tvFrequency)
        tvReadStatus = view.findViewById(R.id.tvReadStatus)
        tvCloneStatus = view.findViewById(R.id.tvCloneStatus)
        btnRead13MHz = view.findViewById(R.id.btnRead13MHz)
        btnRead125kHz = view.findViewById(R.id.btnRead125kHz)

        btnRead13MHz.setOnClickListener {
            read13MHz()
        }

        btnRead125kHz.setOnClickListener {
            read125kHz()
        }
    }

    private fun read13MHz() {
        val drv = driver ?: run {
            Toast.makeText(context, "7941W not connected", Toast.LENGTH_SHORT).show()
            return
        }

        tvStatus.text = "Scanning 13.56 MHz..."
        tvCardType.text = "—"
        tvUid.text = "—"
        tvFrequency.text = "—"

        lifecycleScope.launch {
            try {
                val result = drv.readUid13MHz()
                val info = drv.identifyCardType(result)

                withContext(Dispatchers.Main) {
                    if (info.readOk) {
                        tvStatus.text = "Card detected!"
                        tvCardType.text = info.type
                        tvUid.text = "UID: ${info.uid}"
                        tvFrequency.text = info.frequency
                        tvReadStatus.text = "Read: YES"
                        tvCloneStatus.text = "Clone: ${if (info.cloneOk) "YES" else "NO"}"

                        // Store last read UID in activity for cloning
                        (activity as? MainActivity)?.lastReadUid = result.data
                        (activity as? MainActivity)?.lastReadFreq = "13.56"
                    } else {
                        tvStatus.text = "No card or read failed"
                        tvCardType.text = "—"
                        tvUid.text = "—"
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    tvStatus.text = "Error: ${e.message}"
                }
            }
        }
    }

    private fun read125kHz() {
        val drv = driver ?: run {
            Toast.makeText(context, "7941W not connected", Toast.LENGTH_SHORT).show()
            return
        }

        tvStatus.text = "Scanning 125 kHz..."
        tvCardType.text = "—"
        tvUid.text = "—"
        tvFrequency.text = "—"

        lifecycleScope.launch {
            try {
                val result = drv.readId125kHz()
                val info = drv.identifyCardType(result)

                withContext(Dispatchers.Main) {
                    if (info.readOk) {
                        tvStatus.text = "Card detected!"
                        tvCardType.text = info.type
                        tvUid.text = "ID: ${info.uid}"
                        tvFrequency.text = info.frequency
                        tvReadStatus.text = "Read: YES"
                        tvCloneStatus.text = "Clone: YES (T5577)"

                        (activity as? MainActivity)?.lastReadUid = result.data
                        (activity as? MainActivity)?.lastReadFreq = "125"
                    } else {
                        tvStatus.text = "No card or read failed"
                        tvCardType.text = "—"
                        tvUid.text = "—"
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
