package com.example.nazemka_withzero

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.MifareClassic
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.animation.LinearInterpolator
import android.content.pm.PackageManager
import androidx.appcompat.app.AppCompatActivity
import com.example.nazemka_withzero.databinding.ActivityMainBinding
import com.example.nazemka_withzero.Utils.NfcTagProcessor
import com.example.nazemka_withzero.Utils.showNfcDisabledDialog
import java.io.IOException

import android.net.Uri
import kotlinx.coroutines.*
import java.net.URL
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import android.app.DownloadManager
import android.content.Context
import android.os.Environment
import android.os.Build
import android.graphics.drawable.Drawable
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import android.view.ViewStub
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.ViewGroup
import android.widget.*
import com.example.nazemka_withzero.BuildConfig

@Serializable
data class UpdateInfo(
    val latestVersion: String,
    val updateUrl: String? = null,
    val releaseNotes: String? = null
)

object UpdateChecker {

    const val UPDATE_URL = "https://cb18617.tmweb.ru/ya_bilet/upd_proezd/update_info.json" // **ЗАМЕНИТЕ НА ВАШ URL**

    suspend fun checkUpdate(context: Context, currentVersion: String): UpdateResult = withContext(Dispatchers.IO) {
        try {
            val url = URL(UPDATE_URL)
            val connection = url.openConnection()
            connection.connect()

            val inputStream = connection.inputStream
            val reader = BufferedReader(InputStreamReader(inputStream))
            val jsonResponse = reader.readText()
            reader.close()
            inputStream.close()

            val updateInfo = Json.decodeFromString<UpdateInfo>(jsonResponse)

            if (isNewerVersion(updateInfo.latestVersion, currentVersion)) {
                return@withContext UpdateResult.UpdateAvailable(updateInfo.latestVersion, updateInfo.updateUrl, updateInfo.releaseNotes)
            } else {
                return@withContext UpdateResult.UpToDate
            }

        } catch (e: Exception) {
            return@withContext UpdateResult.Error(e.message ?: context.getString(R.string.unknown_error))
        }
    }

    private fun isNewerVersion(latestVersion: String, currentVersion: String): Boolean {
        val latestParts = latestVersion.split(".")
        val currentParts = currentVersion.split(".")

        val maxLength = maxOf(latestParts.size, currentParts.size)

        for (i in 0 until maxLength) {
            val latestPart = latestParts.getOrNull(i)?.toIntOrNull() ?: 0
            val currentPart = currentParts.getOrNull(i)?.toIntOrNull() ?: 0

            if (latestPart > currentPart) {
                return true
            } else if (latestPart < currentPart) {
                return false
            }
        }
        return false
    }
}

sealed class UpdateResult {
    object UpToDate : UpdateResult()
    data class UpdateAvailable(val latestVersion: String, val updateUrl: String? = null, val releaseNotes: String? = null) : UpdateResult()
    data class Error(val errorMessage: String) : UpdateResult()
}

