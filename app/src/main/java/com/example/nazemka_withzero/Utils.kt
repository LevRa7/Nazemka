package com.example.nazemka_withzero

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.nfc.Tag
import android.nfc.tech.MifareClassic
import android.provider.Settings
import android.util.Log
import android.widget.TextView
import android.widget.Toast
import com.example.nazemka_withzero.GenBalance.generateBalance
import com.example.nazemka_withzero.PlaintainDump.keys
import com.example.nazemka_withzero.Writter.writeToSector
import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom
import kotlin.experimental.inv
import kotlin.experimental.xor
import android.view.LayoutInflater
import androidx.core.content.ContextCompat
import java.io.File
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object Utils {
    /**
     * Флаг для отслеживания ошибок при записи данных.
     */
    var errorCheckWrittedData = false
    /**
     * Переменная для хранения сгенерированного случайного UID.
     */
    var randUID: ByteArray? = null
    /**
     * Переменная для хранения ключа аутентификации B.
     */
    var authKeyB: ByteArray? = null

    data class TagReadResult(val balance: String, val uid: String?)

    /**
     * Класс данных для представления информации о секторе NFC-метки.
     *
     * @property sector Сектор метки.
     * @property block Блок внутри сектора.
     * @property keyA Ключ аутентификации A.
     * @property keyB Ключ аутентификации B.
     * @property data Данные для записи в блок.
     * @property position Позиция данных в блоке (смещение).
     */
    data class SectorData(
        val sector: Int,
        val block: Int,
        val keyA: ByteArray,
        val keyB: ByteArray,
        val data: ByteArray,
        val position: Int

    )

    /**
     * Функция преобразования массива байтов в шестнадцатеричную строку.
     *
     * @param bytes Массив байтов для преобразования.
     * @return Шестнадцатеричная строка, представляющая массив байтов.
     */
    fun byteArrayToHexString(bytes: ByteArray): String {
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Функция преобразования шестнадцатеричной строки в массив байтов.
     *
     * @param s Шестнадцатеричная строка для преобразования.
     * @return Массив байтов, полученный из шестнадцатеричной строки.
     */
    fun hexStringToByteArray(s: String): ByteArray {
        val len = s.length
        val data = ByteArray(len / 2)
        for (i in 0 until len step 2) {
            val firstDigit = Character.digit(s[i], 16)
            val secondDigit = Character.digit(s[i + 1], 16)
            data[i / 2] = ((firstDigit shl 4) + secondDigit).toByte()
        }
        return data
    }

    /**
     * Функция инвертирования и обратного преобразования UID.
     *
     * @param uid Шестнадцатеричная строка UID.
     * @return Инвертированный и обратный UID в виде шестнадцатеричной строки.
     */
    fun invertAndReverseUid(uid: String): String {
        val bytes = hexStringToByteArray(uid)
        val invertedBytes = bytes.map { it.inv() }.toByteArray()
        val reversedInvertedBytes = invertedBytes.reversed().toByteArray()
        return byteArrayToHexString(reversedInvertedBytes)
    }

    /**
     * Класс для обработки NFC-меток.
     *
     * @property context Контекст приложения.
     */
    class NfcTagProcessor(
        private val context: Context
    ) {

        private fun log(message: String, onLog: (String) -> Unit) {
            Log.d("NfcTagProcessor", message)
            (context as? MainActivity)?.runOnUiThread {
                onLog(message)
            }
        }

        /**
         * Функция чтения UID из NFC-метки.
         *
         * @param tag Объект Tag, представляющий NFC-метку.
         * @return UID метки в виде шестнадцатеричной строки.
         */
        fun readUID(tag: Tag): String {
            return byteArrayToHexString(tag.id)
        }

        /**
         * Функция чтения баланса с NFC-метки Mifare Classic.
         *
         * @param mfc Объект MifareClassic для взаимодействия с меткой.
         * @return Баланс в рублях в виде строки, или количество поездок, если баланс 0₽, или "N/A ₽", если чтение не удалось.
         */
        fun readBalance(mfc: MifareClassic): String {
            // Очистка текстового поля баланса на UI потоке
            (context as? MainActivity)?.runOnUiThread {
                val textBalance = (context as? MainActivity)?.findViewById<TextView>(R.id.textBalance)
                if (!textBalance?.text.isNullOrEmpty()) {
                    textBalance?.text = ""
                }
            }
            // Аутентификация сектора 4 ключами A и B
            if (mfc.authenticateSectorWithKeyA(4, keys["4A"]) && mfc.authenticateSectorWithKeyB(4, keys["4B"])) {
                // Чтение блока 0 сектора 4 (блок баланса)
                val balanceBlock = mfc.readBlock(4 * 4 + 0)

                // Извлечение первых 4 байтов баланса и реверс порядка байтов
                val balanceBytes = balanceBlock.copyOfRange(0, 4).reversedArray()

                // Преобразование байтов в целое число (баланс в копейках)
                val balanceInt = ByteBuffer.wrap(balanceBytes).int

                // Конвертация в рубли
                val balanceInRubles = (balanceInt / 100).toString()

                // Если баланс равен 0, пытаемся прочитать количество поездок
                if (balanceInRubles == "0") {
                    val tripsCount = readTripsCount(mfc)
                    if (tripsCount > 0) {
                        // Обновление UI с отображением количества поездок
                        (context as? MainActivity)?.runOnUiThread {
                            val textBalance = (context as? MainActivity)?.findViewById<TextView>(R.id.textBalance)
                            textBalance?.hint = "${tripsCount}шт"
                            textBalance?.visibility = android.view.View.INVISIBLE
                        }
                        return "${tripsCount}шт"
                    }
                }

                // Обновление UI с отображением баланса
                (context as? MainActivity)?.runOnUiThread {
                    val textBalance = (context as? MainActivity)?.findViewById<TextView>(R.id.textBalance)
                    textBalance?.hint = "$balanceInRubles₽"
                    textBalance?.visibility = android.view.View.INVISIBLE
                }

                return "$balanceInRubles₽"
            } else {
                // Отображение "N/A ₽" в случае ошибки аутентификации или чтения
                (context as? MainActivity)?.runOnUiThread {
                    val textBalance = (context as? MainActivity)?.findViewById<TextView>(R.id.textBalance)
                    textBalance?.text = "N/A ₽"
                    textBalance?.visibility = android.view.View.VISIBLE
                }
                return "N/A ₽"
            }
        }

        /**
         * Функция чтения количества поездок с NFC-метки.
         * Читает данные из блока 0 сектора 4 и извлекает количество поездок.
         *
         * @param mfc Объект MifareClassic для взаимодействия с меткой.
         * @return Количество поездок или 0, если не удалось прочитать.
         */
        private fun readTripsCount(mfc: MifareClassic): Int {
            try {
                // Читаем блок 0 сектора 4 (тот же блок, где хранится баланс)
                val balanceBlock = mfc.readBlock(4 * 4 + 0)
                
                // Извлекаем первый байт, который содержит количество поездок
                // Формат данных: XX000000YYFFFFFFXX00000000FF00FF
                // где XX - количество поездок в hex
                val tripsCountByte = balanceBlock[0]
                
                // Конвертируем байт в число
                val tripsCount = tripsCountByte.toInt() and 0xFF
                
                Log.d("ReadTrips", "Прочитано количество поездок: $tripsCount")
                
                return tripsCount
            } catch (e: Exception) {
                Log.e("ReadTrips", "Ошибка при чтении количества поездок: ${e.message}", e)
                return 0
            }
        }

        fun readTagData(mfc: MifareClassic): TagReadResult {
            val balance = readBalance(mfc)
            val uid = readUid(mfc)
            return TagReadResult(balance, uid)
        }

        private fun readUid(mfc: MifareClassic): String? {
            return try {
                // Аутентификация для чтения UID уже должна быть выполнена,
                // так как ключи для сектора 0 определяются в writeToTag.
                // Здесь мы просто читаем блок.
                if (mfc.authenticateSectorWithKeyA(0, MifareClassic.KEY_DEFAULT) || mfc.authenticateSectorWithKeyB(0, MifareClassic.KEY_DEFAULT)) {
                    val block0 = mfc.readBlock(0)
                    val uidBytes = block0.copyOfRange(0, 4)
                    return byteArrayToHexString(uidBytes).uppercase()
                }

                if (authKeyB != null && mfc.authenticateSectorWithKeyB(0, authKeyB!!)) {
                    val block0 = mfc.readBlock(0)
                    val uidBytes = block0.copyOfRange(0, 4)
                    return byteArrayToHexString(uidBytes).uppercase()
                }

                if (mfc.authenticateSectorWithKeyA(0, keys["0A"]!!)) {
                    val block0 = mfc.readBlock(0)
                    val uidBytes = block0.copyOfRange(0, 4)
                    return byteArrayToHexString(uidBytes).uppercase()
                }

                Log.e("ReadUID", "Не удалось аутентифицироваться с сектором 0 для чтения UID")
                null
            } catch (e: Exception) {
                Log.e("ReadUID", "Ошибка при чтении UID: ${e.message}", e)
                null
            }
        }

        /**
         * Функция отображения сообщений Toast.
         *
         * @param message Текст сообщения для отображения.
         */
        fun showToast(message: String) {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }

        /**
         * Проверка ключа B сектора 0.
         * Убеждается, что ключ B сектора 0 является 0B или 0BAlter.
         *
         * @param mfc Объект MifareClassic для взаимодействия с меткой.
         * @param onLog Функция для логирования.
         * @return true если ключ B корректен, false в противном случае.
         */
        private fun checkSector0KeyB(mfc: MifareClassic, onLog: (String) -> Unit): Boolean {
            try {
                log("Проверка ключа B сектора 0...", onLog)
                
                // Пробуем аутентифицироваться с ключом 0B
                if (mfc.authenticateSectorWithKeyB(0, keys["0B"]!!)) {
                    log("Ключ B сектора 0: 0B (корректный)", onLog)
                    return true
                }
                
                // Пробуем аутентифицироваться с ключом 0BAlter
                if (mfc.authenticateSectorWithKeyB(0, keys["0BAlter"]!!)) {
                    log("Ключ B сектора 0: 0BAlter (корректный)", onLog)
                    return true
                }
                
                log("ОШИБКА: Ключ B сектора 0 не является 0B или 0BAlter", onLog)
                return false
                
            } catch (e: Exception) {
                log("Ошибка при проверке ключа B сектора 0: ${e.message}", onLog)
                return false
            }
        }

        /**
         * Функция записи тарифа 90мин на NFC-метку.
         *
         * @param tag Объект Tag, представляющий NFC-метку.
         * @param isNewCard Флаг, указывающий, является ли карта новой/пустой.
         * @return Возвращает строку с записанным балансом в случае успеха, или null в случае ошибки.
         */
        fun write90minTariffToTag(tag: Tag, isNewCard: Boolean, onLog: (String) -> Unit): Pair<String?, String?> {
            val mfc = MifareClassic.get(tag)
            var writtenBalanceStr: String? = null
            var newUid: String? = null

            try {
                if (!mfc.isConnected) {
                    mfc.connect()
                    log("Подключено к карте для записи тарифа 90мин...", onLog)
                }
                if (!mfc.isConnected) {
                    throw IOException("Не удалось подключиться к метке")
                }

                log("Определение ключа аутентификации...", onLog)
                authKeyB = if (isNewCard) {
                    keys["4A"]
                } else {
                    keys["4B"]
                }
                if (!mfc.authenticateSectorWithKeyB(0, authKeyB!!)) {
                    authKeyB = keys["0BAlter"]
                    log("Стандартный ключ B не подошел, используется альтернативный.", onLog)
                } else {
                    log("Ключ B определен успешно.", onLog)
                }

                if (isNewCard) {
                    log("Обнаружена пустая или новая карта. Запись полного дампа...", onLog)
                    var dumpWritten = false
                    try {
                        dumpWritten = writeFullDumpWithDefaultKey(mfc, onLog)
                    } catch (e: Exception) {
                        log("Ошибка при записи с ключом 0A: ${e.message}", onLog)
                    }
                    if (!dumpWritten) {
                        try {
                            dumpWritten = writeFullDumpWithDumpKeys(mfc, onLog)
                        } catch (e: Exception) {
                            log("Ошибка при записи с ключами из дампа: ${e.message}", onLog)
                        }
                    }
                    if (!dumpWritten) {
                        throw IOException("КРИТИЧЕСКАЯ ОШИБКА: Не удалось записать полный дамп")
                    }
                    log("Дамп успешно записан. Запись максимального числа поездок...", onLog)
                    
                    writtenBalanceStr = write90minTariffData(mfc, onLog)
                    // НЕ перезаписываем UID и сектор 0 в режиме автозаписи
                    log("Запись максимального числа поездок завершена (UID не изменяется).", onLog)
                } else {
                    log("Карта уже содержит данные. Обновление максимальным числом поездок...", onLog)
                    
                    writtenBalanceStr = write90minTariffData(mfc, onLog)
                    // НЕ перезаписываем UID и сектор 0 в режиме автозаписи
                    log("Запись максимального числа поездок завершена (UID не изменяется).", onLog)
                }

                // В режиме автозаписи не изменяем UID, возвращаем null
                newUid = null
                log("Запись максимального числа поездок успешно завершена (UID не изменен).", onLog)

            } catch (e: Exception) {
                log("КРИТИЧЕСКАЯ ОШИБКА в write90minTariffToTag: ${e.message}", onLog)
                Log.e("NFC-Debug", "Критическая ошибка в write90minTariffToTag", e)
            } finally {
                if (mfc.isConnected) {
                    try {
                        mfc.close()
                    } catch (e: IOException) {
                        Log.e("NFC-Debug", "Ошибка при закрытии mfc в finally блоке write90minTariffToTag: ${e.message}")
                    }
                }
            }
            return Pair(writtenBalanceStr, newUid)
        }

        /**
         * Функция записи данных на NFC-метку.
         *
         * @param tag Объект Tag, представляющий NFC-метку.
         * @param isNewCard Флаг, указывающий, является ли карта новой/пустой.
         * @return Возвращает строку с записанным балансом в случае успеха, или null в случае ошибки.
         */
        fun writeToTag(tag: Tag, isNewCard: Boolean, onLog: (String) -> Unit): Pair<String?, String?> {
            val mfc = MifareClassic.get(tag)
            var writtenBalanceStr: String? = null
            var newUid: String? = null

            try {
                if (!mfc.isConnected) {
                    mfc.connect()
                    log("Подключено к карте...", onLog)
                }
                if (!mfc.isConnected) {
                    throw IOException("Не удалось подключиться к метке")
                }

                val balanceTextView = (context as? MainActivity)?.findViewById<TextView>(R.id.textBalance)
                val balanceText = balanceTextView?.text?.toString() ?: ""

                log("Определение ключа аутентификации...", onLog)
                authKeyB = if (isNewCard) {
                    keys["0A"]
                } else {
                    keys["0B"]
                }
                if (!mfc.authenticateSectorWithKeyB(0, authKeyB!!)) {
                    authKeyB = keys["0BAlter"]
                    log("Стандартный ключ B не подошел, используется альтернативный.", onLog)
                } else {
                    log("Ключ B определен успешно.", onLog)
                }

                if (isNewCard) {
                    log("Обнаружена пустая или новая карта. Запись полного дампа...", onLog)
                    var dumpWritten = false
                    try {
                        dumpWritten = writeFullDumpWithDefaultKey(mfc, onLog)
                    } catch (e: Exception) {
                        log("Ошибка при записи с ключом 0A: ${e.message}", onLog)
                    }
                    if (!dumpWritten) {
                        try {
                            dumpWritten = writeFullDumpWithDumpKeys(mfc, onLog)
                        } catch (e: Exception) {
                            log("Ошибка при записи с ключами из дампа: ${e.message}", onLog)
                        }
                    }
                    if (!dumpWritten) {
                        throw IOException("КРИТИЧЕСКАЯ ОШИБКА: Не удалось записать полный дамп")
                    }
                    log("Дамп успешно записан. Запись основных данных...", onLog)
                    
                    // Проверка ключа B сектора 0 перед записью основных данных
                    if (!checkSector0KeyB(mfc, onLog)) {
                        throw IOException("КРИТИЧЕСКАЯ ОШИБКА: Неверный ключ B сектора 0")
                    }
                    
                    writtenBalanceStr = writeMainData(mfc, onLog)
                    log("Запись сектора 0...", onLog)
                    writeSector0Last(mfc, onLog)
                } else {
                    log("Карта уже содержит данные. Обновление...", onLog)
                    
                    // Проверка ключа B сектора 0 перед записью основных данных
                    if (!checkSector0KeyB(mfc, onLog)) {
                        throw IOException("КРИТИЧЕСКАЯ ОШИБКА: Неверный ключ B сектора 0")
                    }
                    
                    writtenBalanceStr = writeMainData(mfc, onLog)
                    log("Запись сектора 0...", onLog)
                    writeSector0Last(mfc, onLog)
                }

                // После записи UID карта "теряется". Не читаем, а возвращаем сгенерированный UID.
                newUid = if (randUID != null) byteArrayToHexString(randUID!!).uppercase() else null
                log("Запись успешно завершена. Новый UID: $newUid", onLog)

            } catch (e: Exception) {
                log("КРИТИЧЕСКАЯ ОШИБКА в writeToTag: ${e.message}", onLog)
                Log.e("NFC-Debug", "Критическая ошибка в writeToTag", e)
            } finally {
                if (mfc.isConnected) {
                    try {
                        mfc.close()
                    } catch (e: IOException) {
                        Log.e("NFC-Debug", "Ошибка при закрытии mfc в finally блоке writeToTag: ${e.message}")
                    }
                }
            }
            return Pair(writtenBalanceStr, newUid)
        }

        private fun writeFullDumpWithDefaultKey(mfc: MifareClassic, onLog: (String) -> Unit): Boolean {
            try {
                // Используем стандартный ключ (0A) для всех секторов
                val defaultKey = MifareClassic.KEY_DEFAULT

                // Проверяем, подходит ли ключ 0A для первого сектора
                if (!mfc.authenticateSectorWithKeyA(0, defaultKey)) {
                    log("Ключ 0A не подошел, пробуем альтернативный метод", onLog)
                    return false
                }
                log("Аутентификация с ключом по-умолчанию успешна.", onLog)

                // Перебор всех секторов
                for (sector in 0 until mfc.sectorCount) {
                    try {
                        // Аутентификация с использованием стандартного ключа
                        if (mfc.authenticateSectorWithKeyA(sector, defaultKey)) {
                            // Запись данных из дампа для каждого блока в секторе
                            for (block in 0 until 4) {
                                val blockData = PlaintainDump.sectors[sector]?.get(block)
                                if (blockData != null) {
                                    try {
                                        log("Запись сектора $sector, блока $block...", onLog)
                                        Writter.writeToSector(
                                            mfc,
                                            sector,
                                            block,
                                            defaultKey,
                                            defaultKey,
                                            blockData,
                                            0
                                        )
                                    } catch (e: IOException) {
                                        log("Ошибка записи блока $block в секторе $sector: ${e.message}", onLog)
                                        return false
                                    }
                                }
                            }
                        } else {
                            log("Не удалось аутентифицироваться с сектором $sector", onLog)
                            return false
                        }
                    } catch (e: Exception) {
                        log("Ошибка при работе с сектором $sector: ${e.message}", onLog)
                        return false
                    }
                }
                return true
            } catch (e: Exception) {
                log("Ошибка при записи полного дампа: ${e.message}", onLog)
                return false
            }
        }

        private fun writeFullDumpWithDumpKeys(mfc: MifareClassic, onLog: (String) -> Unit): Boolean {
            try {
                var success = false
                log("Попытка записи дампа с ключами из дампа...", onLog)
                // Перебор всех секторов
                for (sector in 0 until mfc.sectorCount) {
                    try {
                        // Получаем ключи из дампа для текущего сектора
                        val sectorKeyA = PlaintainDump.sectors[sector]?.get(3)?.copyOfRange(0, 6)
                        val sectorKeyB = PlaintainDump.sectors[sector]?.get(3)?.copyOfRange(10, 16)

                        if (sectorKeyA != null && sectorKeyB != null) {
                            // Пробуем аутентификацию с обоими ключами
                            val authenticated = mfc.authenticateSectorWithKeyA(sector, sectorKeyA) ||
                                    mfc.authenticateSectorWithKeyB(sector, sectorKeyB)

                            if (authenticated) {
                                log("Аутентификация сектора $sector успешна", onLog)
                                // Запись данных из дампа для каждого блока в секторе
                                for (block in 0 until 4) {
                                    val blockData = PlaintainDump.sectors[sector]?.get(block)
                                    if (blockData != null) {
                                        try {
                                            log("Запись сектора $sector, блока $block...", onLog)
                                            Writter.writeToSector(
                                                mfc,
                                                sector,
                                                block,
                                                sectorKeyA,
                                                sectorKeyB,
                                                blockData,
                                                0
                                            )
                                            success = true
                                        } catch (e: IOException) {
                                            log("Ошибка записи блока $block в секторе $sector: ${e.message}", onLog)
                                            continue
                                        }
                                    }
                                }
                            } else {
                                log("Не удалось аутентифицироваться с сектором $sector используя ключи из дампа", onLog)
                            }
                        }
                    } catch (e: Exception) {
                        log("Ошибка при работе с сектором $sector: ${e.message}", onLog)
                        continue
                    }
                }
                return success
            } catch (e: Exception) {
                log("Ошибка при записи полного дампа с ключами из дампа: ${e.message}", onLog)
                return false
            }
        }

        /**
         * Модифицированный метод замены ключа 0BAlter.
         *
         * @param mfc Объект MifareClassic для взаимодействия с меткой.
         */
        private fun replaceKey0BAlter(mfc: MifareClassic) {
            try {
                // Подключение к метке, если соединение не установлено
                if (!mfc.isConnected) {
                    mfc.connect()
                }

                // Получение текущего значения баланса из TextView
                val balanceTextView = (context as? MainActivity)?.findViewById<TextView>(R.id.textBalance)
                val balanceText = balanceTextView?.text?.toString() ?: ""

                // Определение ключа B для аутентификации в зависимости от значения баланса
                authKeyB = if (balanceText == "N/A0070₽") {
                    keys["0A"]  // Использовать ключ 0A, если баланс "N/A0070₽"
                } else {
                    keys["0B"]  // Использовать стандартный ключ 0B
                }
                // Если аутентификация с выбранным ключом B не удалась, использовать ключ 0BAlter
                if (!mfc.authenticateSectorWithKeyB(0, authKeyB!!)) {
                    authKeyB = keys["0BAlter"]
                }

                // **Упрощенная аутентификация - используем authKeyB, установленный в writeToTag**
                val authA = mfc.authenticateSectorWithKeyA(0, keys["0A"]!!)
                val authB = mfc.authenticateSectorWithKeyB(0, authKeyB!!) // **Используем authKeyB**

                if (authA || authB) {
                    val sector0Block3: ByteArray = mfc.readBlock(3)
                    val sector0AKey: ByteArray? = keys["0A"]
                    // Копирование ключей A и B в блок контроля доступа
                    if (sector0AKey != null && authKeyB != null) { // **Используем authKeyB**
                        System.arraycopy(sector0AKey, 0, sector0Block3, 0, 6)
                        System.arraycopy(authKeyB, 0, sector0Block3, 10, 6) // **Используем authKeyB**
                    }
                    // Запись измененного блока контроля доступа в сектор 0
                    writeToSector(mfc, 0, 3, keys["0A"]!!, authKeyB!!, sector0Block3, 0) // **Используем authKeyB**
                } else {
                    Log.e("WriteSector", "Не удалось аутентифицироваться с сектором 0 в replaceKey0BAlter") // Уточненное сообщение лога
                }
            } catch (e: IOException) {
                Log.e("WriteSector", "Ошибка записи в сектор 0 в replaceKey0BAlter", e) // Уточненное сообщение лога
            } finally {
                // Блок finally для гарантированного закрытия соединения с меткой
                if (mfc.isConnected) {
                    try {
                        mfc.close() // Закрытие соединения
                    } catch (e: IOException) {
                        Log.e("WriteSector", "Ошибка закрытия тега", e)
                    }
                }
            }
        }

        /**
         * Запись дампа "Подорожника" на пустую NFC-метку.
         *
         * @param mfc Объект MifareClassic для взаимодействия с меткой.
         */
        private fun writeFuLLDump(mfc: MifareClassic) {
            // Перебор секторов и блоков из дампа PlaintainDump
            for ((sector, blocks) in PlaintainDump.sectors) {
                for ((block, value) in blocks) {
                    // Запись каждого блока в соответствующий сектор
                    Writter.writeToSector(
                        mfc,
                        sector,
                        block,
                        MifareClassic.KEY_DEFAULT, // Используются ключи по умолчанию для записи дампа
                        MifareClassic.KEY_DEFAULT,
                        value,
                        0
                    )
                }
            }
        }

        /**
         * Запись данных тарифа 90мин на NFC-метку.
         *
         * @param mfc Объект MifareClassic для взаимодействия с меткой.
         * @return Возвращает строку с записанным балансом в рублях.
         */
                private fun write90minTariffData(mfc: MifareClassic, onLog: (String) -> Unit): String {
            try {
                // Данные для максимального числа поездок (5шт) из селектора кнопки 90
                val block0Data = hexStringToByteArray("05000000FAFFFFFF0500000000FF00FF")
                val block1Data = hexStringToByteArray("05000000FAFFFFFF0500000000FF00FF")
                val block2Data = hexStringToByteArray("F90011577C017C08000000BD073F527A")

                try {
                    // Запись данных максимального числа поездок в сектор 4
                    log("Запись максимального числа поездок (5шт) в сектор 4...", onLog)
                    writeToSector(mfc, 4, 0, keys["4A"]!!, keys["4B"]!!, block0Data, 0)
                    writeToSector(mfc, 4, 1, keys["4A"]!!, keys["4B"]!!, block1Data, 0)
                    writeToSector(mfc, 4, 2, keys["4A"]!!, keys["4B"]!!, block2Data, 0)

                    log("Максимальное число поездок (5шт) записано успешно.", onLog)
                    return "5шт"
                } catch (e: IOException) {
                    log("Ошибка при записи максимального числа поездок: ${e.message}", onLog)
                    // Логируем ошибку записи в систему отчетов
                    try {
                        ErrorLogger(context).logError("IOException при записи максимального числа поездок на карту", e, isCritical = false)
                    } catch (logError: Exception) {
                        Log.e("ErrorLogger", "Ошибка при логировании", logError)
                    }
                    throw e
                }
            } catch (e: Exception) {
                log("Ошибка при записи максимального числа поездок: ${e.message}", onLog)
                throw e
            }
        }

        /**
         * Запись основных данных на NFC-метку (баланс, даты и т.д.).
         *
         * @param mfc Объект MifareClassic для взаимодействия с меткой.
         * @return Возвращает строку с записанным балансом в рублях.
         */
        private fun writeMainData(mfc: MifareClassic, onLog: (String) -> Unit): String {
            try {
                val result: GenBalance.Result = generateBalance()
                GenAppDate.generateMinutesFromDateTime()
                val dateLastPayment: ByteArray = GenAppDate.now(GenAppDate.Companion.AppDateTime.dateLastPayment)
                val dateToRubs: ByteArray = PlaintainDump.hexStringToByteArray("FC00EBFE70014504204E0001467290F3")
                val dateLastUse: ByteArray = GenAppDate.now(GenAppDate.Companion.AppDateTime.dateLastUse)
                val dateLastTime: ByteArray = GenAppDate.now(GenAppDate.Companion.AppDateTime.lastDay)
                val bus = GenValue.genValue()
                val metro = GenValue.genValue()

                try {
                    // Запись данных баланса в сектор 4
                    log("Запись баланса в сектор 4...", onLog)
                    GenBalance.WriteMoneyToSector(mfc, 4, 0, keys["4A"]!!, keys["4B"]!!, result.balance)
                    GenBalance.WriteMoneyToSector(mfc, 4, 1, keys["4A"]!!, keys["4B"]!!, result.balance)
                    writeToSector(mfc, 4, 2, keys["4A"]!!, keys["4B"]!!, dateToRubs, 0)

                    // Запись данных последнего платежа в сектор 4
                    log("Запись данных последнего платежа...", onLog)
                    writeToSector(mfc, 4, 2, keys["4A"]!!, keys["4B"]!!, result.lastPayment, 8)
                    writeToSector(mfc, 4, 2, keys["4A"]!!, keys["4B"]!!, dateLastPayment, 2)


                    // Запись данных в сектор 5
                    log("Запись данных о поездках...", onLog)
                    writeToSector(mfc, 5, 0, keys["5A"]!!, keys["5B"]!!, dateLastUse, 0)
                    writeToSector(mfc, 5, 1, keys["5A"]!!, keys["5B"]!!, metro, 0)
                    writeToSector(mfc, 5, 1, keys["5A"]!!, keys["5B"]!!, bus, 1)
                    writeToSector(mfc, 5, 2, keys["5A"]!!, keys["5B"]!!, metro, 0)
                    writeToSector(mfc, 5, 2, keys["5A"]!!, keys["5B"]!!, bus, 1)

                    // Запись данных в сектор 8
                    log("Запись служебных данных...", onLog)
                    writeToSector(mfc, 8, 0, keys["8A"]!!, keys["8B"]!!, dateLastTime, 10)

                    val balanceInRubles = (ByteBuffer.wrap(result.balance.copyOfRange(0, 4).reversedArray()).int / 100).toString()
                    log("Основные данные записаны. Баланс: $balanceInRubles₽", onLog)
                    return "$balanceInRubles₽"
                } catch (e: IOException) {
                    log("Ошибка при записи основных данных: ${e.message}", onLog)
                    // Логируем ошибку записи в систему отчетов
                    try {
                        ErrorLogger(context).logError("IOException при записи основных данных на карту", e, isCritical = false)
                    } catch (logError: Exception) {
                        Log.e("ErrorLogger", "Ошибка при логировании", logError)
                    }
                    throw e
                }
            } catch (e: Exception) {
                log("Критическая ошибка при записи основных данных: ${e.message}", onLog)
                // Логируем критическую ошибку в систему отчетов
                try {
                    ErrorLogger(context).logError("Критическая ошибка при записи основных данных на карту", e, isCritical = true)
                } catch (logError: Exception) {
                    Log.e("ErrorLogger", "Ошибка при логировании", logError)
                }
                return "N/A ₽"
            }
        }

        /**
         * Функция проверки записанных данных.
         *
         * @param mfc Объект MifareClassic для взаимодействия с меткой.
         * @param blockIndex Индекс блока для проверки.
         * @param data Ожидаемые данные для проверки.
         */
        fun checkWrittedData(mfc: MifareClassic, blockIndex: Int, data: ByteArray) {
            // Считывание блока для проверки записанных данных.
            val verificationBlockData = mfc.readBlock(blockIndex)
            val verificationDataStr = byteArrayToHexString(verificationBlockData)
            // Сравнение записанных данных с ожидаемыми данными.
            if (verificationDataStr.equals(byteArrayToHexString(data), ignoreCase = true)) {
                // Данные успешно записаны - можно раскомментировать Toast для уведомления
                //showToast("Данные успешно записаны на метку")
            } else {
                errorCheckWrittedData = true // Установка флага ошибки, если данные не совпадают
            }
        }

        /**
         * Функция для генерации случайного UID.
         *
         * @param mfc Объект MifareClassic для доступа к метке (используется для чтения block0).
         * @return Массив байтов, представляющий случайный UID, в формате данных блока 0.
         */
        private fun generateRandomUID(mfc: MifareClassic): ByteArray {
            val random = SecureRandom() // Инициализация генератора случайных чисел
            val uidBytes = ByteArray(5) // Массив для 5 байт UID
            random.nextBytes(uidBytes) // Заполнение массива случайными байтами
            val block0Data = mfc.readBlock(0) // Чтение данных блока 0 (первый блок сектора 0)
            // Вычисление 5-го байта UID как XOR первых 4 байт (контрольная сумма)
            uidBytes[4] = uidBytes[0] xor uidBytes[1] xor uidBytes[2] xor uidBytes[3]

            // Копирование сгенерированного UID в данные блока 0, начиная с 0-го байта
            System.arraycopy(
                uidBytes,
                0,
                block0Data,
                0,
                uidBytes.size
            )

            return block0Data // Возврат модифицированных данных блока 0 с новым UID
        }

        /**
         * Запись сектора 0 последним (объединяет replaceKey0BAlter и writeRandomUID).
         *
         * @param mfc Объект MifareClassic для взаимодействия с меткой.
         */
        private fun writeSector0Last(mfc: MifareClassic, onLog: (String) -> Unit) {
            try {
                // Подключение к метке, если соединение не установлено
                if (!mfc.isConnected) {
                    mfc.connect()
                }

                // Аутентификация сектора 0 ключами A и B
                log("Аутентификация сектора 0 для записи UID...", onLog)
                val authA = mfc.authenticateSectorWithKeyA(0, keys["0A"]!!)
                val authB = mfc.authenticateSectorWithKeyB(0, authKeyB!!)

                if (authA || authB) {
                    log("Аутентификация сектора 0 успешна.", onLog)
                    // 1. Сначала записываем блок контроля доступа (блок 3)
                    val sector0Block3: ByteArray = mfc.readBlock(3)
                    val sector0AKey: ByteArray? = keys["0A"]
                    // Копирование ключей A и B в блок контроля доступа
                    if (sector0AKey != null && authKeyB != null) {
                        System.arraycopy(sector0AKey, 0, sector0Block3, 0, 6)
                        System.arraycopy(authKeyB, 0, sector0Block3, 10, 6)
                    }
                    // Запись измененного блока контроля доступа в сектор 0
                    log("Запись блока контроля доступа сектора 0...", onLog)
                    writeToSector(mfc, 0, 3, keys["0A"]!!, authKeyB!!, sector0Block3, 0)

                    // 2. Затем записываем случайный UID (блок 0)
                    log("Генерация и запись нового UID...", onLog)
                    val randomUID = generateRandomUID(mfc)
                    randUID = randomUID.copyOfRange(0, 4)
                    writeToSector(mfc, 0, 0, keys["0A"]!!, authKeyB!!, randomUID, 0)

                    log("Сектор 0 успешно записан.", onLog)
                } else {
                    log("ОШИБКА: Не удалось аутентифицироваться с сектором 0 в writeSector0Last", onLog)
                }
            } catch (e: IOException) {
                log("ОШИБКА записи в сектор 0 в writeSector0Last: ${e.message}", onLog)
            }
        }

        fun performTestWrite(mfc: MifareClassic, tripsCount: Int = 1) {
            try {
                // Оставляем только 2 варианта: 1 и 5 поездок, используем статические дампы
                val sectorIndex = 4
                val sectorKeyA = keys["4A"]
                val sectorKeyB = keys["4B"]
                if (sectorKeyA == null || sectorKeyB == null) {
                    throw IOException("Keys 4A or 4B not found in PlaintainDump")
                }
                if (tripsCount == 5) {
                    val block0Data = hexStringToByteArray("05000000FAFFFFFF0500000000FF00FF")
                    val block1Data = hexStringToByteArray("05000000FAFFFFFF0500000000FF00FF")
                    val block2Data = hexStringToByteArray("F90011577C017C08000000BD073F527A")
                    writeToSector(mfc, sectorIndex, 0, sectorKeyA, sectorKeyB, block0Data, 0)
                    writeToSector(mfc, sectorIndex, 1, sectorKeyA, sectorKeyB, block1Data, 0)
                    writeToSector(mfc, sectorIndex, 2, sectorKeyA, sectorKeyB, block2Data, 0)
                } else {
                    // По умолчанию 1 поездка (как было раньше)
                    val block0Data = generateBlockDataWithTrips(1)
                    val block1Data = generateBlockDataWithTrips(1)
                    val block2Data = hexStringToByteArray("F90058387C010A14000000DE73BFFFAF")
                    writeToSector(mfc, sectorIndex, 0, sectorKeyA, sectorKeyB, block0Data, 0)
                    writeToSector(mfc, sectorIndex, 1, sectorKeyA, sectorKeyB, block1Data, 0)
                    writeToSector(mfc, sectorIndex, 2, sectorKeyA, sectorKeyB, block2Data, 0)
                }
                Log.d("TestWrite", "Test write completed successfully with $tripsCount trips")
            } catch (e: Exception) {
                Log.e("TestWrite", "Error during test write: ${e.message}", e)
                throw e
            }
        }

        /**
         * Генерирует данные блока с учетом количества поездок
         * Формат: XX000000YYFFFFFFXX00000000FF00FF
         * где XX - количество поездок в hex, YY - инверсия XX
         */
        private fun generateBlockDataWithTrips(tripsCount: Int): ByteArray {
            // Ограничиваем количество поездок разумными пределами (0-255)
            val safeTripsCount = tripsCount.coerceIn(0, 255)
            
            // Конвертируем в hex строку с ведущим нулем если нужно
            val tripsHex = String.format("%02X", safeTripsCount)
            
            // Вычисляем инверсию (FE для 01, F5 для 0A, FC для 03 и т.д.)
            val invertedTrips = (0xFF - safeTripsCount).toByte()
            val invertedHex = String.format("%02X", invertedTrips)
            
            // Формируем полную строку данных
            val dataString = "${tripsHex}000000${invertedHex}FFFFFF${tripsHex}00000000FF00FF"
            
            Log.d("TestWrite", "Generated data for $safeTripsCount trips: $dataString")
            
            return hexStringToByteArray(dataString)
        }

        /**
         * Тестовая функция для проверки генерации данных
         * Выводит в лог примеры для разных количеств поездок
         */
        fun testTripDataGeneration() {
            val testTrips = listOf(1, 3, 10, 50, 100)
            
            for (trips in testTrips) {
                val data = generateBlockDataWithTrips(trips)
                val hexString = byteArrayToHexString(data).uppercase()
                Log.d("TestWrite", "Trips: $trips -> $hexString")
            }
        }
    }

    /**
     * Функция отображения диалогового окна с предложением включить NFC.
     *
     * @param context Контекст приложения.
     */
    fun showNfcDisabledDialog(context: Context) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_nfc_disabled, null)

        val dialog = AlertDialog.Builder(context, R.style.AlertDialogTheme)
            .setView(dialogView)
            .setPositiveButton(context.getString(R.string.settings_button)) { _, _ ->
                val intent = Intent(Settings.ACTION_NFC_SETTINGS)
                context.startActivity(intent)
            }
            .setNegativeButton(context.getString(R.string.cancel)) { dialog, _ ->
                dialog.dismiss()
                (context as? MainActivity)?.finish()
            }
            .setCancelable(false)
            .show()

        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ContextCompat.getColor(context, R.color.ios_dark_text_secondary))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(ContextCompat.getColor(context, R.color.ios_dark_text_secondary))
    }

    /**
     * Функция отображения Toast-сообщения в UI потоке.
     *
     * @param context Контекст приложения.
     * @param message Текст сообщения для отображения.
     */
    fun showToast(context: Context, message: String) {
        (context as? MainActivity)?.runOnUiThread {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show() // Отображение Toast в UI потоке
        }
    }

    /**
     * Класс для автоматического сохранения и отправки логов об ошибках.
     * Обрабатывает необработанные исключения и отправляет их на сервер.
     */
    class ErrorLogger(private val context: Context) {
        
        companion object {
            private const val TAG = "ErrorLogger"
            private const val LOG_FILE_NAME = "error_log.txt"
            private const val MAX_LOG_SIZE = 1024 * 1024 // 1MB
            private const val SERVER_URL = "https://cb18617.tmweb.ru/ya_bilet/upd_proezd/error_log.php"
            private const val DEDUPLICATION_WINDOW = 5000L // 5 секунд для дедупликации
        }
        
        // Кэш для дедупликации ошибок
        private val recentErrors = mutableMapOf<String, Long>()
        private val deduplicationLock = Object()

        /**
         * Инициализация обработчика необработанных исключений.
         * Должна вызываться в onCreate() MainActivity.
         */
        fun initialize() {
            try {
                // Устанавливаем обработчик необработанных исключений
                val currentHandler = Thread.getDefaultUncaughtExceptionHandler()
                Log.d(TAG, "Текущий обработчик исключений: $currentHandler")
                
                Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                    Log.e(TAG, "Необработанное исключение в потоке: ${thread.name}", throwable)
                    Log.e(TAG, "Стек вызовов: ${throwable.stackTraceToString()}")
                    
                    // СРАЗУ ПЫТАЕМСЯ ОТПРАВИТЬ ЛОГ ДО ВСЕГО ОСТАЛЬНОГО
                    try {
                        Log.d(TAG, "=== ЭКСТРЕННАЯ ОТПРАВКА ЛОГА ===")
                        val emergencyErrorInfo = createEmergencyErrorReport(throwable)
                        emergencySendErrorToServer(emergencyErrorInfo)
                        Log.d(TAG, "=== ЭКСТРЕННАЯ ОТПРАВКА ЗАВЕРШЕНА ===")
                    } catch (emergencyError: Exception) {
                        Log.e(TAG, "КРИТИЧЕСКАЯ ОШИБКА: Не удалось отправить лог экстренно", emergencyError)
                    }
                    
                    // Затем обрабатываем исключение в нашей системе
                    handleUncaughtException(throwable)
                    
                    // В последнюю очередь вызываем стандартный обработчик
                    currentHandler?.uncaughtException(thread, throwable)
                }
                
                // Устанавливаем обработчик для завершения процесса
                setupProcessTerminationHandler()
                
                Log.i(TAG, "ErrorLogger инициализирован успешно")
                
                // Тестируем создание лог-файла
                testLogFileCreation()
                
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка при инициализации ErrorLogger", e)
            }
        }

        /**
         * Настройка обработчика завершения процесса
         */
        private fun setupProcessTerminationHandler() {
            try {
                // Добавляем обработчик завершения процесса
                Runtime.getRuntime().addShutdownHook(Thread {
                    Log.d(TAG, "=== ПРОЦЕСС ЗАВЕРШАЕТСЯ ===")
                    try {
                        val shutdownError = """
                            ===== ЗАВЕРШЕНИЕ ПРОЦЕССА =====
                            Время: ${System.currentTimeMillis()}
                            Причина: Process termination
                            PID: ${android.os.Process.myPid()}
                            ===== КОНЕЦ ЗАВЕРШЕНИЯ =====
                        """.trimIndent()
                        emergencySendErrorToServer(shutdownError)
                        Log.d(TAG, "Лог завершения процесса отправлен")
                    } catch (e: Exception) {
                        Log.e(TAG, "Не удалось отправить лог завершения процесса", e)
                    }
                })
                Log.d(TAG, "Обработчик завершения процесса установлен")
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка при установке обработчика завершения процесса", e)
            }
        }

        /**
         * Тестирование создания лог-файла
         */
        private fun testLogFileCreation() {
            try {
                val testMessage = "Тест системы логирования: ${System.currentTimeMillis()}"
                saveErrorToFile(testMessage)
                Log.d(TAG, "Тест создания лог-файла прошел успешно")
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка при тестировании создания лог-файла", e)
            }
        }

        /**
         * Создание экстренного отчета об ошибке (минимальный объем)
         */
        private fun createEmergencyErrorReport(throwable: Throwable): String {
            val timestamp = System.currentTimeMillis()
            val dateTime = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(timestamp))
            
            return """
                ===== ЭКСТРЕННЫЙ ОТЧЕТ ОБ ОШИБКЕ =====
                Время: $dateTime
                Тип ошибки: ${throwable.javaClass.simpleName}
                Сообщение: ${throwable.message ?: "Нет сообщения"}
                Поток: ${Thread.currentThread().name}
                
                Стек вызовов:
                ${throwable.stackTraceToString()}
                
                Информация об устройстве:
                - Модель: ${android.os.Build.MODEL}
                - Android: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})
                - PID: ${android.os.Process.myPid()}
                
                ===== КОНЕЦ ЭКСТРЕННОГО ОТЧЕТА =====
            """.trimIndent()
        }

        /**
         * ЭКСТРЕННАЯ отправка ошибки на сервер (максимально быстрая)
         */
        private fun emergencySendErrorToServer(errorInfo: String) {
            Log.d(TAG, "=== ЭКСТРЕННАЯ ОТПРАВКА НА СЕРВЕР ===")
            
            try {
                Log.d(TAG, "Начинаем экстренную отправку ошибки на сервер: $SERVER_URL")
                
                val url = URL(SERVER_URL)
                val connection = url.openConnection() as java.net.HttpURLConnection
                
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                connection.setRequestProperty("User-Agent", "NazemkaApp/1.0")
                connection.connectTimeout = 2000 // 2 секунды для экстренной отправки
                connection.readTimeout = 2000 // 2 секунды для экстренного ответа
                
                // Сокращаем данные для максимально быстрой отправки
                val shortErrorInfo = if (errorInfo.length > 1000) {
                    errorInfo.take(1000) + "... [ОБРЕЗАНО ДЛЯ ЭКСТРЕННОЙ ОТПРАВКИ]"
                } else {
                    errorInfo
                }
                
                val postData = "error_log=${java.net.URLEncoder.encode(shortErrorInfo, "UTF-8")}" +
                              "&device_model=${java.net.URLEncoder.encode(android.os.Build.MODEL, "UTF-8")}" +
                              "&android_version=${java.net.URLEncoder.encode(android.os.Build.VERSION.RELEASE, "UTF-8")}" +
                              "&timestamp=${System.currentTimeMillis()}" +
                              "&is_critical=true" +
                              "&is_emergency=true"
                
                Log.d(TAG, "Экстренные данные подготовлены, размер: ${postData.length} символов")
                
                // Отправляем данные
                connection.outputStream.use { os ->
                    val bytes = postData.toByteArray(Charsets.UTF_8)
                    os.write(bytes)
                    Log.d(TAG, "Экстренные данные записаны в outputStream (${bytes.size} байт)")
                }
                
                val responseCode = connection.responseCode
                Log.i(TAG, "Ответ сервера (экстренная отправка): $responseCode")
                
                if (responseCode == 200) {
                    Log.i(TAG, "Экстренная ошибка успешно отправлена на сервер")
                } else {
                    Log.e(TAG, "Ошибка при экстренной отправке на сервер: код $responseCode")
                }
                
                Log.d(TAG, "=== ЭКСТРЕННАЯ ОТПРАВКА НА СЕРВЕР ЗАВЕРШЕНА ===")
                
            } catch (e: Exception) {
                Log.e(TAG, "=== КРИТИЧЕСКАЯ ОШИБКА ПРИ ЭКСТРЕННОЙ ОТПРАВКЕ ===", e)
                
                // Последняя попытка - сохранить локально
                try {
                    val criticalError = """
                        ===== КРИТИЧЕСКАЯ ОШИБКА ЭКСТРЕННОЙ ОТПРАВКИ =====
                        Время: ${System.currentTimeMillis()}
                        Ошибка отправки: ${e.message}
                        Оригинальная ошибка: ${errorInfo.take(500)}...
                        ===== КОНЕЦ КРИТИЧЕСКОЙ ОШИБКИ =====
                    """.trimIndent()
                    saveErrorToFile(criticalError)
                    Log.d(TAG, "Критическая ошибка сохранена локально")
                } catch (saveError: Exception) {
                    Log.e(TAG, "НЕВОЗМОЖНО СОХРАНИТЬ ДАЖЕ КРИТИЧЕСКУЮ ОШИБКУ", saveError)
                }
                
                Log.d(TAG, "=== ЭКСТРЕННАЯ ОТПРАВКА НА СЕРВЕР ЗАВЕРШЕНА С КРИТИЧЕСКОЙ ОШИБКОЙ ===")
            }
        }

        /**
         * Обработка необработанных исключений.
         * Сохраняет информацию об ошибке и отправляет на сервер.
         */
        private fun handleUncaughtException(throwable: Throwable) {
            Log.e(TAG, "=== НЕОБРАБОТАННОЕ ИСКЛЮЧЕНИЕ ЗАХВАЧЕНО ===")
            Log.e(TAG, "Тип исключения: ${throwable.javaClass.simpleName}")
            Log.e(TAG, "Сообщение: ${throwable.message}")
            Log.e(TAG, "Стек вызовов: ${throwable.stackTraceToString()}")
            
            try {
                // Создаем отчет об ошибке
                val errorInfo = createErrorReport(throwable)
                Log.d(TAG, "Отчет об ошибке создан")
                
                // Сохраняем в файл
                saveErrorToFile(errorInfo)
                Log.d(TAG, "Ошибка сохранена в файл")
                
                // НЕМЕДЛЕННАЯ ОТПРАВКА НА СЕРВЕР (критическая ошибка)
                Log.d(TAG, "НАЧИНАЕМ НЕМЕДЛЕННУЮ ОТПРАВКУ КРИТИЧЕСКОЙ ОШИБКИ НА СЕРВЕР...")
                emergencySendErrorToServer(errorInfo)
                Log.d(TAG, "Немедленная отправка завершена")
                
                // Дополнительная принудительная отправка для надежности
                Log.d(TAG, "Дополнительная принудительная отправка...")
                forceSendErrorToServer(errorInfo)
                Log.d(TAG, "Дополнительная отправка завершена")
                
                // Также отправляем через обычный канал для уведомления
                Log.d(TAG, "Отправка через обычный канал для уведомления...")
                sendErrorToServer(errorInfo, isCritical = true)
                Log.d(TAG, "Отправка через обычный канал завершена")
                
                Log.e(TAG, "=== ОБРАБОТКА НЕОБРАБОТАННОГО ИСКЛЮЧЕНИЯ ЗАВЕРШЕНА ===")
                
            } catch (e: Exception) {
                Log.e(TAG, "=== ОШИБКА ПРИ ОБРАБОТКЕ ИСКЛЮЧЕНИЯ ===", e)
                Log.e(TAG, "Тип исключения: ${e.javaClass.simpleName}")
                Log.e(TAG, "Сообщение: ${e.message}")
                Log.e(TAG, "Стек вызовов: ${e.stackTraceToString()}")
                
                // Пытаемся сохранить хотя бы базовую информацию
                try {
                    val basicError = """
                        ===== КРИТИЧЕСКАЯ ОШИБКА В ERRORLOGGER =====
                        Время: ${System.currentTimeMillis()}
                        Ошибка ErrorLogger: ${e.message}
                        Оригинальная ошибка: ${throwable.message}
                        Стек вызовов ErrorLogger:
                        ${e.stackTraceToString()}
                        ===== КОНЕЦ КРИТИЧЕСКОЙ ОШИБКИ =====
                    """.trimIndent()
                    saveErrorToFile(basicError)
                    Log.d(TAG, "Базовая информация об ошибке сохранена")
                } catch (saveError: Exception) {
                    Log.e(TAG, "Не удалось сохранить даже базовую информацию об ошибке", saveError)
                }
                
                Log.e(TAG, "=== ОБРАБОТКА НЕОБРАБОТАННОГО ИСКЛЮЧЕНИЯ ЗАВЕРШЕНА С ОШИБКОЙ ===")
            }
        }

        /**
         * Создание отчета об ошибке с подробной информацией.
         */
        private fun createErrorReport(throwable: Throwable): String {
            val timestamp = System.currentTimeMillis()
            val dateTime = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(timestamp))
            
            val packageInfo = try {
                val packageManager = context.packageManager
                val packageName = context.packageName
                val packageInfo = packageManager.getPackageInfo(packageName, 0)
                "Версия приложения: ${packageInfo.versionName} (${packageInfo.versionCode})"
            } catch (e: Exception) {
                "Версия приложения: Неизвестно (ошибка: ${e.message})"
            }

            val deviceInfo = """
                Информация об устройстве:
                - Модель: ${android.os.Build.MODEL}
                - Производитель: ${android.os.Build.MANUFACTURER}
                - Android версия: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})
                - Архитектура: ${android.os.Build.SUPPORTED_ABIS.joinToString(", ")}
                - Уникальный ID: ${android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID)}
            """.trimIndent()

            val memoryInfo = try {
                val runtime = Runtime.getRuntime()
                val maxMemory = runtime.maxMemory() / 1024 / 1024
                val totalMemory = runtime.totalMemory() / 1024 / 1024
                val freeMemory = runtime.freeMemory() / 1024 / 1024
                val usedMemory = totalMemory - freeMemory
                
                """
                Информация о памяти:
                - Максимальная память: ${maxMemory}MB
                - Всего памяти: ${totalMemory}MB
                - Использовано памяти: ${usedMemory}MB
                - Свободная память: ${freeMemory}MB
                """.trimIndent()
            } catch (e: Exception) {
                "Информация о памяти: Недоступно (ошибка: ${e.message})"
            }

            val stackTrace = throwable.stackTraceToString()
            
            return """
                ===== ОТЧЕТ ОБ ОШИБКЕ =====
                Время: $dateTime
                $packageInfo
                
                $deviceInfo
                
                $memoryInfo
                
                Тип ошибки: ${throwable.javaClass.simpleName}
                Сообщение: ${throwable.message ?: "Нет сообщения"}
                
                Стек вызовов:
                $stackTrace
                
                Причина ошибки:
                ${getCauseChain(throwable)}
                
                ===== КОНЕЦ ОТЧЕТА =====
                
            """.trimIndent()
        }

        /**
         * Получение цепочки причин ошибки.
         */
        private fun getCauseChain(throwable: Throwable): String {
            val causes = mutableListOf<String>()
            var current: Throwable? = throwable
            
            while (current != null) {
                causes.add("${current.javaClass.simpleName}: ${current.message ?: "Нет сообщения"}")
                current = current.cause
            }
            
            return causes.joinToString("\n")
        }

        /**
         * Сохранение ошибки в локальный файл.
         */
        private fun saveErrorToFile(errorInfo: String) {
            try {
                val logFile = File(context.filesDir, LOG_FILE_NAME)
                Log.d(TAG, "Путь к лог-файлу: ${logFile.absolutePath}")
                
                // Проверяем размер файла и очищаем его, если он слишком большой
                if (logFile.exists() && logFile.length() > MAX_LOG_SIZE) {
                    Log.d(TAG, "Лог-файл слишком большой (${logFile.length()} байт), очищаем")
                    logFile.delete()
                }
                
                // Добавляем новую ошибку в конец файла
                logFile.appendText("$errorInfo\n")
                
                Log.i(TAG, "Ошибка сохранена в файл: ${logFile.absolutePath}, размер: ${logFile.length()} байт")
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка при сохранении в файл", e)
                throw e
            }
        }

        /**
         * Отправка ошибки на сервер.
         */
        private fun sendErrorToServer(errorInfo: String, isCritical: Boolean = false) {
            Log.d(TAG, "=== НАЧАЛО ОТПРАВКИ НА СЕРВЕР ===")
            
            // Запускаем отправку в отдельном потоке, чтобы не блокировать основной поток
            Thread {
                try {
                    Log.d(TAG, "Начинаем отправку ошибки на сервер: $SERVER_URL")
                    Log.d(TAG, "Размер данных для отправки: ${errorInfo.length} символов")
                    Log.d(TAG, "Критическая ошибка: $isCritical")
                    
                    val url = URL(SERVER_URL)
                    Log.d(TAG, "URL создан: $url")
                    
                    val connection = url.openConnection() as java.net.HttpURLConnection
                    Log.d(TAG, "Соединение создано")
                    
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    connection.setRequestProperty("User-Agent", "NazemkaApp/1.0")
                    connection.connectTimeout = 10000 // 10 секунд
                    connection.readTimeout = 10000 // 10 секунд
                    
                    Log.d(TAG, "Параметры соединения настроены")
                    
                    // Подготавливаем данные для отправки с указанием критичности
                    val postData = "error_log=${java.net.URLEncoder.encode(errorInfo, "UTF-8")}" +
                                  "&device_model=${java.net.URLEncoder.encode(android.os.Build.MODEL, "UTF-8")}" +
                                  "&android_version=${java.net.URLEncoder.encode(android.os.Build.VERSION.RELEASE, "UTF-8")}" +
                                  "&app_version=${java.net.URLEncoder.encode(getAppVersion(), "UTF-8")}" +
                                  "&timestamp=${System.currentTimeMillis()}" +
                                  "&is_critical=$isCritical" +
                                  "&is_emergency=false"
                    
                    Log.d(TAG, "Данные подготовлены, размер: ${postData.length} символов")
                    Log.d(TAG, "Первые 200 символов данных: ${postData.take(200)}...")
                    
                    // Отправляем данные
                    Log.d(TAG, "Начинаем запись данных в outputStream")
                    connection.outputStream.use { os ->
                        val bytes = postData.toByteArray(Charsets.UTF_8)
                        Log.d(TAG, "Записываем ${bytes.size} байт")
                        os.write(bytes)
                        Log.d(TAG, "Данные записаны в outputStream")
                    }
                    
                    Log.d(TAG, "Данные отправлены, получаем ответ")
                    val responseCode = connection.responseCode
                    Log.i(TAG, "Ответ сервера: $responseCode")
                    
                    // Читаем ответ сервера
                    val response = if (responseCode == 200) {
                        connection.inputStream.bufferedReader().use { it.readText() }
                    } else {
                        connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "Нет ответа"
                    }
                    
                    Log.d(TAG, "Ответ сервера: $response")
                    
                    if (responseCode == 200) {
                        Log.i(TAG, "Ошибка успешно отправлена на сервер")
                    } else {
                        Log.e(TAG, "Ошибка при отправке на сервер: код $responseCode")
                    }
                    
                    Log.d(TAG, "=== ОТПРАВКА НА СЕРВЕР ЗАВЕРШЕНА ===")
                    
                } catch (e: Exception) {
                    Log.e(TAG, "=== ОШИБКА ПРИ ОТПРАВКЕ НА СЕРВЕР ===", e)
                    Log.e(TAG, "Тип исключения: ${e.javaClass.simpleName}")
                    Log.e(TAG, "Сообщение: ${e.message}")
                    Log.e(TAG, "Стек вызовов: ${e.stackTraceToString()}")
                    
                    // Сохраняем информацию об ошибке отправки локально
                    try {
                        val sendErrorInfo = """
                            ===== ОШИБКА ОТПРАВКИ НА СЕРВЕР =====
                            Время: ${System.currentTimeMillis()}
                            Тип: ${e.javaClass.simpleName}
                            Сообщение: ${e.message}
                            Стек вызовов:
                            ${e.stackTraceToString()}
                            ===== КОНЕЦ ОШИБКИ ОТПРАВКИ =====
                        """.trimIndent()
                        saveErrorToFile(sendErrorInfo)
                        Log.d(TAG, "Информация об ошибке отправки сохранена в файл")
                    } catch (saveError: Exception) {
                        Log.e(TAG, "Не удалось сохранить информацию об ошибке отправки", saveError)
                    }
                    
                    Log.d(TAG, "=== ОТПРАВКА НА СЕРВЕР ЗАВЕРШЕНА С ОШИБКОЙ ===")
                }
            }.start()
            
            Log.d(TAG, "Поток отправки запущен")
        }

        /**
         * Получение версии приложения.
         */
        private fun getAppVersion(): String {
            return try {
                val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                "${packageInfo.versionName} (${packageInfo.versionCode})"
            } catch (e: Exception) {
                "Неизвестно (ошибка: ${e.message})"
            }
        }

        /**
         * Логирование ошибки вручную (для обработанных исключений).
         */
        fun logError(message: String, throwable: Throwable? = null, isCritical: Boolean = false) {
            try {
                Log.d(TAG, "Ручное логирование ошибки: $message (критическая: $isCritical)")
                
                // Проверяем, является ли сообщение реальной ошибкой
                if (!isRealError(message, throwable)) {
                    Log.d(TAG, "Сообщение не является ошибкой, пропускаем: $message")
                    return
                }
                
                // Проверяем дедупликацию для обычных ошибок
                if (!isCritical && isDuplicateError(message, throwable)) {
                    Log.d(TAG, "Дублирующаяся ошибка пропущена: $message")
                    return
                }
                
                val errorInfo = if (throwable != null) {
                    createErrorReport(throwable)
                } else {
                    val timestamp = System.currentTimeMillis()
                    val dateTime = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(timestamp))
                    
                    """
                    ===== РУЧНОЕ ЛОГИРОВАНИЕ ОШИБКИ =====
                    Время: $dateTime
                    Сообщение: $message
                    Критическая: $isCritical
                    ===== КОНЕЦ ОТЧЕТА =====
                    
                    """.trimIndent()
                }
                
                saveErrorToFile(errorInfo)
                
                // Для критических ошибок - немедленная отправка
                if (isCritical) {
                    Log.d(TAG, "Критическая ошибка - немедленная отправка на сервер")
                    forceSendErrorToServer(errorInfo)
                } else {
                    // Для обычных ошибок - отправка в отдельном потоке с указанием критичности
                    sendErrorToServer(errorInfo, isCritical = false)
                }
                
                Log.e(TAG, "Ошибка залогирована: $message", throwable)
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка при логировании", e)
            }
        }
        
        /**
         * Проверка, является ли сообщение реальной ошибкой
         */
        private fun isRealError(message: String, throwable: Throwable?): Boolean {
            // Если есть исключение - это всегда ошибка
            if (throwable != null) {
                return true
            }
            
            // Список сообщений, которые НЕ являются ошибками
            val nonErrorMessages = listOf(
                "MainActivity завершена",
                "Тест системы логирования",
                "Тестовое ручное логирование",
                "Тестовая ошибка",
                "Тест ошибки",
                "Test error",
                "Test logging",
                "Debug message",
                "Debug log",
                "Info message",
                "Info log"
            )
            
            // Проверяем, содержит ли сообщение ключевые слова не-ошибок
            val lowerMessage = message.lowercase()
            for (nonError in nonErrorMessages) {
                if (lowerMessage.contains(nonError.lowercase())) {
                    return false
                }
            }
            
            // Список ключевых слов, которые указывают на реальную ошибку
            val errorKeywords = listOf(
                "ошибка",
                "error",
                "exception",
                "exception",
                "crash",
                "fail",
                "failed",
                "failure",
                "IOException",
                "NullPointerException",
                "RuntimeException",
                "ClassCastException",
                "IndexOutOfBoundsException",
                "IllegalStateException",
                "SecurityException",
                "NetworkOnMainThreadException",
                "OutOfMemoryError",
                "ANR",
                "SIGSEGV",
                "SIGABRT",
                "Fatal Exception",
                "Native crash",
                "критическая ошибка",
                "необработанное исключение",
                "не удалось",
                "не удалось подключиться",
                "не удалось записать",
                "не удалось прочитать",
                "не удалось аутентифицироваться",
                "ошибка при записи",
                "ошибка при чтении",
                "ошибка при подключении",
                "ошибка при аутентификации",
                "ошибка NFC",
                "ошибка при проверке тега",
                "ошибка при записи на карту"
            )
            
            // Проверяем, содержит ли сообщение ключевые слова ошибок
            for (errorKeyword in errorKeywords) {
                if (lowerMessage.contains(errorKeyword.lowercase())) {
                    return true
                }
            }
            
            // Если сообщение не содержит явных указаний на ошибку или не-ошибку,
            // считаем его информационным сообщением (не ошибкой)
            return false
        }
        
        /**
         * Проверка на дублирующиеся ошибки
         */
        private fun isDuplicateError(message: String, throwable: Throwable?): Boolean {
            synchronized(deduplicationLock) {
                val currentTime = System.currentTimeMillis()
                
                // Создаем ключ для ошибки
                val errorKey = if (throwable != null) {
                    "${throwable.javaClass.simpleName}:${throwable.message}:${message}"
                } else {
                    message
                }
                
                // Проверяем, была ли такая ошибка недавно
                val lastTime = recentErrors[errorKey]
                if (lastTime != null && (currentTime - lastTime) < DEDUPLICATION_WINDOW) {
                    return true
                }
                
                // Очищаем старые записи
                recentErrors.entries.removeIf { (_, time) ->
                    (currentTime - time) > DEDUPLICATION_WINDOW
                }
                
                // Добавляем новую ошибку
                recentErrors[errorKey] = currentTime
                return false
            }
        }

        /**
         * Очистка старых логов.
         */
        fun clearOldLogs() {
            try {
                val logFile = File(context.filesDir, LOG_FILE_NAME)
                if (logFile.exists() && logFile.length() > MAX_LOG_SIZE) {
                    logFile.delete()
                    Log.i(TAG, "Старые логи очищены")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка при очистке логов", e)
            }
        }

        /**
         * Получение содержимого лог-файла для отладки.
         */
        fun getLogContent(): String {
            return try {
                val logFile = File(context.filesDir, LOG_FILE_NAME)
                if (logFile.exists()) {
                    logFile.readText()
                } else {
                    "Лог-файл не найден"
                }
            } catch (e: Exception) {
                "Ошибка при чтении лог-файла: ${e.message}"
            }
        }

        /**
         * Принудительная отправка всех накопленных логов на сервер.
         */
        fun forceSendAllLogs() {
            try {
                Log.d(TAG, "=== ПРИНУДИТЕЛЬНАЯ ОТПРАВКА ВСЕХ ЛОГОВ ===")
                
                val logFile = File(context.filesDir, LOG_FILE_NAME)
                if (logFile.exists() && logFile.length() > 0) {
                    val logContent = logFile.readText()
                    Log.d(TAG, "Найдено ${logContent.length} символов логов")
                    
                    // Проверяем, есть ли в логах реальные ошибки
                    if (containsRealErrors(logContent)) {
                        Log.d(TAG, "В логах найдены реальные ошибки, отправляем на сервер")
                        
                        // Отправляем все логи как критическую ошибку
                        forceSendErrorToServer(logContent)
                        
                        // Также отправляем через обычный канал для уведомления
                        sendErrorToServer(logContent, isCritical = true)
                        
                        // Очищаем файл после успешной отправки
                        logFile.delete()
                        Log.i(TAG, "Логи с ошибками отправлены и файл очищен")
                    } else {
                        Log.d(TAG, "В логах нет реальных ошибок, очищаем файл без отправки")
                        logFile.delete()
                    }
                } else {
                    Log.d(TAG, "Лог-файл пуст или не существует")
                }
                
                Log.d(TAG, "=== ПРИНУДИТЕЛЬНАЯ ОТПРАВКА ВСЕХ ЛОГОВ ЗАВЕРШЕНА ===")
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка при принудительной отправке всех логов", e)
            }
        }
        
        /**
         * Проверка, содержат ли логи реальные ошибки
         */
        private fun containsRealErrors(logContent: String): Boolean {
            val errorKeywords = listOf(
                "IOException",
                "NullPointerException",
                "RuntimeException",
                "ClassCastException",
                "IndexOutOfBoundsException",
                "IllegalStateException",
                "SecurityException",
                "NetworkOnMainThreadException",
                "OutOfMemoryError",
                "ANR",
                "SIGSEGV",
                "SIGABRT",
                "Fatal Exception",
                "Native crash",
                "критическая ошибка",
                "необработанное исключение",
                "ошибка при записи",
                "ошибка при чтении",
                "ошибка при подключении",
                "ошибка при аутентификации",
                "ошибка NFC",
                "ошибка при проверке тега",
                "ошибка при записи на карту",
                "не удалось подключиться",
                "не удалось записать",
                "не удалось прочитать",
                "не удалось аутентифицироваться"
            )
            
            val lowerContent = logContent.lowercase()
            for (errorKeyword in errorKeywords) {
                if (lowerContent.contains(errorKeyword.lowercase())) {
                    return true
                }
            }
            
            return false
        }

        /**
         * ПРИНУДИТЕЛЬНАЯ отправка ошибки на сервер (синхронная, блокирующая).
         * Используется для критических ошибок, когда приложение может крашнуться.
         */
        private fun forceSendErrorToServer(errorInfo: String) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    Log.d(TAG, "=== ПРИНУДИТЕЛЬНАЯ ОТПРАВКА НА СЕРВЕР ===")
                    Log.d(TAG, "Начинаем принудительную отправку ошибки на сервер: $SERVER_URL")
                    Log.d(TAG, "Размер данных для отправки: ${errorInfo.length} символов")
                    val url = URL(SERVER_URL)
                    Log.d(TAG, "URL создан: $url")
                    val connection = url.openConnection() as java.net.HttpURLConnection
                    Log.d(TAG, "Соединение создано")
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    connection.setRequestProperty("User-Agent", "NazemkaApp/1.0")
                    connection.connectTimeout = 5000
                    connection.readTimeout = 5000
                    Log.d(TAG, "Параметры соединения настроены")
                    val postData = "error_log=${java.net.URLEncoder.encode(errorInfo, "UTF-8")}" +
                            "&device_model=${java.net.URLEncoder.encode(android.os.Build.MODEL, "UTF-8")}" +
                            "&android_version=${java.net.URLEncoder.encode(android.os.Build.VERSION.RELEASE, "UTF-8")}" +
                            "&app_version=${java.net.URLEncoder.encode(getAppVersion(), "UTF-8")}" +
                            "&timestamp=${System.currentTimeMillis()}" +
                            "&is_critical=true" +
                            "&is_emergency=false"
                    Log.d(TAG, "Данные подготовлены, размер: ${postData.length} символов")
                    Log.d(TAG, "Начинаем запись данных в outputStream")
                    connection.outputStream.use { os ->
                        val bytes = postData.toByteArray(Charsets.UTF_8)
                        Log.d(TAG, "Записываем ${bytes.size} байт")
                        os.write(bytes)
                        Log.d(TAG, "Данные записаны в outputStream")
                    }
                    Log.d(TAG, "Данные отправлены, получаем ответ")
                    val responseCode = connection.responseCode
                    Log.i(TAG, "Ответ сервера (принудительная отправка): $responseCode")
                    val response = if (responseCode == 200) {
                        connection.inputStream.bufferedReader().use { it.readText() }
                    } else {
                        connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "Нет ответа"
                    }
                    Log.d(TAG, "Ответ сервера (принудительная отправка): $response")
                    if (responseCode == 200) {
                        Log.i(TAG, "Ошибка успешно отправлена на сервер (принудительная отправка)")
                    } else {
                        Log.e(TAG, "Ошибка при принудительной отправке на сервер: код $responseCode")
                    }
                    Log.d(TAG, "=== ПРИНУДИТЕЛЬНАЯ ОТПРАВКА НА СЕРВЕР ЗАВЕРШЕНА ===")
                } catch (e: Exception) {
                    Log.e(TAG, "=== ОШИБКА ПРИ ПРИНУДИТЕЛЬНОЙ ОТПРАВКЕ НА СЕРВЕР ===", e)
                    Log.e(TAG, "Тип исключения: ${e.javaClass.simpleName}")
                    Log.e(TAG, "Сообщение: ${e.message}")
                    Log.e(TAG, "Стек вызовов: ${e.stackTraceToString()}")
                    try {
                        val sendErrorInfo = """
                            ===== ОШИБКА ПРИНУДИТЕЛЬНОЙ ОТПРАВКИ НА СЕРВЕР =====
                            Время: ${System.currentTimeMillis()}
                            Тип: ${e.javaClass.simpleName}
                            Сообщение: ${e.message}
                            Стек вызовов:
                            ${e.stackTraceToString()}
                            ===== КОНЕЦ ОШИБКИ ПРИНУДИТЕЛЬНОЙ ОТПРАВКИ =====
                        """.trimIndent()
                        saveErrorToFile(sendErrorInfo)
                        Log.d(TAG, "Информация об ошибке принудительной отправки сохранена в файл")
                    } catch (saveError: Exception) {
                        Log.e(TAG, "Не удалось сохранить информацию об ошибке принудительной отправки", saveError)
                    }
                    Log.d(TAG, "=== ПРИНУДИТЕЛЬНАЯ ОТПРАВКА НА СЕРВЕР ЗАВЕРШЕНА С ОШИБКОЙ ===")
                }
            }
        }
    }
}