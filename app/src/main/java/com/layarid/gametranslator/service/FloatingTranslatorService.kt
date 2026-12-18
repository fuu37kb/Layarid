package com.layarid.gametranslator.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.layarid.gametranslator.R
import com.layarid.gametranslator.translator.SmartGameTranslator
import com.layarid.gametranslator.translator.TranslatedOverlayBlock
import com.layarid.gametranslator.ui.OverlayResultView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs

class FloatingTranslatorService : Service() {

    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "layarid_floating_channel"
        private const val NOTIFICATION_ID = 1042
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var bubbleView: ImageButton
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private var resultOverlayView: OverlayResultView? = null
    private var mediaProjection: MediaProjection? = null
    private var isTranslating = false

    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private lateinit var smartTranslator: SmartGameTranslator

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        smartTranslator = SmartGameTranslator(applicationContext)
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        attachFloatingBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (code == Activity.RESULT_OK && data != null && mediaProjection == null) {
            val projectionManager =
                getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = projectionManager.getMediaProjection(code, data)
        }
        return START_NOT_STICKY
    }

    private fun attachFloatingBubble() {
        bubbleView = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_search)
            setBackgroundResource(R.drawable.bg_floating_bubble)
            contentDescription = "Terjemahkan layar"
            elevation = 10f
        }

        bubbleParams = WindowManager.LayoutParams(
            dpToPx(52),
            dpToPx(52),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dpToPx(16)
            y = dpToPx(160)
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        bubbleView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = bubbleParams.x
                    initialY = bubbleParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    bubbleParams.x = initialX + dx
                    bubbleParams.y = initialY + dy
                    windowManager.updateViewLayout(bubbleView, bubbleParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) onBubbleClicked()
                    true
                }
                else -> false
            }
        }

        windowManager.addView(bubbleView, bubbleParams)
    }

    private fun onBubbleClicked() {
        if (isTranslating) return
        if (resultOverlayView != null) {
            dismissOverlay()
            return
        }

        val projection = mediaProjection ?: return
        isTranslating = true

        serviceScope.launch {
            try {
                // Sembunyikan tombol sejenak agar tidak menutupi teks game
                bubbleView.visibility = View.INVISIBLE
                val bitmap = captureSingleFrame(projection)
                bubbleView.visibility = View.VISIBLE

                if (bitmap != null) {
                    val translatedBlocks = withContext(Dispatchers.Default) {
                        val visionText = runOfflineOcr(bitmap)
                        bitmap.recycle() // Bebaskan memori segera!
                        val regions = smartTranslator.mergeOcrBlocks(visionText)
                        regions.map { smartTranslator.translateRegion(it) }
                    }
                    showTranslationOverlay(translatedBlocks)
                }
            } finally {
                bubbleView.visibility = View.VISIBLE
                isTranslating = false
            }
        }
    }

    private suspend fun captureSingleFrame(projection: MediaProjection): Bitmap? =
        suspendCancellableCoroutine { cont ->
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            val width = metrics.widthPixels
            val height = metrics.heightPixels
            val density = metrics.densityDpi

            val imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            var virtualDisplay: VirtualDisplay? = null

            val handler = Handler(Looper.getMainLooper())
            imageReader.setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width

                    val rawBitmap = Bitmap.createBitmap(
                        width + rowPadding / pixelStride,
                        height,
                        Bitmap.Config.ARGB_8888
                    )
                    rawBitmap.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, width, height)
                    rawBitmap.recycle()

                    if (cont.isActive) cont.resume(cropped)
                } finally {
                    image.close()
                    reader.setOnImageAvailableListener(null, null)
                    virtualDisplay?.release()
                    reader.close()
                }
            }, handler)

            virtualDisplay = projection.createVirtualDisplay(
                "LayarID-SingleShot",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.surface,
                null,
                handler
            )

            cont.invokeOnCancellation {
                virtualDisplay?.release()
                imageReader.close()
            }
        }

    private suspend fun runOfflineOcr(bitmap: Bitmap) = suspendCancellableCoroutine { cont ->
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        textRecognizer.process(inputImage)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result)
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resumeWith(Result.failure(it))
            }
    }

    private fun showTranslationOverlay(blocks: List<TranslatedOverlayBlock>) {
        dismissOverlay()
        if (blocks.isEmpty()) return

        val overlay = OverlayResultView(this, blocks) {
            dismissOverlay()
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        resultOverlayView = overlay
        windowManager.addView(overlay, params)
    }

    private fun dismissOverlay() {
        resultOverlayView?.let {
            windowManager.removeView(it)
            resultOverlayView = null
        }
    }

    private fun dpToPx(dp: Int): Int =
        (dp * resources.displayMetrics.density).toInt()

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Tombol Melayang LayarID",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("LayarID Siap Menerjemahkan")
            .setContentText("Mode hemat baterai aktif. Ketuk tombol melayang saat butuh terjemahan.")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setOngoing(true)
            .build()

    override fun onDestroy() {
        dismissOverlay()
        if (::bubbleView.isInitialized) windowManager.removeView(bubbleView)
        mediaProjection?.stop()
        textRecognizer.close()
        smartTranslator.close()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