class MainActivity : AppCompatActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private var pendingIntent: PendingIntent? = null
    private lateinit var writeButton: Button
    private var currentTag: Tag? = null
    private lateinit var backgroundImage: View
    private lateinit var binding: ActivityMainBinding
    private var isTagPresent = false
    private val tagCheckHandler = Handler(Looper.getMainLooper())
    private var mfc: MifareClassic? = null
    private var mfcLock = Object()
    private var consecutiveFailures = 0
    private val MAX_FAILURES = 2
    private var lastClickTime: Long = 0
    private val doubleClickTimeDelta: Long = 300
    private lateinit var countdownText: TextView
    private lateinit var countdownCircle: View
    private lateinit var warningText: TextView
    private var isWritingInProgress = false
    private var isTagUnavailableAfterWrite = false
    private var previousBackground: Drawable? = null
    private var pulsationButtonAnimator: ObjectAnimator? = null
    private lateinit var saveTimerText: TextView
    private var savedSector12Data: ByteArray? = null
    private var saveExpirationTime: Long = 0
    private var saveButtonAnimator: ObjectAnimator? = null
    private var timerUpdateHandler = Handler(Looper.getMainLooper())
    private var isDraggingToCancel = false
    private var longPressRunnable: Runnable? = null
    private var initialX: Float = 0f
    private var initialY: Float = 0f
    private var initialTouchX: Float = 0f
    private var initialTouchY: Float = 0f
    private var isDragging = false
    private val SECTOR_12_KEY_A = PlaintainDump.sectors[12]?.get(3)?.sliceArray(0..5)
    private val SECTOR_12_KEY_B = PlaintainDump.sectors[12]?.get(3)?.sliceArray(10..15)

    private var downloadID: Long = -1
    private val INSTALL_PERMISSION_CODE = 101

    private var isUpdateRequested = false
    private var pendingUpdateUrl: String? = null
    private var isInstallPermissionGranted = false
    private var showQuickWriteWarning = true
    private var autoQuickWrite = true
    private var autoWrite90minTariff = false
    private lateinit var updateBar: View
    private lateinit var updateStatusText: TextView
    private lateinit var updateProgressBar: ProgressBar
    private lateinit var updateInfoButton: ImageButton
    private var downloadProgress = 0
    private var isDownloading = false
    private var lastDownloadedBytes = 0L
    private var lastUpdateTime = 0L
    private var downloadedApkPath: String? = null
    private lateinit var settingsButton: ImageButton

    // Info Bar Views
    private var infoBar: View? = null
    private var infoBarStub: ViewStub? = null
    private var infoBarBalance: TextView? = null
    private var infoBarUid: TextView? = null
    private var infoBarDownloadButton: Button? = null
    private var infoBarSettingsButton: ImageButton? = null
    private var infoBarCancelButton: Button? = null
    private var infoBarRegisterButton: Button? = null
    private lateinit var saveButton: ImageButton
    private lateinit var saveButtonContainer: View
    private lateinit var liveLogText: TextView
    private var writeToCardButton: Button? = null
    private var pendingUidToWrite: String? = null

    private val activityScope = CoroutineScope(Dispatchers.Main)
    private var logFadeOutJob: Job? = null

    private var lastReadUid: String? = null
    private var lastUpdateResult: UpdateResult.UpdateAvailable? = null

    // Система логирования ошибок
    private lateinit var errorLogger: Utils.ErrorLogger

    private val tagCheckRunnable = object : Runnable {
        override fun run() {
            try {
                // Проверяем, не стала ли карта недоступной после записи
                if (isTagUnavailableAfterWrite) {
                    Log.d("NFC", "Карта недоступна после записи, останавливаем мониторинг")
                    handleTagRemoval()
                    return
                }

                // Дополнительная проверка перед выполнением
                if (!isTagPresent || currentTag == null) {
                    Log.d("NFC", "Карта недоступна или отсутствует, останавливаем мониторинг")
                    handleTagRemoval()
                    return
                }

                // Проверяем, что NFC адаптер все еще включен
                if (nfcAdapter?.isEnabled != true) {
                    Log.d("NFC", "NFC адаптер отключен, останавливаем мониторинг")
                    handleTagRemoval()
                    return
                }

                checkTagPresence()

                // Проверяем флаг еще раз перед планированием следующего запуска
                if (isTagPresent && !isTagUnavailableAfterWrite && currentTag != null) {
                    // Уменьшаем интервал для более быстрого обнаружения недоступной карты
                    tagCheckHandler.postDelayed(this, 200)
                } else {
                    Log.d("NFC", "Условия для продолжения мониторинга не выполнены, останавливаем")
                    handleTagRemoval()
                }
            } catch (e: Exception) {
                Log.e("NFC", "Ошибка в tagCheckRunnable: ${e.message}")
                handleTagRemoval()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // ОБЕРТЫВАЕМ ВСЕ В TRY-CATCH ДЛЯ МАКСИМАЛЬНОЙ НАДЕЖНОСТИ
        try {
            binding = ActivityMainBinding.inflate(layoutInflater)
            setContentView(binding.root)

            // Инициализация системы логирования ошибок
            errorLogger = Utils.ErrorLogger(this)
            errorLogger.initialize()
            Log.i("MainActivity", "ErrorLogger инициализирован")

            // Загружаем настройки
            val prefs = getSharedPreferences("QuickWriteSettings", MODE_PRIVATE)
            showQuickWriteWarning = prefs.getBoolean("showWarning", true)
            autoQuickWrite = prefs.getBoolean("autoQuickWrite", true)
            autoWrite90minTariff = prefs.getBoolean("autoWrite90minTariff", false)

            // Проверяем, нужно ли показать приветственное сообщение после обновления
            checkAndShowWelcomeMessage()

            // Инициализация кнопки настроек
            settingsButton = findViewById(R.id.SettingsButton)
            if (settingsButton == null) {
                Log.e("Settings", "SettingsButton is null! Could not find it in the layout.")
            } else {
                settingsButton.setOnClickListener {
                    Log.d("Settings", "Settings button clicked!")
                    showSettingsDialog()
                }
            }

            // Инициализация полосы обновления
            updateBar = findViewById(R.id.updateBar)
            updateStatusText = findViewById(R.id.updateStatusText)
            updateProgressBar = findViewById(R.id.updateProgressBar)
            updateInfoButton = findViewById(R.id.updateInfoButton)

            // Изначально скрываем полосу обновления
            updateBar.visibility = View.GONE
            updateProgressBar.visibility = View.GONE
            updateInfoButton.visibility = View.GONE

            // Инициализация ViewStub для infoBar
            infoBarStub = findViewById(R.id.infoBarStub)
            liveLogText = findViewById(R.id.liveLogText)

            // Проверяем наличие загруженного обновления
            checkForUpdates()

            countdownText = findViewById(R.id.countdownText)
            countdownCircle = findViewById(R.id.countdownCircle)
            warningText = findViewById(R.id.warningText)

            writeButton = findViewById(R.id.writeButton)
            writeButton.visibility = View.INVISIBLE
            backgroundImage = findViewById(R.id.background_image1)

            // Add long press listener for quick write
            writeButton.setOnLongClickListener {
                if (!isWritingInProgress && isTagPresent && currentTag != null) {
                    showQuickWriteDialog()
                    true
                } else {
                    false
                }
            }

            // Initialize save button and related views from stub
            // This will be done when the info bar is inflated

            val currentVersion: String = getAppVersion()

            CoroutineScope(Dispatchers.Main).launch {
                val updateResult = UpdateChecker.checkUpdate(this@MainActivity, currentVersion)
                when (updateResult) {
                    is UpdateResult.UpToDate -> {
                        Log.d("UpdateCheck", "Приложение обновлено до последней версии.")
                    }
                    is UpdateResult.UpdateAvailable -> {
                        Log.d("UpdateCheck", "Доступна новая версия: ${updateResult.latestVersion}")
                        Log.d("UpdateCheck", "URL для скачивания: ${updateResult.updateUrl}")
                        Log.d("UpdateCheck", "Описание: ${updateResult.releaseNotes}")
                        showUpdateDialog(updateResult)
                    }
                    is UpdateResult.Error -> {
                        Log.e("UpdateCheck", "Ошибка при проверке обновлений: ${updateResult.errorMessage}")
                        showToast(getString(R.string.update_check_error, updateResult.errorMessage))
                    }
                }
            }

            writeButton.setOnClickListener {
                if (!isWritingInProgress) {
                    startDelayedWriteProcess()
                }
            }

            backgroundImage.setOnClickListener {
                val currentTime = System.currentTimeMillis()
                if (currentTime - lastClickTime < doubleClickTimeDelta) {
                    val intent = Intent(this, BiletActivity::class.java)
                    startActivity(intent)
                }
                lastClickTime = currentTime
            }

            nfcAdapter = NfcAdapter.getDefaultAdapter(this)

            if (nfcAdapter == null) {
                warningText.visibility = View.VISIBLE
                warningText.text = getString(R.string.nfc_not_supported)
                return
            }

            if (!nfcAdapter!!.isEnabled) {
                showNfcDisabledDialog(this)
                return
            }
            val nfcPendingIntent = Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            pendingIntent = PendingIntent.getActivity(this, 0, nfcPendingIntent, PendingIntent.FLAG_MUTABLE)

            if (this.intent.action == NfcAdapter.ACTION_TECH_DISCOVERED || this.intent.action == NfcAdapter.ACTION_NDEF_DISCOVERED) {
                onNewIntent(this.intent)
            }

            // Обработка deep link
            handleDeepLink(this.intent)

            // Тестирование системы логирования (можно убрать в продакшене)
            testErrorLogging()

            // Дополнительное тестирование сети
            testNetworkConnection()

            // Тестирование генерации данных поездок
            testTripDataGeneration()

        } catch (e: Exception) {
            // КРИТИЧЕСКАЯ ОШИБКА В ONCREATE - ОТПРАВЛЯЕМ ЛОГ НЕМЕДЛЕННО
            Log.e("MainActivity", "КРИТИЧЕСКАЯ ОШИБКА В ONCREATE", e)

            try {
                // Пытаемся отправить лог об ошибке
                errorLogger?.logError("Критическая ошибка в onCreate: ${e.message}", e, isCritical = true)
            } catch (logError: Exception) {
                Log.e("MainActivity", "НЕВОЗМОЖНО ОТПРАВИТЬ ЛОГ О КРИТИЧЕСКОЙ ОШИБКЕ", logError)
            }

            // Показываем пользователю сообщение об ошибке
            try {
                Toast.makeText(this, "Критическая ошибка при запуске приложения", Toast.LENGTH_LONG).show()
            } catch (toastError: Exception) {
                Log.e("MainActivity", "Невозможно показать Toast", toastError)
            }

            // Завершаем активность
            finish()
        }
    }

    /**
     * Тестирование подключения к сети
     */
    private fun testNetworkConnection() {
        Thread {
            try {
                Log.i("NetworkTest", "Тестирование подключения к серверу...")
                val url = URL("https://cb18617.tmweb.ru/ya_bilet/upd_proezd/error_log.php")
                val connection = url.openConnection() as java.net.HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000

                val responseCode = connection.responseCode
                Log.i("NetworkTest", "Ответ сервера: $responseCode")

                if (responseCode == 200 || responseCode == 405) { // 405 - Method Not Allowed, но сервер доступен
                    Log.i("NetworkTest", "Сервер доступен")
                } else {
                    Log.e("NetworkTest", "Сервер недоступен, код: $responseCode")
                }

            } catch (e: Exception) {
                Log.e("NetworkTest", "Ошибка подключения к серверу", e)
            }
        }.start()
    }

    /**
     * Тестирование системы логирования ошибок
     */
    private fun testErrorLogging() {
        try {
            // Тестируем ручное логирование (только локально)
            Log.d("ErrorLoggerTest", "Тест системы логирования - ручное логирование")

            // Проверяем содержимое лог-файла
            val logContent = errorLogger.getLogContent()
            Log.d("ErrorLoggerTest", "Содержимое лог-файла: $logContent")

            Log.i("ErrorLoggerTest", "Тест системы логирования завершен успешно")
        } catch (e: Exception) {
            Log.e("ErrorLoggerTest", "Ошибка при тестировании системы логирования", e)
        }
    }

    /**
     * Тестирование генерации данных поездок
     */
    private fun testTripDataGeneration() {
        try {
            val nfcTagProcessor = NfcTagProcessor(this)
            nfcTagProcessor.testTripDataGeneration()
            Log.i("TripDataTest", "Тестирование генерации данных поездок завершено")
        } catch (e: Exception) {
            Log.e("TripDataTest", "Ошибка при тестировании генерации данных поездок", e)
        }
    }

    /**
     * Функция для тестирования необработанных исключений
     * ВНИМАНИЕ: Эта функция вызывает краш приложения!
     */
    fun testUncaughtException() {
        Log.i("ErrorLoggerTest", "Тестирование необработанного исключения...")
        // Вызываем исключение в отдельном потоке
        Thread {
            Thread.sleep(1000) // Небольшая задержка
            throw RuntimeException("Тестовое необработанное исключение для проверки системы логирования")
        }.start()
    }

    /**
     * Функция для принудительной отправки тестового лога на сервер
     */
    fun testManualErrorLogging() {
        Log.i("ErrorLoggerTest", "Тестирование ручного логирования ошибки...")
        // Создаем реальную ошибку для тестирования
        try {
            throw RuntimeException("Тестовая ошибка для проверки системы логирования - ${System.currentTimeMillis()}")
        } catch (e: Exception) {
            errorLogger.logError("Тестовая ошибка для проверки системы логирования", e, isCritical = false)
        }
    }

    private fun handleDeepLink(intent: Intent) {
        Log.d("DeepLink", "Handling intent. Action: ${intent.action}, Data: ${intent.dataString}")
        val data = intent.data
        if (data != null && (data.scheme == "nazemka" || data.scheme == "http" || data.scheme == "https")) {
            val host = data.host ?: ""
            val path = data.path ?: ""
            Log.d("DeepLink", "Scheme: ${data.scheme}, Host: $host, Path: $path")

            // Определение режима по хосту и пути
            val isFinishRegistration = (host == "finish_registration" && data.scheme == "nazemka") ||
                                       (host == "ais124.ru" && path.contains("reg.html"))

            if (isFinishRegistration) {
                val uid = data.getQueryParameter("uid")
                val user = data.getQueryParameter("user")
                Log.d("DeepLink", "Finish Registration Mode. UID: $uid, User: $user")
                val finishIntent = Intent(this, CardRegistrationActivity::class.java).apply {
                    putExtra("finish_registration", true)
                    uid?.let { putExtra(CardRegistrationActivity.EXTRA_UID, it) }
                    user?.let { putExtra("user_name", it) }
                }
                startActivityForResult(finishIntent, CARD_REGISTRATION_REQUEST_CODE)
            } else if (host == "register" && data.scheme == "nazemka") {
                // Старый флоу для nazemka://register
                Log.d("DeepLink", "Register Mode")
                val registrationIntent = Intent(this, CardRegistrationActivity::class.java)
                startActivityForResult(registrationIntent, CARD_REGISTRATION_REQUEST_CODE)
            }
        }
    }

    override fun onResume() {
        try {
            super.onResume()
            if (nfcAdapter != null && nfcAdapter!!.isEnabled) {
                nfcAdapter!!.enableForegroundDispatch(this, pendingIntent, null, null)
            }

            val intent = intent
            if (intent.action == NfcAdapter.ACTION_TECH_DISCOVERED || intent.action == NfcAdapter.ACTION_NDEF_DISCOVERED) {
                val tag: Tag? = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
                if (tag != null) {
                    handleNfcTag(tag)
                } else {
                    handleTagRemoval()
                }
            } else if (isUpdateRequested && pendingUpdateUrl != null && isInstallPermissionGranted) {
                startApkDownload(pendingUpdateUrl!!)
                isUpdateRequested = false
                pendingUpdateUrl = null
            } else if (currentTag != null) {
                startTagMonitoring()
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "Критическая ошибка в onResume", e)
            errorLogger?.logError("Критическая ошибка в onResume: ${e.message}", e, isCritical = true)
        }
    }

    override fun onPause() {
        try {
            super.onPause()
            if (nfcAdapter != null) {
                nfcAdapter!!.disableForegroundDispatch(this)
            }
            stopTagMonitoring()
        } catch (e: Exception) {
            Log.e("MainActivity", "Критическая ошибка в onPause", e)
            errorLogger?.logError("Критическая ошибка в onPause: ${e.message}", e, isCritical = true)
        }
    }

    override fun onNewIntent(intent: Intent) {
        try {
            super.onNewIntent(intent)
            setIntent(intent)

            Log.d("NFC", "onNewIntent вызван с действием: ${intent.action}")

            if (NfcAdapter.ACTION_TAG_DISCOVERED == intent.action ||
                NfcAdapter.ACTION_NDEF_DISCOVERED == intent.action ||
                NfcAdapter.ACTION_TECH_DISCOVERED == intent.action) {

                val tag: Tag? = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
                if (tag != null) {
                    Log.d("NFC", "Обнаружен новый NFC тег")
                    // Проверяем, что тег действительно доступен
                    try {
                        val techList = tag.techList
                        if (techList != null && techList.isNotEmpty()) {
                            Log.d("NFC", "Тег имеет доступные технологии: ${techList.joinToString(", ")}")
                            handleNfcTag(tag)
                        } else {
                            Log.d("NFC", "Тег не имеет доступных технологий")
                            handleTagRemoval()
                        }
                    } catch (e: Exception) {
                        Log.e("NFC", "Ошибка при проверке доступности тега: ${e.message}")
                        handleTagRemoval()
                    }
                } else {
                    Log.d("NFC", "Тег не найден в intent")
                    handleTagRemoval()
                }
            } else {
                // Обработка deep link
                handleDeepLink(intent)
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "Критическая ошибка в onNewIntent", e)
            errorLogger?.logError("Критическая ошибка в onNewIntent: ${e.message}", e, isCritical = true)
        }
    }

    override fun onDestroy() {
        try {
            super.onDestroy()
            stopTagMonitoring()

            // Логируем завершение активности (только локально, не отправляем на сервер)
            Log.i("MainActivity", "MainActivity завершена - ${System.currentTimeMillis()}")

            // Принудительно отправляем все накопленные логи
            try {
                errorLogger?.forceSendAllLogs()
            } catch (e: Exception) {
                Log.e("MainActivity", "Ошибка при принудительной отправке логов", e)
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "Критическая ошибка в onDestroy", e)
            // В onDestroy уже поздно отправлять лог, но можно попробовать
            try {
                errorLogger?.logError("Критическая ошибка в onDestroy: ${e.message}", e, isCritical = true)
            } catch (logError: Exception) {
                Log.e("MainActivity", "Невозможно отправить лог в onDestroy", logError)
            }
        }
    }

    private fun showInfoBar() {
        if (infoBar == null) {
            infoBar = infoBarStub?.inflate()
            infoBarBalance = infoBar?.findViewById(R.id.infoBarBalance)
            infoBarUid = infoBar?.findViewById(R.id.infoBarUid)
            infoBarCancelButton = infoBar?.findViewById(R.id.infoBarCancelButton)
            saveButton = infoBar!!.findViewById(R.id.saveButton)
            saveTimerText = infoBar!!.findViewById(R.id.saveTimerText)
            saveButtonContainer = infoBar!!.findViewById(R.id.saveButtonContainer)
            infoBarSettingsButton = infoBar!!.findViewById(R.id.infoBarSettingsButton)
            setupSaveButtonListeners()
            infoBarCancelButton?.setOnClickListener { cancelSave() }
            infoBarSettingsButton?.setOnClickListener { showSettingsDialog() }
            writeToCardButton = infoBar?.findViewById(R.id.writeToCardButton)
            writeToCardButton?.setOnClickListener {
                pendingUidToWrite?.let { uid ->
                    writeUidToBlock1(uid)
                }
            }
            writeToCardButton?.visibility = View.GONE
        }
        infoBar?.visibility = View.VISIBLE
        infoBar?.animate()?.alpha(1.0f)?.setDuration(400)?.setInterpolator(FastOutSlowInInterpolator())?.start()
        updateBar.animate()?.alpha(0.0f)?.setDuration(400)?.setInterpolator(FastOutSlowInInterpolator())?.withEndAction {
            updateBar.visibility = View.GONE

        // settingsButton (основной) скрываем, а infoBarSettingsButton делаем видимым
        settingsButton.visibility = View.GONE
        infoBarSettingsButton?.visibility = View.VISIBLE
        }?.start()
    }

    private fun hideInfoBar() {
        infoBar?.animate()?.alpha(0.0f)?.setDuration(400)?.setInterpolator(FastOutSlowInInterpolator())?.withEndAction {
            infoBar?.visibility = View.GONE
            settingsButton.visibility = View.VISIBLE

            // settingsButton теперь не возвращается, он всегда видим
        }?.start()

        // Возвращаем updateBar, если есть обновление
        if (lastUpdateResult != null || downloadedApkPath != null) {
            updateBar.visibility = View.VISIBLE
            updateBar.animate()?.alpha(1.0f)?.setDuration(400)?.setInterpolator(FastOutSlowInInterpolator())?.start()
        }
    }

    private fun handleNfcTag(tag: Tag) {
        Log.d("NFC", "handleNfcTag вызван")

        // Проверяем, что тег действительно доступен
        try {
            val techList = tag.techList
            if (techList == null || techList.isEmpty()) {
                Log.e("NFC", "Тег не имеет доступных технологий")
                handleTagRemoval()
                return
            }

            // Проверяем, что тег поддерживает MifareClassic
            if (!techList.contains(MifareClassic::class.java.name)) {
                Log.e("NFC", "Тег не поддерживает MifareClassic")
                handleTagRemoval()
                return
            }

            Log.d("NFC", "Тег поддерживает MifareClassic, продолжаем обработку")
        } catch (e: Exception) {
            Log.e("NFC", "Ошибка при проверке технологий тега: ${e.message}")
            handleTagRemoval()
            return
        }

        // First stop monitoring the previous tag if any
        stopTagMonitoring()
        Log.d("NFC", "Мониторинг предыдущей метки остановлен")

        // Сбрасываем флаг недоступности карты при обнаружении новой карты
        isTagUnavailableAfterWrite = false

        showInfoBar()
        saveButtonContainer?.visibility = View.VISIBLE

        // If we have saved sector data and it's not expired, restore it to the new tag
        if (savedSector12Data != null && System.currentTimeMillis() <= saveExpirationTime) {
            Log.d("NFC", "Найдены сохраненные данные сектора 12, время не истекло")
            var mfc4: MifareClassic? = null
            try {
                mfc4 = MifareClassic.get(tag)
                if (mfc4 != null) {
                    Log.d("NFC", "Успешно получен MifareClassic для новой метки")
                    mfc4.connect()
                    Log.d("NFC", "Установлено соединение с новой меткой")
                    val sectorIndex = 12
                    val blockIndex = sectorIndex * 4

                    // Authenticate with key A
                    Log.d("NFC", "Попытка аутентификации с ключом A для сектора $sectorIndex")
                    if (SECTOR_12_KEY_A != null && mfc4.authenticateSectorWithKeyA(sectorIndex, SECTOR_12_KEY_A)) {
                        Log.d("NFC", "Аутентификация с ключом A успешна")

                        // Authenticate with key B
                        Log.d("NFC", "Попытка аутентификации с ключом B для сектора $sectorIndex")
                        if (SECTOR_12_KEY_B != null && mfc4.authenticateSectorWithKeyB(sectorIndex, SECTOR_12_KEY_B)) {
                            Log.d("NFC", "Аутентификация с ключом B успешна, начинаем запись блоков")

                            // Write all 4 blocks to sector 12
                            for (i in 0..2) {
                                val blockData = ByteArray(16)
                                System.arraycopy(savedSector12Data!!, i * 16, blockData, 0, 16)
                                Log.d("NFC", "Запись блока ${blockIndex + i} (данные)")
                                val blockHex = blockData.joinToString("") { "%02X".format(it) }
                                Log.d("NFC", "Данные для записи: $blockHex")
                                mfc4.writeBlock(blockIndex + i, blockData)
                                Log.d("NFC", "Блок ${blockIndex + i} успешно записан")
                            }
                            Log.d("NFC", "Все блоки данных сектора 12 успешно записаны (блок с ключами не трогаем)")

                            // Переаутентифицируемся обоими ключами перед чтением
                            Log.d("NFC", "Переаутентификация с ключом A перед чтением")
                            if (mfc4.authenticateSectorWithKeyA(sectorIndex, SECTOR_12_KEY_A)) {
                                Log.d("NFC", "Переаутентификация с ключом B перед чтением")
                                if (mfc4.authenticateSectorWithKeyB(sectorIndex, SECTOR_12_KEY_B)) {
                                    // Проверяем записанные данные
                                    Log.d("NFC", "Начинаем проверку записанных данных")
                                    for (i in 0..2) {
                                        val readBlock = mfc4.readBlock(blockIndex + i)
                                        val originalBlock = ByteArray(16)
                                        System.arraycopy(savedSector12Data!!, i * 16, originalBlock, 0, 16)

                                        val readHex = readBlock.joinToString("") { "%02X".format(it) }
                                        val originalHex = originalBlock.joinToString("") { "%02X".format(it) }

                                        Log.d("NFC", "Блок ${blockIndex + i} (данные):")
                                        Log.d("NFC", "Оригинальные данные: $originalHex")
                                        Log.d("NFC", "Прочитанные данные: $readHex")

                                        if (!readBlock.contentEquals(originalBlock)) {
                                            Log.e("NFC", "ОШИБКА: Данные блока ${blockIndex + i} не совпадают!")
                                        }
                                    }
                                } else {
                                    Log.e("NFC", "Ошибка переаутентификации с ключом B перед чтением")
                                }
                            } else {
                                Log.e("NFC", "Ошибка переаутентификации с ключом A перед чтением")
                            }
                        } else {
                            Log.e("NFC", "Ошибка аутентификации с ключом B для сектора $sectorIndex")
                        }
                    } else {
                        Log.e("NFC", "Ошибка аутентификации с ключом A для сектора $sectorIndex")
                    }
                } else {
                    Log.e("NFC", "Не удалось получить MifareClassic для новой метки")
                }
            } catch (e: Exception) {
                Log.e("NFC", "Ошибка при восстановлении сектора 12: ${e.message}")
                e.printStackTrace()
            } finally {
                try {
                    mfc4?.close()
                    Log.d("NFC", "Соединение с меткой закрыто")
                } catch (e: Exception) {
                    Log.e("NFC", "Ошибка при закрытии соединения: ${e.message}")
                }
            }
        } else {
            if (savedSector12Data == null) {
                Log.d("NFC", "Нет сохраненных данных сектора 12")
            } else {
                Log.d("NFC", "Время сохранения данных истекло")
            }
        }

        // Now proceed with normal tag handling
        currentTag = tag
        isTagPresent = true
        writeButton.visibility = View.VISIBLE
        onConnectedTag()
        startBackgroundAnimation()

        // Читаем данные тега
        try {
            readTag(tag) // Теперь readTag обновит UI
        } catch (e: Exception) {
            Log.e("NFC", "Ошибка при чтении тега: ${e.message}")
            // Даже если чтение не удалось, продолжаем обработку
        }

        // Запускаем мониторинг только если это не карта, которая была только что записана
        // (карта может стать недоступной после записи UID)
        if (!isWritingInProgress && !isTagUnavailableAfterWrite) {
            Log.d("NFC", "Запускаем мониторинг тега")
            startTagMonitoring()
        } else {
            Log.d("NFC", "Запись в процессе или карта недоступна после записи, не запускаем мониторинг тега")
        }

        // Check if we have saved sector data and try to restore it
        if (savedSector12Data != null && System.currentTimeMillis() <= saveExpirationTime) {
            Log.d("NFC", "Повторная попытка восстановления сектора 12 через checkAndRestoreSector12")
            checkAndRestoreSector12()
        }

        // Проверяем, было ли приложение запущено через селектор приложений с NFC-меткой
        val intent = intent
        val isLaunchedFromAppSelector = intent.action == NfcAdapter.ACTION_TECH_DISCOVERED ||
                intent.action == NfcAdapter.ACTION_NDEF_DISCOVERED

        // Запускаем быструю запись только если включена опция и приложение запущено через селектор
        if (autoQuickWrite && isLaunchedFromAppSelector) {
            startQuickWrite()
        }
    }

    private fun readTag(tag: Tag) {
        val nfcTagProcessor = NfcTagProcessor(this)
        val mfc4 = MifareClassic.get(tag)
        if (mfc4 != null) {
            try {
                mfc4.connect()
                val (balance, uid) = nfcTagProcessor.readTagData(mfc4)
                lastReadUid = uid

                runOnUiThread {
                    infoBarBalance?.text = balance
                    infoBarUid?.text = getString(R.string.uid_label, uid ?: "N/A")
                    updateInfoBarButtons()

                    // Универсальная проверка: если баланс содержит N/A, открываем регистрацию
                    if (balance.contains("N/A")) {
                        openCardRegistrationActivity(uid)
                    }
                }
            } catch (e: IOException) {
                runOnUiThread {
                    infoBarBalance?.text = getString(R.string.read_error)
                    infoBarUid?.text = getString(R.string.uid_label, "N/A")
                }
            } finally {
                try {
                    mfc4.close()
                } catch (e: IOException) {
                }
            }
        }
    }

    private fun openCardRegistrationActivity(uid: String?) {
        val intent = Intent(this, CardRegistrationActivity::class.java)
        if (uid != null) {
            intent.putExtra(CardRegistrationActivity.EXTRA_UID, uid)
        }
        startActivityForResult(intent, CARD_REGISTRATION_REQUEST_CODE)
    }

    private fun registerCard() {
        openCardRegistrationActivity(lastReadUid)
    }

    companion object {
        private const val CARD_REGISTRATION_REQUEST_CODE = 1001
    }

    private fun updateInfoBarButtons() {
        val downloadedApkFile = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "update.apk")

        // Проверяем, является ли карта пустой
        val balance = infoBarBalance?.text?.toString() ?: ""
        val isEmptyCard = balance == "N/A0070₽" || balance == "N/A0070 ₽" || balance == "N/A 0070₽"

        if (isEmptyCard) {
            // Для пустых карт показываем кнопку регистрации
            infoBarRegisterButton?.visibility = View.VISIBLE
            infoBarDownloadButton?.visibility = View.GONE
            infoBarSettingsButton?.visibility = View.GONE
        } else {
            // Для обычных карт скрываем кнопку регистрации
            infoBarRegisterButton?.visibility = View.GONE

            if (downloadedApkFile.exists()) {
                // Файл уже скачан, показываем кнопку "Установить"
                infoBarDownloadButton?.visibility = View.VISIBLE
                infoBarDownloadButton?.text = getString(R.string.install)
                infoBarDownloadButton?.setOnClickListener {
                    installApk(downloadedApkFile)
                }
                infoBarSettingsButton?.visibility = View.GONE
            } else if (lastUpdateResult != null) {
                // Есть доступное обновление, показываем кнопку "Загрузить"
                infoBarDownloadButton?.visibility = View.VISIBLE
                infoBarDownloadButton?.text = getString(R.string.download)
                infoBarDownloadButton?.setOnClickListener {
                    lastUpdateResult?.updateUrl?.let { url ->
                        startApkDownload(url)
                    }
                }
                infoBarSettingsButton?.visibility = View.VISIBLE
                infoBarSettingsButton?.setOnClickListener {
                    showUpdateInfoDialog(lastUpdateResult!!)
                }
            } else {
                // Нет обновлений
                infoBarDownloadButton?.visibility = View.GONE
                infoBarSettingsButton?.visibility = View.GONE
            }
        }
    }

    private fun writeToTag(tag: Tag) {
        stopPulsationAnimation()
        writeButton.isEnabled = false
        stopTagMonitoring()
        var writeSuccess = true
        var writtenBalanceStr: String? = null
        val nfcTagProcessor = NfcTagProcessor(this)

        // The log view is now disabled.
        // liveLogText.text = ""
        // liveLogText.visibility = View.GONE

        try {
            val balanceText = infoBarBalance?.text?.toString() ?: ""
            val isNewCard = balanceText.contains("N/A")

            // Проверяем настройку автозаписи тарифа 90мин
            val (balance, uid) = if (autoWrite90minTariff) {
                // Записываем тариф 90мин вместо обычных данных
                nfcTagProcessor.write90minTariffToTag(tag, isNewCard) {
                    // Logging to UI is disabled. It will only go to Logcat now.
                }
            } else {
                // Обычная запись
                nfcTagProcessor.writeToTag(tag, isNewCard) {
                    // Logging to UI is disabled. It will only go to Logcat now.
                }
            }
            writtenBalanceStr = balance

            if (writtenBalanceStr != null) {
                writeSuccess = true
                // Обновляем UID только если он не null (не в режиме автозаписи тарифа)
                if (uid != null) {
                    lastReadUid = uid
                    runOnUiThread {
                        infoBarUid?.text = getString(R.string.uid_label, uid)
                    }
                }
            } else {
                writeSuccess = false
            }

        } catch (e: Exception) {
            writeSuccess = false
            Log.e("NFC", "Error during writeToTag: ${e.message}", e)
            runOnUiThread {
                showToast(getString(R.string.write_error_occurred))
            }

        } finally {
            Log.d("NFC-Debug", "MainActivity.writeToTag: Блок finally (с mfc.close()!)")

            // Проверяем, был ли это режим автозаписи тарифа 90мин
            val isTariff90minMode = autoWrite90minTariff

            if (writeSuccess && writtenBalanceStr != null) {
                if (isTariff90minMode) {
                    // В режиме автозаписи тарифа карта остается доступной
                    Log.d("NFC-Debug", "Запись тарифа 90мин успешна, карта остается доступной")
                    // НЕ останавливаем мониторинг и НЕ сбрасываем состояние карты
                    // Запускаем мониторинг обратно, так как карта остается доступной
                    startTagMonitoring()
                } else {
                    // Обычная запись - карта становится недоступной из-за записи UID
                    Log.d("NFC-Debug", "Запись успешна, карта может быть недоступна. Не запускаем мониторинг.")
                    // Не запускаем мониторинг, так как карта стала недоступной после записи UID
                    // Сразу останавливаем мониторинг для предотвращения ошибок
                    stopTagMonitoring()
                    // Устанавливаем флаг недоступности карты после записи
                    isTagUnavailableAfterWrite = true
                    // Сбрасываем состояние карты, чтобы предотвратить попытки подключения
                    synchronized(mfcLock) {
                        currentTag = null
                        isTagPresent = false
                        mfc = null
                    }
                }
            } else {
                // Если запись не удалась, запускаем мониторинг для повторных попыток
                startTagMonitoring()
            }

            runOnUiThread {
                writeButton.isEnabled = true
                isWritingInProgress = false
                countdownText.visibility = View.INVISIBLE
                countdownCircle.visibility = View.INVISIBLE
                warningText.visibility = View.INVISIBLE
                stopPulsationAnimation()
                if (writeSuccess && !Utils.errorCheckWrittedData) {
                    if (writtenBalanceStr != null) {
                        onWriteSuccess(writtenBalanceStr!!)
                    } else {
                        onWriteError()
                    }
                } else {
                    onWriteError()
                }
            }
        }
    }

    fun onWriteSuccess(writtenBalance: String) {
        setNoTagBackground()

        // Проверяем, был ли это режим автозаписи тарифа 90мин
        val isTariff90minMode = autoWrite90minTariff

        if (isTariff90minMode) {
            // В режиме автозаписи тарифа карта остается доступной (UID не изменяется)
            Log.d("NFC", "Запись тарифа 90мин успешна, карта остается доступной")

            // НЕ останавливаем мониторинг и НЕ сбрасываем состояние карты
            // Карта остается доступной для дальнейшего использования

            runOnUiThread {
                startCompliteBackgroundAnimation()
                highlightInfoBar(true)
                infoBarBalance?.text = writtenBalance // Обновляем баланс на infoBar
                warningText.text = getString(R.string.tariff_90min_enabled)
                warningText.visibility = View.VISIBLE
                startFadeOutAnimationForWarningText()

                // Сбрасываем флаг записи в процессе
                isWritingInProgress = false

                Handler(Looper.getMainLooper()).postDelayed({
                    fadeOutLog()
                }, 2000)
            }
        } else {
            // Обычная запись - карта становится недоступной из-за записи UID
            Log.d("NFC", "Запись успешна, останавливаем мониторинг тега (карта стала недоступной)")

            // Устанавливаем флаг недоступности карты
            isTagUnavailableAfterWrite = true

            // Останавливаем мониторинг
            stopTagMonitoring()

            // Сбрасываем состояние карты
            synchronized(mfcLock) {
                currentTag = null
                isTagPresent = false
                mfc = null
            }

            runOnUiThread {
                startCompliteBackgroundAnimation()
                highlightInfoBar(true)
                infoBarBalance?.text = writtenBalance // Обновляем баланс и на infoBar
                warningText.text = getString(R.string.card_write_success)
                warningText.visibility = View.VISIBLE
                startFadeOutAnimationForWarningText()

                // Сбрасываем флаг записи в процессе
                isWritingInProgress = false

                Handler(Looper.getMainLooper()).postDelayed({
                    fadeOutLog()
                }, 2000)
            }
        }
    }

    private var pulsationAnimator: ObjectAnimator? = null

    private fun startPulsationAnimation() {
        if (pulsationAnimator == null) {
            pulsationAnimator = ObjectAnimator.ofFloat(warningText, "alpha", 1f, 0.3f, 1f).apply {
                duration = 1500
                repeatMode = ObjectAnimator.REVERSE
                repeatCount = ObjectAnimator.INFINITE
            }
        }
        warningText.visibility = View.VISIBLE
        pulsationAnimator?.start()

        if (pulsationButtonAnimator == null) {
            pulsationButtonAnimator = ObjectAnimator.ofFloat(backgroundImage, "alpha", 0f, 0.5f, 0f).apply {
                duration = 2000
                repeatMode = ObjectAnimator.REVERSE
                repeatCount = ObjectAnimator.INFINITE
            }
        }
        backgroundImage.visibility = View.VISIBLE
        pulsationButtonAnimator?.start()
    }

    private fun stopPulsationAnimation() {
        pulsationAnimator?.cancel()
        warningText.visibility = View.INVISIBLE
        pulsationButtonAnimator?.cancel()
    }

    fun onWriteError() {
        setErrorBackground()
        startErrorAnimation()
        runOnUiThread {
            liveLogText.visibility = View.GONE
            highlightInfoBar(false)
            warningText.text = getString(R.string.card_write_error)
            warningText.visibility = View.VISIBLE
            startFadeOutAnimationForWarningText()
            writeButton.isEnabled = true
            isWritingInProgress = false
            countdownText.visibility = View.INVISIBLE
            countdownCircle.visibility = View.INVISIBLE
            stopPulsationAnimation()
        }
    }

    fun showToast(message: String) {
        runOnUiThread {
            Utils.showToast(this, message)
        }
    }

    fun startBackgroundAnimation() {
        // Теперь анимируем верхний слой (image1) от 0 до 0.4
        val animationStart = ObjectAnimator.ofFloat(backgroundImage, "alpha", 0f, 0.4f)
        animationStart.duration = 1000
        animationStart.start()
    }

    fun stopBackgroundAnimation() {
        // Убираем верхний слой (image1) в 0, оставляя только силуэт (image2)
        val animationStop = ObjectAnimator.ofFloat(backgroundImage, "alpha", backgroundImage.alpha, 0f)
        animationStop.duration = 1000
        animationStop.start()
        val handler = Handler(Looper.getMainLooper())
        handler.postDelayed({ onDiscardTag() }, 1000)
    }

    fun startCompliteBackgroundAnimation() {
        // Анимация успеха: верхний слой (image1) становится ярким и затем возвращается к стандартной видимости
        binding.backgroundImage1.setImageResource(R.drawable.ok_tag)
        val animationComplite = ObjectAnimator.ofFloat(backgroundImage, "alpha", 0.4f, 1.0f, 0.4f)
        animationComplite.duration = 1300
        animationComplite.start()
    }

    fun startErrorAnimation() {
        // Анимация ошибки: верхний слой (image1) становится ярким и затем возвращается к стандартной видимости
        binding.backgroundImage1.setImageResource(R.drawable.error_write)
        val animationError = ObjectAnimator.ofFloat(backgroundImage, "alpha", 0.4f, 1.0f, 0.4f)
        animationError.duration = 1000
        animationError.start()
    }

    private fun startDelayedWriteProcess() {
        if (isWritingInProgress) {
            return
        }
        isWritingInProgress = true
        writeButton.isEnabled = false

        previousBackground = backgroundImage.background

        setNoTagBackground()

        countdownText.visibility = View.VISIBLE
        countdownCircle.visibility = View.INVISIBLE
        warningText.visibility = View.VISIBLE
        warningText.text = getString(R.string.hold_card_still_damage_warning)
        startPulsationAnimation()

        val countdownDurationSeconds = 3
        var currentCountdown = countdownDurationSeconds

        val countdownAnimator = ObjectAnimator.ofFloat(
            countdownCircle,
            "rotation", 0f, 360f
        ).apply {
            duration = countdownDurationSeconds * 3000L
            interpolator = LinearInterpolator()
            repeatCount = 0
        }

        val handler = Handler(Looper.getMainLooper())
        val countdownRunnable = object : Runnable {
            override fun run() {
                countdownText.text = currentCountdown.toString()
                currentCountdown--

                if (currentCountdown >= 0 && isTagPresent && currentTag != null) {
                    handler.postDelayed(this, 1000)
                    if (!checkNfcConnectionDuringCountdown()) {
                        stopCountdownAndResetUI(getString(R.string.connection_lost_during_prepare))
                        return
                    }
                } else if (currentCountdown < 0) {
                    countdownText.visibility = View.INVISIBLE
                    countdownCircle.visibility = View.INVISIBLE
                    countdownAnimator.cancel()
                    if (isTagPresent && currentTag != null) {
                        currentTag?.let { tag ->
                            writeToTag(tag)
                        }
                    } else {
                        stopCountdownAndResetUI(getString(R.string.card_removed_before_write))
                    }
                } else {
                    stopCountdownAndResetUI(getString(R.string.card_removed_during_prepare))
                    countdownAnimator.cancel()
                }
            }
        }

        countdownAnimator.start()
        handler.postDelayed(countdownRunnable, 0)
    }

    private fun checkNfcConnectionDuringCountdown(): Boolean {
        synchronized(mfcLock) {
            try {
                if (mfc == null || !mfc!!.isConnected) {
                    mfc = MifareClassic.get(currentTag)
                    if (mfc != null && !mfc!!.isConnected) {
                        mfc!!.connect()
                    }
                }
                mfc?.blockCount
                consecutiveFailures = 0
                return true

            } catch (e: IOException) {
                consecutiveFailures++
                Log.d("NFC", "Ошибка проверки соединения во время отсчета: ${e.message}, попытка: $consecutiveFailures")
                if (consecutiveFailures >= MAX_FAILURES) {
                    handleTagRemoval()
                }
                return false
            } catch (e: Exception) {
                Log.e("NFC", "Неожиданная ошибка проверки соединения во время отсчета: ${e.message}")
                handleTagRemoval()
                return false
            }
        }
    }

    private fun stopCountdownAndResetUI(errorMessage: String) {
        runOnUiThread {
            stopPulsationAnimation()
            countdownText.visibility = View.INVISIBLE
            countdownCircle.visibility = View.INVISIBLE
            warningText.text = errorMessage
            warningText.visibility = View.VISIBLE
            startFadeOutAnimationForWarningText()
            writeButton.isEnabled = true
            isWritingInProgress = false
            backgroundImage.background = previousBackground
            setErrorBackground()
        }
    }
    private fun startFadeOutAnimationForWarningText() {
        val fadeOutAnimator = ObjectAnimator.ofFloat(warningText, "alpha", 1f, 0f).apply {
            duration = 3000
            interpolator = LinearInterpolator()
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    super.onAnimationEnd(animation)
                    warningText.visibility = View.INVISIBLE
                    warningText.text = ""
                }
            })
        }
        fadeOutAnimator.start()
    }

    fun setErrorBackground() {
        binding.backgroundImage1.setImageResource(R.drawable.error_write)
    }

    fun setCompliteBackground() {
        binding.backgroundImage1.setImageResource(R.drawable.ok_tag)
    }

    fun setNoTagBackground() {
        binding.backgroundImage1.setImageResource(R.drawable.no_tag)
        // При отсутствии тега верхний слой должен быть полностью прозрачным
        binding.backgroundImage1.alpha = 0f
    }

    fun onConnectedTag() {
        binding.backgroundImage1.setImageResource(R.drawable.ok_tag)
    }

    fun onDiscardTag() {
        setNoTagBackground()
    }

    private fun onTagRemoved() {
        Log.d("NFC", "Тег удален")
        stopBackgroundAnimation()
        val handler = Handler(Looper.getMainLooper())
        handler.postDelayed({ onDiscardTag() }, 1000)
    }

    private fun moveElementsDown() {
        updateBar.post {
            val updateBarHeight = updateBar.height
            if (updateBarHeight > 0) {
                val elementsToMove = arrayOf(
                    writeButton,
                    warningText,
                    countdownText,
                    countdownCircle
                )

                elementsToMove.forEach { view ->
                    view.animate()
                        .translationY(updateBarHeight.toFloat())
                        .setDuration(300)
                        .start()
                }
            }
        }
    }

    private fun moveElementsUp() {
        val elementsToMove = arrayOf(
            writeButton,
            warningText,
            countdownText,
            countdownCircle
        )

        elementsToMove.forEach { view ->
            view.animate()
                .translationY(0f)
                .setDuration(300)
                .start()
        }
    }

    private fun showUpdateDialog(result: UpdateResult) {
        when (result) {
            is UpdateResult.UpdateAvailable -> {
                runOnUiThread {
                    updateBar.visibility = View.VISIBLE
                    updateStatusText.visibility = View.VISIBLE
                    updateInfoButton.visibility = View.VISIBLE
                    updateStatusText.text = getString(R.string.update_available)
                    updateBar.setBackgroundColor(ContextCompat.getColor(this, R.color.update_bar_background))
                    lastUpdateResult = result // Сохраняем информацию об обновлении
                    moveElementsDown()

                    updateBar.setOnClickListener {
                        if (!isDownloading) {
                            result.updateUrl?.let { it1 -> startApkDownload(it1) }
                        }
                    }

                    updateInfoButton.setOnClickListener {
                        showUpdateInfoDialog(result)
                    }
                }
            }
            is UpdateResult.UpToDate -> {
                runOnUiThread {
                    moveElementsUp()
                    updateBar.visibility = View.GONE
                    updateStatusText.visibility = View.GONE
                    updateProgressBar.visibility = View.GONE
                    updateInfoButton.visibility = View.GONE
                }
            }
            is UpdateResult.Error -> {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.update_check_error, result.errorMessage), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showUpdateInfoDialog(result: UpdateResult.UpdateAvailable) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_update_info, null)
        val versionText = dialogView.findViewById<TextView>(R.id.versionText)
        val releaseNotesText = dialogView.findViewById<TextView>(R.id.releaseNotesText)

        versionText.text = getString(R.string.version_label, result.latestVersion)
        releaseNotesText.text = result.releaseNotes ?: getString(R.string.no_release_notes)

        val dialog = AlertDialog.Builder(this, R.style.AlertDialogTheme)
            .setView(dialogView)
            .setPositiveButton(getString(R.string.ok)) { dialog, _ ->
                dialog.dismiss()
            }
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ContextCompat.getColor(this, R.color.ios_dark_text_secondary))
    }

    private fun checkAndRequestPermissionsForUpdate(apkUrl: String) {
        var needInstallPermission = false
        if (!checkInstallPermission()) {
            needInstallPermission = true
            requestInstallPermission()
        } else {
            isInstallPermissionGranted = true
        }

        if (!needInstallPermission) {
            startApkDownload(apkUrl)
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            isInstallPermissionGranted = true
            pendingUpdateUrl?.let { url ->
                startApkDownload(url)
            }
        } else {
            Toast.makeText(this, getString(R.string.permission_needed_for_update), Toast.LENGTH_LONG).show()
        }
    }

    private fun checkInstallPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (!packageManager.canRequestPackageInstalls()) {
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                    .setData(Uri.parse("package:$packageName"))
                startActivityForResult(intent, INSTALL_PERMISSION_CODE)
                false
            } else {
                isInstallPermissionGranted = true
                pendingUpdateUrl?.let { url ->
                    startApkDownload(url)
                }
                true
            }
        } else {
            isInstallPermissionGranted = true
            pendingUpdateUrl?.let { url ->
                startApkDownload(url)
            }
            true
        }
    }

    private fun requestInstallPermission() {
        if (!isInstallPermissionGranted) {
            isUpdateRequested = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                intent.data = Uri.parse("package:" + packageName)
                startActivityForResult(intent, INSTALL_PERMISSION_CODE)
            } else {
                // Not needed for versions below Android O
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            INSTALL_PERMISSION_CODE -> {
                isInstallPermissionGranted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            }
        }
        if (isUpdateRequested && pendingUpdateUrl != null && isInstallPermissionGranted) {
            startApkDownload(pendingUpdateUrl!!)
            isUpdateRequested = false
            pendingUpdateUrl = null
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == INSTALL_PERMISSION_CODE) {
            if (resultCode == RESULT_OK) {
                isInstallPermissionGranted = true
                pendingUpdateUrl?.let { url ->
                    startApkDownload(url)
                }
            } else {
                Toast.makeText(this, getString(R.string.permission_needed_for_update), Toast.LENGTH_LONG).show()
            }
        }

        if (requestCode == CARD_REGISTRATION_REQUEST_CODE) {
            if (resultCode == Activity.RESULT_OK) {
                val registeredUid = data?.getStringExtra(CardRegistrationActivity.EXTRA_UID)
                if (registeredUid != null) {
                    // Старый флоу: возврат UID для записи в MainActivity
                    showToast("Карта $registeredUid успешно зарегистрирована! Теперь запишите её на карту.")
                    infoBarUid?.text = getString(R.string.uid_label, registeredUid)
                    lastReadUid = registeredUid
                    pendingUidToWrite = registeredUid
                    writeToCardButton?.visibility = View.VISIBLE
                } else {
                    // Новый флоу: возврат после успешной записи в CardRegistrationActivity
                    showToast("Карта успешно записана!")
                    if (currentTag != null) {
                        readTag(currentTag!!)
                    }
                }
            } else {
                showToast("Регистрация карты отменена")
            }
        }
    }

    private fun showQuickWriteDialog() {
        if (!showQuickWriteWarning) {
            startQuickWrite()
            return
        }

        val dialogView = layoutInflater.inflate(R.layout.dialog_quick_write_warning, null)
        val checkBox = dialogView.findViewById<CheckBox>(R.id.checkBoxDontShowAgain)

        val dialog = AlertDialog.Builder(this, R.style.AlertDialogTheme)
            .setView(dialogView)
            .setPositiveButton(getString(R.string.write)) { dialog, which ->
                if (checkBox.isChecked) {
                    showQuickWriteWarning = false
                    getSharedPreferences("QuickWriteSettings", MODE_PRIVATE)
                        .edit()
                        .putBoolean("showWarning", false)
                        .putBoolean("autoQuickWrite", autoQuickWrite)
                        .apply()
                }
                startQuickWrite()
            }
            .setNegativeButton(getString(R.string.cancel)) { dialog, which ->
                dialog.dismiss()
            }
            .setCancelable(true)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ContextCompat.getColor(this, R.color.ios_dark_text_secondary))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(ContextCompat.getColor(this, R.color.ios_dark_text_secondary))
    }

    private fun startQuickWrite() {
        if (isWritingInProgress || currentTag == null) {
            return
        }
        isWritingInProgress = true
        writeButton.isEnabled = false

        previousBackground = backgroundImage.background
        setNoTagBackground()

        warningText.visibility = View.VISIBLE
        warningText.text = getString(R.string.performing_quick_write)
        startPulsationAnimation()

        currentTag?.let { tag ->
            writeToTag(tag)
        } ?: run {
            stopCountdownAndResetUI(getString(R.string.card_removed))
        }
    }

    private fun getAppVersion(): String {
        return try {
            BuildConfig.VERSION_NAME
        } catch (e: Exception) {
            try {
                packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.32"
            } catch (e: PackageManager.NameNotFoundException) {
                "1.0.32"
            }
        }
    }

    private fun getApkVersion(apkFile: File): String {
        val pm = packageManager
        val info = pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
        return info?.versionName ?: getAppVersion()
    }

    private fun checkForUpdates() {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                // Сначала проверяем наличие уже скачанного обновления
                val downloadedApkFile = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "update.apk")
                if (downloadedApkFile.exists()) {
                    val currentVersion = getAppVersion()
                    val downloadedVersion = getApkVersion(downloadedApkFile)
                    Log.d("UpdateCheck", "Found downloaded APK version: $downloadedVersion, current version: $currentVersion")
                    if (isNewerVersion(downloadedVersion, currentVersion)) {
                        showInstallBar(downloadedApkFile)
                        return@launch
                    } else {
                        downloadedApkFile.delete()
                        Log.d("UpdateCheck", "Deleted outdated APK")
                    }
                }

                // Если скачанного обновления нет или оно устарело, проверяем наличие нового обновления
                val updateResult = UpdateChecker.checkUpdate(this@MainActivity, getAppVersion())
                when (updateResult) {
                    is UpdateResult.UpdateAvailable -> {
                        showUpdateDialog(updateResult)
                    }
                    is UpdateResult.UpToDate -> {
                        runOnUiThread {
                            updateBar.visibility = View.GONE
                            updateStatusText.visibility = View.GONE
                            updateProgressBar.visibility = View.GONE
                            updateInfoButton.visibility = View.GONE
                        }
                    }
                    is UpdateResult.Error -> {
                        Log.e("UpdateCheck", "Ошибка при проверке обновлений: ${updateResult.errorMessage}")
                    }
                }
            } catch (e: Exception) {
                Log.e("UpdateCheck", "Ошибка при проверке обновлений", e)
            }
        }
    }

    private fun showUpdateBar(updateUrl: String) {
        runOnUiThread {
            updateBar.visibility = View.VISIBLE
            updateStatusText.visibility = View.VISIBLE
            updateProgressBar.visibility = View.VISIBLE
            updateInfoButton.visibility = View.VISIBLE
            updateStatusText.text = getString(R.string.install_update)
            updateBar.setBackgroundColor(ContextCompat.getColor(this, R.color.update_bar_background))

            moveElementsDown()

            updateBar.setOnClickListener {
                if (!isDownloading) {
                    startApkDownload(updateUrl)
                }
            }
        }
    }

    private fun showInstallBar(apkFile: File) {
        runOnUiThread {
            updateBar.visibility = View.VISIBLE
            updateStatusText.visibility = View.VISIBLE
            updateProgressBar.visibility = View.GONE
            updateInfoButton.visibility = View.VISIBLE
            updateStatusText.text = getString(R.string.install_update)
            updateBar.setBackgroundColor(ContextCompat.getColor(this, R.color.update_bar_downloading))

            moveElementsDown()

            updateBar.setOnClickListener {
                installApk(apkFile)
            }
        }
    }

    private fun hideUpdateBar() {
        runOnUiThread {
            moveElementsUp()
            updateBar.visibility = View.GONE
            updateStatusText.visibility = View.GONE
            updateProgressBar.visibility = View.GONE
            updateInfoButton.visibility = View.GONE
        }
    }

    private fun startProgressUpdate(downloadId: Long) {
        val downloadManager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        var downloading = true
        lastDownloadedBytes = 0L
        lastUpdateTime = System.currentTimeMillis()

        CoroutineScope(Dispatchers.IO).launch {
            while (downloading) {
                val query = DownloadManager.Query().setFilterById(downloadId)
                val cursor = downloadManager.query(query)
                if (cursor.moveToFirst()) {
                    val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    val bytesDownloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val bytesTotal = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))

                    when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            downloading = false
                            isDownloading = false
                            val downloadedFile = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "update.apk")
                            runOnUiThread {
                                updateProgressBar.visibility = View.GONE
                                showInstallBar(downloadedFile)
                            }
                        }
                        DownloadManager.STATUS_FAILED -> {
                            downloading = false
                            isDownloading = false
                            runOnUiThread {
                                updateProgressBar.visibility = View.GONE
                                updateBar.setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.update_bar_error))
                                updateStatusText.text = getString(R.string.download_error)
                                updateBar.setOnClickListener {
                                    startApkDownload(UpdateChecker.UPDATE_URL)
                                }
                            }
                        }
                        DownloadManager.STATUS_RUNNING -> {
                            val progress = if (bytesTotal > 0) {
                                ((bytesDownloaded * 100) / bytesTotal).toInt()
                            } else 0

                            // Расчет скорости загрузки
                            val currentTime = System.currentTimeMillis()
                            val timeDiff = currentTime - lastUpdateTime
                            if (timeDiff > 0) {
                                val bytesDiff = bytesDownloaded - lastDownloadedBytes
                                val speedBps = (bytesDiff * 1000) / timeDiff // байт в секунду
                                val speedText = when {
                                    speedBps >= 1024 * 1024 -> String.format("%.1f МБ/с", speedBps / (1024.0 * 1024.0))
                                    speedBps >= 1024 -> String.format("%.1f КБ/с", speedBps / 1024.0)
                                    else -> "$speedBps Б/с"
                                }

                                runOnUiThread {
                                    if (infoBar?.visibility == View.VISIBLE) {
                                        infoBarDownloadButton?.text = getString(R.string.downloading_progress, progress)
                                    } else {
                                        updateProgressBar.visibility = View.VISIBLE
                                        updateProgressBar.progress = progress
                                        updateStatusText.text = getString(R.string.downloaded_progress, progress, speedText)
                                    }
                                }

                                lastDownloadedBytes = bytesDownloaded
                                lastUpdateTime = currentTime
                            }
                        }
                    }
                }
                cursor.close()
                delay(1000)
            }
        }
    }

    private fun startApkDownload(apkUrl: String) {
        if (isDownloading) {
            return
        }

        isDownloading = true
        isUpdateRequested = false
        pendingUpdateUrl = null
        isInstallPermissionGranted = true

        try {
            Log.d("DownloadAPK", "Starting download from URL: $apkUrl")

            val request = DownloadManager.Request(Uri.parse(apkUrl)).apply {
                setTitle(getString(R.string.app_update_title))
                setDescription(getString(R.string.downloading_new_version))
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)

                val downloadDir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                Log.d("DownloadAPK", "Using app-specific directory: ${downloadDir?.absolutePath}")
                setDestinationInExternalFilesDir(
                    this@MainActivity,
                    Environment.DIRECTORY_DOWNLOADS,
                    "update.apk"
                )

                addRequestHeader("Content-Type", "application/vnd.android.package-archive")
                setMimeType("application/vnd.android.package-archive")
            }

            val downloadManager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            downloadID = downloadManager.enqueue(request)
            Log.d("DownloadAPK", "Download started with ID: $downloadID")

            getSharedPreferences("DownloadPrefs", MODE_PRIVATE)
                .edit()
                .putLong("downloadId", downloadID)
                .apply()

            // Обновляем UI
            runOnUiThread {
                if (infoBar?.visibility == View.VISIBLE) {
                    infoBarDownloadButton?.text = getString(R.string.downloading_progress, 0)
                    infoBarDownloadButton?.isEnabled = false // Блокируем кнопку на время загрузки
                } else {
                    updateBar.visibility = View.VISIBLE
                    updateProgressBar.visibility = View.VISIBLE
                    updateStatusText.visibility = View.VISIBLE
                    updateInfoButton.visibility = View.VISIBLE
                    updateBar.setBackgroundColor(getColor(R.color.update_bar_downloading))
                    updateStatusText.text = getString(R.string.downloaded_progress_simple, 0)
                    updateProgressBar.progress = 0
                }
            }

            // Запускаем обновление прогресса
            startProgressUpdate(downloadID)

        } catch (e: Exception) {
            isDownloading = false
            Log.e("DownloadAPK", "Error starting download", e)
            Toast.makeText(
                this,
                getString(R.string.download_error_message, e.message),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun installApk(apkFile: File) {
        try {
            Log.d("DownloadAPK", "Starting APK installation from: ${apkFile.absolutePath}")

            if (!apkFile.exists()) {
                Log.e("DownloadAPK", "APK file does not exist")
                Toast.makeText(this, getString(R.string.update_file_not_found), Toast.LENGTH_LONG).show()
                return
            }

            val apkUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                FileProvider.getUriForFile(
                    this,
                    "${packageName}.fileprovider",
                    apkFile
                )
            } else {
                Uri.fromFile(apkFile)
            }

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val packageManager = packageManager
                val resolveInfoList = packageManager.queryIntentActivities(installIntent, PackageManager.MATCH_DEFAULT_ONLY)
                for (resolveInfo in resolveInfoList) {
                    val packageName = resolveInfo.activityInfo.packageName
                    grantUriPermission(
                        packageName,
                        apkUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }

            startActivity(installIntent)
            Log.d("DownloadAPK", "Installation intent started")
        } catch (e: Exception) {
            Log.e("DownloadAPK", "Error installing APK", e)
            Toast.makeText(this, getString(R.string.install_error_message, e.message), Toast.LENGTH_LONG).show()
        }
    }

    private fun isNewerVersion(newVersion: String, currentVersion: String): Boolean {
        val newParts = newVersion.split(".")
        val currentParts = currentVersion.split(".")
        val maxLength = maxOf(newParts.size, currentParts.size)
        for (i in 0 until maxLength) {
            val newPart = newParts.getOrNull(i)?.toIntOrNull() ?: 0
            val currentPart = currentParts.getOrNull(i)?.toIntOrNull() ?: 0
            if (newPart > currentPart) return true
            if (newPart < currentPart) return false
        }
        return false
    }

    private fun showSettingsDialog() {
        Log.d("Settings", "Attempting to show settings dialog.")
        val dialogView = layoutInflater.inflate(R.layout.dialog_settings, null)
        val checkBoxShowWarning = dialogView.findViewById<CheckBox>(R.id.checkBoxShowQuickWriteWarning)
        val checkBoxAutoQuickWrite = dialogView.findViewById<CheckBox>(R.id.checkBoxAutoQuickWrite)
        val checkBoxAutoWrite90minTariff = dialogView.findViewById<CheckBox>(R.id.checkBoxAutoWrite90minTariff)
        val languageValueText = dialogView.findViewById<TextView>(R.id.language_setting_value)

        // Set current values
        checkBoxShowWarning.isChecked = showQuickWriteWarning
        checkBoxAutoQuickWrite.isChecked = autoQuickWrite
        checkBoxAutoWrite90minTariff.isChecked = autoWrite90minTariff

        // Set current language display
        val currentLocale = AppCompatDelegate.getApplicationLocales().get(0)
        languageValueText.text = currentLocale?.displayName?.replaceFirstChar { it.uppercase() } ?: getString(R.string.language_system_default)

        // Language selection click listener
        languageValueText.setOnClickListener {
            showLanguageSelectionDialog()
        }

        val dialog = AlertDialog.Builder(this, R.style.AlertDialogTheme)
            .setView(dialogView)
            .setPositiveButton(getString(R.string.ok)) { dialog, _ ->
                showQuickWriteWarning = checkBoxShowWarning.isChecked
                autoQuickWrite = checkBoxAutoQuickWrite.isChecked
                autoWrite90minTariff = checkBoxAutoWrite90minTariff.isChecked

                getSharedPreferences("QuickWriteSettings", MODE_PRIVATE)
                    .edit()
                    .putBoolean("showWarning", showQuickWriteWarning)
                    .putBoolean("autoQuickWrite", autoQuickWrite)
                    .putBoolean("autoWrite90minTariff", autoWrite90minTariff)
                    .apply()

                // Обновляем видимость кнопки тестовых функций
                updateInfoBarButtons()

                dialog.dismiss()
            }
            .setNegativeButton(getString(R.string.cancel)) { dialog, _ ->
                dialog.dismiss()
            }
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ContextCompat.getColor(this, R.color.ios_dark_text_secondary))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(ContextCompat.getColor(this, R.color.ios_dark_text_secondary))
    }

    private fun showLanguageSelectionDialog() {
        val languages = arrayOf(
            getString(R.string.language_english),
            getString(R.string.language_russian),
            getString(R.string.language_system_default)
        )
        val languageCodes = arrayOf("en", "ru", "")

        val currentLocaleTag = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val checkedItem = when (currentLocaleTag) {
            "en" -> 0
            "ru" -> 1
            else -> 2
        }

        val dialogView = layoutInflater.inflate(R.layout.dialog_language_selector, null)
        val listView = dialogView.findViewById<ListView>(R.id.language_list)
        val adapter = ArrayAdapter(this, R.layout.item_language, languages)
        listView.adapter = adapter
        listView.choiceMode = ListView.CHOICE_MODE_SINGLE
        listView.setItemChecked(checkedItem, true)

        val alertDialog = AlertDialog.Builder(this, R.style.AlertDialogTheme)
            .setView(dialogView)
            .setNegativeButton(R.string.cancel, null)
            .create()

        listView.setOnItemClickListener { _, _, which, _ ->
            val selectedLanguageCode = languageCodes[which]
            val localeList = if (selectedLanguageCode.isEmpty()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(selectedLanguageCode)
            }
            AppCompatDelegate.setApplicationLocales(localeList)
            alertDialog.dismiss()
        }

        alertDialog.show()
    }

    private fun checkTagPresence() {
        // Проверяем флаг недоступности карты ДО входа в synchronized блок
        if (isTagUnavailableAfterWrite) {
            Log.d("NFC", "Карта недоступна после записи, останавливаем мониторинг")
            handleTagRemoval()
            return
        }
        
        synchronized(mfcLock) {
            try {
                // Проверяем, не была ли карта только что записана
                if (isWritingInProgress) {
                    Log.d("NFC", "Запись в процессе, пропускаем проверку тега")
                    return
                }
                
                // Дополнительная проверка флага недоступности карты
                if (isTagUnavailableAfterWrite) {
                    Log.d("NFC", "Карта недоступна после записи, останавливаем мониторинг")
                    handleTagRemoval()
                    return
                }
                
                // Проверяем, что currentTag не null и все еще доступен
                if (currentTag == null) {
                    Log.d("NFC", "currentTag is null, останавливаем мониторинг")
                    handleTagRemoval()
                    return
                }
                
                // Дополнительная проверка доступности тега через NfcAdapter
                if (nfcAdapter?.isEnabled == true) {
                    try {
                        // Проверяем, что тег все еще доступен через NfcAdapter
                        val techList = currentTag?.techList
                        if (techList == null || techList.isEmpty()) {
                            Log.d("NFC", "Тег больше не имеет доступных технологий, останавливаем мониторинг")
                            handleTagRemoval()
                            return
                        }
                    } catch (e: Exception) {
                        Log.d("NFC", "Ошибка при проверке доступности тега: ${e.message}")
                        handleTagRemoval()
                        return
                    }
                }
                
                if (mfc == null || !mfc!!.isConnected) {
                    try {
                        if (mfc?.isConnected == true) {
                            mfc?.close()
                        }
                    } catch (e: Exception) {
                        Log.e("NFC", "Error closing existing connection: ${e.message}")
                    }
                    
                    mfc = MifareClassic.get(currentTag)
                    if (mfc != null && !mfc!!.isConnected) {
                        // Добавляем дополнительную проверку перед подключением
                        try {
                            // Проверяем, что карта все еще доступна перед подключением
                            if (currentTag != null && !isTagUnavailableAfterWrite) {
                                mfc!!.connect()
                                Log.d("NFC", "Успешно подключились к карте")
                            } else {
                                Log.d("NFC", "currentTag стал null или карта недоступна после записи, останавливаем мониторинг")
                                handleTagRemoval()
                                return
                            }
                        } catch (connectException: IOException) {
                            Log.d("NFC", "Не удалось подключиться к карте: ${connectException.message}")
                            // Сразу увеличиваем счетчик неудач для быстрой остановки
                            consecutiveFailures += 2
                            throw connectException
                        }
                    }
                }
                
                // Проверяем, что соединение действительно установлено
                if (mfc?.isConnected == true) {
                    try {
                        mfc?.blockCount
                        consecutiveFailures = 0
                        Log.d("NFC", "Карта доступна и отвечает")
                    } catch (e: Exception) {
                        Log.d("NFC", "Ошибка при проверке blockCount: ${e.message}")
                        throw IOException("Карта не отвечает: ${e.message}")
                    }
                } else {
                    Log.d("NFC", "MFC не подключен, останавливаем мониторинг")
                    handleTagRemoval()
                    return
                }

            } catch (e: IOException) {
                consecutiveFailures++
                Log.d("NFC", "Ошибка при проверке тега: ${e.message}, попытка: $consecutiveFailures")
                
                // Логируем сообщение для отладки
                Log.d("NFC", "Полное сообщение об ошибке: '${e.message}'")
                
                // Список ожидаемых сообщений об ошибках при удалении тега
                val expectedMessages = listOf(
                    "Tag was lost",
                    "Connection lost", 
                    "Tag not present",
                    "Карта не отвечает",
                    "Tag lost",
                    "Connection failed",
                    "Tag disconnected",
                    "IOException"  // Добавляем обратно, но только для отладки
                )
                
                // Проверяем, не является ли это ожидаемой ошибкой при удалении тега
                val isExpectedError = expectedMessages.any { e.message?.contains(it) == true }
                Log.d("NFC", "Это ожидаемая ошибка: $isExpectedError")
                
                if (isExpectedError) {
                    Log.d("NFC", "Карта стала недоступной - ожидаемое поведение")
                    // Это ожидаемое поведение при удалении тега, не логируем как ошибку
                    // Увеличиваем счетчик неудач быстрее для ожидаемых ошибок
                    consecutiveFailures += 3
                } else {
                    // Логируем только неожиданные ошибки (но для NFC все IOException обычно ожидаемые)
                    Log.w("NFC", "Неожиданная ошибка при проверке тега: ${e.message}")
                    // Временно отключаем логирование в errorLogger для всех NFC IOException
                    // errorLogger.logError("NFC IOException при проверке тега", e, isCritical = false)
                }
                
                // Для любых ошибок подключения сразу останавливаем мониторинг
                Log.d("NFC", "Достигнут лимит неудач, останавливаем мониторинг тега")
                handleTagRemoval()
            } catch (e: Exception) {
                Log.e("NFC", "Неожиданная ошибка при проверке тега: ${e.message}")
                // Логируем критическую ошибку в систему отчетов
                errorLogger.logError("Критическая ошибка NFC при проверке тега", e, isCritical = true)
                handleTagRemoval()
            }
        }
    }

    private fun handleTagRemoval() {
        synchronized(mfcLock) {
            Log.d("NFC", "handleTagRemoval вызван, isTagPresent: $isTagPresent")
            
            if (isTagPresent) {
                isTagPresent = false
                try {
                    Log.d("NFC", "Закрываем активное соединение с картой")
                    mfc?.close()
                } catch (e: Exception) {
                    Log.e("NFC", "Ошибка при закрытии соединения: ${e.message}")
                } finally {
                    Log.d("NFC", "Очищаем все ссылки на карту")
                    mfc = null
                    currentTag = null
                    consecutiveFailures = 0
                    lastReadUid = null
                    isTagUnavailableAfterWrite = false

                    runOnUiThread {
                        onTagRemoved()
                        if (savedSector12Data == null) {
                            hideInfoBar()
                        } else {
                            // Если есть сохраненные данные, не скрываем infoBar
                        }
                        writeButton.visibility = View.INVISIBLE
                        // Элементы saveButtonContainer и saveTimerText будут скрыты вместе с infoBar
                    }

                    // Гарантированно останавливаем мониторинг
                    stopTagMonitoring()
                }
            } else {
                // Даже если isTagPresent = false, все равно останавливаем мониторинг
                Log.d("NFC", "isTagPresent уже false, останавливаем мониторинг")
                stopTagMonitoring()
            }
        }
    }

    private fun startTagMonitoring() {
        Log.d("NFC", "startTagMonitoring вызван")
        
        // Проверяем, не стала ли карта недоступной после записи
        if (isTagUnavailableAfterWrite) {
            Log.d("NFC", "Карта недоступна после записи, не запускаем мониторинг")
            return
        }
        
        // Проверяем, что у нас есть валидный тег
        if (currentTag == null) {
            Log.d("NFC", "currentTag is null, не запускаем мониторинг")
            return
        }
        
        // Проверяем, что NFC адаптер включен
        if (nfcAdapter?.isEnabled != true) {
            Log.d("NFC", "NFC адаптер отключен, не запускаем мониторинг")
            return
        }
        
        stopTagMonitoring()
        isTagPresent = true
        tagCheckHandler.post(tagCheckRunnable)
        Log.d("NFC", "Мониторинг тега запущен")
    }

    fun stopTagMonitoring() {
        Log.d("NFC", "stopTagMonitoring вызван")
        
        // Удаляем все pending callbacks
        tagCheckHandler.removeCallbacksAndMessages(tagCheckRunnable)
        tagCheckHandler.removeCallbacks(tagCheckRunnable)
        
        try {
            if (mfc?.isConnected == true) {
                Log.d("NFC", "Закрываем соединение при остановке мониторинга")
                mfc?.close()
            }
        } catch (e: Exception) {
            Log.e("NFC", "Ошибка при остановке мониторинга: ${e.message}")
        } finally {
            mfc = null
            Log.d("NFC", "MFC установлен в null")
        }
        Log.d("NFC", "Мониторинг тега остановлен")
    }

    private fun startAnimation(target: View, vararg values: Float, duration: Long, repeatCount: Int): ObjectAnimator {
        val animator = ObjectAnimator.ofFloat(target, "alpha", *values).apply {
            this.duration = duration
            this.repeatCount = repeatCount
            this.repeatMode = ObjectAnimator.REVERSE
        }
        animator.start()
        return animator
    }

    private fun setupSaveButtonListeners() {
        saveButton.setOnClickListener {
            if (savedSector12Data == null) {
                saveSector12()
            } else {
                addOneMinute()
            }
        }

        saveButton.setOnLongClickListener {
            if (savedSector12Data != null) {
                val dialog = AlertDialog.Builder(this, R.style.AlertDialogTheme)
                    .setTitle(getString(R.string.cancel_save_title))
                    .setMessage(getString(R.string.cancel_save_message))
                    .setPositiveButton(getString(R.string.yes)) { _, _ -> cancelSave() }
                    .setNegativeButton(getString(R.string.no), null)
                    .show()
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ContextCompat.getColor(this, R.color.ios_dark_text_secondary))
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(ContextCompat.getColor(this, R.color.ios_dark_text_secondary))
            }
            true
        }
    }

    /*private fun setupTestWriteButtonListener() {
        testWriteButton.setOnTouchListener { _, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
            if (currentTag != null && isTagPresent) {
                        showVerticalTripsSlider(event.rawX, event.rawY)
                        true
                    } else {
                        false
                    }
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    // Передаем движение в слайдер для изменения значения
                    if (verticalSliderOverlay != null) {
                        updateSliderValue(event.rawY)
                        true
                    } else {
                        false
                    }
                }
                android.view.MotionEvent.ACTION_UP -> {
                    // При отпускании выполняем запись и скрываем слайдер
                    if (verticalSliderOverlay != null) {
                        hideVerticalTripsSlider()
                        performTestWrite(currentTripsCount)
                        true
                    } else {
                        false
                    }
                }
                android.view.MotionEvent.ACTION_CANCEL -> {
                    // При отмене просто скрываем слайдер
                    hideVerticalTripsSlider()
                    true
                }
                else -> false
            }
        }
    }*/

    private var verticalSliderOverlay: View? = null
    private var currentTripsCount: Int = 1
    private var sliderStartY: Float = 0f
    private var sliderHeight: Float = 0f

    private fun showVerticalTripsSlider(touchX: Float, touchY: Float) {
        // Удаляем предыдущий overlay если есть
        hideVerticalTripsSlider()

        // Создаем overlay для вертикального слайдера
        val overlay = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }

        // Создаем вертикальный слайдер
        val sliderContainer = createVerticalSlider(touchX, touchY)
        overlay.addView(sliderContainer)

        // Создаем текстовые элементы как дочерние элементы контейнера слайдера
        val valueIndicator = createValueIndicator(touchX, touchY)
        (sliderContainer as? ViewGroup)?.addView(valueIndicator)

        // Добавляем overlay к корневому view
        val rootView = findViewById<View>(android.R.id.content)
        (rootView as? ViewGroup)?.addView(overlay)

        verticalSliderOverlay = overlay
        currentTripsCount = 1
        
        // Сохраняем координаты слайдера для расчета значения
        val sliderHeight = 280 * 1.5 * resources.displayMetrics.density // 420dp
        sliderStartY = (touchY - sliderHeight - 20 * resources.displayMetrics.density).toFloat() // Позиция слайдера
        this.sliderHeight = sliderHeight.toFloat()
        
        Log.d("SliderDebug", "Created overlay with ${overlay.childCount} children")
        Log.d("SliderDebug", "ValueIndicator created: ${valueIndicator.text}, visibility: ${valueIndicator.visibility}")
        
        // Проверяем, что элементы действительно добавлены
        val foundValueIndicator = (sliderContainer as? ViewGroup)?.findViewById<TextView>(R.id.value_indicator)
        Log.d("SliderDebug", "Found valueIndicator in slider container: $foundValueIndicator")
        
        // Устанавливаем начальные позиции
        updateTextPosition(touchY)
        updateFingerIndicatorPosition(touchY)
    }

    private fun createValueIndicator(touchX: Float, touchY: Float): TextView {
        return TextView(this).apply {
            id = R.id.value_indicator
            text = "1"
            textSize = 18f // Увеличиваем размер для лучшей видимости
            setTextColor(android.graphics.Color.WHITE) // Используем белый цвет напрямую
            gravity = android.view.Gravity.CENTER
            setBackgroundResource(R.drawable.value_indicator_background)
            setPadding(16, 8, 16, 8) // Увеличиваем отступы
            visibility = View.VISIBLE
            // Добавляем тень для лучшей видимости
            setShadowLayer(2f, 1f, 1f, android.graphics.Color.BLACK)
            // Устанавливаем минимальную ширину для предотвращения переноса текста
            minWidth = (80 * resources.displayMetrics.density).toInt() // 80dp минимальная ширина
            // Отключаем перенос текста
            maxLines = 1
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                // Позиция будет установлена через updateTextPosition
                topMargin = 0
            }
        }
    }

    private fun updateSliderValue(currentY: Float) {
        val relativeY = currentY - sliderStartY
        // Теперь: нижняя половина — 1 поездка, верхняя — 5 поездок
        val progress = if (relativeY < sliderHeight / 2) 1 else 0
        currentTripsCount = if (progress == 0) 1 else 5
        Log.d("SliderDebug", "Progress: $progress, Trips: $currentTripsCount")
        // Обновляем SeekBar
        val seekBar = verticalSliderOverlay?.findViewById<SeekBar>(R.id.vertical_slider)
        seekBar?.progress = progress
        // Обновляем текстовые элементы
        updateTextElements()
        // Обновляем позицию индикатора строго под пальцем
        updateFingerIndicatorPosition(currentY)
        // Перемещаем текстовый элемент строго напротив синего индикатора
        updateTextPosition(currentY)
    }

    private fun updateTextPosition(fingerY: Float) {
        val sliderContainer = verticalSliderOverlay?.findViewById<FrameLayout>(R.id.slider_container)
        val valueIndicator = (sliderContainer as? ViewGroup)?.findViewById<TextView>(R.id.value_indicator)
        
        if (valueIndicator != null && sliderContainer != null) {
            val containerHeight = sliderContainer.height
            
            // Получаем позицию контейнера слайдера на экране
            val containerLocation = IntArray(2)
            sliderContainer.getLocationOnScreen(containerLocation)
            
            // Вычисляем позицию пальца относительно контейнера слайдера
            val relativeY = fingerY - containerLocation[1]
            
            // Ограничиваем позицию в пределах контейнера слайдера
            val clampedY = relativeY.coerceIn(0f, containerHeight.toFloat())
            
            Log.d("SliderDebug", "Container location: ${containerLocation[1]}, finger Y: $fingerY, relative Y: $relativeY, clamped Y: $clampedY, container height: $containerHeight")
            
            // Обновляем позицию текстового элемента через layoutParams
            val layoutParams = valueIndicator.layoutParams as FrameLayout.LayoutParams
            layoutParams.topMargin = clampedY.toInt() - (valueIndicator.height / 2)
            valueIndicator.layoutParams = layoutParams
            
            Log.d("SliderDebug", "Updated text position to Y: $clampedY (container height: $containerHeight)")
        }
    }

    private fun updateFingerIndicatorPosition(fingerY: Float) {
        val fingerIndicator = verticalSliderOverlay?.findViewById<View>(R.id.finger_indicator)
        fingerIndicator?.let { indicator ->
            // Позиционируем индикатор строго под пальцем
            val sliderContainer = verticalSliderOverlay?.findViewById<FrameLayout>(R.id.slider_container)
            sliderContainer?.let { container ->
                val containerHeight = container.height
                
                // Получаем позицию контейнера слайдера на экране
                val containerLocation = IntArray(2)
                container.getLocationOnScreen(containerLocation)
                
                // Вычисляем позицию пальца относительно контейнера слайдера
                val relativeY = fingerY - containerLocation[1]
                
                // Ограничиваем позицию в пределах контейнера слайдера
                val clampedY = relativeY.coerceIn(0f, containerHeight.toFloat())
                
                Log.d("SliderDebug", "Finger indicator - Container location: ${containerLocation[1]}, finger Y: $fingerY, relative Y: $relativeY, clamped Y: $clampedY, container height: $containerHeight")
                
                // Обновляем позицию индикатора через layoutParams
                val layoutParams = indicator.layoutParams as FrameLayout.LayoutParams
                layoutParams.topMargin = clampedY.toInt() - (indicator.height / 2)
                indicator.layoutParams = layoutParams
                
                Log.d("SliderDebug", "Updated finger indicator position to Y: $clampedY (container height: $containerHeight)")
            }
        }
    }

    private fun createVerticalSlider(touchX: Float, touchY: Float): View {
        val sliderHeight = (280 * 1.5 * resources.displayMetrics.density).toInt() // 70dp * 4 * 1.5 = 420dp
        val sliderWidth = (24 * 1.5 * resources.displayMetrics.density).toInt() // 6dp * 4 * 1.5 = 36dp

        val sliderContainer = FrameLayout(this).apply {
            id = R.id.slider_container
            layoutParams = FrameLayout.LayoutParams(sliderWidth, sliderHeight).apply {
                leftMargin = (touchX - sliderWidth / 2).toInt()
                topMargin = (touchY - sliderHeight - 20).toInt() // 20dp отступ от места касания
            }
            setBackgroundResource(R.drawable.vertical_slider_background)
        }

        // Создаем вертикальный SeekBar
        val verticalSlider = SeekBar(this).apply {
            id = R.id.vertical_slider
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            rotation = 270f // Поворачиваем на 270 градусов для вертикальной ориентации
            max = 1 // только 2 значения: 0 (1 поездка), 1 (5 поездок)
            progress = 0 // начинаем с 1 поездки
            
            // Кастомные цвета
            progressTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this@MainActivity, R.color.slider_progress)
            )
            // Убираем старый thumb (синий индикатор)
            thumbTintList = android.content.res.ColorStateList.valueOf(
                android.graphics.Color.TRANSPARENT
            )
        }

        // Индикатор, следующий за пальцем (синий круглик)
        val fingerIndicator = View(this).apply {
            id = R.id.finger_indicator
            layoutParams = FrameLayout.LayoutParams(
                (20 * 1.5 * resources.displayMetrics.density).toInt(), // 20dp * 1.5 = 30dp диаметр
                (20 * 1.5 * resources.displayMetrics.density).toInt()
            ).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                // Начальная позиция будет установлена позже через updateFingerIndicatorPosition
                topMargin = 0
            }
            setBackgroundResource(R.drawable.finger_indicator_background)
        }

        // Разметка линейки (черточки только для 1 и 5)
        val rulerMarks = createRulerMarks(sliderHeight)
        rulerMarks.id = R.id.ruler_marks

        // Обработчик изменения значения
        verticalSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                // 0 — 1 поездка (снизу), 1 — 5 поездок (сверху)
                currentTripsCount = if (progress == 0) 1 else 5
                Log.d("SliderDebug", "SeekBar progress changed: $progress, trips: $currentTripsCount")
                updateTextElements()
            }
            
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        sliderContainer.addView(verticalSlider)
        sliderContainer.addView(rulerMarks)
        sliderContainer.addView(fingerIndicator)

        // Добавляем логирование для проверки
        Log.d("SliderDebug", "Created slider with ${sliderContainer.childCount} children")

        return sliderContainer
    }

    private fun updateTextElements() {
        if (verticalSliderOverlay == null) {
            Log.e("SliderDebug", "verticalSliderOverlay is null!")
            return
        }
        
        val sliderContainer = verticalSliderOverlay?.findViewById<FrameLayout>(R.id.slider_container)
        val valueIndicator = (sliderContainer as? ViewGroup)?.findViewById<TextView>(R.id.value_indicator)
        
        Log.d("SliderDebug", "Updating text elements: valueIndicator=$valueIndicator")
        Log.d("SliderDebug", "Current trips count: $currentTripsCount")
        
        if (valueIndicator != null) {
            // Показываем "1" или "5"
            valueIndicator.text = currentTripsCount.toString()
            valueIndicator.invalidate()
            Log.d("SliderDebug", "Updated valueIndicator to: $currentTripsCount, text now: ${valueIndicator.text}")
        } else {
            Log.e("SliderDebug", "valueIndicator is null!")
        }
        
        // Принудительно обновляем весь overlay
        verticalSliderOverlay?.invalidate()
        
        // Проверяем все дочерние элементы overlay
        val overlayGroup = verticalSliderOverlay as? ViewGroup
        Log.d("SliderDebug", "Overlay has ${overlayGroup?.childCount} children")
        overlayGroup?.let { group ->
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                Log.d("SliderDebug", "Child $i: ${child.javaClass.simpleName}, id: ${child.id}")
            }
        }
    }

    private fun createRulerMarks(sliderHeight: Int): View {
        val rulerContainer = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        // Только две черточки: снизу — 1, сверху — 5
        val positions = listOf(0, 1) // 0 — снизу (1), 1 — сверху (5)
        for (i in positions) {
            val mark = View(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    (2 * resources.displayMetrics.density).toInt(), // 2dp ширина
                    (8 * resources.displayMetrics.density).toInt()  // 8dp высота
                ).apply {
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                    topMargin = if (i == 0)
                        ((sliderHeight / 2.0) * 1).toInt() + (sliderHeight / 4).toInt() // снизу
                    else
                        ((sliderHeight / 2.0) * 0).toInt() + (sliderHeight / 4).toInt() // сверху
                }
                setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.ruler_mark))
            }
            rulerContainer.addView(mark)
        }
        return rulerContainer
    }

    private fun hideVerticalTripsSlider() {
        verticalSliderOverlay?.let { overlay ->
            val rootView = findViewById<View>(android.R.id.content)
            (rootView as? ViewGroup)?.removeView(overlay)
            verticalSliderOverlay = null
        }
    }

    private fun showTripsSliderDialog() {
        // Эта функция больше не используется, но оставляем для совместимости
        showToast("Используйте долгое нажатие на кнопку тестовой записи")
    }

    private fun performTestWrite(tripsCount: Int = 1) {
        if (currentTag == null) {
            showToast(getString(R.string.test_write_no_tag))
            return
        }

        // Останавливаем мониторинг тега перед записью
        stopTagMonitoring()

        val mfc4 = MifareClassic.get(currentTag)
        if (mfc4 == null) {
            showToast(getString(R.string.test_write_mifare_error))
            // Запускаем мониторинг обратно в случае ошибки
            startTagMonitoring()
            return
        }

        try {
            mfc4.connect()
            
            // Используем функцию из Utils с передачей количества поездок
            val nfcTagProcessor = NfcTagProcessor(this)
            nfcTagProcessor.performTestWrite(mfc4, tripsCount)
            
            showToast("${getString(R.string.test_write_success)} (${tripsCount} поездок)")
            Log.d("TestWrite", "Test write completed successfully with $tripsCount trips")
            
            // Обновляем UI с новым количеством поездок
            runOnUiThread {
                infoBarBalance?.text = "${tripsCount}шт"
                updateInfoBarButtons()
            }
            
        } catch (e: Exception) {
            Log.e("TestWrite", "Error during test write: ${e.message}", e)
            // Логируем ошибку тестовой записи в систему отчетов
            errorLogger.logError("Ошибка при тестовой записи на карту", e)
            showToast("${getString(R.string.test_write_failed)}: ${e.message}")
        } finally {
            try {
                mfc4.close()
            } catch (e: Exception) {
                Log.e("TestWrite", "Error closing connection: ${e.message}")
            }
            // Запускаем мониторинг тега снова после записи
            startTagMonitoring()
        }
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

    /*private fun showCancelButton() {
        cancelSaveButton?.visibility = View.VISIBLE
        cancelSaveButton?.alpha = 0f
        cancelSaveButton?.animate()
            ?.alpha(1f)
            ?.setDuration(200)
            ?.start()
    }*/

    /*private fun hideCancelButton() {
        cancelSaveButton?.animate()
            ?.alpha(0f)
            ?.setDuration(200)
            ?.withEndAction {
                cancelSaveButton?.visibility = View.GONE
            }
            ?.start()
    }*/

    private fun addOneMinute() {
        if (savedSector12Data != null) {
            saveExpirationTime += 60000 // Add 1 minute
            startSaveButtonAnimation()
            startWriteButtonPulsation()
            updateTimerText()
        }
    }

    private fun cancelSave() {
        savedSector12Data = null
        saveExpirationTime = 0
        stopSaveButtonAnimation()
        stopWriteButtonPulsation()
        saveTimerText.visibility = View.GONE
        animateCancelToUid()

        if (!isTagPresent) {
            hideInfoBar()
        }

        // Animate color back to white
        val colorFrom = ContextCompat.getColor(this, R.color.save_active_green)
        val colorTo = Color.WHITE
        val colorAnimation = ValueAnimator.ofObject(ArgbEvaluator(), colorFrom, colorTo)
        colorAnimation.duration = 400
        colorAnimation.addUpdateListener { animator ->
            saveButton.setColorFilter(animator.animatedValue as Int)
        }
        colorAnimation.start()
    }

    private fun updateTimerText() {
        if (savedSector12Data == null) {
            return
        }

        val remainingTime = saveExpirationTime - System.currentTimeMillis()
        if (remainingTime <= 0) {
            savedSector12Data = null
            saveTimerText.visibility = View.GONE
            saveButtonContainer.visibility = View.GONE
            stopSaveButtonAnimation()
            stopWriteButtonPulsation()
            animateCancelToUid()

            // If tag was removed, hide the info bar now
            if (!isTagPresent) {
                hideInfoBar()
            }

            // Animate color back to white
            val colorFrom = ContextCompat.getColor(this, R.color.save_active_green)
            val colorTo = Color.WHITE
            val colorAnimation = ValueAnimator.ofObject(ArgbEvaluator(), colorFrom, colorTo)
            colorAnimation.duration = 400
            colorAnimation.addUpdateListener { animator ->
                saveButton.setColorFilter(animator.animatedValue as Int)
            }
            colorAnimation.start()
            return
        }

        val minutes = (remainingTime / 60000).toInt()
        val seconds = ((remainingTime % 60000) / 1000).toInt()
        saveTimerText.text = String.format("%d:%02d", minutes, seconds)
        saveTimerText.visibility = View.VISIBLE
        saveButtonContainer.visibility = View.VISIBLE

        timerUpdateHandler.postDelayed({ updateTimerText() }, 1000)
    }

    private fun saveSector12() {
        if (currentTag == null) return
        // appendAndAnimateLog("> Начало сохранения сектора 12...")

        var mfc4: MifareClassic? = null
        try {
            // Close existing connection if any
            synchronized(mfcLock) {
                try {
                    if (mfc?.isConnected == true) {
                        mfc?.close()
                    }
                } catch (e: Exception) {
                    Log.e("NFC", "Error closing existing connection: \\${e.message}")
                }
                mfc = null
            }

            mfc4 = MifareClassic.get(currentTag)
            if (mfc4 != null) {
                // appendAndAnimateLog("> Подключение к карте...")
                mfc4.connect()
                val sectorIndex = 12
                val blockIndex = sectorIndex * 4

                // Authenticate with key A
                // appendAndAnimateLog("> Аутентификация сектора 12...")
                if (SECTOR_12_KEY_A == null || !mfc4.authenticateSectorWithKeyA(sectorIndex, SECTOR_12_KEY_A)) {
                    // appendAndAnimateLog("ОШИБКА: Аутентификация не удалась.")
                    Log.e("NFC", "Ошибка аутентификации при сохранении сектора 12")
                    return
                }
                // appendAndAnimateLog("> Аутентификация успешна.")

                // Read all 4 blocks from sector 12
                // appendAndAnimateLog("> Чтение блоков данных...")
                val sectorData = ByteArray(48) // 4 blocks * 16 bytes
                for (i in 0..2) {
                    val blockData = mfc4.readBlock(blockIndex + i)
                    if (savedSector12Data != null) {
                        System.arraycopy(savedSector12Data!!, i * 16, blockData, 0, 16)
                    }
                    // Логируем содержимое каждого блока
                    val blockHex = blockData.joinToString("") { "%02X".format(it) }
                    // appendAndAnimateLog("> Блок \\${blockIndex + i} сохранен.")
                    Log.d("NFC", "Блок \\${blockIndex + i} сохранен: $blockHex")
                }

                // Save data and set expiration time (5 minutes)
                savedSector12Data = sectorData
                saveExpirationTime = System.currentTimeMillis() + (5 * 60 * 1000)
                // appendAndAnimateLog("> Сектор 12 успешно сохранен. Данные будут храниться 5 минут.")
                Log.d("NFC", "Сектор 12 успешно сохранен, время истечения: \\${java.text.SimpleDateFormat("HH:mm:ss").format(saveExpirationTime)}")

                // Start animations and timer
                startSaveButtonAnimation()
                startWriteButtonPulsation()
                updateTimerText()
                animateUidToCancel()

                // Animate color to green
                val colorFrom = Color.WHITE
                val colorTo = ContextCompat.getColor(this, R.color.save_active_green)
                val colorAnimation = ValueAnimator.ofObject(ArgbEvaluator(), colorFrom, colorTo)
                colorAnimation.duration = 400
                colorAnimation.addUpdateListener { animator ->
                    saveButton.setColorFilter(animator.animatedValue as Int)
                }
                colorAnimation.start()

                // Show save button
                saveButtonContainer.visibility = View.VISIBLE
            }
        } catch (e: Exception) {
            // appendAndAnimateLog("КРИТИЧЕСКАЯ ОШИБКА: \\${e.message}")
            Log.e("NFC", "Ошибка сохранения сектора 12: \\${e.message}")
            e.printStackTrace()
        } finally {
            try {
                mfc4?.close()
                Log.d("NFC", "Соединение закрыто после сохранения")
            } catch (e: Exception) {
                Log.e("NFC", "Ошибка при закрытии соединения после сохранения: \\${e.message}")
            }
        }
    }

    private fun checkAndRestoreSector12() {
        if (savedSector12Data == null || System.currentTimeMillis() > saveExpirationTime) {
            savedSector12Data = null
            stopSaveButtonAnimation()
            stopWriteButtonPulsation()
            saveTimerText.visibility = View.GONE
            saveTimerText.visibility = View.GONE
            saveButtonContainer.visibility = View.GONE
            return
        }
        // appendAndAnimateLog("> Начало восстановления сектора 12...")

        var mfc4: MifareClassic? = null
        try {
            // Close existing connection if any
            synchronized(mfcLock) {
                try {
                    if (mfc?.isConnected == true) {
                        mfc?.close()
                    }
                } catch (e: Exception) {
                    Log.e("NFC", "Error closing existing connection: ${e.message}")
                }
                mfc = null
            }

            mfc4 = MifareClassic.get(currentTag)
            if (mfc4 != null) {
                // appendAndAnimateLog("> Подключение к карте...")
                mfc4.connect()
                val sectorIndex = 12
                val blockIndex = sectorIndex * 4

                // Authenticate with key A
                // appendAndAnimateLog("> Аутентификация ключом A...")
                if (SECTOR_12_KEY_A == null || !mfc4.authenticateSectorWithKeyA(sectorIndex, SECTOR_12_KEY_A)) {
                    // appendAndAnimateLog("ОШИБКА: Аутентификация ключом A не удалась.")
                    Log.e("NFC", "Ошибка аутентификации с ключом A при восстановлении сектора 12")
                    return
                }

                // Authenticate with key B
                // appendAndAnimateLog("> Аутентификация ключом B...")
                if (SECTOR_12_KEY_B == null || !mfc4.authenticateSectorWithKeyB(sectorIndex, SECTOR_12_KEY_B)) {
                    // appendAndAnimateLog("ОШИБКА: Аутентификация ключом B не удалась.")
                    Log.e("NFC", "Ошибка аутентификации с ключом B при восстановлении сектора 12")
                    return
                }
                // appendAndAnimateLog("> Аутентификация успешна. Запись данных...")

                // Write only data blocks (first 3 blocks), skip the key block
                for (i in 0..2) {
                    val blockData = ByteArray(16)
                    System.arraycopy(savedSector12Data!!, i * 16, blockData, 0, 16)
                    // appendAndAnimateLog("> Восстановление блока ${blockIndex + i}")
                    Log.d("NFC", "Восстановление блока ${blockIndex + i}")
                    mfc4.writeBlock(blockIndex + i, blockData)
                }
                // appendAndAnimateLog("> Сектор 12 успешно восстановлен.")
                Log.d("NFC", "Сектор 12 успешно восстановлен")
            }
        } catch (e: Exception) {
            // appendAndAnimateLog("КРИТИЧЕСКАЯ ОШИБКА: ${e.message}")
            Log.e("NFC", "Error restoring sector 12: ${e.message}")
        } finally {
            try {
                mfc4?.close()
            } catch (e: Exception) {
                Log.e("NFC", "Error closing connection after restore: ${e.message}")
            }
        }
    }

    private fun startSaveButtonAnimation() {
        saveButtonAnimator?.cancel()
        saveButtonAnimator = ObjectAnimator.ofFloat(saveButton, "alpha", 1f, 0.3f, 1f).apply {
            duration = 1500
            repeatMode = ObjectAnimator.REVERSE
            repeatCount = ObjectAnimator.INFINITE
            start()
        }
    }

    private fun stopSaveButtonAnimation() {
        saveButtonAnimator?.cancel()
        saveButton.alpha = 1f
    }

    private fun startWriteButtonPulsation() {
        if (pulsationButtonAnimator == null) {
            pulsationButtonAnimator = ObjectAnimator.ofFloat(backgroundImage, "alpha", 0.4f, 0.8f, 0.4f).apply {
                duration = 2000
                repeatMode = ObjectAnimator.REVERSE
                repeatCount = ObjectAnimator.INFINITE
            }
        }
        backgroundImage.visibility = View.VISIBLE
        pulsationButtonAnimator?.start()
    }

    private fun stopWriteButtonPulsation() {
        pulsationButtonAnimator?.cancel()
        backgroundImage.alpha = 0.4f
    }

    private fun highlightInfoBar(isSuccess: Boolean) {
        infoBar?.let { bar ->
            // Определяем drawable для подсветки
            val highlightDrawable = if (isSuccess) {
                ContextCompat.getDrawable(this, R.drawable.bg_info_bar_success)
            } else {
                ContextCompat.getDrawable(this, R.drawable.bg_info_bar_error)
            }
            
            // Определяем цвет для текста
            val textColor = if (isSuccess) {
                ContextCompat.getColor(this, R.color.save_active_green)
            } else {
                ContextCompat.getColor(this, R.color.update_bar_error)
            }
            
            // Анимация изменения фона
            val originalBackground = bar.background
            val animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 800 // 0.8 секунды
                interpolator = FastOutSlowInInterpolator()
                
                addUpdateListener { animation ->
                    val progress = animation.animatedValue as Float
                    if (progress > 0.5f) {
                        bar.background = highlightDrawable
                    }
                }
                
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        // Возвращаем оригинальный фон через 1 секунду
                        Handler(Looper.getMainLooper()).postDelayed({
                            bar.background = originalBackground
                        }, 1000)
                    }
                })
            }
            animator.start()
            
            // Анимация подсветки текста
            animateTextHighlight(textColor)
        }
    }
    
    /**
     * Анимация подсветки текста в info_bar
     */
    private fun animateTextHighlight(highlightColor: Int) {
        // Подсвечиваем баланс
        infoBarBalance?.let { balanceText ->
            val originalColor = balanceText.currentTextColor
            val animator = ValueAnimator.ofObject(ArgbEvaluator(), originalColor, highlightColor, originalColor).apply {
                duration = 800
                interpolator = FastOutSlowInInterpolator()
                addUpdateListener { animation ->
                    balanceText.setTextColor(animation.animatedValue as Int)
                }
            }
            animator.start()
        }
        
        // Подсвечиваем UID
        infoBarUid?.let { uidText ->
            val originalColor = uidText.currentTextColor
            val animator = ValueAnimator.ofObject(ArgbEvaluator(), originalColor, highlightColor, originalColor).apply {
                duration = 800
                interpolator = FastOutSlowInInterpolator()
                addUpdateListener { animation ->
                    uidText.setTextColor(animation.animatedValue as Int)
                }
            }
            animator.start()
        }
        
        // Подсвечиваем иконку баланса
        val balanceIcon = infoBar?.findViewById<ImageView>(R.id.balanceIcon)
        balanceIcon?.let { icon ->
            val originalTint = icon.imageTintList
            val animator = ValueAnimator.ofObject(ArgbEvaluator(), 
                ContextCompat.getColor(this, android.R.color.transparent), 
                highlightColor, 
                ContextCompat.getColor(this, android.R.color.transparent)).apply {
                duration = 800
                interpolator = FastOutSlowInInterpolator()
                addUpdateListener { animation ->
                    icon.setColorFilter(animation.animatedValue as Int)
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        icon.clearColorFilter()
                    }
                })
            }
            animator.start()
        }
        
        // Подсвечиваем кнопку настроек в info_bar
        infoBarSettingsButton?.let { settingsButton ->
            val originalTint = settingsButton.imageTintList
            val animator = ValueAnimator.ofObject(ArgbEvaluator(), 
                ContextCompat.getColor(this, android.R.color.transparent), 
                highlightColor, 
                ContextCompat.getColor(this, android.R.color.transparent)).apply {
                duration = 800
                interpolator = FastOutSlowInInterpolator()
                addUpdateListener { animation ->
                    settingsButton.setColorFilter(animation.animatedValue as Int)
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        settingsButton.clearColorFilter()
                    }
                })
            }
            animator.start()
        }
    }

    private fun appendAndAnimateLog(message: String) {
        // Logging functionality is disabled.
    }

    private fun fadeOutLog() {
        // Logging functionality is disabled.
    }

    private fun animateUidToCancel() {
        infoBarUid?.animate()
            ?.alpha(0f)
            ?.translationY(-50f)
            ?.setDuration(500)
            ?.setInterpolator(FastOutSlowInInterpolator())
            ?.withEndAction {
                infoBarUid?.visibility = View.GONE
                infoBarUid?.translationY = 0f

                infoBarCancelButton?.visibility = View.VISIBLE
                infoBarCancelButton?.alpha = 0f
                infoBarCancelButton?.animate()
                    ?.alpha(1f)
                    ?.setDuration(300)
                    ?.start()
            }
            ?.start()
    }

    private fun animateCancelToUid() {
        infoBarCancelButton?.animate()
            ?.alpha(0f)
            ?.setDuration(300)
            ?.withEndAction {
                infoBarCancelButton?.visibility = View.GONE

                infoBarUid?.visibility = View.VISIBLE
                infoBarUid?.alpha = 0f
                infoBarUid?.animate()
                    ?.alpha(1f)
                    ?.setDuration(500)
                    ?.setInterpolator(FastOutSlowInInterpolator())
                    ?.start()
            }
            ?.start()
    }

    private fun writeUidToBlock1(uid: String) {
        if (currentTag == null) {
            showToast("Карта не обнаружена для записи UID!")
            return
        }
        val mfc = MifareClassic.get(currentTag)
        if (mfc == null) {
            showToast("Ошибка доступа к карте (MifareClassic)")
            return
        }
        try {
            mfc.connect()
            if (!mfc.authenticateSectorWithKeyA(0, MifareClassic.KEY_DEFAULT) &&
                !mfc.authenticateSectorWithKeyB(0, MifareClassic.KEY_DEFAULT)) {
                showToast("Ошибка аутентификации сектора 0")
                return
            }
            val uidBytes = hexStringToByteArray(uid)
            val blockData = ByteArray(16)
            System.arraycopy(uidBytes, 0, blockData, 0, minOf(uidBytes.size, 4))
            mfc.writeBlock(1, blockData)
            showToast("UID $uid успешно записан в блок 1 сектора 0!")
            writeToCardButton?.visibility = View.GONE
            pendingUidToWrite = null
        } catch (e: Exception) {
            showToast("Ошибка при записи UID: ${e.message}")
        } finally {
            try { mfc.close() } catch (_: Exception) {}
        }
    }

    private fun checkAndShowWelcomeMessage() {
        try {
            val currentVersion = getAppVersion()
            val prefs = getSharedPreferences("AppVersionPrefs", MODE_PRIVATE)
            val lastShownVersion = prefs.getString("lastShownVersion", currentVersion) ?: currentVersion
            
            // Проверяем, является ли это первым запуском
            val isFirstLaunch = prefs.getBoolean("isFirstLaunch", true)
            
            if (isFirstLaunch) {
                // Первый запуск - получаем приветственное сообщение с сервера
                CoroutineScope(Dispatchers.IO).launch {
                    val (title, message) = try {
                        val url = java.net.URL("https://cb18617.tmweb.ru/ya_bilet/upd_proezd/First_start.json")
                        val connection = url.openConnection() as java.net.HttpURLConnection
                        connection.requestMethod = "GET"
                        connection.connectTimeout = 3000
                        connection.readTimeout = 3000
                        connection.connect()
                        val response = connection.inputStream.bufferedReader().use { it.readText() }
                        val json = org.json.JSONObject(response)
                        val title = json.optString("title", getString(R.string.welcome_message_title))
                        val message = json.optString("message", "Добро пожаловать в приложение CardUnlocker!")
                        title to message
                    } catch (e: Exception) {
                        getString(R.string.welcome_message_title) to "Добро пожаловать в приложение CardUnlocker!"
                    }
                    runOnUiThread {
                        showWelcomeMessage(title, message)
                        prefs.edit()
                            .putBoolean("isFirstLaunch", false)
                            .putString("lastShownVersion", currentVersion)
                            .apply()
                    }
                }
            } else if (isNewerVersion(currentVersion, lastShownVersion)) {
                // Обновление приложения - показываем сообщение об обновлении
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        when (val updateInfo = UpdateChecker.checkUpdate(this@MainActivity, lastShownVersion)) {
                            is UpdateResult.UpdateAvailable -> {
                                val message = updateInfo.releaseNotes ?: "Приложение обновлено до версии $currentVersion"
                                runOnUiThread {
                                    showWelcomeMessage(getString(R.string.welcome_message_title), message)
                                }
                            }
                            else -> {
                                // Если не удалось получить информацию об обновлении, показываем стандартное сообщение
                                runOnUiThread {
                                    showWelcomeMessage(getString(R.string.welcome_message_title), "Приложение обновлено до версии $currentVersion")
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("WelcomeMessage", "Ошибка при получении информации об обновлении", e)
                        runOnUiThread {
                            showWelcomeMessage(getString(R.string.welcome_message_title), "Приложение обновлено до версии $currentVersion")
                        }
                    }
                }
                // Сохраняем текущую версию как последнюю показанную
                prefs.edit().putString("lastShownVersion", currentVersion).apply()
            }
        } catch (e: Exception) {
            Log.e("WelcomeMessage", "Ошибка при проверке приветственного сообщения", e)
        }
    }

    private fun showWelcomeMessage(title: String, message: String) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_update_info, null)
        val versionText = dialogView.findViewById<TextView>(R.id.versionText)
        val releaseNotesText = dialogView.findViewById<TextView>(R.id.releaseNotesText)

        versionText.text = title
        releaseNotesText.text = message

        val dialog = AlertDialog.Builder(this, R.style.AlertDialogTheme)
            .setView(dialogView)
            .setPositiveButton(getString(R.string.welcome_message_ok)) { dialog, _ ->
                dialog.dismiss()
            }
            .setCancelable(false)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ContextCompat.getColor(this, R.color.ios_dark_text_secondary))
    }



}