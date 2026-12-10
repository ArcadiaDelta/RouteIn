package com.routein.app.nfc

/**
 * Pembacaan saldo kartu uang elektronik Indonesia (Blueprint §8.B), hanya baca.
 *
 * Perintah per kartu berasal dari dokumentasi komunitas (tidak resmi dari bank),
 * dirangkum dari proyek sumber terbuka osp-kue-reader (Apache-2.0) dan tapMoney.
 * Tidak ada perintah tulis, top-up, atau autentikasi kunci kartu: kartu yang butuh
 * autentikasi untuk membaca saldo dilaporkan "terdeteksi, saldo tidak terbaca".
 */
enum class CardType(val displayName: String, val issuer: String) {
    MANDIRI_EMONEY("e-Money", "Bank Mandiri"),
    BNI_TAPCASH("TapCash", "BNI"),
    BRI_BRIZZI("Brizzi", "BRI"),
    BCA_FLAZZ("Flazz", "BCA"),
    DKI_JAKCARD("JakCard", "Bank DKI"),
    KAI_KMT("KMT", "KAI Commuter"),
}

/** Hasil membaca kartu. `balanceIdr` null = jenis kartu dikenali tetapi saldo tidak terbaca. */
data class CardReading(
    val type: CardType,
    val balanceIdr: Long?,
    val note: String? = null,
)

/** Saluran perintah ke kartu (IsoDep / NfcF). Dipisah supaya bisa dites tanpa kartu. */
fun interface CardChannel {
    /** Kirim perintah, kembalikan respons mentah; boleh melempar IOException. */
    fun transceive(command: ByteArray): ByteArray
}

/** Saldo di atas ini dianggap salah baca (batas saldo uang elektronik BI = Rp20 juta). */
const val MAX_BALANCE_IDR = 20_000_000L

fun hex(text: String): ByteArray {
    val clean = text.replace(" ", "")
    return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it) }

/** Status ISO 7816 di dua byte terakhir. */
internal fun ByteArray.statusWord(): Int =
    if (size < 2) -1 else ((this[size - 2].toInt() and 0xFF) shl 8) or (this[size - 1].toInt() and 0xFF)

internal fun ByteArray.isIsoOk() = statusWord() == 0x9000

/** DESFire native (dibungkus ISO) sukses = 91 00. */
internal fun ByteArray.isDesfireOk() = statusWord() == 0x9100

/** Data respons tanpa status word. */
internal fun ByteArray.payload(): ByteArray = if (size >= 2) copyOfRange(0, size - 2) else ByteArray(0)

internal fun ByteArray.uintBigEndian(from: Int, length: Int): Long {
    var value = 0L
    for (i in from until from + length) value = (value shl 8) or (this[i].toLong() and 0xFF)
    return value
}

internal fun ByteArray.uintLittleEndian(from: Int, length: Int): Long {
    var value = 0L
    for (i in from + length - 1 downTo from) value = (value shl 8) or (this[i].toLong() and 0xFF)
    return value
}

internal fun plausible(balance: Long): Long? = balance.takeIf { it in 0..MAX_BALANCE_IDR }

/** SELECT berdasarkan AID (ISO 7816-4). */
internal fun selectAid(aid: ByteArray): ByteArray =
    byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, aid.size.toByte()) + aid + byteArrayOf(0x00)

/** Pembaca untuk kartu ISO-DEP (IsoDep). Mencoba tiap jenis kartu berurutan. */
object IsoDepCards {
    private val MANDIRI_AIDS = listOf(hex("A000000018300001"), hex("0000000000000001"))
    private val TAPCASH_AID = hex("112233445566")
    private val FLAZZ_GEN2_AID = hex("A0000000180F0000018001")
    private val FLAZZ_GEN1_AID = hex("A00000000386980701")
    private val JAKCARD_AID = "1TIC.ICASH01".toByteArray(Charsets.US_ASCII)

    fun read(channel: CardChannel): CardReading? =
        mandiri(channel) ?: tapCash(channel) ?: flazz(channel) ?: jakCard(channel) ?: brizzi(channel)

    private fun CardChannel.send(command: String): ByteArray = transceive(hex(command))

    internal fun mandiri(channel: CardChannel): CardReading? {
        if (MANDIRI_AIDS.none { channel.transceive(selectAid(it)).isIsoOk() }) return null
        // Rekaman 1 SFI 4: saldo big-endian di byte 12–15.
        val record = channel.send("00B2010400")
        if (record.isIsoOk() && record.payload().size >= 16) {
            plausible(record.payload().uintBigEndian(12, 4))?.let { return CardReading(CardType.MANDIRI_EMONEY, it) }
        }
        // Cadangan (kartu lama): saldo little-endian di byte 0–3.
        val balance = channel.send("00B500000A")
        if (balance.isIsoOk() && balance.payload().size >= 4) {
            plausible(balance.payload().uintLittleEndian(0, 4))?.let { return CardReading(CardType.MANDIRI_EMONEY, it) }
        }
        return CardReading(CardType.MANDIRI_EMONEY, null)
    }

