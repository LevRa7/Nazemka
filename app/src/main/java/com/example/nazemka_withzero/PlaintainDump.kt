package com.example.nazemka_withzero

object PlaintainDump {
    val keys = mapOf(
        "4A" to hexStringToByteArray("E56AC127DD45"),
        "4B" to hexStringToByteArray("19FC84A3784B"),"4A1" to hexStringToByteArray("E56AC127DD45"),
        "4B1" to hexStringToByteArray("19FC84A3784B"),
        "5A" to hexStringToByteArray("77DABC9825E1"),
        "5B" to hexStringToByteArray("9764FEC3154A"),
        "0A" to hexStringToByteArray("FFFFFFFFFFFF"),
        "0B" to hexStringToByteArray("77EB29D16900"),
        "8A" to hexStringToByteArray("26973EA74321"),
        "8B" to hexStringToByteArray("D27058C6E2C7"),
        "0BAlter" to hexStringToByteArray("AAFFFFFFFFFF")
    )

    val sectors = mapOf(
        0 to mapOf(
            1 to hexStringToByteArray(
                "58943C780012345678000000000000"
            ),
            3 to hexStringToByteArray("FFFFFFFFFFFF7C378800AAFFFFFFFFFF")),
        4 to mapOf(
            2 to hexStringToByteArray("FC00EBFE70014504204E0001467290F3"),
            3 to hexStringToByteArray("E56AC127DD4548778B0019FC84A3784B")
        ),
        5 to mapOf(
            0 to hexStringToByteArray("00000000000030110000000000000000"), //удалил хэш в конце
            1 to hexStringToByteArray("00016C0A7100DB977771000000000000"),
            2 to hexStringToByteArray("00016C0A7100DB977771000000000000"),
            3 to hexStringToByteArray("77DABC9825E17F0788009764FEC3154A")
        ),
        8 to mapOf(
            0 to hexStringToByteArray("77B00F14E0250017090817090700FF7F"),
            1 to hexStringToByteArray("17090800000000000000000000000080"),
            3 to hexStringToByteArray("26973EA743217C378800D27058C6E2C7")
        ),
        9 to mapOf(
            0 to hexStringToByteArray("00000000FFFFFFFF0000000000FF00FF"),
            1 to hexStringToByteArray("00000000FFFFFFFF0000000000FF00FF"),
            2 to hexStringToByteArray("0A0000A9F5FFFF560A0000A900FF00FF"),
            3 to hexStringToByteArray("EB0A8FF88ADE4C378B00578A9ADA41E3")
        ),
        10 to mapOf(
            0 to hexStringToByteArray("01000000000000000000000000000000"),
            1 to hexStringToByteArray("0000000000000000000051881F8306D3"),
            3 to hexStringToByteArray("EA0FD73CB1497877880029C35FA068FB")
        ),
        11 to mapOf(
            0 to hexStringToByteArray("00000000FFFFFFFF0000000000FF00FF"),
            1 to hexStringToByteArray("00000000FFFFFFFF0000000000FF00FF"),
            3 to hexStringToByteArray("C76BF71A250948778B009BA241DB3F56")
        ),
        12 to mapOf(
            0 to hexStringToByteArray("910D00B500000000051802010D162900"),
            1 to hexStringToByteArray("00000296C29E2E964900000000000000"),
            2 to hexStringToByteArray("6C0A7100000082FE70015F5F5FAFD9A5"),
            3 to hexStringToByteArray("ACFFFFFFFFFF7877880071F3A315AD26")
        )
    )

    /**
     * Генерация данных для блока 1 сектора 0: [UID (4 байта)] + 00 + [tg_id (4 байта)] + 000000000000
     * @param uid UID в hex (8 символов)
     * @param tgId Telegram user id (число или строка)
     * @return ByteArray длиной 16 байт
     */
    fun makeSector0Block1(uid: String, tgId: String): ByteArray {
        val uidBytes = Utils.hexStringToByteArray(uid.padStart(8, '0').take(8))
        val tgIdInt = tgId.toLongOrNull() ?: 0L
        val tgIdBytes = ByteArray(4)
        for (i in 0..3) {
            tgIdBytes[3 - i] = ((tgIdInt shr (i * 8)) and 0xFF).toByte()
        }
        val block = ByteArray(16)
        System.arraycopy(uidBytes, 0, block, 0, 4)
        block[4] = 0x00
        System.arraycopy(tgIdBytes, 0, block, 5, 4)
        // Остальные байты уже нули
        return block
    }

    fun hexStringToByteArray(s: String): ByteArray {
        val len = s.length
        val data = ByteArray(len / 2)
        for (i in 0 until len step 2) {
            data[i / 2] = ((Character.digit(s[i], 16) shl 4) + Character.digit(s[i + 1], 16)).toByte()
        }
        return data
    }
}