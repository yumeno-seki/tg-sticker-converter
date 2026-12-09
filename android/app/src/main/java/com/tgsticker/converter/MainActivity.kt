package com.tgsticker.converter

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import coil.Coil
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import com.tgsticker.converter.core.BilibiliApi
import com.tgsticker.converter.ui.MainScreen
import com.tgsticker.converter.ui.StickerViewModel
import com.tgsticker.converter.ui.TGStickerTheme
import okhttp3.OkHttpClient

class MainActivity : ComponentActivity() {
    private val vm: StickerViewModel by viewModels()

    private val legacyStoragePerm = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 用户拒绝时会在保存阶段给出清晰报错 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureCoil()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                legacyStoragePerm.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        handleIncomingIntent(intent)

        setContent {
            TGStickerTheme {
                MainScreen(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android 10+ 只有在窗口获得焦点后才允许读取剪贴板
        if (hasFocus) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = cm?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val txt = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
                if (txt.isNotBlank()) {
                    vm.onClipboardDetected(txt)
                }
            }
        }
    }

    private fun configureCoil() {
        val biliOkHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val host = req.url.host.lowercase()
                val next = if (host.endsWith("hdslb.com") || host.endsWith("bilibili.com")) {
                    req.newBuilder()
                        .header("Referer", BilibiliApi.REFERER)
                        .header("User-Agent", BilibiliApi.USER_AGENT)
                        .build()
                } else {
                    req
                }
                chain.proceed(next)
            }
            .build()

        val loader = ImageLoader.Builder(this)
            .okHttpClient(biliOkHttp)
            .components {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
        Coil.setImageLoader(loader)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val type = intent.type.orEmpty()
                if (type.startsWith("text/")) {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    if (!sharedText.isNullOrBlank()) {
                        vm.handleSharedText(sharedText)
                    }
                } else {
                    val uri = extractStreamUri(intent)
                    if (uri != null) {
                        vm.handleSharedFiles(listOf(uri))
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = extractMultipleStreamUris(intent)
                if (uris.isNotEmpty()) {
                    vm.handleSharedFiles(uris)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractStreamUri(intent: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractMultipleStreamUris(intent: Intent): List<Uri> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
    }
}
