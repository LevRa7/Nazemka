package com.example.nazemka_withzero

import android.nfc.tech.MifareClassic
import android.util.Log
import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom
import kotlin.experimental.inv

object GenBalance {

    var balanceInt = 0
    var lastPaymentInt = 0

    private fun writeValueBlock(byteArray: ByteArray, value: Int): ByteArray {
        val buffer = ByteBuffer.allocate(4).putInt(value).array()
        val invertedBytes = buffer.map { it.inv() }.toByteArray()
        val address = byteArrayOf(0, -1, 0, -1)
        val block = ByteArray(16)

        buffer.copyInto(block, 0, 0, 4)
        invertedBytes.copyInto(block, 4, 0, 4)
        buffer.copyInto(block, 8, 0, 4)
        address.copyInto(block, 12, 0, 4)

        byteArray.copyInto(block, 0, 0, block.size)
        return block
    }

    open class Result {
        lateinit var balance: ByteArray
        lateinit var lastPayment: ByteArray
    }

    fun generateBalance(): Result {
        val result = Result()
        val rand = SecureRandom()

        balanceInt = rand.nextInt((1000 - 300) + 1) + 300
        val number = balanceInt * 100
        val lastPayment = ((number / 50000) + 1) * 50000
        lastPaymentInt = lastPayment / 100

        val hex = number.toHexByteArray()
        val hexLastPayment = lastPayment.toHexByteArray()

        result.balance = hex.reversedArray()
        result.lastPayment = hexLastPayment.reversedArray()

        return result
    }

    private fun Int.toHexByteArray(): ByteArray {
        val hex = Integer.toHexString(this)
        return hex.padStart(8, '0').chunked(2)
            .map { it.toInt(16).toByte() }.toByteArray()
    }

    fun WriteMoneyToSector(
        mfc: MifareClassic,
        sectorIndex: Int,
        block: Int,
        keyA: ByteArray?,
        keyB: ByteArray?,
        data: ByteArray?
    ) {
        try {
            if (!mfc.isConnected) {
                Log.e("WriteSector", "Нет соединения с меткой перед началом WriteMoneyToSector")
                throw IOException("Нет соединения с меткой перед началом WriteMoneyToSector")
            }

            Log.d("WriteSector", "Аутентификация в секторе $sectorIndex")
            Log.d("WriteSector", "Аутентификация в секторе $sectorIndex, ключ A: ${Utils.byteArrayToHexString(keyA!!)}")
            Log.d("WriteSector", "Аутентификация в секторе $sectorIndex, ключ B: ${Utils.byteArrayToHexString(keyB!!)}")

            val authA = mfc.authenticateSectorWithKeyA(sectorIndex, keyA)
            val authB = mfc.authenticateSectorWithKeyB(sectorIndex, keyB)

            if (!authA && !authB) {
                Log.e("WriteSector", "Не удалось аутентифицироваться с сектором $sectorIndex ни одним из ключей")
                throw IOException("Не удалось аутентифицироваться с сектором $sectorIndex")
            }

            Log.d("WriteSector", "Чтение сектора $sectorIndex...")
            val byteBuffer = ByteBuffer.wrap(data)
            val balanceInt = byteBuffer.getInt()

            // Создаем value block
            val buffer = ByteBuffer.allocate(4).putInt(balanceInt).array()
            val invertedBytes = buffer.map { it.inv() }.toByteArray()
            val address = byteArrayOf(0, -1, 0, -1)
            val sectorDataUpd = ByteArray(16)

            buffer.copyInto(sectorDataUpd, 0, 0, 4)
            invertedBytes.copyInto(sectorDataUpd, 4, 0, 4)
            buffer.copyInto(sectorDataUpd, 8, 0, 4)
            address.copyInto(sectorDataUpd, 12, 0, 4)

            if (!mfc.isConnected) {
                Log.e("WriteSector", "Нет соединения с меткой перед записью в сектор $sectorIndex, блок $block")
                throw IOException("Нет соединения с меткой перед записью в сектор $sectorIndex, блок $block")
            }
            mfc.writeBlock(sectorIndex * 4 + block, sectorDataUpd)

            // Проверка записи
            if (!mfc.isConnected) {
                Log.e("WriteSector", "Нет соединения с меткой перед проверочным чтением сектора $sectorIndex, блока $block")
                throw IOException("Нет соединения с меткой перед проверочным чтением сектора $sectorIndex, блока $block")
            }
            val verificationData = mfc.readBlock(sectorIndex * 4 + block)
            if (!sectorDataUpd.contentEquals(verificationData)) {
                Log.e("WriteSector", "Ошибка верификации для сектора $sectorIndex, блока $block")
                throw IOException("Ошибка верификации данных")
            }
        } catch (e: IOException) {
            Log.e("WriteSector", "Ошибка записи в сектор $sectorIndex", e)
            throw e
        }
    }
}