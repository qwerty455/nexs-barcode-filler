package com.example.nexsbarcodefiller

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class FloatingOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var bubbleView: TextView
    private lateinit var panelView: LinearLayout
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private lateinit var panelParams: WindowManager.LayoutParams

    private val handler = Handler(Looper.getMainLooper())
    private var queue: List<String> = emptyList()
    private var currentIndex = 0
    private var isRunning = false
    private var delayMs = 200L
    private val scanLog = mutableListOf<String>()

    private lateinit var statusText: TextView
    private lateinit var queueInput: EditText
    private lateinit var delayInput: EditText

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        buildBubble()
        buildPanel()
        windowManager.addView(bubbleView, bubbleParams)
    }

    private fun startForegroundNotification() {
        val channelId = "nexs_filler_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "NexS Barcode Filler",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("NexS Barcode Filler Running")
            .setContentText("Floating bubble active")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .build()
        startForeground(101, notification)
    }

    private fun buildBubble() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        bubbleParams = WindowManager.LayoutParams(
            150, 150, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 200
        }

        bubbleView = TextView(this).apply {
            text = "SCAN"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#0284C7"))
            gravity = Gravity.CENTER
            textSize = 12f
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        bubbleView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = bubbleParams.x
                    initialY = bubbleParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    bubbleParams.x = initialX + dx
                    bubbleParams.y = initialY + dy
                    windowManager.updateViewLayout(bubbleView, bubbleParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        windowManager.removeView(bubbleView)
                        windowManager.addView(panelView, panelParams)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun buildPanel() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        panelParams = WindowManager.LayoutParams(
            780, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 120
        }

        panelView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(24, 24, 24, 24)
        }

        val header = TextView(this).apply {
            text = "NexS Barcode Filler (Drag here)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#0891B2"))
            setPadding(16, 16, 16, 16)
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = panelParams.x
                    initialY = panelParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    panelParams.x = initialX + (event.rawX - touchX).toInt()
                    panelParams.y = initialY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(panelView, panelParams)
                    true
                }
                else -> false
            }
        }

        statusText = TextView(this).apply {
            text = "Ready: 0/0"
            setPadding(0, 12, 0, 8)
        }

        delayInput = EditText(this).apply {
            hint = "Delay ms (e.g. 150)"
            setText("150")
        }

        queueInput = EditText(this).apply {
            hint = "Paste barcodes (one per line)"
            minLines = 4
            maxLines = 6
        }

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnStart = Button(this).apply { text = "Start" }
        val btnStop = Button(this).apply { text = "Stop" }
        val btnCsv = Button(this).apply { text = "CSV" }
        val btnMin = Button(this).apply { text = "Min" }

        btnStart.setOnClickListener {
            queue = queueInput.text.toString()
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            delayMs = delayInput.text.toString().toLongOrNull()?.coerceAtLeast(50L) ?: 150L
            currentIndex = 0
            isRunning = true
            scanLog.clear()
            statusText.text = "Running: 0/${queue.size}"
            runNextBarcode()
        }

        btnStop.setOnClickListener {
            isRunning = false
            handler.removeCallbacksAndMessages(null)
            statusText.text = "Stopped at $currentIndex/${queue.size}"
        }

        btnCsv.setOnClickListener {
            exportCsv()
        }

        btnMin.setOnClickListener {
            windowManager.removeView(panelView)
            windowManager.addView(bubbleView, bubbleParams)
        }

        btnRow.addView(btnStart)
        btnRow.addView(btnStop)
        btnRow.addView(btnCsv)
        btnRow.addView(btnMin)

        panelView.addView(header)
        panelView.addView(statusText)
        panelView.addView(delayInput)
        panelView.addView(queueInput)
        panelView.addView(btnRow)
    }

    private fun runNextBarcode() {
        if (!isRunning) return
        if (currentIndex >= queue.size) {
            isRunning = false
            statusText.text = "Done: ${queue.size}/${queue.size}"
            return
        }
        val code = queue[currentIndex]
        val svc = BarcodeAccessibilityService.instance
        val ok = svc?.fillAndSubmitBarcode(code) ?: false
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        scanLog.add("$ts,$code,${if (ok) "SUBMITTED" else "FAILED"}")
        currentIndex++
        statusText.text = "Running: $currentIndex/${queue.size}"
        handler.postDelayed({ runNextBarcode() }, delayMs)
    }

    private fun exportCsv() {
        try {
            val dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: filesDir
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val file = File(dir, "nexs_scan_report_$stamp.csv")
            val content = buildString {
                appendLine("Time,Barcode,Status")
                scanLog.forEach { appendLine(it) }
            }
            file.writeText(content)
            Toast.makeText(this, "CSV saved: ${file.absolutePath}", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "CSV error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        if (bubbleView.parent != null) windowManager.removeView(bubbleView)
        if (panelView.parent != null) windowManager.removeView(panelView)
    }
}