    internal fun tapCash(channel: CardChannel): CardReading? {
        if (!channel.transceive(selectAid(TAPCASH_AID)).isIsoOk()) return null
        val response = channel.send("9032030000")
        val data = response.payload()
        val balance = if (response.isIsoOk() && data.size >= 5) plausible(data.uintBigEndian(2, 3)) else null
        return CardReading(CardType.BNI_TAPCASH, balance)
    }

    internal fun flazz(channel: CardChannel): CardReading? {
        if (channel.transceive(selectAid(FLAZZ_GEN2_AID)).isIsoOk()) {
            channel.send("00A40100020200")
            val response = channel.send("803200030400000000")
            val data = response.payload()
            val balance = if (response.isIsoOk() && data.size >= 4) plausible(data.uintBigEndian(1, 3)) else null
            return CardReading(CardType.BCA_FLAZZ, balance)
        }
        if (channel.transceive(selectAid(FLAZZ_GEN1_AID)).isIsoOk()) {
            return CardReading(CardType.BCA_FLAZZ, null, "Flazz generasi lama: saldo terenkripsi, cek di aplikasi BCA.")
        }
        return null
    }

    internal fun jakCard(channel: CardChannel): CardReading? {
        if (!channel.transceive(selectAid(JAKCARD_AID)).isIsoOk()) return null
        val response = channel.send("904C000004")
        val data = response.payload()
        val balance = if (response.isIsoOk() && data.size >= 4) plausible(data.uintBigEndian(0, 4)) else null
        return CardReading(CardType.DKI_JAKCARD, balance)
    }

    /** Brizzi (MIFARE DESFire): pilih aplikasi 010000, lalu GetValue file 0 tanpa autentikasi. */
    internal fun brizzi(channel: CardChannel): CardReading? {
        if (!channel.send("905A00000301000000").isDesfireOk()) return null
        val response = channel.send("906C0000010000")
        val data = response.payload()
        val balance = if (response.isDesfireOk() && data.size >= 4) plausible(data.uintLittleEndian(0, 4)) else null
        return CardReading(
            CardType.BRI_BRIZZI,
            balance,
            if (balance == null) "Saldo Brizzi butuh autentikasi kartu; cek di aplikasi BRImo." else null,
        )
    }
}

/** Pembaca KMT (FeliCa, NfcF): Read Without Encryption, layanan saldo 0x1017 blok 0. */
object FelicaCards {
    private const val READ_WITHOUT_ENCRYPTION: Byte = 0x06
    const val KMT_BALANCE_SERVICE = 0x1017

    /** Bingkai Read Without Encryption untuk satu layanan, satu blok. */
    fun readCommand(idm: ByteArray, serviceCode: Int, block: Int): ByteArray {
        val body = byteArrayOf(READ_WITHOUT_ENCRYPTION) + idm + byteArrayOf(
            0x01,
            (serviceCode and 0xFF).toByte(),
            (serviceCode shr 8 and 0xFF).toByte(),
            0x01,
            0x80.toByte(),
            block.toByte(),
        )
        return byteArrayOf((body.size + 1).toByte()) + body
    }

    fun read(channel: CardChannel, idm: ByteArray): CardReading {
        val response = channel.transceive(readCommand(idm, KMT_BALANCE_SERVICE, 0))
        // [len][07][IDm×8][status1][status2][jumlah blok][data 16 byte]
        val ok = response.size >= 29 && response[10].toInt() == 0 && response[11].toInt() == 0
        val balance = if (ok) plausible(response.uintLittleEndian(13, 4)) else null
        return CardReading(CardType.KAI_KMT, balance)
    }
}

enum class GateStatus { OK, BELOW_MINIMUM, NOT_ENOUGH_FOR_ROUTE, UNKNOWN }

/** Aturan gerbang (Blueprint §6.8): saldo minimal Rp5.000, dan cukup untuk tarif rute aktif. */
object GateCheck {
    const val MIN_BALANCE_IDR = 5_000L

    fun status(balanceIdr: Long?, routeFareIdr: Int?): GateStatus = when {
        balanceIdr == null -> GateStatus.UNKNOWN
        balanceIdr < MIN_BALANCE_IDR -> GateStatus.BELOW_MINIMUM
        routeFareIdr != null && balanceIdr < routeFareIdr -> GateStatus.NOT_ENOUGH_FOR_ROUTE
        else -> GateStatus.OK
    }
}
