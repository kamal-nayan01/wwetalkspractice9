package com.nayan.wweanswer

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import java.nio.ByteBuffer
import java.util.concurrent.Executors

class OverlayService : Service() {
    companion object {
        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, OverlayService::class.java).apply {
                putExtra("result_code", resultCode)
                putExtra("result_data", data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private lateinit var windowManager: WindowManager
    private var projection: MediaProjection? = null
    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var answerCard: LinearLayout
    private lateinit var answerText: TextView
    private lateinit var questionText: TextView
    private lateinit var pageText: TextView
    private lateinit var modeChip: TextView
    private lateinit var goButton: Button
    private var busy = false
    private val formats = listOf(
        "AUTO" to "AUTO",
        "abc" to "abc",
        "ABC" to "ABC",
        "BOLD_SMALL" to "*abc*",
        "BOLD_CAPS" to "*ABC*",
        "REVERSE" to "Reverse",
        "REVERSE_SMALL_BOLD" to "*back small*",
        "REVERSE_CAPS_BOLD" to "*BACKWARD*",
        "REVERSE_CAPS" to "BACKWARD",
        "NO_SPACE" to "No space"
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification())
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val resultCode = intent?.getIntExtra("result_code", 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>("result_data")
        if (resultCode != 0 && data != null) {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE)
                as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            createCapture()
            createOverlay()
        }
        return START_NOT_STICKY
    }

    private fun createCapture() {
        val metrics = resources.displayMetrics
        val width = 800
        val height = (metrics.heightPixels * 800f / metrics.widthPixels).toInt()
        imageReader = ImageReader.newInstance(
            width, height, PixelFormat.RGBA_8888, 2
        )
        virtualDisplay = projection?.createVirtualDisplay(
            "WWEQuickAnswer",
            width,
            height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null,
            null
        )
    }

    private fun createOverlay() {
        modeChip = TextView(this).apply {
            text = "AUTO"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setBackgroundColor(Color.rgb(47, 122, 231))
        }
        goButton = Button(this).apply {
            text = "GO"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(229, 57, 53))
        }
        answerCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(Color.rgb(22, 28, 36))
            visibility = android.view.View.GONE
        }
        answerText = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }
        questionText = TextView(this).apply {
            setTextColor(Color.rgb(175, 183, 193))
            textSize = 12f
            setPadding(0, dp(5), 0, 0)
        }
        pageText = TextView(this).apply {
            setTextColor(Color.rgb(120, 180, 240))
            textSize = 12f
        }
        val copy = Button(this).apply {
            text = "COPY"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(47, 122, 231))
        }
        val close = TextView(this).apply {
            text = "X"
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(55, 62, 70))
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(answerText, LinearLayout.LayoutParams(0, dp(44), 1f))
        topRow.addView(copy, LinearLayout.LayoutParams(dp(72), dp(44)))
        topRow.addView(close, LinearLayout.LayoutParams(dp(44), dp(44)).apply {
            marginStart = dp(6)
        })
        answerCard.addView(topRow)
        answerCard.addView(questionText)
        answerCard.addView(pageText)

        val modeParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(84)
        }
        val goParams = WindowManager.LayoutParams(
            dp(82),
            dp(82),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = dp(16)
            y = dp(120)
        }
        val cardParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP
            y = dp(16)
        }
        windowManager.addView(modeChip, modeParams)
        windowManager.addView(goButton, goParams)
        windowManager.addView(answerCard, cardParams)

        modeChip.setOnClickListener { cycleFormat() }
        goButton.setOnClickListener { onGo() }
        copy.setOnClickListener {
            val text = answerText.text.toString()
            if (text != "UNSURE" && text.isNotBlank()) {
                val clipboard = getSystemService(CLIPBOARD_SERVICE)
                    as android.content.ClipboardManager
                clipboard.setPrimaryClip(
                    android.content.ClipData.newPlainText("Answer", text)
                )
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            }
        }
        close.setOnClickListener {
            answerCard.visibility = android.view.View.GONE
        }
    }

    private fun cycleFormat() {
        val prefs = getSharedPreferences("wwe_answer", Context.MODE_PRIVATE)
        val current = prefs.getString("format", "AUTO").orEmpty()
        val currentIndex = formats.indexOfFirst { it.first == current }
        val nextIndex = if (currentIndex >= 0) (currentIndex + 1) % formats.size else 0
        val next = formats[nextIndex]
        prefs.edit().putString("format", next.first).apply()
        modeChip.text = next.second
    }

    private fun onGo() {
        if (busy) return
        busy = true
        goButton.isEnabled = false
        answerText.text = "READING"
        questionText.text = ""
        pageText.text = ""
        answerCard.visibility = android.view.View.VISIBLE

        worker.execute {
            val bitmap = latestBitmap()
            if (bitmap == null) {
                showResult(AnswerResult("UNSURE", "No screenshot frame"))
                return@execute
            }
            val prefs = getSharedPreferences("wwe_answer", Context.MODE_PRIVATE)
            val result = try {
                GeminiClient.answer(
                    prefs.getString("provider", "Gemini").orEmpty(),
                    prefs.getString("api_key", "").orEmpty(),
                    prefs.getString("model", "gemini-2.5-flash-lite").orEmpty(),
                    prefs.getString("base_url", "").orEmpty(),
                    prefs.getString("format", "AUTO").orEmpty(),
                    bitmap,
                    prefs.getBoolean("google_search", false),
                    prefs.getBoolean("wiki", true)
                )
            } catch (t: Throwable) {
                AnswerResult("UNSURE", t.message?.take(120).orEmpty())
            } finally {
                bitmap.recycle()
            }
            showResult(result)
        }
    }

    private fun latestBitmap(): Bitmap? {
        val reader = imageReader ?: return null
        val image = reader.acquireLatestImage() ?: return null
        val planes = image.planes
        val buffer: ByteBuffer = planes[0].buffer
        val pixelStride = planes[0].pixelStride
        val rowStride = planes[0].rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val bitmap = Bitmap.createBitmap(
            image.width + rowPadding / pixelStride,
            image.height,
            Bitmap.Config.ARGB_8888
        )
        bitmap.copyPixelsFromBuffer(buffer)
        image.close()
        if (rowPadding > 0) {
            val fitted = Bitmap.createBitmap(
                bitmap,
                0,
                0,
                image.width,
                image.height
            )
            bitmap.recycle()
            return fitted
        }
        return bitmap
    }

    private fun showResult(result: AnswerResult) {
        main.post {
            answerText.text = result.answer
            questionText.text = if (result.question.isBlank()) "" else result.question
            pageText.text = if (result.pages.isEmpty()) "" else
                "Wikipedia: " + result.pages.joinToString(", ")

            if (result.answer != "UNSURE") {
                val clipboard = getSystemService(CLIPBOARD_SERVICE)
                    as android.content.ClipboardManager
                clipboard.setPrimaryClip(
                    android.content.ClipData.newPlainText("Answer", result.answer)
                )
            }
            busy = false
            goButton.isEnabled = true
        }
    }

    private fun notification(): Notification {
        val launch = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, "wwe_answer")
                .setContentTitle("WWE Quick Answer")
                .setContentText("Tap GO over WhatsApp")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentIntent(launch)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("WWE Quick Answer")
                .setContentText("Tap GO over WhatsApp")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentIntent(launch)
                .build()
        }
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
        worker.shutdownNow()
        super.onDestroy()
    }
}
