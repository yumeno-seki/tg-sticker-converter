package com.tgsticker.converter.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: StickerViewModel) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val snackHost = remember { SnackbarHostState() }

    val isBiliTab = state.selectedTab == 1
    val animatedSurfaceBg by animateColorAsState(
        targetValue = if (isBiliTab) SurfaceBgBili else SurfaceBg,
        animationSpec = tween(260),
        label = "bgColor"
    )
    val animatedAccent by animateColorAsState(
        targetValue = if (isBiliTab) BiliPink else AccentPurple,
        animationSpec = tween(260),
        label = "accentColor"
    )
    val animatedAccentContainer by animateColorAsState(
        targetValue = if (isBiliTab) BiliPinkContainer else AccentContainer,
        animationSpec = tween(260),
        label = "accentContainerColor"
    )

    val (topTitle, topSubtitle) = when (state.selectedTab) {
        0 -> "TG 贴纸转换器" to "一键转成 QQ / 微信可用的 PNG & 透明 GIF"
        1 -> "B 站视频下载" to "支持短链 / BV 号 / 多P / 仅音频 · 一键转 GIF"
        2 -> "本地转换工坊" to "离线批量转换 .webp / .webm / .tgs / .mp4"
        else -> "偏好与日志" to "管理 Bot Token、B 站画质权限与保存路径"
    }

    LaunchedEffect(state.snackMessage) {
        val msg = state.snackMessage
        if (msg != null) {
            snackHost.showSnackbar(msg)
            vm.consumeSnack()
        }
    }

    Scaffold(
        containerColor = animatedSurfaceBg,
        snackbarHost = { SnackbarHost(snackHost) },
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = animatedSurfaceBg,
                        titleContentColor = TextPrimary
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(
                                        brush = Brush.linearGradient(
                                            colors = if (isBiliTab) {
                                                listOf(BiliPink, Color(0xFFFF8FB1))
                                            } else {
                                                listOf(AccentPurple, Color(0xFF8F7FF7))
                                            }
                                        ),
                                        shape = RoundedCornerShape(12.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when (state.selectedTab) {
                                        0 -> Icons.Default.AutoAwesome
                                        1 -> Icons.Default.OndemandVideo
                                        2 -> Icons.Default.FolderOpen
                                        else -> Icons.Default.Tune
                                    },
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = topTitle,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        color = TextPrimary
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Surface(
                                        color = animatedAccentContainer,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "v1.2",
                                            color = animatedAccent,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = topSubtitle,
                                    color = TextMuted,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                )
                HorizontalDivider(color = if (isBiliTab) CardBorderBili else DividerLight)
            }
        },
        bottomBar = {
            Column {
                HorizontalDivider(color = if (isBiliTab) CardBorderBili else DividerLight)
                NavigationBar(
                    containerColor = CardBg,
                    tonalElevation = 0.dp
                ) {
                    val purpleNavColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentPurpleDark,
                        selectedTextColor = AccentPurpleDark,
                        indicatorColor = AccentContainer,
                        unselectedIconColor = TextMuted,
                        unselectedTextColor = TextMuted
                    )
                    val biliNavColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = BiliPinkDark,
                        selectedTextColor = BiliPinkDark,
                        indicatorColor = BiliPinkContainer,
                        unselectedIconColor = TextMuted,
                        unselectedTextColor = TextMuted
                    )

                    NavigationBarItem(
                        selected = state.selectedTab == 0,
                        onClick = { vm.selectTab(0) },
                        icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                        label = { Text("TG 贴纸", fontSize = 11.5.sp) },
                        colors = purpleNavColors
                    )
                    NavigationBarItem(
                        selected = state.selectedTab == 1,
                        onClick = { vm.selectTab(1) },
                        icon = { Icon(Icons.Default.OndemandVideo, contentDescription = null) },
                        label = { Text("B站下载", fontSize = 11.5.sp) },
                        colors = biliNavColors
                    )
                    NavigationBarItem(
                        selected = state.selectedTab == 2,
                        onClick = { vm.selectTab(2) },
                        icon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                        label = { Text("本地转换", fontSize = 11.5.sp) },
                        colors = purpleNavColors
                    )
                    NavigationBarItem(
                        selected = state.selectedTab == 3,
                        onClick = { vm.selectTab(3) },
                        icon = { Icon(Icons.Default.Tune, contentDescription = null) },
                        label = { Text("设置", fontSize = 11.5.sp) },
                        colors = purpleNavColors
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Crossfade(
                targetState = state.selectedTab,
                animationSpec = tween(180),
                label = "tabCrossfade"
            ) { tab ->
                when (tab) {
                    0 -> LinkDownloadTab(state, vm)
                    1 -> BilibiliTab(state, vm)
                    2 -> LocalConvertTab(state, vm)
                    else -> SettingsTab(state, vm)
                }
            }
        }
    }

    if (state.showBiliLoginDialog) {
        BiliLoginDialog(
            onCookieCaptured = { vm.onBiliCookieCaptured(it) },
            onShowMessage = { vm.showSnack(it) },
            onDismiss = { vm.closeBiliLoginDialog() }
        )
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
