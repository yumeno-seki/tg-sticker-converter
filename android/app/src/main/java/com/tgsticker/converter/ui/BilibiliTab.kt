package com.tgsticker.converter.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GifBox
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tgsticker.converter.core.BiliAudioFormat
import com.tgsticker.converter.core.BiliDownloadMode
import com.tgsticker.converter.core.BiliDownloadResult
import com.tgsticker.converter.core.BiliVideoInfo
import com.tgsticker.converter.core.GallerySaver
import com.tgsticker.converter.core.LogLevel
import com.tgsticker.converter.core.StickerUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BilibiliTab(state: UiState, vm: StickerViewModel) {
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

        // B 站账号快捷登录 / 状态卡片
        item {
            BiliAccountStatusBar(
                state = state,
                onLoginClick = { vm.openBiliLoginDialog() },
                onLogoutClick = { vm.logoutBiliAccount() }
            )
        }

        // B 站视频 / 纯音频链接输入卡片
        item {
            SectionCard(borderColor = CardBorderBili) {
                SectionHeader(
                    icon = Icons.Default.OndemandVideo,
                    title = "B 站视频 / 纯音频解析",
                    subtitle = "粘贴分享文案、b23.tv 短链、BV 号或 av 号，支持提取高清视频与纯音频",
                    accentColor = BiliPink,
                    accentBg = BiliPinkContainer
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.biliInput,
                    onValueChange = { vm.updateBiliInput(it) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            "粘贴 B 站分享文案 / https://b23.tv/... / BV1...",
                            fontSize = 12.5.sp
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(13.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BiliPink,
                        focusedLabelColor = BiliPink,
                        cursorColor = BiliPink
                    )
                )
                Spacer(Modifier.height(11.dp))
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
                                vm.updateBiliInput(clip)
                            }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = BiliPinkContainer,
                            contentColor = BiliPinkDark
                        ),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("粘贴", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    OutlinedButton(
                        onClick = { vm.updateBiliInput("") },
                        enabled = state.biliInput.isNotEmpty() && !state.isBiliDownloading,
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text("清空", fontSize = 13.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { vm.parseBilibiliVideo() },
                        enabled = !state.isFetchingBili && !state.isBiliDownloading,
                        colors = ButtonDefaults.buttonColors(containerColor = BiliPink),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        if (state.isFetchingBili) {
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
                            Text("解析视频", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 实时下载进度卡片
        if (state.isBiliDownloading || state.biliProgressLabel.isNotBlank()) {
            item {
                BiliProgressCard(state = state, onCancel = { vm.cancelBiliDownload() })
            }
        }

        // 已解析视频预览 + 视频/纯音频双模式选择卡片
        val video = state.biliVideo
        if (video != null) {
            item {
                BiliVideoPreviewCard(
                    video = video,
                    state = state,
                    onSaveCover = { vm.saveBilibiliCover() },
                    onSelectPage = { vm.selectBiliPage(it) },
                    onSelectMode = { vm.selectBiliDownloadMode(it) },
                    onSelectQuality = { vm.selectBiliQuality(it) },
                    onSelectAudioId = { vm.selectBiliAudioId(it) },
                    onSelectAudioFormat = { vm.selectBiliAudioFormat(it) },
                    onDownload = { vm.downloadBilibiliSelected() },
                    onOpenLogin = { vm.openBiliLoginDialog() }
                )
            }
        }

        // 已下载媒体历史记录（显示分类保存路径 + 播放 / 分享 / 一键转 GIF）
        if (state.biliResults.isNotEmpty()) {
            item {
                SectionCard(borderColor = SuccessGreen.copy(alpha = 0.25f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "本次已下载（${state.biliResults.size} 项）",
                            fontWeight = FontWeight.Bold,
                            color = SuccessGreen,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.biliResults.forEachIndexed { idx, item ->
                            if (idx > 0) HorizontalDivider(color = DividerLight)
                            BiliDownloadedItemRow(
                                item = item,
                                onPlay = { GallerySaver.openBiliMedia(context, item) },
                                onShare = { GallerySaver.shareBiliMedia(context, item) },
                                onSendToGif = { vm.sendBiliVideoToLocalConvert(item) }
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun BiliAccountStatusBar(
    state: UiState,
    onLoginClick: () -> Unit,
    onLogoutClick: () -> Unit
) {
    val acc = state.biliAccount
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (acc != null) CardBg else BiliPinkContainer.copy(alpha = 0.55f)
        ),
        border = BorderStroke(1.dp, CardBorderBili),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (acc != null && acc.face.isNotBlank()) {
                AsyncImage(
                    model = acc.face,
                    contentDescription = acc.uname,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(BiliPinkContainer)
                )
            } else {
                Surface(
                    color = BiliPink.copy(alpha = 0.14f),
                    shape = CircleShape,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = null,
                            tint = BiliPinkDark,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (state.isVerifyingBiliAccount) {
                    Text("正在同步 B 站账号信息…", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextPrimary)
                } else if (acc != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = acc.uname,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            color = if (acc.isVip) BiliPink else AccentContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = acc.vipLabel,
                                color = if (acc.isVip) Color.White else AccentPurpleDark,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = if (acc.isVip) "已解锁 1080P60 / 4K 超清画质" else "已解锁 1080P 高清画质",
                        color = SuccessGreen,
                        fontSize = 11.5.sp
                    )
                } else {
                    Text(
                        text = "游客模式（免登录最高 720P）",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = BiliPinkDark
                    )
                    Text(
                        text = "支持手机直接登录 / 扫码登录，一键解锁 1080P+ / 4K",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            if (acc != null) {
                OutlinedButton(
                    onClick = onLogoutClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("退出", fontSize = 11.5.sp)
                }
            } else {
                Button(
                    onClick = onLoginClick,
                    colors = ButtonDefaults.buttonColors(containerColor = BiliPink),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Login, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("登录 B 站", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BiliVideoPreviewCard(
    video: BiliVideoInfo,
    state: UiState,
    onSaveCover: () -> Unit,
    onSelectPage: (Long) -> Unit,
    onSelectMode: (BiliDownloadMode) -> Unit,
    onSelectQuality: (Int) -> Unit,
    onSelectAudioId: (Int) -> Unit,
    onSelectAudioFormat: (BiliAudioFormat) -> Unit,
    onDownload: () -> Unit,
    onOpenLogin: () -> Unit
) {
    val isAudioMode = state.biliDownloadMode == BiliDownloadMode.AUDIO
    val selectedVideoOpt = video.qualities.firstOrNull { it.qn == state.selectedBiliQn }
        ?: video.qualities.firstOrNull()
    val selectedAudioOpt = video.audioOptions.firstOrNull { it.id == state.selectedBiliAudioId }
        ?: video.audioOptions.firstOrNull()

    val saveDestTip = if (isAudioMode) {
        GallerySaver.formatTreeUriDisplay(state.customAudioDirUri, GallerySaver.DEFAULT_AUDIO_LABEL)
    } else {
        GallerySaver.formatTreeUriDisplay(state.customVideoDirUri, GallerySaver.DEFAULT_VIDEO_LABEL)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardBg),
        border = BorderStroke(1.dp, CardBorderBili),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column {
            // 16:9 高清封面预览 + 渐变遮罩 + 时长 / BV / 存封面
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color(0xFF23202A))
            ) {
                AsyncImage(
                    model = video.coverUrl,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.72f)
                                )
                            )
                        )
                )

                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = video.bvid,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.58f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(enabled = !state.isSavingBiliCover, onClick = onSaveCover)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.isSavingBiliCover) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                color = Color.White,
                                strokeWidth = 1.8.dp
                            )
                        } else {
                            Icon(Icons.Default.Image, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("存封面", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (video.ownerFace.isNotBlank()) {
                        AsyncImage(
                            model = video.ownerFace,
                            contentDescription = video.ownerName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.25f))
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = video.ownerName,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = StickerUtils.formatDuration(video.durationSec),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = video.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 21.sp
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Visibility, null, tint = TextMuted, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(StickerUtils.formatCount(video.viewCount), color = TextMuted, fontSize = 11.5.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ThumbUp, null, tint = TextMuted, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(StickerUtils.formatCount(video.likeCount), color = TextMuted, fontSize = 11.5.sp)
                    }
                    if (video.pages.size > 1) {
                        Surface(color = BiliPinkContainer, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "共 ${video.pages.size} P",
                                color = BiliPinkDark,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // 多 P 选择器
                if (video.pages.size > 1) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("选择分P", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextPrimary)
                        if (state.isSwitchingBiliPage) {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(modifier = Modifier.size(13.dp), color = BiliPink, strokeWidth = 2.dp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(video.pages) { p ->
                            val isSelected = p.cid == video.selectedCid
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectPage(p.cid) },
                                enabled = !state.isBiliDownloading && !state.isSwitchingBiliPage,
                                label = {
                                    Text(
                                        text = "P${p.page} · ${p.partTitle}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 12.sp
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BiliPinkContainer,
                                    selectedLabelColor = BiliPinkDark
                                )
                            )
                        }
                    }
                }

                // 模式切换条：视频 MP4 vs 纯音频
                Spacer(Modifier.height(13.dp))
                Surface(
                    color = SurfaceBgBili,
                    border = BorderStroke(1.dp, CardBorderBili),
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ModeSegmentButton(
                            selected = !isAudioMode,
                            icon = Icons.Default.Movie,
                            label = "下载视频 (MP4)",
                            accent = BiliPink,
                            onClick = { onSelectMode(BiliDownloadMode.VIDEO) },
                            modifier = Modifier.weight(1f)
                        )
                        ModeSegmentButton(
                            selected = isAudioMode,
                            icon = Icons.Default.MusicNote,
                            label = "仅下载纯音频",
                            accent = AccentPurple,
                            onClick = { onSelectMode(BiliDownloadMode.AUDIO) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(11.dp))

                if (!isAudioMode) {
                    // 视频画质区
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.HighQuality, null, tint = BiliPink, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("选择视频画质", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextPrimary)
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        video.qualities.forEach { q ->
                            val isSelected = q.qn == selectedVideoOpt?.qn
                            val chipText = buildString {
                                append(q.label)
                                if (q.codecLabel.isNotBlank()) {
                                    append(" · ")
                                    append(q.codecLabel)
                                }
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectQuality(q.qn) },
                                enabled = !state.isBiliDownloading,
                                label = { Text(chipText, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BiliPinkContainer,
                                    selectedLabelColor = BiliPinkDark
                                )
                            )
                        }
                    }

                    // 有更高画质未解锁时，一键弹出登录框！
                    if (video.lockedHighQualities.isNotEmpty() && state.biliAccount == null) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            color = SurfaceBgBili,
                            border = BorderStroke(1.dp, CardBorderBili),
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Lock, null, tint = BiliPinkDark, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "未解锁高画质：${video.lockedHighQualities.take(3).joinToString(" / ")}",
                                    fontSize = 11.5.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onOpenLogin,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text("立即登录解锁", color = BiliPinkDark, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    // 纯音频下载区：音质档位 + 导出格式（M4A / FLAC / WAV）
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.GraphicEq, null, tint = AccentPurple, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("选择音频音质", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextPrimary)
                    }
                    Spacer(Modifier.height(6.dp))
                    if (video.audioOptions.isEmpty()) {
                        Text("该视频暂未提供独立音轨", color = TextMuted, fontSize = 12.sp)
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            video.audioOptions.forEach { a ->
                                val isSelected = a.id == selectedAudioOpt?.id
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onSelectAudioId(a.id) },
                                    enabled = !state.isBiliDownloading,
                                    label = { Text(a.label, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentContainer,
                                        selectedLabelColor = AccentPurpleDark
                                    )
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Text("导出音频格式（自动写入歌名与 UP 主标签）", color = TextMuted, fontSize = 11.5.sp)
                        Spacer(Modifier.height(5.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            BiliAudioFormat.entries.forEach { fmt ->
                                val isSelected = state.selectedBiliAudioFormat == fmt
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onSelectAudioFormat(fmt) },
                                    enabled = !state.isBiliDownloading,
                                    label = { Text("${fmt.label} (${fmt.desc})", fontSize = 11.5.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentContainer,
                                        selectedLabelColor = AccentPurpleDark
                                    )
                                )
                            }
                        }
                    }
                }

                // 分类保存路径实时预览条
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Folder, null, tint = TextMuted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "保存位置：$saveDestTip",
                        color = TextMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(10.dp))
                val canDownload = if (isAudioMode) selectedAudioOpt != null else selectedVideoOpt != null
                Button(
                    onClick = onDownload,
                    enabled = !state.isBiliDownloading && !state.isSwitchingBiliPage && canDownload,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isAudioMode) AccentPurple else BiliPink
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = if (isAudioMode) Icons.Default.MusicNote else Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isAudioMode) {
                            "下载纯音频（${selectedAudioOpt?.label.orEmpty()} · ${state.selectedBiliAudioFormat.label}）"
                        } else {
                            "开始下载视频（${selectedVideoOpt?.label.orEmpty()}）"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeSegmentButton(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) accent else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = if (selected) Color.White else TextSecondary,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BiliProgressCard(state: UiState, onCancel: () -> Unit) {
    val bg = when (state.biliStatusLevel) {
        LogLevel.ERROR -> ErrorBg
        LogLevel.OK -> SuccessBg
        LogLevel.WARN -> WarnBg
        LogLevel.INFO -> CardBg
    }
    val fg = when (state.biliStatusLevel) {
        LogLevel.ERROR -> ErrorRed
        LogLevel.OK -> SuccessGreen
        LogLevel.WARN -> WarnAmber
        LogLevel.INFO -> TextPrimary
    }
    val border = when (state.biliStatusLevel) {
        LogLevel.ERROR -> ErrorRed.copy(alpha = 0.25f)
        LogLevel.OK -> SuccessGreen.copy(alpha = 0.25f)
        LogLevel.WARN -> WarnAmber.copy(alpha = 0.25f)
        LogLevel.INFO -> CardBorderBili
    }
    val barColor = if (state.biliDownloadMode == BiliDownloadMode.AUDIO) AccentPurple else BiliPink
    val barTrack = if (state.biliDownloadMode == BiliDownloadMode.AUDIO) AccentContainer else BiliPinkContainer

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
                    text = state.biliProgressLabel,
                    color = fg,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                if (state.isBiliDownloading) {
                    TextButton(
                        onClick = onCancel,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("取消", color = ErrorRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (state.isBiliDownloading) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { state.biliProgressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = barColor,
                    trackColor = barTrack
                )
            }
        }
    }
}

@Composable
private fun BiliDownloadedItemRow(
    item: BiliDownloadResult,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onSendToGif: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(86.dp)
                    .aspectRatio(16f / 10f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (item.isVideo) BiliPinkContainer else AccentContainer),
                contentAlignment = Alignment.Center
            ) {
                if (item.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = item.coverUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (!item.isVideo) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.50f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.MusicNote, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = if (item.isVideo) BiliPinkContainer else AccentContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = item.qualityLabel,
                            color = if (item.isVideo) BiliPinkDark else AccentPurpleDark,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(color = SurfaceBg, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = StickerUtils.formatSize(item.sizeBytes),
                            color = TextMuted,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (item.savePathDisplay.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "📁 ${item.savePathDisplay}",
                        color = TextMuted,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onPlay,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (item.isVideo) BiliPinkContainer else AccentContainer,
                    contentColor = if (item.isVideo) BiliPinkDark else AccentPurpleDark
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(16.dp))
                Spacer(Modifier.width(3.dp))
                Text(if (item.isVideo) "播放" else "试听", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = onShare,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Share, null, Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("分享", fontSize = 12.sp)
            }
            if (item.isVideo) {
                FilledTonalButton(
                    onClick = onSendToGif,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = AccentContainer,
                        contentColor = AccentPurpleDark
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.GifBox, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("转 GIF", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
