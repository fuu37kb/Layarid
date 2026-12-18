package com.layarid.gametranslator

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.layarid.gametranslator.service.FloatingTranslatorService
import com.layarid.gametranslator.translator.SmartGameTranslator
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var toggleButton: Button
    private lateinit var smartTranslator: SmartGameTranslator

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, FloatingTranslatorService::class.java).apply {
                putExtra(FloatingTranslatorService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(FloatingTranslatorService.EXTRA_RESULT_DATA, result.data)
            }
            startForegroundService(serviceIntent)
            statusText.text = "Tombol melayang aktif. Buka game favoritmu lalu ketuk tombol mengambang."
        } else {
            statusText.text = "Izin tangkap layar dibatalkan."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.tvStatus)
        toggleButton = findViewById(R.id.btnStartFloating)
        smartTranslator = SmartGameTranslator(applicationContext)

        statusText.text = "Memeriksa paket kamus offline Inggris -> Indonesia..."
        lifecycleScope.launch {
            runCatching { smartTranslator.ensureOfflineModelReady() }
                .onSuccess {
                    statusText.text = "Siap 100% offline (EN -> ID). Tekan tombol di bawah untuk mulai."
                    toggleButton.isEnabled = true
                }
                .onFailure {
                    statusText.text = "Gagal menyiapkan model awal. Pastikan internet aktif sekali untuk unduh model EN-ID (~28 MB)."
                }
        }

        toggleButton.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
                return@setOnClickListener
            }

            val projectionManager =
                getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(projectionManager.createScreenCaptureIntent())
        }
    }
}
