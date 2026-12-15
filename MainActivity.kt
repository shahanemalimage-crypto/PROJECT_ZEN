package com.projectneo.app

import android.Manifest
import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.*
import android.graphics.Color
import android.view.Gravity

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var detail: TextView
    private var receiverRegistered = false

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val message = intent?.getStringExtra(NeoListeningService.EXTRA_STATUS) ?: return
            runOnUiThread { status.text = message }
            val command = intent.getStringExtra(NeoListeningService.EXTRA_COMMAND)
            if (!command.isNullOrBlank()) runOnUiThread { detail.text = "Heard: $command" }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 13, 24)
        window.navigationBarColor = Color.rgb(8, 13, 24)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 40, 28, 32)
            setBackgroundColor(Color.rgb(8, 13, 24))
        }

        val title = TextView(this).apply {
            text = "NEO"
            textSize = 38f
            setTextColor(Color.rgb(83, 221, 245))
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "YOUR PERSONAL AI"
            textSize = 12f
            letterSpacing = 0.22f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "STATUS: DISARMED"
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 48, 0, 20)
        }
        detail = TextView(this).apply {
            text = "Snap detection is off."
            textSize = 14f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 28)
        }
        val arm = Button(this).apply {
            text = "ARM NEO"
            textSize = 17f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(18, 56, 74))
            setOnClickListener { requestPermissionsAndStart() }
        }
        val disarm = Button(this).apply {
            text = "DISARM"
            setOnClickListener {
                stopService(Intent(this@MainActivity, NeoListeningService::class.java))
                status.text = "STATUS: DISARMED"
                detail.text = "Snap detection is off."
            }
        }
        val note = TextView(this).apply {
            text = "NEO only listens while armed. A persistent Android notification stays visible. Snap detection and voice commands are processed on this phone."
            textSize = 12f
            setTextColor(Color.GRAY)
            gravity = Gravity.CENTER
            setPadding(0, 36, 0, 0)
        }

        listOf(title, subtitle, status, detail, arm, disarm, note).forEach {
            layout.addView(it, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 })
        }
        setContentView(layout)
    }

    private fun requestPermissionsAndStart() {
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = permissions.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 100)
        } else startNeo()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            startNeo()
        } else {
            status.text = "MICROPHONE PERMISSION REQUIRED"
        }
    }

    private fun startNeo() {
        val intent = Intent(this, NeoListeningService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
        else startService(intent)
        status.text = "STATUS: ARMING..."
        detail.text = "Keep NEO open while arming."
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(NeoListeningService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(statusReceiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(statusReceiver, filter)
        receiverRegistered = true
    }

    override fun onStop() {
        super.onStop()
        if (receiverRegistered) {
            unregisterReceiver(statusReceiver)
            receiverRegistered = false
        }
    }
}
