package com.tgsticker.converter.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgsticker.converter.core.GallerySaver
import com.tgsticker.converter.core.LogLevel

@Composable
internal fun LocalConvertTab(state: UiState, vm: StickerViewModel) {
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.clipboardKind != null) {
            item {
                SmartClipboardBanner(
                    state = state,
                    onAccept = { vm.acceptClipboardLink() },
                    onDismiss = { vm.dismissClipboardBanner() }
                )
            }
        }

        item {
            SectionCard {
                SectionHeader(
                    icon = Icons.Default.Transform,
                    title = "本地贴纸 / 视频转 GIF",
                    subtitle = "支持 .webp / .webm / .tgs / .mp4，可多选或整夹扫描导入"
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(15.dp))
                            .clickable(enabled = !state.isWorking && !state.isScanningFolder) {
                                filePicker.launch(arrayOf("*/*"))
                            },
                        color = AccentContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.2.dp, AccentPurple.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(15.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 18.dp, horizontal = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = AccentPurple, modifier = Modifier.size(30.dp))
                            Spacer(Modifier.height(6.dp))
                            Text("选择文件", fontWeight = FontWeight.Bold, color = AccentPurpleDark, fontSize = 14.sp)
                            Text("支持多选视频/贴纸", color = TextMuted, fontSize = 11.sp)
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(15.dp))
                            .clickable(enabled = !state.isWorking && !state.isScanningFolder) {
                                folderPicker.launch(null)
                            },
                        color = AccentContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.2.dp, AccentPurple.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(15.dp)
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
                            Text("整夹递归批量导入", color = TextMuted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        if (state.localFiles.isNotEmpty()) {
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "待转换列表（${state.localFiles.size} 个）",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { vm.clearLocalFiles() },
                            enabled = !state.isWorking
                        ) {
                            Text("清空列表", fontSize = 12.5.sp)
                        }
                    }
                    state.localFiles.forEachIndexed { idx, file ->
                        if (idx > 0) HorizontalDivider(color = DividerLight)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = if (file.ext == ".mp4") BiliPinkContainer else AccentContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    file.ext.uppercase(),
                                    color = if (file.ext == ".mp4") BiliPinkDark else AccentPurpleDark,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                file.displayName,
                                fontSize = 13.sp,
                                color = TextPrimary,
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
                        shape = RoundedCornerShape(13.dp),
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

        item { Spacer(Modifier.height(14.dp)) }
    }
}
