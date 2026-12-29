package com.aetherbot.pescalite

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val REQ_CAPTURE = 1001
    private lateinit var infoTv: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 80, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Kakele Pesca Lite (~3 MB)"
            textSize = 22f
        }
        infoTv = TextView(this).apply {
            text = "Sem OpenCV e sem ML Kit — só pesca!"
            setPadding(0, 16, 0, 32)
        }

        val btnAcc = Button(this).apply {
            text = "1) Ativar Acessibilidade"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        val btnOverlay = Button(this).apply {
            text = "2) Permitir Sobrepor Apps (HUD)"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
            }
        }
        val btnCap = Button(this).apply {
            text = "3) Ativar Captura Rápida (MediaProjection)"
            setOnClickListener {
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                @Suppress("DEPRECATION")
                startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE)
            }
        }

        root.addView(title)
        root.addView(infoTv)
        root.addView(btnAcc)
        root.addView(btnOverlay)
        root.addView(btnCap)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val capTxt = if (ScreenCaptureService.isActive) "ATIVA ✓" else "INATIVA"
        infoTv.text = "Captura Rápida: $capTxt | Acessibilidade: " +
            if (FishingBotService.instance != null) "LIGADA ✓" else "DESLIGADA"
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAPTURE && resultCode == Activity.RESULT_OK && data != null) {
            val svc = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc)
            else startService(svc)
        }
    }
}
