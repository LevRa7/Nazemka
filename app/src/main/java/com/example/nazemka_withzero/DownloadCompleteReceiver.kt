package com.example.nazemka_withzero

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.os.Environment

class DownloadCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.d("DownloadReceiver", "Received intent: ${intent.action}")
        
        if (intent.action == DownloadManager.ACTION_DOWNLOAD_COMPLETE) {
            val downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
            Log.d("DownloadReceiver", "Download completed with ID: $downloadId")
            
            // Получаем сохраненный ID загрузки
            val savedDownloadId = context.getSharedPreferences("DownloadPrefs", Context.MODE_PRIVATE)
                .getLong("downloadId", -1)
            Log.d("DownloadReceiver", "Saved download ID: $savedDownloadId")
            
            if (downloadId == savedDownloadId) {
                val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val query = DownloadManager.Query().setFilterById(downloadId)
                val cursor = downloadManager.query(query)
                
                if (cursor.moveToFirst()) {
                    val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    Log.d("DownloadReceiver", "Download status: $status")
                    
                    if (status == DownloadManager.STATUS_SUCCESSFUL) {
                        try {
                            // Получаем URI файла
                            val uri = downloadManager.getUriForDownloadedFile(downloadId)
                            Log.d("DownloadReceiver", "Downloaded file URI: $uri")
                            
                            if (uri != null) {
                                // Для Android 15+ используем PackageInstaller
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                    Log.d("DownloadReceiver", "Using PackageInstaller for Android 15+")
                                    val packageInstaller = context.packageManager.packageInstaller
                                    val sessionParams = PackageInstaller.SessionParams(
                                        PackageInstaller.SessionParams.MODE_FULL_INSTALL
                                    )
                                    val sessionId = packageInstaller.createSession(sessionParams)
                                    Log.d("DownloadReceiver", "Created installation session: $sessionId")
                                    
                                    val session = packageInstaller.openSession(sessionId)
                                    val inputStream = context.contentResolver.openInputStream(uri)
                                    
                                    if (inputStream != null) {
                                        val outputStream = session.openWrite("package", 0, -1)
                                        inputStream.copyTo(outputStream)
                                        session.fsync(outputStream)
                                        outputStream.close()
                                        inputStream.close()
                                        
                                        val callbackIntent = Intent(context, MainActivity::class.java)
                                        val pendingIntent = PendingIntent.getActivity(
                                            context,
                                            0,
                                            callbackIntent,
                                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                        )
                                        
                                        session.commit(pendingIntent.intentSender)
                                        session.close()
                                        Log.d("DownloadReceiver", "Installation session committed")
                                    } else {
                                        Log.e("DownloadReceiver", "Failed to open input stream")
                                        Toast.makeText(context, "Ошибка при установке: не удалось открыть файл", Toast.LENGTH_LONG).show()
                                    }
                                } else {
                                    // Для старых версий Android используем стандартный установщик
                                    Log.d("DownloadReceiver", "Using standard installer for older Android versions")
                                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(uri, "application/vnd.android.package-archive")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    
                                    try {
                                        context.startActivity(installIntent)
                                        Log.d("DownloadReceiver", "Started standard installer")
                                    } catch (e: Exception) {
                                        Log.e("DownloadReceiver", "Error starting installer", e)
                                        Toast.makeText(context, "Ошибка при установке: ${e.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            } else {
                                Log.e("DownloadReceiver", "Downloaded file URI is null")
                                Toast.makeText(context, "Ошибка: не удалось получить файл", Toast.LENGTH_LONG).show()
                            }
                        } catch (e: Exception) {
                            Log.e("DownloadReceiver", "Error during installation", e)
                            Toast.makeText(context, "Ошибка при установке: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                        Log.e("DownloadReceiver", "Download failed with reason: $reason")
                        Toast.makeText(context, "Ошибка при загрузке обновления", Toast.LENGTH_LONG).show()
                    }
                }
                cursor.close()
                
                // Очищаем сохраненный ID загрузки
                context.getSharedPreferences("DownloadPrefs", Context.MODE_PRIVATE)
                    .edit()
                    .remove("downloadId")
                    .apply()
                Log.d("DownloadReceiver", "Cleared saved download ID")
            }
        }
    }
} 