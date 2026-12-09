package com.tgsticker.converter.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tgsticker.converter.core.BiliQrPollStatus
import com.tgsticker.converter.core.BiliQrSession
import com.tgsticker.converter.core.BilibiliApi
import com.tgsticker.converter.core.GallerySaver
import com.tgsticker.converter.core.QrCodeHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 极简 B 站登录弹窗：
 * - 方式一：内置官方手机网页登录（手机短信验证码 / 密码直接登录，自动抓取 Cookie，无需电脑 F12）
 * - 方式二：官方二维码登录（支持直接扫码或一键保存二维码到相册后在 B 站 App 扫一扫相册登录）
 */
@Composable
internal fun BiliLoginDialog(
    onCookieCaptured: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var loginTab by remember { mutableIntStateOf(0) } // 0 = 手机网页一键登录, 1 = 官方扫码登录

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .height(620.dp),
            shape = RoundedCornerShape(22.dp),
            color = CardBg,
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 顶部标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceBgBili)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "登录 B 站解锁 1080P+ / 4K",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = TextPrimary
                        )
                        Text(
                            text = "直连官方接口，登录凭证仅存本机",
                            fontSize = 11.5.sp,
                            color = TextMuted
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", tint = TextMuted)
                    }
                }

                // 登录方式切换 Tab
                TabRow(
                    selectedTabIndex = loginTab,
                    containerColor = CardBg,
                    contentColor = BiliPink,
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[loginTab]),
                            color = BiliPink
                        )
                    }
                ) {
                    Tab(
                        selected = loginTab == 0,
                        onClick = { loginTab = 0 },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Language, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("手机直接登录", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    )
                    Tab(
                        selected = loginTab == 1,
                        onClick = { loginTab = 1 },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.QrCode2, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("官方扫码登录", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    )
                }
                HorizontalDivider(color = CardBorderBili)

                // 登录主体
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (loginTab == 0) {
                        BiliWebLoginPane(onCookieCaptured = onCookieCaptured)
                    } else {
                        BiliQrLoginPane(
                            onCookieCaptured = onCookieCaptured,
                            onShowMessage = onShowMessage
                        )
                    }
                }

                // 底部安全提示
                Surface(
                    color = SurfaceBgBili,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Shield, null, tint = BiliPinkDark, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "登录成功后自动识别 SESSDATA 并关闭弹窗，可随时在页面退出登录。",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BiliWebLoginPane(
    onCookieCaptured: (String) -> Unit
) {
    var captured by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }

    fun checkCookiesNow() {
        if (captured) return
        val cm = CookieManager.getInstance()
        val combined = listOfNotNull(
            cm.getCookie("https://www.bilibili.com"),
            cm.getCookie("https://bilibili.com"),
            cm.getCookie("https://passport.bilibili.com")
        ).joinToString("; ")
        if (combined.contains("SESSDATA=")) {
            captured = true
            onCookieCaptured(combined)
        }
    }

    // 轮询 CookieManager，登录完成瞬间自动捕获并关闭
    LaunchedEffect(Unit) {
        while (isActive && !captured) {
            delay(900L)
            checkCookiesNow()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                WebView(ctx).apply {
                    cm.setAcceptThirdPartyCookies(this, true)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString = BilibiliApi.MOBILE_USER_AGENT
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val scheme = request?.url?.scheme.orEmpty().lowercase()
                            // 拦截 bilibili:// 等唤端协议，避免跳出 WebView 中断登录流程
                            return scheme != "http" && scheme != "https"
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            isLoading = false
                            checkCookiesNow()
                        }
                    }
                    loadUrl(BilibiliApi.MOBILE_LOGIN_URL)
                }
            }
        )

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CardBg.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = BiliPink, strokeWidth = 3.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("正在打开 B 站官方登录页…", color = TextMuted, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun BiliQrLoginPane(
    onCookieCaptured: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<BiliQrSession?>(null) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var statusText by remember { mutableStateOf("正在生成 B 站登录二维码…") }
    var isExpiredOrError by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadKey) {
        session = null
        qrBitmap = null
        isExpiredOrError = false
        statusText = "正在生成 B 站官方二维码…"
        try {
            val s = withContext(Dispatchers.IO) { BilibiliApi.createQrLogin() }
            val bmp = withContext(Dispatchers.Default) { QrCodeHelper.generateBitmap(s.url, 560) }
            session = s
            qrBitmap = bmp
            statusText = "请使用 B 站 App 扫码确认（单手机可点下方存图后用扫一扫相册选图）"

            while (isActive) {
                delay(2000L)
                val poll = withContext(Dispatchers.IO) { BilibiliApi.pollQrLogin(s.qrcodeKey) }
                statusText = poll.message
                when (poll.status) {
                    BiliQrPollStatus.SUCCESS -> {
                        val ck = poll.cookie
                        if (!ck.isNullOrBlank()) {
                            onCookieCaptured(ck)
                            break
                        }
                    }
                    BiliQrPollStatus.EXPIRED -> {
                        isExpiredOrError = true
                        break
                    }
                    else -> Unit
                }
            }
        } catch (e: Exception) {
            isExpiredOrError = true
            statusText = "获取二维码失败：${e.message ?: e}"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = Color.White,
            border = BorderStroke(1.5.dp, CardBorderBili),
            shape = RoundedCornerShape(18.dp),
            shadowElevation = 2.dp,
            modifier = Modifier.size(230.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(14.dp)) {
                val bmp = qrBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "B 站登录二维码",
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                    )
                } else if (isExpiredOrError) {
                    Icon(Icons.Default.QrCode2, null, tint = TextMuted, modifier = Modifier.size(64.dp))
                } else {
                    CircularProgressIndicator(color = BiliPink, strokeWidth = 3.dp)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = statusText,
            color = if (isExpiredOrError) ErrorRed else TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )

        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
                onClick = {
                    val bmp = qrBitmap ?: return@FilledTonalButton
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                GallerySaver.saveQrBitmapToGallery(context, bmp)
                            }
                            onShowMessage("已保存到相册，打开 B 站 App → 扫一扫 → 右下角相册即可登录")
                        } catch (e: Exception) {
                            onShowMessage("保存二维码失败：${e.message}")
                        }
                    }
                },
                enabled = qrBitmap != null && !isExpiredOrError,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = BiliPinkContainer,
                    contentColor = BiliPinkDark
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Icon(Icons.Default.Download, null, Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("存图扫一扫", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            if (isExpiredOrError) {
                Button(
                    onClick = { reloadKey++ },
                    colors = ButtonDefaults.buttonColors(containerColor = BiliPink),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("刷新二维码", fontSize = 13.sp)
                }
            } else {
                OutlinedButton(
                    onClick = { reloadKey++ },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("换一个", fontSize = 13.sp)
                }
            }
        }
    }
}
