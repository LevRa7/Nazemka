package com.example.nazemka_withzero

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.MifareClassic
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.animation.ObjectAnimator
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.nazemka_withzero.Utils.NfcTagProcessor
import com.example.nazemka_withzero.Writter.writeToSector
import java.io.IOException

class CardRegistrationActivity : AppCompatActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private var currentTag: Tag? = null
    private var currentUid: String? = null
    private lateinit var registerButton: Button
    private lateinit var statusText: TextView
    private lateinit var uidText: TextView
    private lateinit var writeToCardButton: Button
    private lateinit var finishButton: Button
    private var finishRegistrationMode: Boolean = false
    private var finishUid: String? = null
    private var finishUser: String? = null
    private var isWaitingForTagToFinish = false
    private var pulsationAnimator: ObjectAnimator? = null

    companion object {
        const val EXTRA_UID = "extra_uid"
        const val TELEGRAM_BOT_USERNAME = "nazemka_tg_bot" // Замените на username вашего бота
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_card_registration)

        // Инициализация UI элементов
        registerButton = findViewById(R.id.registerButton)
        statusText = findViewById(R.id.statusText)
        uidText = findViewById(R.id.uidText)
        writeToCardButton = findViewById(R.id.writeToCardButton)
        writeToCardButton.visibility = View.GONE
        finishButton = findViewById(R.id.finishButton)
        finishButton.visibility = View.GONE

        // Настройка NFC
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        if (nfcAdapter == null) {
            statusText.text = getString(R.string.nfc_not_supported)
            registerButton.isEnabled = false
            return
        }

        if (!nfcAdapter!!.isEnabled) {
            statusText.text = getString(R.string.nfc_disabled)
            registerButton.isEnabled = false
            return
        }

        // Обработчик нажатия на кнопку регистрации
        registerButton.setOnClickListener {
            if (currentUid != null) {
                openTelegramBot(currentUid!!)
                // Не меняем UI, просто информируем пользователя
                statusText.text = getString(R.string.follow_telegram_instructions)
            } else {
                Toast.makeText(this, getString(R.string.no_card_detected), Toast.LENGTH_SHORT).show()
            }
        }

        writeToCardButton.setOnClickListener {
            if (currentUid != null) {
                val resultIntent = Intent()
                resultIntent.putExtra(EXTRA_UID, currentUid)
                setResult(Activity.RESULT_OK, resultIntent)
                finish()
            }
        }

        // Проверяем, есть ли UID в интенте (передан из MainActivity)
        intent.getStringExtra(EXTRA_UID)?.let { uid ->
            currentUid = uid
            uidText.text = getString(R.string.uid_label, uid)
            statusText.text = getString(R.string.card_detected)
            registerButton.isEnabled = true
        }

        // Проверка режима завершения регистрации
        finishRegistrationMode = intent.getBooleanExtra("finish_registration", false)
        finishUid = intent.getStringExtra(EXTRA_UID)
        finishUser = intent.getStringExtra("user_name")

        if (finishRegistrationMode && finishUid != null) {
            // UI для завершения регистрации
            registerButton.visibility = View.GONE
            writeToCardButton.visibility = View.GONE
            finishButton.visibility = View.VISIBLE
            // Вместо статуса сразу — показываем "Загрузка..."
            statusText.text = "Загрузка данных регистрации..."
            uidText.text = getString(R.string.uid_label, finishUid!!)
            // --- Место для реального запроса к серверу ---
            // Здесь эмулируем задержку и фейковые данные
            Handler(Looper.getMainLooper()).postDelayed({
                // Здесь должны быть реальные данные с сервера
                val userName = finishUser ?: "TestUser"
                val registrationTime = "2025-06-27 12:34:56"
                statusText.text = getString(R.string.card_registered_success)
                uidText.text = getString(R.string.uid_label, finishUid!!)
                // Показываем имя пользователя и время
                val userInfo = findViewById<TextView?>(R.id.userInfoText) ?: TextView(this).apply {
                    id = View.generateViewId()
                    textSize = 16f
                    setPadding(0, 12, 0, 0)
                }
                userInfo.text = "Пользователь Telegram: $userName\nВремя регистрации: $registrationTime"
                val layout = findViewById<LinearLayout>(R.id.cardRegistrationLayout)
                if (userInfo.parent == null) layout.addView(userInfo)
            }, 1200)
            // --- конец mock ---
            finishButton.setOnClickListener {
                if (currentTag != null) {
                    performFinalWrite()
                } else {
                    isWaitingForTagToFinish = true
                    finishButton.text = getString(R.string.attach_card_to_write)
                    startPulsationAnimation(finishButton)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (nfcAdapter != null && nfcAdapter!!.isEnabled) {
            // Включаем foreground dispatch для обработки NFC
            val intent = Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pendingIntent = android.app.PendingIntent.getActivity(
                this, 0, intent, android.app.PendingIntent.FLAG_MUTABLE
            )
            nfcAdapter!!.enableForegroundDispatch(this, pendingIntent, null, null)
        }
    }

    override fun onPause() {
        super.onPause()
        if (nfcAdapter != null) {
            nfcAdapter!!.disableForegroundDispatch(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        if (NfcAdapter.ACTION_TAG_DISCOVERED == intent.action ||
            NfcAdapter.ACTION_NDEF_DISCOVERED == intent.action ||
            NfcAdapter.ACTION_TECH_DISCOVERED == intent.action) {

            val tag: Tag? = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
            if (tag != null) {
                handleNfcTag(tag)
            }
        }
    }

    private fun handleNfcTag(tag: Tag) {
        currentTag = tag
        val uid = byteArrayToHexString(tag.id).uppercase()

        if (!finishRegistrationMode) {
            currentUid = uid
            runOnUiThread {
                uidText.text = getString(R.string.uid_label, uid)
                statusText.text = getString(R.string.card_detected)
                registerButton.isEnabled = true
            }
        } else if (isWaitingForTagToFinish) {
            runOnUiThread {
                performFinalWrite()
            }
        }
    }

    private fun registerCard() {
        if (currentUid == null) {
            Toast.makeText(this, getString(R.string.no_card_detected), Toast.LENGTH_SHORT).show()
            return
        }

        try {
            // Записываем UID в блок 1 сектора 0
            writeUidToBlock1(currentUid!!)

            // Открываем Telegram бота с UID
            openTelegramBot(currentUid!!)

            Toast.makeText(this, getString(R.string.card_registered_success), Toast.LENGTH_LONG).show()

            // Возвращаем результат
            val resultIntent = Intent()
            resultIntent.putExtra(EXTRA_UID, currentUid)
            setResult(Activity.RESULT_OK, resultIntent)
            finish()

        } catch (e: Exception) {
            Log.e("CardRegistration", "Ошибка при регистрации карты: ${e.message}", e)
            Toast.makeText(this, getString(R.string.registration_error), Toast.LENGTH_LONG).show()
        }
    }

    private fun writeUidToBlock1(uid: String) {
        val mfc = MifareClassic.get(currentTag)
        if (mfc == null) {
            throw IOException("Не удалось получить MifareClassic")
        }
        try {
            mfc.connect()
            // Аутентификация с сектором 0
            if (!mfc.authenticateSectorWithKeyA(0, MifareClassic.KEY_DEFAULT) &&
                !mfc.authenticateSectorWithKeyB(0, MifareClassic.KEY_DEFAULT)) {
                throw IOException("Не удалось аутентифицироваться с сектором 0")
            }
            val uidBytes = hexStringToByteArray(uid)
            val blockData = ByteArray(16)
            System.arraycopy(uidBytes, 0, blockData, 0, minOf(uidBytes.size, 4))
            // Записываем в блок 1 сектора 0
            mfc.writeBlock(1, blockData)
            Log.d("CardRegistration", "UID $uid успешно записан в блок 1 сектора 0")
        } finally {
            try {
                mfc.close()
            } catch (e: IOException) {
                Log.e("CardRegistration", "Ошибка при закрытии соединения: "+e.message)
            }
        }
    }

    private fun openTelegramBot(uid: String) {
        try {
            // Создаем deep link для Telegram бота
            val telegramUrl = "https://t.me/$TELEGRAM_BOT_USERNAME?start=$uid"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(telegramUrl))
            startActivity(intent)
        } catch (e: Exception) {
            Log.e("CardRegistration", "Ошибка при открытии Telegram: "+e.message, e)
            Toast.makeText(this, getString(R.string.telegram_open_error), Toast.LENGTH_SHORT).show()
        }
    }

    private fun writeUidToSector1Block0(uid: String) {
        val mfc = MifareClassic.get(currentTag)
        if (mfc == null) {
            throw IOException("Не удалось получить MifareClassic")
        }
        try {
            mfc.connect()
            if (!mfc.authenticateSectorWithKeyA(1, MifareClassic.KEY_DEFAULT) &&
                !mfc.authenticateSectorWithKeyB(1, MifareClassic.KEY_DEFAULT)) {
                throw IOException("Не удалось аутентифицироваться с сектором 1")
            }
            val uidBytes = hexStringToByteArray(uid)
            val blockData = ByteArray(16)
            System.arraycopy(uidBytes, 0, blockData, 0, minOf(uidBytes.size, 4))
            mfc.writeBlock(4, blockData) // блок 0 сектора 1 = 4
        } finally {
            try { mfc.close() } catch (_: Exception) {}
        }
    }

    private fun writeToTagWithBalance(tag: Tag, balanceText: String) {
        val mfc = MifareClassic.get(tag)
        if (mfc == null) throw IOException("Не удалось получить MifareClassic")
        try {
            mfc.connect()
            // Здесь вызывается логика записи баланса, эмулируем через Utils или свою функцию
            // Например, если есть NfcTagProcessor.writeToTag(tag, balanceText)
            // Или просто записать в нужный сектор/блок
            // Для примера:
            // val nfcTagProcessor = NfcTagProcessor(this)
            // nfcTagProcessor.writeToTag(tag, balanceText)
            // ---
            // Здесь просто имитируем вызов
        } finally {
            try { mfc.close() } catch (_: Exception) {}
        }
    }

    private fun performFinalWrite() {
        isWaitingForTagToFinish = false
        stopPulsationAnimation()
        finishButton.text = getString(R.string.finish_registration)

        if (currentTag == null) {
            isWaitingForTagToFinish = true
            finishButton.text = getString(R.string.attach_card_to_write)
            startPulsationAnimation(finishButton)
            return
        }
        try {
            // Сначала строго записываем блок 1 сектора 0
            val tgId = intent.getStringExtra("tg_id") ?: "0"
            val block1 = PlaintainDump.makeSector0Block1(finishUid!!, tgId)
            val mfc = MifareClassic.get(currentTag)
            mfc.connect()
            writeToSector(mfc, 0, 1, MifareClassic.KEY_DEFAULT!!, MifareClassic.KEY_DEFAULT!!, block1, 0)
            mfc.close()
            // Затем вызываем writeToTag
            val processor = NfcTagProcessor(this)
            processor.writeToTag(currentTag!!, true, { /* no-op */ })
            Toast.makeText(this, getString(R.string.registration_complete), Toast.LENGTH_LONG).show()
            setResult(Activity.RESULT_OK)
            finish()
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.registration_error), Toast.LENGTH_LONG).show()
        }
    }

    private fun startPulsationAnimation(view: View) {
        pulsationAnimator?.cancel()
        pulsationAnimator = ObjectAnimator.ofFloat(view, "alpha", 1f, 0.5f, 1f).apply {
            duration = 1500
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            start()
        }
    }

    private fun stopPulsationAnimation() {
        pulsationAnimator?.cancel()
        finishButton.alpha = 1f
    }

    // Вспомогательные функции
    private fun byteArrayToHexString(bytes: ByteArray): String {
        return bytes.joinToString("") { "%02X".format(it) }
    }

    private fun hexStringToByteArray(hex: String): ByteArray {
        val len = hex.length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            data[i / 2] = ((Character.digit(hex[i], 16) shl 4) + Character.digit(hex[i + 1], 16)).toByte()
            i += 2
        }
        return data
    }
} 