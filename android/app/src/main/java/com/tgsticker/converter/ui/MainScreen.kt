package com.tgsticker.converter.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tgsticker.converter.core.ConvertedResult
import com.tgsticker.converter.core.ErrorReport
import com.tgsticker.converter.core.GallerySaver
import com.tgsticker.converter.core.LogLevel
import com.tgsticker.converter.core.StickerItem
import com.tgsticker.converter.core.StickerUtils
import java.io.File

private fun readClipboard(context: Context): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val clip = cm.primaryClip ?: return ""
    if (clip.itemCount == 0) return ""
    return clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
}

private fun writeClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: StickerViewModel) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val snackHost = remember { SnackbarHostState() }

    LaunchedEffect(state.snackMessage) {
        val msg = state.snackMessage
        if (msg != null) {
            snackHost.showSnackbar(msg)
            vm.consumeSnack()
        }
    }

    Scaffold(
        containerColor = SurfaceBg,
        snackbarHost = { SnackbarHost(snackHost) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SurfaceBg,
                    titleContentColor = TextPrimary
                ),
                title = {
                    Column {
                        Text(
                            text = "🐾 TG 贴纸转换器",
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
                        )
                        Text(
                            text = "一键转成 QQ / 微信可用的 PNG & 透明 GIF",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = CardBg) {
                NavigationBarItem(
                    selected = state.selectedTab == 0,
                    onClick = { vm.selectTab(0) },
                    icon = { Icon(Icons.Default.Link, contentDescription = null) },
                    label = { Text("链接下载") }
                )
                NavigationBarItem(
                    selected = state.selectedTab == 1,
                    onClick = { vm.selectTab(1) },
                    icon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                    label = { Text("本地转换") }
                )
                NavigationBarItem(
                    selected = state.selectedTab == 2,
                    onClick = { vm.selectTab(2) },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("设置 / 日志") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (state.selectedTab) {
                0 -> LinkDownloadTab(state, vm)
                1 -> LocalConvertTab(state, vm)
                else -> SettingsAndLogsTab(state, vm)
            }
        }
    }

    state.activeError?.let { err ->
        ErrorDetailDialog(
            report = err,
            onCopy = {
                writeClipboard(context, "报错详情", "${err.title}\n${err.summary}\n\n${err.details}")
                vm.showSnack("已复制报错详情")
            },
            onDismiss = { vm.dismissError() }
        )
    }
}

// ============================================================================
// Tab 0: 链接下载（剪贴板自动检测 + 缩略图勾选 + 保存原文件开关 + 多选分享）
// ============================================================================
@Composable
private fun LinkDownloadTab(state: UiState, vm: StickerViewModel) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 剪贴板自动检测到的 TG 贴纸链接提醒条
        if (state.clipboardPackName != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = AccentContainer),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "📋 检测到剪贴板贴纸包",
                                fontWeight = FontWeight.Bold,
                                color = AccentPurpleDark,
                                fontSize = 13.sp
                            )
                            Text(
                                state.clipboardPackName,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = { vm.acceptClipboardLink() },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("一键解析", fontSize = 12.sp)
                        }
                        IconButton(
                            onClick = { vm.dismissClipboardBanner() },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Close, "忽略", Modifier.size(16.dp), tint = AccentPurpleDark)
                        }
                    }
                }
            }
        }

        // 未填 Token 提醒卡片
        if (state.token.isBlank() || !state.token.contains(":")) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = WarnBg),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "还没有配置 Telegram Bot Token",
                                fontWeight = FontWeight.Bold,
                                color = WarnAmber,
                                fontSize = 14.sp
                            )
                            Text(
                                "免费创建一次即可永久下载所有公开贴纸包",
                                color = WarnAmber,
                                fontSize = 12.sp
                            )
                        }
                        FilledTonalButton(
                            onClick = { vm.selectTab(2) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("去设置", fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // 链接输入卡片
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "贴纸包链接（支持 addstickers / addemoji）",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "在 TG 贴纸包点右上角「⋮ → 复制链接」，切回本 App 即可一键解析",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = state.linkInput,
                        onValueChange = { vm.updateLinkInput(it) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("https://t.me/addstickers/xxxx（可多行）", fontSize = 13.sp) },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { vm.updateKeepRaw(!state.keepRaw) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = state.keepRaw,
                            onCheckedChange = { vm.updateKeepRaw(it) },
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "下载时同时保存原始文件（.webp / .webm / .tgs）",
                            fontSize = 13.sp,
                            color = TextPrimary
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val clip = readClipboard(context).trim()
                                if (clip.isEmpty()) {
                                    vm.showSnack("剪贴板里没有文字")
                                } else {
                                    vm.updateLinkInput(clip)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.ContentPaste, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("粘贴", fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = { vm.updateLinkInput("") },
                            enabled = state.linkInput.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text("清空", fontSize = 13.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = { vm.parseAndPreviewPack() },
                            enabled = !state.isWorking && !state.isFetchingPack,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            if (state.isFetchingPack) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("解析中…", fontSize = 13.sp)
                            } else {
                                Icon(Icons.Default.Search, null, Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("解析预览", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 进度条卡片
        if (state.isWorking || state.statusLevel == LogLevel.ERROR || state.statusLevel == LogLevel.OK) {
            item {
                ProgressStatusCard(state, onCancel = { vm.cancelActiveTask() })
            }
        }

        // 已保存结果区（置顶在缩略图预览上方，方便下载完直接多选分享！）
        if (state.linkResults.isNotEmpty()) {
            item {
                ConvertedResultsCard(
                    results = state.linkResults,
                    albumPath = state.lastAlbumPath,
                    rawPath = state.lastRawPath,
                    onShareOne = { GallerySaver.shareFile(context, it) },
                    onShareList = { list -> GallerySaver.shareMultiple(context, list) },
                    onOpenGallery = { GallerySaver.openInGallery(context, state.linkResults.firstOrNull()) }
                )
            }
        }

        // 已解析的贴纸包：缩略图网格挑选
        val pack = state.loadedPack
        if (pack != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "📦 ${pack.title}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "共 ${pack.stickers.size} 张 · 已选 ${state.selectedIndices.size} 张（点击可勾选）",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { vm.selectAllStickers() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("全选", fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { vm.invertStickerSelection() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("反选", fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { vm.clearStickerSelection() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) { Text("全不选", fontSize = 12.sp) }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { vm.downloadSelectedFromLoadedPack() },
                            enabled = !state.isWorking && state.selectedIndices.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (state.keepRaw) {
                                    "下载转换 + 存原文件（已选 ${state.selectedIndices.size} 张）"
                                } else {
                                    "下载并保存图片（已选 ${state.selectedIndices.size} 张）"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            // 3 列缩略图网格行
            val rows = pack.stickers.chunked(3)
            items(rows) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { st ->
                        StickerPreviewTile(
                            item = st,
                            selected = st.index in state.selectedIndices,
                            onClick = { vm.toggleStickerSelection(st.index) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun StickerPreviewTile(
    item: StickerItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (selected) AccentPurple else Color(0xFFE4E2F0)
    val bgColor = if (selected) AccentContainer.copy(alpha = 0.35f) else CardBg

    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .border(if (selected) 2.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = bgColor
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (item.localThumbPath != null) {
                AsyncImage(
                    model = File(item.localThumbPath),
                    contentDescription = item.emoji,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                )
            } else {
                Text(
                    text = item.emoji.ifBlank { "#${item.index}" },
                    fontSize = 28.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = RoundedCornerShape(bottomEnd = 8.dp),
                modifier = Modifier.align(Alignment.TopStart)
            ) {
                Text(
                    text = item.kind.label,
                    color = Color.White,
                    fontSize = 9.sp,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }

            if (selected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "已选",
                    tint = AccentPurple,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(20.dp)
                        .background(Color.White, CircleShape)
                )
            }

            Text(
                text = "${item.emoji} ${item.index}",
                fontSize = 10.sp,
                color = TextMuted,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = 5.dp, vertical = 3.dp)
            )
        }
    }
}

// ============================================================================
// Tab 1: 本地文件转换（支持多选文件 + 直接选择整个文件夹）
// ============================================================================
@Composable
private fun LocalConvertTab(state: UiState, vm: StickerViewModel) {
    val context = LocalContext.current
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            vm.addLocalUris(uris)
        }
    }
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            vm.addLocalFolder(treeUri)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "添加手机里的贴纸文件",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "支持 .webp / .webm / .tgs / .mp4，可多选单个文件或直接导入整个文件夹（自动递归扫描）",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !state.isWorking && !state.isScanningFolder) {
                                    filePicker.launch(arrayOf("*/*"))
                                },
                            color = AccentContainer.copy(alpha = 0.7f),
                            border = BorderStroke(1.2.dp, AccentPurple.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 18.dp, horizontal = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Default.InsertDriveFile, null, tint = AccentPurple, modifier = Modifier.size(30.dp))
                                Spacer(Modifier.height(6.dp))
                                Text("选择文件", fontWeight = FontWeight.Bold, color = AccentPurpleDark, fontSize = 14.sp)
                                Text("支持多选", color = TextMuted, fontSize = 11.sp)
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !state.isWorking && !state.isScanningFolder) {
                                    folderPicker.launch(null)
                                },
                            color = AccentContainer.copy(alpha = 0.7f),
                            border = BorderStroke(1.2.dp, AccentPurple.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 18.dp, horizontal = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (state.isScanningFolder) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                                } else {
                                    Icon(Icons.Default.FolderOpen, null, tint = AccentPurple, modifier = Modifier.size(30.dp))
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    if (state.isScanningFolder) "扫描中…" else "选择文件夹",
                                    fontWeight = FontWeight.Bold,
                                    color = AccentPurpleDark,
                                    fontSize = 14.sp
                                )
                                Text("整夹批量导入", color = TextMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        if (state.localFiles.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "已选 ${state.localFiles.size} 个文件",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { vm.clearLocalFiles() },
                                enabled = !state.isWorking
                            ) {
                                Text("清空列表")
                            }
                        }
                        state.localFiles.forEachIndexed { idx, file ->
                            if (idx > 0) HorizontalDivider(color = Color(0xFFF0EEF7))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = AccentContainer,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        file.ext.uppercase(),
                                        color = AccentPurpleDark,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    file.displayName,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { vm.removeLocalFile(file.uri) },
                                    enabled = !state.isWorking,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Close, "移除", Modifier.size(16.dp), tint = TextMuted)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { vm.convertLocalFiles() },
                            enabled = !state.isWorking,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(vertical = 12.dp)
                        ) {
                            Text(
                                "开始转换并保存（${state.localFiles.size} 个）",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }

        if (state.isWorking || state.statusLevel == LogLevel.ERROR || state.statusLevel == LogLevel.OK) {
            item {
                ProgressStatusCard(state, onCancel = { vm.cancelActiveTask() })
            }
        }

        if (state.localResults.isNotEmpty()) {
            item {
                ConvertedResultsCard(
                    results = state.localResults,
                    albumPath = state.lastAlbumPath,
                    rawPath = null,
                    onShareOne = { GallerySaver.shareFile(context, it) },
                    onShareList = { list -> GallerySaver.shareMultiple(context, list) },
                    onOpenGallery = { GallerySaver.openInGallery(context, state.localResults.firstOrNull()) }
                )
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

// ============================================================================
// Tab 2: 设置 & 日志（含自定义图片/原始文件保存路径）
// ============================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsAndLogsTab(state: UiState, vm: StickerViewModel) {
    val context = LocalContext.current
    var showToken by remember { mutableStateOf(false) }
    var showBotHelp by remember { mutableStateOf(state.token.isBlank()) }

    val imageDirPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) vm.setCustomImageDir(uri) }

    val rawDirPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) vm.setCustomRawDir(uri) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Bot Token 配置
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Telegram Bot 设置",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showBotHelp = !showBotHelp }) {
                            Text(if (showBotHelp) "收起教程" else "免费获取教程", fontSize = 12.sp)
                        }
                    }

                    AnimatedVisibility(visible = showBotHelp) {
                        Surface(
                            color = WarnBg,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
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
                                Spacer(Modifier.height(6.dp))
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
                                    Text("👉 在 Telegram 中打开 @BotFather", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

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
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.ContentPaste, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("粘贴 Token", fontSize = 12.sp)
                        }
                        Button(
                            onClick = { vm.testBotConnection() },
                            enabled = !state.isWorking,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("测试 Bot 连接", fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("记住 Token（仅保存在本机）", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(checked = state.rememberToken, onCheckedChange = { vm.updateRememberToken(it) })
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color(0xFFF0EEF7))

                    OutlinedTextField(
                        value = state.proxy,
                        onValueChange = { vm.updateProxy(it) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("HTTP 代理地址（可选，通常留空）") },
                        placeholder = { Text("例如 127.0.0.1:7890") },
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
        }

        // 保存路径配置卡片（图片 + 原始文件）
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("保存路径设置", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "可分别指定转换后的 PNG/GIF 和原始贴纸文件的保存文件夹（会自动按贴纸包名建子文件夹）",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))

                    // 图片保存路径
                    Text("转换后图片（PNG / GIF）保存路径", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        color = SurfaceBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = GallerySaver.formatTreeUriDisplay(
                                state.customImageDirUri,
                                GallerySaver.DEFAULT_IMAGE_LABEL
                            ),
                            fontSize = 12.sp,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { imageDirPicker.launch(null) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.CreateNewFolder, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("选择文件夹", fontSize = 12.sp)
                        }
                        if (state.customImageDirUri.isNotBlank()) {
                            OutlinedButton(
                                onClick = { vm.setCustomImageDir(null) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.RestartAlt, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("恢复默认", fontSize = 12.sp)
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = Color(0xFFF0EEF7))

                    // 原始文件保存开关 + 路径
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("下载时同时保存原始文件", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("保留原始 .webp / .webm / .tgs 源文件", color = TextMuted, fontSize = 11.sp)
                        }
                        Switch(checked = state.keepRaw, onCheckedChange = { vm.updateKeepRaw(it) })
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("原始文件保存路径", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        color = SurfaceBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = GallerySaver.formatTreeUriDisplay(
                                state.customRawDirUri,
                                GallerySaver.DEFAULT_RAW_LABEL
                            ),
                            fontSize = 12.sp,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { rawDirPicker.launch(null) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.CreateNewFolder, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("选择文件夹", fontSize = 12.sp)
                        }
                        if (state.customRawDirUri.isNotBlank()) {
                            OutlinedButton(
                                onClick = { vm.setCustomRawDir(null) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.RestartAlt, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("恢复默认", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // 输出参数设置
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("输出参数（静态图恒为无损 PNG，动图为 GIF）", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))

                    Text("动图最大尺寸（推荐 300px）", color = TextMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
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
                    Spacer(Modifier.height(6.dp))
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

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("填充白色背景", fontSize = 14.sp)
                            Text("解决 QQ/微信深色模式下透明贴纸边缘发白或锯齿", color = TextMuted, fontSize = 11.sp)
                        }
                        Switch(checked = state.whiteBg, onCheckedChange = { vm.updateWhiteBg(it) })
                    }
                }
            }
        }

        // 运行日志 & 报错详情
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "运行日志 / 报错记录",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            val txt = state.logs.joinToString("\n") { "${it.time}  ${it.message}" }
                            if (txt.isNotEmpty()) {
                                writeClipboard(context, "运行日志", txt)
                                vm.showSnack("已复制全部日志")
                            }
                        }) {
                            Icon(Icons.Default.ContentCopy, null, Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("复制", fontSize = 12.sp)
                        }
                        TextButton(onClick = { vm.clearLogs() }) {
                            Icon(Icons.Default.DeleteOutline, null, Modifier.size(15.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("清空", fontSize = 12.sp)
                        }
                    }
                    Surface(
                        color = LogDarkBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 300.dp)
                    ) {
                        val scroll = rememberScrollState()
                        LaunchedEffect(state.logs.size) {
                            scroll.animateScrollTo(scroll.maxValue)
                        }
                        Column(
                            modifier = Modifier
                                .verticalScroll(scroll)
                                .padding(10.dp),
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
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

// ============================================================================
// 通用组件：进度状态条 / 结果多选分享区 / 报错详情弹窗
// ============================================================================
@Composable
private fun ProgressStatusCard(state: UiState, onCancel: () -> Unit) {
    val bg = when (state.statusLevel) {
        LogLevel.ERROR -> ErrorBg
        LogLevel.OK -> SuccessBg
        LogLevel.WARN -> WarnBg
        LogLevel.INFO -> CardBg
    }
    val fg = when (state.statusLevel) {
        LogLevel.ERROR -> ErrorRed
        LogLevel.OK -> SuccessGreen
        LogLevel.WARN -> WarnAmber
        LogLevel.INFO -> TextPrimary
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = bg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = state.statusText,
                    color = fg,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                if (state.isWorking) {
                    TextButton(onClick = onCancel) {
                        Text("取消", color = ErrorRed)
                    }
                }
            }
            if (state.isWorking) {
                Spacer(Modifier.height(6.dp))
                if (state.progressTotal > 0) {
                    LinearProgressIndicator(
                        progress = { state.progressCurrent.toFloat() / state.progressTotal.toFloat() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = AccentPurple
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = AccentPurple
                    )
                }
            }
        }
    }
}

@Composable
private fun ConvertedResultsCard(
    results: List<ConvertedResult>,
    albumPath: String?,
    rawPath: String?,
    onShareOne: (ConvertedResult) -> Unit,
    onShareList: (List<ConvertedResult>) -> Unit,
    onOpenGallery: () -> Unit
) {
    var multiSelect by remember { mutableStateOf(false) }
    var selectedPaths by remember(results) { mutableStateOf(emptySet<String>()) }
    var expanded by remember(results) { mutableStateOf(false) }

    val visibleList = if (expanded || results.size <= 9) results else results.take(9)

    Card(
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🎉 已保存（${results.size} 张）",
                    fontWeight = FontWeight.Bold,
                    color = SuccessGreen,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = multiSelect,
                    onClick = {
                        multiSelect = !multiSelect
                        if (!multiSelect) selectedPaths = emptySet()
                    },
                    label = { Text(if (multiSelect) "退出多选" else "多选分享", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.CheckBox, null, Modifier.size(15.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentContainer,
                        selectedLabelColor = AccentPurpleDark
                    )
                )
            }
            if (albumPath != null) {
                Text("图片目录：$albumPath", color = TextMuted, fontSize = 11.sp)
            }
            if (rawPath != null) {
                Text("原始文件：$rawPath", color = TextMuted, fontSize = 11.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (multiSelect) {
                    "点选下方任意多张贴纸，选好后一起分享（已选 ${selectedPaths.size} 张）"
                } else {
                    "单击任意贴纸直接分享单张；点右上角「多选分享」可自选多张一起发"
                },
                color = TextMuted,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))

            if (multiSelect) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { selectedPaths = results.map { it.shareFilePath }.toSet() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("全选 (${results.size})", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = {
                            val all = results.map { it.shareFilePath }.toSet()
                            selectedPaths = all - selectedPaths
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("反选", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = { selectedPaths = emptySet() },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) { Text("清空", fontSize = 12.sp) }
                }
                Spacer(Modifier.height(8.dp))
                val chosen = results.filter { it.shareFilePath in selectedPaths }
                Button(
                    onClick = { onShareList(chosen) },
                    enabled = chosen.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Share, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("分享已选的 ${chosen.size} 张到 QQ / 微信", fontWeight = FontWeight.Bold)
                }
                if (chosen.size > 9) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "提示：本 App 不限制分享张数，但微信/QQ 等接收方单次可能最多只接收 9 张",
                        color = WarnAmber,
                        fontSize = 11.sp
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onOpenGallery,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("在相册查看", fontSize = 13.sp)
                    }
                    Button(
                        onClick = { onShareList(results) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Share, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("分享全部 (${results.size} 张)", fontSize = 13.sp)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 3 列结果网格（方便手指精确点选多张分享）
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleList.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { r ->
                            val isSelected = r.shareFilePath in selectedPaths
                            val borderColor = if (multiSelect && isSelected) AccentPurple else Color(0xFFE4E2F0)
                            val bgColor = if (multiSelect && isSelected) AccentContainer.copy(alpha = 0.4f) else SurfaceBg

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        if (multiSelect && isSelected) 2.dp else 1.dp,
                                        borderColor,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        if (multiSelect) {
                                            selectedPaths = if (isSelected) {
                                                selectedPaths - r.shareFilePath
                                            } else {
                                                selectedPaths + r.shareFilePath
                                            }
                                        } else {
                                            onShareOne(r)
                                        }
                                    },
                                color = bgColor
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    AsyncImage(
                                        model = File(r.shareFilePath),
                                        contentDescription = r.displayName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(8.dp)
                                    )
                                    if (multiSelect && isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "已选",
                                            tint = AccentPurple,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(20.dp)
                                                .background(Color.White, CircleShape)
                                        )
                                    }
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.6f),
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                    ) {
                                        Text(
                                            text = if (multiSelect) {
                                                StickerUtils.formatSize(r.sizeBytes)
                                            } else {
                                                "${StickerUtils.formatSize(r.sizeBytes)} · 分享"
                                            },
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            if (results.size > 9) {
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        if (expanded) "收起部分结果" else "展开查看全部 ${results.size} 张结果",
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorDetailDialog(
    report: ErrorReport,
    onCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = ErrorRed) },
        title = {
            Text(report.title, fontWeight = FontWeight.Bold, color = ErrorRed, fontSize = 17.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(report.summary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Surface(
                    color = LogDarkBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 80.dp, max = 260.dp)
                ) {
                    val scroll = rememberScrollState()
                    Text(
                        text = report.details,
                        color = Color(0xFFFFB4B4),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 16.sp,
                        modifier = Modifier
                            .verticalScroll(scroll)
                            .padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = AccentPurple)
            ) {
                Text("关闭")
            }
        },
        dismissButton = {
            TextButton(onClick = onCopy) {
                Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("复制报错")
            }
        }
    )
}
