package com.example.nazemka_withzero

import android.nfc.tech.MifareClassic
import android.util.Log
import com.example.nazemka_withzero.Utils.byteArrayToHexString
import java.io.IOException

object Writter {
    fun writeToSector(
        mfc: MifareClassic,
        sector: Int,
        block: Int,
        keyA: ByteArray?,
        keyB: ByteArray?,
        data: ByteArray,
        position: Int
    ) {
        try {
            // === УДАЛИЛИ УПРАВЛЕНИЕ СОЕДИНЕНИЕМ ===
            // Предполагается, что соединение уже установлено ВНЕШНЕЙ функцией (writeToTag)

            Log.d("WriteSector", "Аутентификация сектора $sector")

            val authA = mfc.authenticateSectorWithKeyA(sector, keyA)
            val authB = mfc.authenticateSectorWithKeyB(sector, keyB)

            if (authA || authB) {
                Log.d("WriteSector", "Чтение сектора $sector...")
                val sectorData = mfc.readBlock(sector * 4 + block)
                Log.d("WriteSector", "Сектор $sector: ${byteArrayToHexString(sectorData)}")

                System.arraycopy(data, 0, sectorData, position, data.size)

                if (!mfc.isConnected) { // Проверка ПЕРЕД writeBlock, но БЕЗ попытки подключения!
                    Log.e("WriteSector", "Нет соединения ПЕРЕД writeBlock (сектор ${sector}, блок ${block}) - ОШИБКА!")
                    throw IOException("Нет соединения перед writeBlock в writeToSector - ОШИБКА!")
                }
                mfc.writeBlock(sector * 4 + block, sectorData)
                //Utils.checkWrittedData(mfc, sector * 4 + block, data) // Можно раскомментировать
            } else {
                Log.e("WriteSector", "Не удалось аутентифицироваться с сектором $sector")
            }
        } catch (e: IOException) {
            Log.e("WriteSector", "Ошибка записи в сектор $sector", e)
            throw e // Пробрасываем исключение
        } finally {
            // === УДАЛИЛИ УПРАВЛЕНИЕ СОЕДИНЕНИЕМ ===
            // Блок finally теперь ПУСТОЙ - не закрываем соединение здесь!
            // Закрытие соединения должно быть только в Utils$NfcTagProcessor.writeToTag
        }
    }
}