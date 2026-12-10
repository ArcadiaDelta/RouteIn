package com.routein.app.nfc

import android.app.Activity
import android.app.Application
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.NfcF
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Keadaan layar cek saldo NFC. */
sealed interface NfcStatus {
    /** HP tidak punya NFC. */
    data object Unsupported : NfcStatus

    /** NFC ada tetapi dimatikan di pengaturan. */
    data object Disabled : NfcStatus

    /** Siap; menunggu kartu ditempel. */
    data object Waiting : NfcStatus

    data object Reading : NfcStatus

    data class Done(val reading: CardReading) : NfcStatus

    data class Failed(val message: String) : NfcStatus
}

data class NfcUiState(
    val isOpen: Boolean = false,
    val status: NfcStatus = NfcStatus.Waiting,
    /** Hasil terakhir yang berhasil (tetap tampil di pill NFC setelah layar ditutup). */
    val lastReading: CardReading? = null,
)

class NfcBalanceViewModel(application: Application) : AndroidViewModel(application) {
    private val adapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(application)

    private val _state = MutableStateFlow(NfcUiState())
    val state: StateFlow<NfcUiState> = _state.asStateFlow()

    fun open() {
        _state.update { it.copy(isOpen = true, status = availability()) }
    }

    fun close() {
        _state.update { it.copy(isOpen = false) }
    }

    /** Cek ulang (mis. setelah kembali dari pengaturan NFC). */
    fun refresh() {
        val status = _state.value.status
        if (status is NfcStatus.Done || status is NfcStatus.Reading) return
        _state.update { it.copy(status = availability()) }
    }

    fun scanAgain() {
        _state.update { it.copy(status = availability()) }
    }

    private fun availability(): NfcStatus = when {
        adapter == null -> NfcStatus.Unsupported
        !adapter.isEnabled -> NfcStatus.Disabled
        else -> NfcStatus.Waiting
    }

    /** Aktifkan mode pembaca selama layar terbuka & aktivitas di depan. */
    fun enableReader(activity: Activity) {
        val adapter = adapter ?: return
        if (!adapter.isEnabled) return
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        adapter.enableReaderMode(activity, ::onTag, flags, null)
    }

    fun disableReader(activity: Activity) {
        adapter?.disableReaderMode(activity)
    }

    private fun onTag(tag: Tag) {
        viewModelScope.launch {
            _state.update { it.copy(status = NfcStatus.Reading) }
            val result = withContext(Dispatchers.IO) { readTag(tag) }
            _state.update { state ->
                when (result) {
                    is NfcStatus.Done -> state.copy(
                        status = result,
                        lastReading = if (result.reading.balanceIdr != null) result.reading else state.lastReading,
                    )
                    else -> state.copy(status = result)
                }
            }
        }
    }

    private fun readTag(tag: Tag): NfcStatus = try {
        val isoDep = IsoDep.get(tag)
        val nfcF = NfcF.get(tag)
        val reading = when {
            isoDep != null -> isoDep.use {
                it.connect()
                it.timeout = TIMEOUT_MS
                IsoDepCards.read(CardChannel(it::transceive))
            }
            nfcF != null -> nfcF.use {
                it.connect()
                it.timeout = TIMEOUT_MS
                FelicaCards.read(CardChannel(it::transceive), tag.id)
            }
            else -> null
        }
        reading?.let { NfcStatus.Done(it) }
            ?: NfcStatus.Failed("Kartu tidak dikenali. Yang didukung: e-Money, TapCash, Brizzi, Flazz, JakCard, dan KMT.")
    } catch (e: IOException) {
        NfcStatus.Failed("Kartu terlepas sebelum selesai dibaca. Tempel lagi dan tahan 1–2 detik.")
    } catch (e: SecurityException) {
        NfcStatus.Failed("Kartu terlepas sebelum selesai dibaca. Tempel lagi dan tahan 1–2 detik.")
    }

    private companion object {
        const val TIMEOUT_MS = 3_000
    }
}
