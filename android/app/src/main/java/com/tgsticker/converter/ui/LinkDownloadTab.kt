package com.tgsticker.converter.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tgsticker.converter.core.GallerySaver
import com.tgsticker.converter.core.LogLevel
import com.tgsticker.converter.core.StickerItem
import java.io.File

@Composable
internal fun LinkDownloadTab(state: UiState, vm: StickerViewModel) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 智能剪贴板横幅
        if (state.clipboardKind != null) {
            item {
                SmartClipboardBanner(
                    state = state,
                    onAccept = { vm.acceptClipboardLink() },
                    onDismiss = { vm.dismissClipboardBanner() }
                )
            }
        }

        // 未填 Token 提醒卡片
        if (state.token.isBlank() || !state.token.contains(":")) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = WarnBg),
                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = WarnAmber,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "还没有配置 Telegram Bot Token",
                                fontWeight = FontWeight.Bold,
                                color = WarnAmber,
                                fontSize = 13.5.sp
                            )
                            Text(
                                "免费创建一次即可永久下载所有公开贴纸包",
                                color = WarnAmber.copy(alpha = 0.85f),
                                fontSize = 11.5.sp
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = { vm.selectTab(3) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("去设置", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // 贴纸包链接输入卡片
        item {
            SectionCard {
                SectionHeader(
                    icon = Icons.Default.Link,
                    title = "Telegram 贴纸包解析",
                    subtitle = "支持 addstickers / addemoji 链接或短名称（可多行批量）"
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.linkInput,
                    onValueChange = { vm.updateLinkInput(it) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("https://t.me/addstickers/xxxx（在 TG 点右上角 ⋮ 复制链接）", fontSize = 12.5.sp) },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(13.dp)
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = SurfaceBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { vm.updateKeepRaw(!state.keepRaw) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = state.keepRaw,
                            onCheckedChange = { vm.updateKeepRaw(it) },
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "下载时同时保存原始文件（.webp / .webm / .tgs）",
                            fontSize = 12.5.sp,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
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
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("粘贴", fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = { vm.updateLinkInput("") },
                        enabled = state.linkInput.isNotEmpty(),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text("清空", fontSize = 13.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { vm.parseAndPreviewPack() },
                        enabled = !state.isWorking && !state.isFetchingPack,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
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
                            Spacer(Modifier.width(5.dp))
                            Text("解析预览", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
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

        // 已保存结果区（置顶）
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
                SectionCard {
                    SectionHeader(
                        icon = Icons.Default.Inventory2,
                        title = pack.title,
                        subtitle = "共 ${pack.stickers.size} 张 · 已选 ${state.selectedIndices.size} 张（点击下方可勾选）"
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { vm.selectAllStickers() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp)
                        ) { Text("全选", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = { vm.invertStickerSelection() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp)
                        ) { Text("反选", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = { vm.clearStickerSelection() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp)
                        ) { Text("全不选", fontSize = 12.sp) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { vm.downloadSelectedFromLoadedPack() },
                        enabled = !state.isWorking && state.selectedIndices.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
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

        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun StickerPreviewTile(
    item: StickerItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (selected) AccentPurple else CardBorder
    val bgColor = if (selected) AccentContainer.copy(alpha = 0.38f) else CardBg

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
                color = Color.Black.copy(alpha = 0.56f),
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
