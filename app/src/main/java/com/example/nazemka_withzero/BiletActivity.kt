package com.example.nazemka_withzero

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.gson.Gson

class BiletActivity : AppCompatActivity() {

    private lateinit var biletPage: WebView
    private val gson = Gson()
    private var previousBrightness: Int = 0


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_bilet)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        biletPage = findViewById(R.id.bilet_page)
        biletPage.settings.javaScriptEnabled = true
        biletPage.settings.allowFileAccess = true
        // Add JavaScript interface
        biletPage.addJavascriptInterface(WebAppInterface(this), "Android")
        biletPage.loadUrl("file:///android_asset/index.html")
        previousBrightness = getSystemBrightness()
        setSystemBrightness(255)
    }


    inner class WebAppInterface(private val context: Context) {
        @JavascriptInterface
        fun getSavedTickets(): String {
            val sharedPreferences = context.getSharedPreferences("MyPrefs", Context.MODE_PRIVATE)
            return sharedPreferences.getString("savedTickets", null) ?: "";
        }

        @JavascriptInterface
        fun saveTickets(tickets: String) {
            context.getSharedPreferences("MyPrefs", Context.MODE_PRIVATE).edit {
                putString("savedTickets", tickets)
            }
        }

        @JavascriptInterface
        fun goBackToList() {
            val intent = Intent(this@BiletActivity, BiletActivity::class.java)
            startActivity(intent)
            finish()
        }
    }

    private fun getSystemBrightness(): Int {
        return android.provider.Settings.System.getInt(
            contentResolver,
            android.provider.Settings.System.SCREEN_BRIGHTNESS,
            125
        )
    }
    private fun setSystemBrightness(brightness: Int) {

        val layoutParams = window.attributes
        layoutParams.screenBrightness = brightness.toFloat() / 255
        window.attributes = layoutParams
        val window = window
        if(window != null){
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

    }


    override fun onDestroy() {
        setSystemBrightness(previousBrightness)
        super.onDestroy()
    }
}