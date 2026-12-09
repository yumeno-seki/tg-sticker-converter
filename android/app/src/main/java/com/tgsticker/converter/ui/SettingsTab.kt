package com.tgsticker.converter.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tgsticker.converter.core.GallerySaver
import com.tgsticker.converter.core.LogLevel

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsTab(state: UiState, vm: StickerViewModel) {
    val context = LocalContext.current
    var showToken by remember { mutableStateOf(false) }
    var showBotHelp by remember { mutableStateOf(state.token.isBlank()) }
    var showAdvancedCookie by remember { mutableStateOf(false) }
    var showSessdata by remember { mutableStateOf(false) }

    val imageDirPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) vm.setCustomImageDir(uri) }

    val rawDirPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) vm.setCustomRawDir(uri) }

    val videoDirPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) vm.setCustomVideoDir(uri) }

    val audioDirPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) vm.setCustomAudioDir(uri) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. B 站账号登录管理（一键网页/扫码登录）
        item {
            SectionCard(borderColor = CardBorderBili) {
                SectionHeader(
                    icon = Icons.Default.OndemandVideo,
                    title = "B 站账号（解锁 1080P+ / 4K）",
                    subtitle = "支持手机直接登录与官方扫码登录，无需电脑抓取 Cookie",
                    accentColor = BiliPink,
                    accentBg = BiliPinkContainer
                )
                Spacer(Modifier.height(12.dp))

                val acc = state.biliAccount
                Surface(
                    color = SurfaceBgBili,
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (acc != null && acc.face.isNotBlank()) {
                            AsyncImage(
                                model = acc.face,
                                contentDescription = acc.uname,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(BiliPinkContainer)
                            )
                        } else {
                            Surface(
                                color = BiliPinkContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.AccountCircle, null, tint = BiliPinkDark, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            if (acc != null) {
                                Text(acc.uname, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                                Text(
                                    "${acc.vipLabel} · UID ${acc.mid}",
                                    color = BiliPinkDark,
                                    fontSize = 11.5.sp
                                )
                            } else {
                                Text("当前未登录（免登录最高 720P）", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = TextPrimary)
                                Text("登录后可下载 1080P / 1080P60 / 4K 与 Hi-Res 音轨", color = TextMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { vm.openBiliLoginDialog() },
                        colors = ButtonDefaults.buttonColors(containerColor = BiliPink),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Login, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (acc != null) "切换账号" else "一键登录 B 站", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    if (acc != null) {
                        OutlinedButton(
                            onClick = { vm.logoutBiliAccount() },
                            shape = RoundedCornerShape(11.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, null, Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("退出登录", fontSize = 12.5.sp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { showAdvancedCookie = !showAdvancedCookie },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text(
                            if (showAdvancedCookie) "收起高级" else "手动 Cookie",
                            color = TextMuted,
                            fontSize = 11.5.sp
                        )
                    }
                }

                AnimatedVisibility(visible = showAdvancedCookie) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        HorizontalDivider(color = DividerLight)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = state.biliSessdata,
                            onValueChange = { vm.updateBiliSessdata(it) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("高级：手动填写 SESSDATA / Cookie") },
                            singleLine = true,
                            visualTransformation = if (showSessdata) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showSessdata = !showSessdata }) {
                                    Icon(
                                        if (showSessdata) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = "显示或隐藏"
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = BiliPink,
                                focusedLabelColor = BiliPink,
                                cursorColor = BiliPink
                            )
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    val clip = readClipboard(context).trim()
                                    if (clip.isEmpty()) vm.showSnack("剪贴板为空") else vm.onBiliCookieCaptured(clip)
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = BiliPinkContainer,
                                    contentColor = BiliPinkDark
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.ContentPaste, null, Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("粘贴并校验", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { vm.refreshBiliAccount(silent = false) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("校验登录态", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // 2. 下载保存位置分类管理（全部 5 大分类一目了然）
        item {
            SectionCard {
                SectionHeader(
                    icon = Icons.Default.FolderOpen,
                    title = "下载保存位置分类",
                    subtitle = "按「贴纸图片 / 贴纸原文件 / B站视频 / B站纯音频 / B站封面」独立归档"
                )
                Spacer(Modifier.height(12.dp))

                // 分类 1：B 站视频
                CategoryPathItem(
                    badgeText = "B站视频",
                    badgeBg = BiliPinkContainer,
                    badgeFg = BiliPinkDark,
                    title = "B 站视频（MP4）",
                    pathDisplay = GallerySaver.formatTreeUriDisplay(state.customVideoDirUri, GallerySaver.DEFAULT_VIDEO_LABEL),
                    isCustom = state.customVideoDirUri.isNotBlank(),
                    tintBg = SurfaceBgBili,
                    onPick = { videoDirPicker.launch(null) },
                    onReset = { vm.setCustomVideoDir(null) }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = DividerLight)

                // 分类 2：B 站纯音频
                CategoryPathItem(
                    badgeText = "B站音频",
                    badgeBg = AccentContainer,
                    badgeFg = AccentPurpleDark,
                    title = "B 站纯音频（M4A / FLAC / WAV · 自动入音乐库）",
                    pathDisplay = GallerySaver.formatTreeUriDisplay(state.customAudioDirUri, GallerySaver.DEFAULT_AUDIO_LABEL),
                    isCustom = state.customAudioDirUri.isNotBlank(),
                    tintBg = SurfaceBg,
                    onPick = { audioDirPicker.launch(null) },
                    onReset = { vm.setCustomAudioDir(null) }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = DividerLight)

                // 分类 3：TG 转换图片
                CategoryPathItem(
                    badgeText = "TG图片",
                    badgeBg = AccentContainer,
                    badgeFg = AccentPurpleDark,
                    title = "TG 转换后图片（PNG / GIF，自动按包建文件夹）",
                    pathDisplay = GallerySaver.formatTreeUriDisplay(state.customImageDirUri, GallerySaver.DEFAULT_IMAGE_LABEL),
                    isCustom = state.customImageDirUri.isNotBlank(),
                    tintBg = SurfaceBg,
                    onPick = { imageDirPicker.launch(null) },
                    onReset = { vm.setCustomImageDir(null) }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = DividerLight)

                // 分类 4：TG 原始贴纸
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("下载 TG 贴纸时同时保存原始文件", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextPrimary)
                        Text("保留原始 .webp / .webm / .tgs 源文件", color = TextMuted, fontSize = 11.sp)
                    }
                    Switch(checked = state.keepRaw, onCheckedChange = { vm.updateKeepRaw(it) })
                }
                Spacer(Modifier.height(6.dp))
                CategoryPathItem(
                    badgeText = "TG原文件",
                    badgeBg = Color(0xFFE9F2FF),
                    badgeFg = Color(0xFF1C5DB6),
                    title = "TG 原始贴纸文件",
                    pathDisplay = GallerySaver.formatTreeUriDisplay(state.customRawDirUri, GallerySaver.DEFAULT_RAW_LABEL),
                    isCustom = state.customRawDirUri.isNotBlank(),
                    tintBg = SurfaceBg,
                    onPick = { rawDirPicker.launch(null) },
                    onReset = { vm.setCustomRawDir(null) }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = DividerLight)

                // 分类 5：B 站封面说明
                Text("🖼 B 站高清封面：默认归档在「${GallerySaver.DEFAULT_BILI_COVER_LABEL}」", color = TextMuted, fontSize = 11.5.sp)
            }
        }

        // 3. 动图输出参数 + 微信体积自动压制
        item {
            SectionCard {
                SectionHeader(
                    icon = Icons.Default.Tune,
                    title = "动图输出参数与微信压制",
                    subtitle = "静态贴纸恒为无损 PNG，动图与视频转为透明 GIF"
                )
                Spacer(Modifier.height(12.dp))

                Text("动图最大尺寸（推荐 300px）", color = TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(5.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("160", "240", "300", "360", "512", "原尺寸").forEach { opt ->
                        FilterChip(
                            selected = state.sizeOption == opt,
                            onClick = { vm.updateSizeOption(opt) },
                            label = { Text(if (opt == "原尺寸") opt else "${opt}px", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentContainer,
                                selectedLabelColor = AccentPurpleDark
                            )
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("动图帧率（推荐 15fps）", color = TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(5.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("10", "12", "15", "20", "25", "30", "原帧率").forEach { opt ->
                        FilterChip(
                            selected = state.fpsOption == opt,
                            onClick = { vm.updateFpsOption(opt) },
                            label = { Text(if (opt == "原帧率") opt else "${opt}fps", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentContainer,
                                selectedLabelColor = AccentPurpleDark
                            )
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("微信动图体积自动压制（超限时自动二次优化）", color = TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(5.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        0 to "不限制",
                        1024 to "≤ 1 MB（推荐微信）",
                        500 to "≤ 500 KB（微信表情收藏）"
                    ).forEach { (kb, label) ->
                        FilterChip(
                            selected = state.maxGifSizeKb == kb,
                            onClick = { vm.updateMaxGifSizeKb(kb) },
                            label = { Text(label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SuccessBg,
                                selectedLabelColor = SuccessGreen
                            )
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("填充白色背景", fontSize = 13.5.sp, color = TextPrimary)
                        Text("解决 QQ/微信深色模式下透明贴纸边缘发白或锯齿", color = TextMuted, fontSize = 11.sp)
                    }
                    Switch(checked = state.whiteBg, onCheckedChange = { vm.updateWhiteBg(it) })
                }
            }
        }

        // 4. Telegram Bot 与代理配置
        item {
            SectionCard {
                SectionHeader(
                    icon = Icons.Default.VpnKey,
                    title = "Telegram Bot 与网络代理",
                    subtitle = "用于获取公开贴纸包（本地保存，不上传服务器）",
                    trailing = {
                        TextButton(onClick = { showBotHelp = !showBotHelp }) {
                            Text(if (showBotHelp) "收起" else "教程", fontSize = 12.sp)
                        }
                    }
                )

                AnimatedVisibility(visible = showBotHelp) {
                    Surface(
                        color = WarnBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                "1. 点下方按钮在 Telegram 打开 @BotFather\n" +
                                    "2. 发送 /newbot，起名字（用户名须以 bot 结尾）\n" +
                                    "3. 复制返回的 Token（形如 123456789:AAH...）粘贴到下面\n" +
                                    "注：Bot 仅用于读取公开贴纸包，不会接触你的账号和聊天记录。",
                                color = WarnAmber,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            TextButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/BotFather"))
                                        )
                                    }
                                },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("👉 在 Telegram 中打开 @BotFather", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.token,
                    onValueChange = { vm.updateToken(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Bot Token") },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                if (showToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "显示或隐藏"
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            val clip = readClipboard(context).trim()
                            if (clip.isEmpty()) vm.showSnack("剪贴板为空") else vm.updateToken(clip)
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("粘贴 Token", fontSize = 12.sp)
                    }
                    Button(
                        onClick = { vm.testBotConnection() },
                        enabled = !state.isWorking,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("测试 Bot 连接", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("记住 Token（仅保存在本机）", fontSize = 13.sp, color = TextPrimary, modifier = Modifier.weight(1f))
                    Switch(checked = state.rememberToken, onCheckedChange = { vm.updateRememberToken(it) })
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = DividerLight)

                OutlinedTextField(
                    value = state.proxy,
                    onValueChange = { vm.updateProxy(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("手动代理地址（可选，支持 HTTP / SOCKS5）") },
                    placeholder = { Text("如 127.0.0.1:7890 或 socks5://127.0.0.1:10808", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "手机开启 Clash / v2rayNG 等 VPN 模式时会自动走代理，此处直接留空即可。",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        // 5. 运行日志控制台
        item {
            SectionCard {
                SectionHeader(
                    icon = Icons.Default.Terminal,
                    title = "运行日志 / 报错记录",
                    trailing = {
                        Row {
                            TextButton(
                                onClick = {
                                    val txt = state.logs.joinToString("\n") { "${it.time}  ${it.message}" }
                                    if (txt.isNotEmpty()) {
                                        writeClipboard(context, "运行日志", txt)
                                        vm.showSnack("已复制全部日志")
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, null, Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("复制", fontSize = 12.sp)
                            }
                            TextButton(
                                onClick = { vm.clearLogs() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, null, Modifier.size(15.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("清空", fontSize = 12.sp)
                            }
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = LogDarkBg,
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 150.dp, max = 280.dp)
                ) {
                    val scroll = rememberScrollState()
                    LaunchedEffect(state.logs.size) {
                        scroll.animateScrollTo(scroll.maxValue)
                    }
                    Column(
                        modifier = Modifier
                            .verticalScroll(scroll)
                            .padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (state.logs.isEmpty()) {
                            Text("暂无日志", color = LogTextDim, fontSize = 12.sp)
                        } else {
                            state.logs.forEach { entry ->
                                val color = when (entry.level) {
                                    LogLevel.ERROR -> LogTextErr
                                    LogLevel.WARN -> LogTextWarn
                                    LogLevel.OK -> LogTextOk
                                    LogLevel.INFO -> LogTextLight
                                }
                                Text(
                                    text = "${entry.time}  ${entry.message}",
                                    color = color,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun CategoryPathItem(
    badgeText: String,
    badgeBg: Color,
    badgeFg: Color,
    title: String,
    pathDisplay: String,
    isCustom: Boolean,
    tintBg: Color,
    onPick: () -> Unit,
    onReset: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
            Text(
                text = badgeText,
                color = badgeFg,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = TextPrimary)
    }
    Spacer(Modifier.height(5.dp))
    Surface(
        color = tintBg,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = pathDisplay,
            fontSize = 12.sp,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = onPick,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = badgeBg,
                contentColor = badgeFg
            ),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
        ) {
            Icon(Icons.Default.CreateNewFolder, null, Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("选择文件夹", fontSize = 12.sp)
        }
        if (isCustom) {
            OutlinedButton(
                onClick = onReset,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(Icons.Default.RestartAlt, null, Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("恢复默认", fontSize = 12.sp)
            }
        }
    }
}
