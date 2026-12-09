package com.tgsticker.converter.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tgsticker.converter.core.ClipboardKind
import com.tgsticker.converter.core.ConvertedResult
import com.tgsticker.converter.core.ErrorReport
import com.tgsticker.converter.core.LogLevel
import com.tgsticker.converter.core.StickerUtils
import java.io.File

internal fun readClipboard(context: Context): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val clip = cm.primaryClip ?: return ""
    if (clip.itemCount == 0) return ""
    return clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
}

internal fun writeClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

/** 统一质感的圆角描边卡片 */
@Composable
internal fun SectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = CardBg,
    borderColor: Color = CardBorder,
    contentPadding: PaddingValues = PaddingValues(15.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

/** 带图标徽章的卡片标题行 */
@Composable
internal fun SectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    accentColor: Color = AccentPurple,
    accentBg: Color = AccentContainer,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = accentBg,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }
        }
        trailing?.invoke()
    }
}

/** 智能剪贴板横幅：自动识别 TG 贴纸包 & B 站视频链接 */
@Composable
internal fun SmartClipboardBanner(
    state: UiState,
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    val kind = state.clipboardKind
    val label = state.clipboardLabel
    AnimatedVisibility(
        visible = kind != null && label != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        if (kind != null && label != null) {
            val isBili = kind == ClipboardKind.BILIBILI_VIDEO
            val bg = if (isBili) BiliPinkContainer else AccentContainer
            val accent = if (isBili) BiliPink else AccentPurple
            val dark = if (isBili) BiliPinkDark else AccentPurpleDark
            val border = if (isBili) CardBorderBili else AccentPurple.copy(alpha = 0.25f)

            Card(
                colors = CardDefaults.cardColors(containerColor = bg),
                border = BorderStroke(1.dp, border),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = accent.copy(alpha = 0.16f),
                        shape = CircleShape,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isBili) Icons.Default.OndemandVideo else Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = dark,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBili) "检测到剪贴板 B 站视频" else "检测到剪贴板 TG 贴纸包",
                            fontWeight = FontWeight.Bold,
                            color = dark,
                            fontSize = 13.sp
                        )
                        Text(
                            text = label,
                            color = TextPrimary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onAccept,
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("一键解析", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Close, "忽略", Modifier.size(16.dp), tint = dark)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProgressStatusCard(state: UiState, onCancel: () -> Unit) {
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
    val border = when (state.statusLevel) {
        LogLevel.ERROR -> ErrorRed.copy(alpha = 0.25f)
        LogLevel.OK -> SuccessGreen.copy(alpha = 0.25f)
        LogLevel.WARN -> WarnAmber.copy(alpha = 0.25f)
        LogLevel.INFO -> CardBorder
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = bg),
        border = BorderStroke(1.dp, border),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(13.dp)) {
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
                    TextButton(
                        onClick = onCancel,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("取消", color = ErrorRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (state.isWorking) {
                Spacer(Modifier.height(8.dp))
                if (state.progressTotal > 0) {
                    LinearProgressIndicator(
                        progress = { (state.progressCurrent.toFloat() / state.progressTotal.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = AccentPurple,
                        trackColor = AccentContainer
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = AccentPurple,
                        trackColor = AccentContainer
                    )
                }
            }
        }
    }
}

@Composable
internal fun ConvertedResultsCard(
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

    SectionCard(borderColor = SuccessGreen.copy(alpha = 0.25f)) {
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
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("全选 (${results.size})", fontSize = 12.sp) }
                OutlinedButton(
                    onClick = {
                        val all = results.map { it.shareFilePath }.toSet()
                        selectedPaths = all - selectedPaths
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("反选", fontSize = 12.sp) }
                OutlinedButton(
                    onClick = { selectedPaths = emptySet() },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp)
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
                    shape = RoundedCornerShape(11.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("在相册查看", fontSize = 13.sp)
                }
                Button(
                    onClick = { onShareList(results) },
                    shape = RoundedCornerShape(11.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Share, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("分享全部 (${results.size} 张)", fontSize = 13.sp)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visibleList.chunked(3).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { r ->
                        val isSelected = r.shareFilePath in selectedPaths
                        val borderColor = if (multiSelect && isSelected) AccentPurple else CardBorder
                        val bgColor = if (multiSelect && isSelected) AccentContainer.copy(alpha = 0.45f) else SurfaceBg

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(13.dp))
                                .border(
                                    if (multiSelect && isSelected) 2.dp else 1.dp,
                                    borderColor,
                                    RoundedCornerShape(13.dp)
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
                                    color = Color.Black.copy(alpha = 0.58f),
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
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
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

@Composable
internal fun ErrorDetailDialog(
    report: ErrorReport,
    onCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        icon = { Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = ErrorRed) },
        title = {
            Text(report.title, fontWeight = FontWeight.Bold, color = ErrorRed, fontSize = 17.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(report.summary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary)
                Surface(
                    color = LogDarkBg,
                    shape = RoundedCornerShape(12.dp),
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
                colors = ButtonDefaults.buttonColors(containerColor = AccentPurple),
                shape = RoundedCornerShape(10.dp)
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
