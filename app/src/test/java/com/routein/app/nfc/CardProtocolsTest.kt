package com.routein.app.nfc

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Kartu tiruan: perintah (hex) → respons (hex); perintah lain → 6A82 (file tidak ada). */
private class FakeCard(private val responses: Map<String, String>) : CardChannel {
    val sent = ArrayList<String>()
    override fun transceive(command: ByteArray): ByteArray {
        val key = command.toHex()
        sent += key
        return hex(responses[key] ?: "6A82")
    }
}

private fun select(aidHex: String) = selectAid(hex(aidHex)).toHex()

class CardProtocolsTest {
    @Test
    fun mandiriReadsBigEndianBalanceFromRecord() {
        // 50.000 = 0x0000C350 di byte 12–15.
        val record = "00".repeat(12) + "0000C350" + "0000" + "9000"
        val card = FakeCard(mapOf(select("A000000018300001") to "9000", "00B2010400" to record))
        assertEquals(CardReading(CardType.MANDIRI_EMONEY, 50_000), IsoDepCards.read(card))
    }

    @Test
    fun mandiriLegacyFallsBackToLittleEndian() {
        // 12.500 = 0x30D4 → little-endian D4 30 00 00.
        val card = FakeCard(
            mapOf(select("0000000000000001") to "9000", "00B500000A" to "D4300000" + "00".repeat(6) + "9000"),
        )
        assertEquals(CardReading(CardType.MANDIRI_EMONEY, 12_500), IsoDepCards.read(card))
    }

    @Test
    fun tapCashReads24BitBigEndian() {
        // 123.456 = 0x01E240 di byte 2–4.
        val card = FakeCard(mapOf(select("112233445566") to "9000", "9032030000" to "000001E240" + "00".repeat(11) + "9000"))
        assertEquals(CardReading(CardType.BNI_TAPCASH, 123_456), IsoDepCards.read(card))
    }

    @Test
    fun flazzGen2AndGen1() {
        val gen2 = FakeCard(
            mapOf(
                select("A0000000180F0000018001") to "9000",
                "00A40100020200" to "9000",
                "803200030400000000" to "00007530" + "9000", // 30.000 di byte 1–3
            ),
        )
        assertEquals(CardReading(CardType.BCA_FLAZZ, 30_000), IsoDepCards.read(gen2))

        val gen1 = FakeCard(mapOf(select("A00000000386980701") to "9000"))
        val reading = IsoDepCards.read(gen1)!!
        assertEquals(CardType.BCA_FLAZZ, reading.type)
        assertNull(reading.balanceIdr)
    }

    @Test
    fun jakCardReadsBigEndian() {
        val aid = "1TIC.ICASH01".toByteArray().toHex()
        val card = FakeCard(mapOf(select(aid) to "9000", "904C000004" to "00004E20" + "9000")) // 20.000
        assertEquals(CardReading(CardType.DKI_JAKCARD, 20_000), IsoDepCards.read(card))
    }

    @Test
    fun brizziUsesDesfireStatusAndLittleEndian() {
        val card = FakeCard(mapOf("905A00000301000000" to "9100", "906C0000010000" to "409C0000" + "9100")) // 40.000
        assertEquals(CardReading(CardType.BRI_BRIZZI, 40_000), IsoDepCards.read(card))

        val locked = FakeCard(mapOf("905A00000301000000" to "9100", "906C0000010000" to "91AE"))
        val reading = IsoDepCards.read(locked)!!
        assertNull(reading.balanceIdr)
        assertEquals(CardType.BRI_BRIZZI, reading.type)
    }

    @Test
    fun unknownCardReturnsNullAndNeverWrites() {
        val card = FakeCard(emptyMap())
        assertNull(IsoDepCards.read(card))
        // Hanya SELECT (A4), READ RECORD/BINARY, dan perintah baca saldo; tidak ada tulis/top-up.
        val writeIns = setOf("D6", "DC", "E2", "3D", "54")
        card.sent.forEach { assert(it.substring(2, 4) !in writeIns) { it } }
    }

    @Test
    fun implausibleBalanceIsRejected() {
        val record = "00".repeat(12) + "7FFFFFFF" + "0000" + "9000"
        val card = FakeCard(mapOf(select("A000000018300001") to "9000", "00B2010400" to record, "00B500000A" to "6A82"))
        assertEquals(CardReading(CardType.MANDIRI_EMONEY, null), IsoDepCards.read(card))
    }

    @Test
    fun kmtFelicaFrameAndBalance() {
        val idm = hex("0102030405060708")
        val command = FelicaCards.readCommand(idm, FelicaCards.KMT_BALANCE_SERVICE, 0)
        assertArrayEquals(hex("10060102030405060708011710018000"), command)

        // [1D][07][IDm][00 00][01][data: 18.000 = 0x4650 little-endian 50 46 00 00 ...]
        val response = hex("1D07" + "0102030405060708" + "0000" + "01" + "50460000" + "00".repeat(12))
        assertEquals(CardReading(CardType.KAI_KMT, 18_000), FelicaCards.read({ response }, idm))

        val error = hex("0C07" + "0102030405060708" + "01A6")
        assertNull(FelicaCards.read({ error }, idm).balanceIdr)
    }

    @Test
    fun gateCheck() {
        assertEquals(GateStatus.OK, GateCheck.status(50_000, routeFareIdr = 3_500))
        assertEquals(GateStatus.BELOW_MINIMUM, GateCheck.status(4_000, routeFareIdr = null))
        assertEquals(GateStatus.NOT_ENOUGH_FOR_ROUTE, GateCheck.status(8_000, routeFareIdr = 10_000))
        assertEquals(GateStatus.UNKNOWN, GateCheck.status(null, routeFareIdr = 3_500))
    }
}
