package com.tgsticker.converter.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.CookieManager
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.arthenica.ffmpegkit.FFmpegKit
import com.tgsticker.converter.core.AppPrefs
import com.tgsticker.converter.core.BiliAccountInfo
import com.tgsticker.converter.core.BiliAudioFormat
import com.tgsticker.converter.core.BiliDownloadMode
import com.tgsticker.converter.core.BiliDownloadResult
import com.tgsticker.converter.core.BiliStreamMode
import com.tgsticker.converter.core.BiliVideoInfo
import com.tgsticker.converter.core.BilibiliApi
import com.tgsticker.converter.core.ClipboardKind
import com.tgsticker.converter.core.ConvertedResult
import com.tgsticker.converter.core.ErrorReport
import com.tgsticker.converter.core.GallerySaver
import com.tgsticker.converter.core.LocalInputFile
import com.tgsticker.converter.core.LogEntry
import com.tgsticker.converter.core.LogLevel
import com.tgsticker.converter.core.StickerConverter
import com.tgsticker.converter.core.StickerPack
import com.tgsticker.converter.core.StickerUtils
import com.tgsticker.converter.core.TelegramApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class UiState(
    // 0 = TG 贴纸, 1 = B站下载, 2 = 本地转换, 3 = 设置
    val selectedTab: Int = 0,
    val linkInput: String = "",
    val token: String = "",
    val rememberToken: Boolean = true,
    val proxy: String = "",
    val sizeOption: String = "300",
    val fpsOption: String = "15",
    val whiteBg: Boolean = false,
    val maxGifSizeKb: Int = 0,
    val keepRaw: Boolean = false,
    val customImageDirUri: String = "",
    val customRawDirUri: String = "",

    // B 站账号、分类路径与下载状态
    val biliInput: String = "",
    val biliSessdata: String = "",
    val biliAccount: BiliAccountInfo? = null,
    val isVerifyingBiliAccount: Boolean = false,
    val showBiliLoginDialog: Boolean = false,
    val customVideoDirUri: String = "",
    val customAudioDirUri: String = "",

    val biliDownloadMode: BiliDownloadMode = BiliDownloadMode.VIDEO,
    val isFetchingBili: Boolean = false,
    val isSwitchingBiliPage: Boolean = false,
    val isSavingBiliCover: Boolean = false,
    val biliVideo: BiliVideoInfo? = null,
    val selectedBiliQn: Int? = null,
    val selectedBiliAudioId: Int? = null,
    val selectedBiliAudioFormat: BiliAudioFormat = BiliAudioFormat.M4A,
    val isBiliDownloading: Boolean = false,
    val biliProgressFraction: Float = 0f,
    val biliProgressLabel: String = "",
    val biliStatusLevel: LogLevel = LogLevel.INFO,
    val biliLastSavePath: String? = null,
    val biliResults: List<BiliDownloadResult> = emptyList(),

    // 智能剪贴板检测（同时支持 TG 贴纸链接 & B 站视频链接）
    val clipboardLink: String? = null,
    val clipboardKind: ClipboardKind? = null,
    val clipboardLabel: String? = null,

    val isFetchingPack: Boolean = false,
    val loadedPack: StickerPack? = null,
    val selectedIndices: Set<Int> = emptySet(),

    val isScanningFolder: Boolean = false,
    val localFiles: List<LocalInputFile> = emptyList(),

    val isWorking: Boolean = false,
    val progressCurrent: Int = 0,
    val progressTotal: Int = 0,
    val statusText: String = "就绪",
    val statusLevel: LogLevel = LogLevel.INFO,
    val lastAlbumPath: String? = null,
    val lastRawPath: String? = null,

    val linkResults: List<ConvertedResult> = emptyList(),
    val localResults: List<ConvertedResult> = emptyList(),

    val logs: List<LogEntry> = emptyList(),
    val activeError: ErrorReport? = null,
    val snackMessage: String? = null
)

class StickerViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val prefs = AppPrefs(appContext)
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val folderFmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())

    private val _state = MutableStateFlow(
        UiState(
            token = prefs.token,
            rememberToken = prefs.rememberToken,
            proxy = prefs.proxy,
            sizeOption = prefs.sizeOption,
            fpsOption = prefs.fpsOption,
            whiteBg = prefs.whiteBg,
            maxGifSizeKb = prefs.maxGifSizeKb,
            keepRaw = prefs.keepRaw,
            customImageDirUri = prefs.customImageDirUri,
            customRawDirUri = prefs.customRawDirUri,
            biliSessdata = prefs.biliSessdata,
            biliAccount = prefs.loadCachedBiliAccount(),
            customVideoDirUri = prefs.customVideoDirUri,
            customAudioDirUri = prefs.customAudioDirUri
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var activeJob: Job? = null
    private var thumbJob: Job? = null
    private var biliJob: Job? = null
    private var biliCancelFlag = AtomicBoolean(false)
    private var dismissedClipboardLink: String? = null

    init {
        addLog("✨ TG 贴纸转换器 v1.2 已就绪：TG 贴纸转 GIF/PNG · 微信体积自动压制 · B 站视频/纯音频下载")
        if (prefs.biliSessdata.isNotBlank()) {
            refreshBiliAccount(silent = true)
        }
    }

    private fun addLog(msg: String, level: LogLevel = LogLevel.INFO) {
        val safeMsg = StickerUtils.redactSecrets(msg)
        val entry = LogEntry(timeFmt.format(Date()), safeMsg, level)
        _state.update { s ->
            val next = (s.logs + entry).takeLast(300)
            s.copy(logs = next)
        }
    }

    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
    }

    fun dismissError() {
        _state.update { it.copy(activeError = null) }
    }

    fun consumeSnack() {
        _state.update { it.copy(snackMessage = null) }
    }

    fun showSnack(msg: String) {
        _state.update { it.copy(snackMessage = msg) }
    }

    fun selectTab(tab: Int) {
        _state.update { it.copy(selectedTab = tab.coerceIn(0, 3)) }
    }

    fun updateLinkInput(v: String) {
        _state.update { it.copy(linkInput = v) }
    }

    fun updateBiliInput(v: String) {
        _state.update { it.copy(biliInput = v) }
    }

    fun updateToken(v: String) {
        _state.update { it.copy(token = v) }
        if (_state.value.rememberToken) {
            prefs.token = v.trim()
        }
    }

    fun updateRememberToken(v: Boolean) {
        _state.update { it.copy(rememberToken = v) }
        prefs.rememberToken = v
        prefs.token = if (v) _state.value.token.trim() else ""
    }

    fun updateProxy(v: String) {
        _state.update { it.copy(proxy = v) }
        prefs.proxy = v.trim()
    }

    fun updateBiliSessdata(v: String) {
        val trimmed = v.trim()
        _state.update { it.copy(biliSessdata = trimmed) }
        prefs.biliSessdata = trimmed
        if (trimmed.isEmpty()) {
            prefs.saveBiliAccount(null)
            _state.update { it.copy(biliAccount = null) }
        }
    }

    fun updateSizeOption(v: String) {
        _state.update { it.copy(sizeOption = v) }
        prefs.sizeOption = v
    }

    fun updateFpsOption(v: String) {
        _state.update { it.copy(fpsOption = v) }
        prefs.fpsOption = v
    }

    fun updateWhiteBg(v: Boolean) {
        _state.update { it.copy(whiteBg = v) }
        prefs.whiteBg = v
    }

    fun updateMaxGifSizeKb(kb: Int) {
        _state.update { it.copy(maxGifSizeKb = kb) }
        prefs.maxGifSizeKb = kb
    }

    fun updateKeepRaw(v: Boolean) {
        _state.update { it.copy(keepRaw = v) }
        prefs.keepRaw = v
    }

    // ------------------------------------------------------------ B 站便捷登录与账号管理
    fun openBiliLoginDialog() {
        _state.update { it.copy(showBiliLoginDialog = true) }
    }

    fun closeBiliLoginDialog() {
        _state.update { it.copy(showBiliLoginDialog = false) }
    }

    /** 内置 WebView 登录 / 扫码登录成功后自动保存并校验账号，同时自动刷新当前视频画质 */
    fun onBiliCookieCaptured(rawCookie: String) {
        val normalized = BilibiliApi.normalizeAuthCookie(rawCookie)
        if (normalized.isBlank()) return
        prefs.biliSessdata = normalized
        _state.update {
            it.copy(
                biliSessdata = normalized,
                showBiliLoginDialog = false,
                isVerifyingBiliAccount = true
            )
        }
        viewModelScope.launch {
            try {
                val acc = withContext(Dispatchers.IO) { BilibiliApi.fetchAccountInfo(normalized) }
                if (acc != null) {
                    prefs.saveBiliAccount(acc)
                    val tip = if (acc.isVip) "已解锁 1080P60 / 4K" else "已解锁 1080P 高清"
                    addLog("🎉 已登录 B 站账号：${acc.uname}（${acc.vipLabel}，$tip）", LogLevel.OK)
                    _state.update {
                        it.copy(
                            biliAccount = acc,
                            isVerifyingBiliAccount = false,
                            snackMessage = "🎉 已登录：${acc.uname}（$tip）"
                        )
                    }
                    refreshCurrentBiliVideoStreamsIfLoaded()
                } else {
                    _state.update {
                        it.copy(
                            isVerifyingBiliAccount = false,
                            snackMessage = "已保存凭证，但未能读取到登录态，请重试"
                        )
                    }
                }
            } catch (e: Exception) {
                val msg = StickerUtils.redactSecrets(e.message ?: e.toString())
                addLog("⚠ 校验 B 站登录态失败：$msg", LogLevel.WARN)
                _state.update {
                    it.copy(isVerifyingBiliAccount = false, snackMessage = "校验登录态失败：$msg")
                }
            }
        }
    }

    fun refreshBiliAccount(silent: Boolean = false) {
        val cookie = _state.value.biliSessdata.trim()
        if (cookie.isEmpty()) {
            if (!silent) showSnack("当前未登录 B 站账号")
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isVerifyingBiliAccount = true) }
            try {
                val acc = withContext(Dispatchers.IO) { BilibiliApi.fetchAccountInfo(cookie) }
                if (acc != null) {
                    prefs.saveBiliAccount(acc)
                    _state.update {
                        it.copy(
                            biliAccount = acc,
                            isVerifyingBiliAccount = false,
                            snackMessage = if (silent) it.snackMessage else "✔ 账号有效：${acc.uname}（${acc.vipLabel}）"
                        )
                    }
                    if (!silent) refreshCurrentBiliVideoStreamsIfLoaded()
                } else {
                    prefs.saveBiliAccount(null)
                    _state.update {
                        it.copy(
                            biliAccount = null,
                            isVerifyingBiliAccount = false,
                            snackMessage = if (silent) it.snackMessage else "登录凭证已过期，请重新登录"
                        )
                    }
                }
            } catch (e: Exception) {
                _state.update { it.copy(isVerifyingBiliAccount = false) }
                if (!silent) showSnack("校验失败：${StickerUtils.redactSecrets(e.message ?: e.toString())}")
            }
        }
    }

    fun logoutBiliAccount() {
        prefs.biliSessdata = ""
        prefs.saveBiliAccount(null)
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        addLog("👋 已退出 B 站账号，已切回免登录 720P 模式", LogLevel.INFO)
        _state.update {
            it.copy(
                biliSessdata = "",
                biliAccount = null,
                snackMessage = "已退出 B 站账号"
            )
        }
        refreshCurrentBiliVideoStreamsIfLoaded()
    }

    private fun refreshCurrentBiliVideoStreamsIfLoaded() {
        val cur = _state.value.biliVideo ?: return
        if (_state.value.isBiliDownloading) return
        val cookie = _state.value.biliSessdata.trim()
        viewModelScope.launch {
            _state.update { it.copy(isSwitchingBiliPage = true) }
            try {
                val bundle = withContext(Dispatchers.IO) {
                    BilibiliApi.fetchStreamsForCid(cur.bvid, cur.selectedCid, cookie)
                }
                val updated = cur.copy(
                    qualities = bundle.qualities,
                    audioOptions = bundle.audioOptions,
                    lockedHighQualities = bundle.lockedHighQualities
                )
                _state.update {
                    it.copy(
                        isSwitchingBiliPage = false,
                        biliVideo = updated,
                        selectedBiliQn = bundle.qualities.firstOrNull()?.qn,
                        selectedBiliAudioId = bundle.audioOptions.firstOrNull()?.id
                    )
                }
            } catch (_: Exception) {
                _state.update { it.copy(isSwitchingBiliPage = false) }
            }
        }
    }

    // ------------------------------------------------------------ 分类自定义保存路径
    fun setCustomImageDir(treeUri: Uri?) {
        if (treeUri == null) {
            prefs.customImageDirUri = ""
            _state.update { it.copy(customImageDirUri = "", snackMessage = "TG 图片路径已恢复默认（系统相册）") }
            return
        }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { appContext.contentResolver.takePersistableUriPermission(treeUri, flags) }
        val s = treeUri.toString()
        prefs.customImageDirUri = s
        val label = GallerySaver.formatTreeUriDisplay(s, GallerySaver.DEFAULT_IMAGE_LABEL)
        addLog("📁 已设置 TG 图片保存路径：$label", LogLevel.OK)
        _state.update { it.copy(customImageDirUri = s, snackMessage = "TG 图片保存路径已更新") }
    }

    fun setCustomRawDir(treeUri: Uri?) {
        if (treeUri == null) {
            prefs.customRawDirUri = ""
            _state.update { it.copy(customRawDirUri = "", snackMessage = "TG 原始文件路径已恢复默认") }
            return
        }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { appContext.contentResolver.takePersistableUriPermission(treeUri, flags) }
        val s = treeUri.toString()
        prefs.customRawDirUri = s
        val label = GallerySaver.formatTreeUriDisplay(s, GallerySaver.DEFAULT_RAW_LABEL)
        addLog("📁 已设置 TG 原始文件保存路径：$label", LogLevel.OK)
        _state.update { it.copy(customRawDirUri = s, snackMessage = "TG 原始文件保存路径已更新") }
    }

    fun setCustomVideoDir(treeUri: Uri?) {
        if (treeUri == null) {
            prefs.customVideoDirUri = ""
            _state.update { it.copy(customVideoDirUri = "", snackMessage = "B 站视频路径已恢复默认（Movies/B站下载/视频）") }
            return
        }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { appContext.contentResolver.takePersistableUriPermission(treeUri, flags) }
        val s = treeUri.toString()
        prefs.customVideoDirUri = s
        val label = GallerySaver.formatTreeUriDisplay(s, GallerySaver.DEFAULT_VIDEO_LABEL)
        addLog("🎬 已设置 B 站视频保存路径：$label", LogLevel.OK)
        _state.update { it.copy(customVideoDirUri = s, snackMessage = "B 站视频保存路径已更新") }
    }

    fun setCustomAudioDir(treeUri: Uri?) {
        if (treeUri == null) {
            prefs.customAudioDirUri = ""
            _state.update { it.copy(customAudioDirUri = "", snackMessage = "B 站音频路径已恢复默认（Music/B站下载/音频）") }
            return
        }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { appContext.contentResolver.takePersistableUriPermission(treeUri, flags) }
        val s = treeUri.toString()
        prefs.customAudioDirUri = s
        val label = GallerySaver.formatTreeUriDisplay(s, GallerySaver.DEFAULT_AUDIO_LABEL)
        addLog("🎵 已设置 B 站纯音频保存路径：$label", LogLevel.OK)
        _state.update { it.copy(customAudioDirUri = s, snackMessage = "B 站音频保存路径已更新") }
    }

    // ------------------------------------------------------------ 剪贴板自动检测（TG + B站）
    fun onClipboardDetected(clipText: String) {
        val text = clipText.trim()
        if (text.isEmpty() || text == dismissedClipboardLink) return

        val looksLikeTgLink = text.contains("addstickers/", ignoreCase = true) ||
            text.contains("addemoji/", ignoreCase = true) ||
            text.contains("addstickers?set=", ignoreCase = true)
        if (looksLikeTgLink) {
            val pack = StickerUtils.parsePackName(text) ?: return
            if (text == _state.value.linkInput.trim()) return
            if (_state.value.loadedPack?.name.equals(pack, ignoreCase = true)) return
            _state.update {
                it.copy(
                    clipboardLink = text,
                    clipboardKind = ClipboardKind.TELEGRAM_PACK,
                    clipboardLabel = pack
                )
            }
            return
        }

        if (BilibiliApi.looksLikeBilibiliInput(text)) {
            val label = BilibiliApi.extractPreviewLabel(text) ?: "B站视频"
            if (text == _state.value.biliInput.trim()) return
            if (label.startsWith("BV") && _state.value.biliVideo?.bvid.equals(label, ignoreCase = true)) return
            _state.update {
                it.copy(
                    clipboardLink = text,
                    clipboardKind = ClipboardKind.BILIBILI_VIDEO,
                    clipboardLabel = label
                )
            }
        }
    }

    fun acceptClipboardLink() {
        val link = _state.value.clipboardLink ?: return
        val kind = _state.value.clipboardKind ?: return
        dismissedClipboardLink = link
        when (kind) {
            ClipboardKind.TELEGRAM_PACK -> {
                _state.update {
                    it.copy(
                        selectedTab = 0,
                        linkInput = link,
                        clipboardLink = null,
                        clipboardKind = null,
                        clipboardLabel = null
                    )
                }
                parseAndPreviewPack()
            }
            ClipboardKind.BILIBILI_VIDEO -> {
                _state.update {
                    it.copy(
                        selectedTab = 1,
                        biliInput = link,
                        clipboardLink = null,
                        clipboardKind = null,
                        clipboardLabel = null
                    )
                }
                parseBilibiliVideo()
            }
        }
    }

    fun dismissClipboardBanner() {
        dismissedClipboardLink = _state.value.clipboardLink
        _state.update { it.copy(clipboardLink = null, clipboardKind = null, clipboardLabel = null) }
    }

    // ------------------------------------------------------------ 外部 Intent（分享唤起）
    fun handleSharedText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        val looksLikeTgLink = trimmed.contains("addstickers/", ignoreCase = true) ||
            trimmed.contains("addemoji/", ignoreCase = true) ||
            trimmed.contains("addstickers?set=", ignoreCase = true)
        if (looksLikeTgLink) {
            val pack = StickerUtils.parsePackName(trimmed)
            _state.update {
                it.copy(
                    selectedTab = 0,
                    linkInput = trimmed,
                    clipboardLink = null,
                    clipboardKind = null,
                    clipboardLabel = null,
                    snackMessage = if (pack != null) "已接收贴纸包链接：$pack" else "已填入分享内容"
                )
            }
            if (pack != null && _state.value.token.trim().contains(":")) {
                parseAndPreviewPack()
            }
            return
        }

        if (BilibiliApi.looksLikeBilibiliInput(trimmed)) {
            val label = BilibiliApi.extractPreviewLabel(trimmed) ?: "B站视频"
            _state.update {
                it.copy(
                    selectedTab = 1,
                    biliInput = trimmed,
                    clipboardLink = null,
                    clipboardKind = null,
                    clipboardLabel = null,
                    snackMessage = "已接收 B 站视频：$label"
                )
            }
            parseBilibiliVideo()
            return
        }

        val pack = StickerUtils.parsePackName(trimmed)
        _state.update {
            it.copy(
                selectedTab = 0,
                linkInput = trimmed,
                clipboardLink = null,
                clipboardKind = null,
                clipboardLabel = null,
                snackMessage = if (pack != null) "已接收贴纸包：$pack" else "已填入分享内容"
            )
        }
        if (pack != null && _state.value.token.trim().contains(":")) {
            parseAndPreviewPack()
        }
    }

    fun handleSharedFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _state.update { it.copy(selectedTab = 2) }
        addLocalUris(uris)
    }

    // ------------------------------------------------------------ B 站视频与纯音频解析/下载
    fun selectBiliDownloadMode(mode: BiliDownloadMode) {
        if (_state.value.isBiliDownloading) return
        _state.update { it.copy(biliDownloadMode = mode) }
    }

    fun selectBiliQuality(qn: Int) {
        if (_state.value.isBiliDownloading) return
        _state.update { it.copy(selectedBiliQn = qn) }
    }

    fun selectBiliAudioId(id: Int) {
        if (_state.value.isBiliDownloading) return
        _state.update { it.copy(selectedBiliAudioId = id) }
    }

    fun selectBiliAudioFormat(format: BiliAudioFormat) {
        if (_state.value.isBiliDownloading) return
        _state.update { it.copy(selectedBiliAudioFormat = format) }
    }

    fun parseBilibiliVideo() {
        if (_state.value.isFetchingBili || _state.value.isBiliDownloading) return
        val raw = _state.value.biliInput.trim()
        if (raw.isEmpty()) {
            showSnack("请先粘贴 B 站视频链接、分享文案或 BV 号")
            return
        }
        val cookie = _state.value.biliSessdata.trim()
        biliJob?.cancel()
        biliJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isFetchingBili = true,
                    biliProgressFraction = 0f,
                    biliProgressLabel = "正在解析 B 站视频与音轨…",
                    biliStatusLevel = LogLevel.INFO
                )
            }
            addLog("📺 正在解析 B 站视频：${BilibiliApi.extractPreviewLabel(raw) ?: raw.take(40)}")
            try {
                val info = withContext(Dispatchers.IO) {
                    BilibiliApi.fetchVideoInfo(raw, cookie)
                }
                val bestQn = info.qualities.firstOrNull()?.qn
                val bestAudioId = info.audioOptions.firstOrNull()?.id
                val modeTip = _state.value.biliAccount?.let { "已登录：${it.uname}" }
                    ?: if (cookie.isNotEmpty()) "已启用登录态" else "免登录模式"
                addLog(
                    "✔ 解析成功「${info.title}」UP主：${info.ownerName}（${info.qualities.size} 档视频 + ${info.audioOptions.size} 档纯音频，$modeTip）",
                    LogLevel.OK
                )
                _state.update {
                    it.copy(
                        isFetchingBili = false,
                        biliVideo = info,
                        selectedBiliQn = bestQn,
                        selectedBiliAudioId = bestAudioId,
                        biliProgressLabel = "解析完成：${info.qualities.size} 档视频画质 / ${info.audioOptions.size} 档纯音频",
                        biliStatusLevel = LogLevel.OK
                    )
                }
            } catch (e: CancellationException) {
                _state.update {
                    it.copy(isFetchingBili = false, biliProgressLabel = "已取消解析", biliStatusLevel = LogLevel.WARN)
                }
            } catch (e: Exception) {
                val msg = StickerUtils.redactSecrets(e.message ?: e.toString())
                addLog("❌ B 站解析失败：$msg", LogLevel.ERROR)
                _state.update {
                    it.copy(
                        isFetchingBili = false,
                        biliProgressLabel = "解析失败",
                        biliStatusLevel = LogLevel.ERROR,
                        activeError = ErrorReport(
                            title = "B 站视频解析失败",
                            summary = "无法获取视频信息或音视频流",
                            details = "输入内容：\n${raw.take(200)}\n\n具体报错：\n$msg\n\n" +
                                "提示：\n" +
                                "• 支持 B 站 App 分享文案、b23.tv 短链、网页链接、BV 号或 av 号\n" +
                                "• 暂仅支持普通投稿视频，不支持番剧/电影/课程及直播"
                        )
                    )
                }
            }
        }
    }

    fun selectBiliPage(cid: Long) {
        val current = _state.value.biliVideo ?: return
        if (current.selectedCid == cid || _state.value.isSwitchingBiliPage || _state.value.isBiliDownloading) return
        val cookie = _state.value.biliSessdata.trim()
        biliJob?.cancel()
        biliJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isSwitchingBiliPage = true,
                    biliProgressLabel = "正在切换分P并获取清晰度与音轨…",
                    biliStatusLevel = LogLevel.INFO
                )
            }
            try {
                val bundle = withContext(Dispatchers.IO) {
                    BilibiliApi.fetchStreamsForCid(current.bvid, cid, cookie)
                }
                val page = current.pages.firstOrNull { it.cid == cid }
                val updated = current.copy(
                    selectedCid = cid,
                    durationSec = page?.durationSec ?: current.durationSec,
                    qualities = bundle.qualities,
                    audioOptions = bundle.audioOptions,
                    lockedHighQualities = bundle.lockedHighQualities
                )
                val keepQn = _state.value.selectedBiliQn?.takeIf { qn -> bundle.qualities.any { it.qn == qn } }
                    ?: bundle.qualities.firstOrNull()?.qn
                val keepAudio = _state.value.selectedBiliAudioId?.takeIf { id -> bundle.audioOptions.any { it.id == id } }
                    ?: bundle.audioOptions.firstOrNull()?.id
                addLog("📑 已切换至 P${page?.page ?: 1}：${page?.partTitle.orEmpty()}", LogLevel.INFO)
                _state.update {
                    it.copy(
                        isSwitchingBiliPage = false,
                        biliVideo = updated,
                        selectedBiliQn = keepQn,
                        selectedBiliAudioId = keepAudio,
                        biliProgressLabel = "已切换至 P${page?.page ?: 1}，可开始下载",
                        biliStatusLevel = LogLevel.OK
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(isSwitchingBiliPage = false) }
            } catch (e: Exception) {
                val msg = StickerUtils.redactSecrets(e.message ?: e.toString())
                addLog("❌ 切换分P失败：$msg", LogLevel.ERROR)
                _state.update {
                    it.copy(
                        isSwitchingBiliPage = false,
                        biliProgressLabel = "切换分P失败",
                        biliStatusLevel = LogLevel.ERROR,
                        activeError = ErrorReport("切换分P失败", "无法获取该分P的清晰度列表", msg)
                    )
                }
            }
        }
    }

    fun downloadBilibiliSelected() {
        if (_state.value.isBiliDownloading || _state.value.isFetchingBili || _state.value.isSwitchingBiliPage) return
        val video = _state.value.biliVideo ?: run {
            showSnack("请先解析一个 B 站视频")
            return
        }
        val mode = _state.value.biliDownloadMode
        val cookie = _state.value.biliSessdata.trim()
        val customVideoDir = _state.value.customVideoDirUri
        val customAudioDir = _state.value.customAudioDirUri
        val activePage = video.pages.firstOrNull { it.cid == video.selectedCid }
        val pageSuffix = if (video.pages.size > 1 && activePage != null) "_P${activePage.page}" else ""
        val displayTitle = if (video.pages.size > 1 && activePage != null) {
            "${video.title} [P${activePage.page} ${activePage.partTitle}]"
        } else {
            video.title
        }

        // 校验对应模式下的流选项
        val chosenVideo = if (mode == BiliDownloadMode.VIDEO) {
            video.qualities.firstOrNull { it.qn == _state.value.selectedBiliQn }
                ?: video.qualities.firstOrNull()
                ?: run {
                    showSnack("没有可用的视频画质流")
                    return
                }
        } else null

        val chosenAudio = if (mode == BiliDownloadMode.AUDIO) {
            video.audioOptions.firstOrNull { it.id == _state.value.selectedBiliAudioId }
                ?: video.audioOptions.firstOrNull()
                ?: run {
                    showSnack("该视频暂未提供独立音频轨")
                    return
                }
        } else null

        val audioFormat = _state.value.selectedBiliAudioFormat
        val taskLabel = if (mode == BiliDownloadMode.AUDIO) {
            "${chosenAudio!!.label} · ${audioFormat.label}"
        } else {
            chosenVideo!!.label
        }

        biliCancelFlag.set(false)
        biliJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isBiliDownloading = true,
                    biliProgressFraction = 0f,
                    biliProgressLabel = "准备下载「$taskLabel」…",
                    biliStatusLevel = LogLevel.INFO
                )
            }
            val workDir = File(appContext.cacheDir, "bili_${System.currentTimeMillis()}").apply { mkdirs() }
            addLog("▶ 开始下载 B 站${if (mode == BiliDownloadMode.AUDIO) "纯音频" else "视频"}「$displayTitle」（$taskLabel）")

            try {
                val savedResult = withContext(Dispatchers.IO) {
                    val isCancelled = { biliCancelFlag.get() || !isActive }
                    val finalFile: File = if (mode == BiliDownloadMode.AUDIO) {
                        val aOpt = chosenAudio!!
                        val rawAudio = File(workDir, "audio_raw.m4s")
                        BilibiliApi.downloadStream(
                            primaryUrl = aOpt.audioUrl,
                            backupUrls = aOpt.backups,
                            dst = rawAudio,
                            cookie = cookie,
                            onProgress = { done, total ->
                                val frac = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) * 0.85f else 0.35f
                                val text = formatTransferProgress("下载音频", done, total)
                                _state.update { it.copy(biliProgressFraction = frac, biliProgressLabel = text) }
                            },
                            isCancelled = isCancelled
                        )
                        if (isCancelled()) throw CancellationException()
                        _state.update {
                            it.copy(
                                biliProgressFraction = 0.90f,
                                biliProgressLabel = "正在封装/导出 ${audioFormat.label}…"
                            )
                        }
                        val baseName = StickerUtils.safeName("${video.title}${pageSuffix}_${video.ownerName}")
                        val outAudio = File(workDir, "$baseName${audioFormat.ext}")
                        BilibiliApi.exportAudioFile(
                            audioFile = rawAudio,
                            outFile = outAudio,
                            format = audioFormat,
                            title = displayTitle,
                            artist = video.ownerName,
                            sourceIsFlac = aOpt.isFlac
                        )
                        outAudio
                    } else {
                        val vOpt = chosenVideo!!
                        val qnTag = vOpt.label.substringBefore(" ").substringBefore("（")
                        val baseName = StickerUtils.safeName("${video.title}${pageSuffix}_$qnTag")
                        when (vOpt.mode) {
                            BiliStreamMode.MP4_DIRECT -> {
                                val url = vOpt.videoUrl ?: throw IllegalStateException("直链地址为空")
                                val outMp4 = File(workDir, "$baseName.mp4")
                                BilibiliApi.downloadStream(
                                    primaryUrl = url,
                                    backupUrls = vOpt.videoBackups,
                                    dst = outMp4,
                                    cookie = cookie,
                                    onProgress = { done, total ->
                                        val frac = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) * 0.96f else 0.35f
                                        val text = formatTransferProgress("下载视频", done, total)
                                        _state.update { it.copy(biliProgressFraction = frac, biliProgressLabel = text) }
                                    },
                                    isCancelled = isCancelled
                                )
                                outMp4
                            }
                            else -> {
                                val vUrl = vOpt.videoUrl ?: throw IllegalStateException("视频流地址为空")
                                val videoPart = File(workDir, "video.m4s")
                                BilibiliApi.downloadStream(
                                    primaryUrl = vUrl,
                                    backupUrls = vOpt.videoBackups,
                                    dst = videoPart,
                                    cookie = cookie,
                                    onProgress = { done, total ->
                                        val frac = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) * 0.74f else 0.25f
                                        val text = formatTransferProgress("下载视频轨", done, total)
                                        _state.update { it.copy(biliProgressFraction = frac, biliProgressLabel = text) }
                                    },
                                    isCancelled = isCancelled
                                )
                                val outMp4 = File(workDir, "$baseName.mp4")
                                val aUrl = vOpt.audioUrl
                                if (!aUrl.isNullOrBlank()) {
                                    val audioPart = File(workDir, "audio.m4s")
                                    BilibiliApi.downloadStream(
                                        primaryUrl = aUrl,
                                        backupUrls = vOpt.audioBackups,
                                        dst = audioPart,
                                        cookie = cookie,
                                        onProgress = { done, total ->
                                            val frac = 0.74f + (if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) * 0.18f else 0.08f)
                                            val text = formatTransferProgress("下载音频轨", done, total)
                                            _state.update { it.copy(biliProgressFraction = frac, biliProgressLabel = text) }
                                        },
                                        isCancelled = isCancelled
                                    )
                                    if (isCancelled()) throw CancellationException()
                                    _state.update {
                                        it.copy(
                                            biliProgressFraction = 0.94f,
                                            biliProgressLabel = "正在无损封装音视频为 MP4…"
                                        )
                                    }
                                    BilibiliApi.muxDashToMp4(videoPart, audioPart, outMp4)
                                } else {
                                    videoPart.copyTo(outMp4, overwrite = true)
                                }
                                outMp4
                            }
                        }
                    }

                    if (isCancelled()) throw CancellationException()
                    _state.update { it.copy(biliProgressFraction = 0.98f, biliProgressLabel = "正在分类保存到本地目录…") }
                    GallerySaver.saveBiliMedia(
                        context = appContext,
                        sourceFile = finalFile,
                        title = displayTitle,
                        artist = video.ownerName,
                        qualityLabel = taskLabel,
                        coverUrl = video.coverUrl,
                        customVideoDirUriStr = customVideoDir,
                        customAudioDirUriStr = customAudioDir
                    )
                }

                addLog(
                    "🎉 B 站下载完成：${savedResult.displayName} (${StickerUtils.formatSize(savedResult.sizeBytes)}) → ${savedResult.savePathDisplay}",
                    LogLevel.OK
                )
                _state.update { s ->
                    s.copy(
                        isBiliDownloading = false,
                        biliProgressFraction = 1f,
                        biliProgressLabel = "已保存：${savedResult.displayName}（${StickerUtils.formatSize(savedResult.sizeBytes)}）",
                        biliStatusLevel = LogLevel.OK,
                        biliLastSavePath = savedResult.savePathDisplay,
                        biliResults = listOf(savedResult) + s.biliResults,
                        snackMessage = "🎉 已保存到 ${savedResult.savePathDisplay}"
                    )
                }
            } catch (_: CancellationException) {
                addLog("⏹ 已取消 B 站下载任务", LogLevel.WARN)
                _state.update {
                    it.copy(
                        isBiliDownloading = false,
                        biliProgressLabel = "已取消下载",
                        biliStatusLevel = LogLevel.WARN
                    )
                }
            } catch (e: Exception) {
                if (biliCancelFlag.get()) {
                    addLog("⏹ 已取消 B 站下载任务", LogLevel.WARN)
                    _state.update {
                        it.copy(
                            isBiliDownloading = false,
                            biliProgressLabel = "已取消下载",
                            biliStatusLevel = LogLevel.WARN
                        )
                    }
                } else {
                    val msg = StickerUtils.redactSecrets(e.message ?: e.toString())
                    addLog("❌ B 站下载失败：$msg", LogLevel.ERROR)
                    _state.update {
                        it.copy(
                            isBiliDownloading = false,
                            biliProgressLabel = "下载失败",
                            biliStatusLevel = LogLevel.ERROR,
                            activeError = ErrorReport(
                                title = "B 站下载失败",
                                summary = "无法完成「$taskLabel」下载或封装",
                                details = "视频：${video.bvid}（${video.title}）\n规格：$taskLabel\n\n具体报错：\n$msg\n\n" +
                                    "提示：B 站流地址有时效性，若解析超过 1 小时请重新点一次「解析视频」再下载。"
                            )
                        )
                    }
                }
            } finally {
                workDir.deleteRecursively()
            }
        }
    }

    fun cancelBiliDownload() {
        biliCancelFlag.set(true)
        biliJob?.cancel()
        runCatching { FFmpegKit.cancel() }
    }

    fun saveBilibiliCover() {
        val video = _state.value.biliVideo ?: return
        if (video.coverUrl.isBlank() || _state.value.isSavingBiliCover) return
        val customImgDir = _state.value.customImageDirUri
        viewModelScope.launch {
            _state.update { it.copy(isSavingBiliCover = true) }
            val tempDir = File(appContext.cacheDir, "bili_cover_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                val saved = withContext(Dispatchers.IO) {
                    val rawExt = video.coverUrl.substringBefore('?').substringAfterLast('.', "jpg").lowercase(Locale.US)
                    val ext = if (rawExt in setOf("jpg", "jpeg", "png", "webp")) rawExt else "jpg"
                    val dst = File(tempDir, "${StickerUtils.safeName(video.title)}_封面.$ext")
                    BilibiliApi.downloadCover(video.coverUrl, dst)
                    GallerySaver.saveBiliCover(appContext, dst, customImgDir)
                }
                val destTip = if (customImgDir.isNotBlank()) {
                    GallerySaver.formatTreeUriDisplay(customImgDir, GallerySaver.DEFAULT_BILI_COVER_LABEL) + "/封面"
                } else {
                    GallerySaver.DEFAULT_BILI_COVER_LABEL
                }
                addLog("🖼 已保存 B 站封面：${saved.displayName} → $destTip", LogLevel.OK)
                _state.update {
                    it.copy(
                        isSavingBiliCover = false,
                        snackMessage = "🖼 高清封面已保存到 $destTip"
                    )
                }
            } catch (e: Exception) {
                val msg = StickerUtils.redactSecrets(e.message ?: e.toString())
                addLog("❌ 保存封面失败：$msg", LogLevel.ERROR)
                _state.update {
                    it.copy(
                        isSavingBiliCover = false,
                        activeError = ErrorReport("保存封面失败", "无法下载或保存视频封面", msg)
                    )
                }
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    fun sendBiliVideoToLocalConvert(result: BiliDownloadResult) {
        if (!result.isVideo) {
            showSnack("音频文件不能转成动图，请选择 MP4 视频")
            return
        }
        val uri = result.savedUri
            ?: result.shareFilePath.takeIf { it.isNotBlank() }?.let { Uri.fromFile(File(it)) }
        if (uri == null) {
            showSnack("无法读取已保存的视频路径")
            return
        }
        _state.update { s ->
            val exists = s.localFiles.any { it.uri == uri }
            val nextFiles = if (exists) {
                s.localFiles
            } else {
                s.localFiles + LocalInputFile(uri = uri, displayName = result.displayName, ext = ".mp4")
            }
            s.copy(
                selectedTab = 2,
                localFiles = nextFiles,
                snackMessage = "已发送到「本地转换」，可直接转成 GIF 表情包！"
            )
        }
        addLog("🎞 已将 B 站视频「${result.displayName}」发送到本地转换列表")
    }

    private fun formatTransferProgress(prefix: String, done: Long, total: Long): String {
        return if (total > 0) {
            val pct = ((done * 100L) / total).coerceIn(0L, 100L)
            "$prefix ${StickerUtils.formatSize(done)} / ${StickerUtils.formatSize(total)} ($pct%)"
        } else {
            "$prefix ${StickerUtils.formatSize(done)}"
        }
    }

    // ------------------------------------------------------------ 选择贴纸
    fun toggleStickerSelection(index: Int) {
        _state.update { s ->
            val next = s.selectedIndices.toMutableSet()
            if (!next.add(index)) next.remove(index)
            s.copy(selectedIndices = next)
        }
    }

    fun selectAllStickers() {
        val pack = _state.value.loadedPack ?: return
        _state.update { it.copy(selectedIndices = pack.stickers.map { st -> st.index }.toSet()) }
    }

    fun invertStickerSelection() {
        val pack = _state.value.loadedPack ?: return
        val all = pack.stickers.map { it.index }.toSet()
        _state.update { s -> s.copy(selectedIndices = all - s.selectedIndices) }
    }

    fun clearStickerSelection() {
        _state.update { it.copy(selectedIndices = emptySet()) }
    }

    // ------------------------------------------------------------ Telegram 连接与解析
    private fun buildApiOrReportError(): TelegramApi? {
        val tok = _state.value.token.trim()
        if (tok.isEmpty() || !tok.contains(":")) {
            _state.update {
                it.copy(
                    activeError = ErrorReport(
                        title = "请先填写 Bot Token",
                        summary = "通过链接下载 Telegram 贴纸需要免费的 Bot Token",
                        details = "获取方法（只需一次，完全免费）：\n" +
                            "1. 切到下方「设置」页，点击「打开 @BotFather」\n" +
                            "2. 发送 /newbot，按提示起名（用户名须以 bot 结尾）\n" +
                            "3. 复制回复的 Token（形如 123456789:AAH...）粘贴即可"
                    )
                )
            }
            return null
        }
        return try {
            TelegramApi(tok, _state.value.proxy)
        } catch (e: Exception) {
            val msg = StickerUtils.redactSecrets(e.message ?: "代理配置有误")
            addLog("❌ 代理配置错误：$msg", LogLevel.ERROR)
            _state.update {
                it.copy(
                    statusText = "代理配置错误",
                    statusLevel = LogLevel.ERROR,
                    activeError = ErrorReport("代理配置错误", "无法初始化网络代理", msg)
                )
            }
            null
        }
    }

    fun testBotConnection() {
        if (_state.value.isWorking || _state.value.isFetchingPack) return
        val api = buildApiOrReportError() ?: return
        activeJob = viewModelScope.launch {
            _state.update {
                it.copy(isWorking = true, statusText = "正在测试 Bot 连接…", statusLevel = LogLevel.INFO)
            }
            addLog("🔌 正在测试 Bot 连接…（网络模式：${api.proxyDesc}）")
            try {
                val botName = withContext(Dispatchers.IO) { api.getMe() }
                addLog("✔ 连接成功：@$botName", LogLevel.OK)
                _state.update {
                    it.copy(
                        isWorking = false,
                        statusText = "Bot 连接正常：@$botName",
                        statusLevel = LogLevel.OK,
                        snackMessage = "✔ 连接成功：@$botName"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = StickerUtils.redactSecrets(e.message ?: e.toString())
                addLog("❌ 连接失败：$msg", LogLevel.ERROR)
                _state.update {
                    it.copy(
                        isWorking = false,
                        statusText = "Bot 连接失败",
                        statusLevel = LogLevel.ERROR,
                        activeError = ErrorReport(
                            title = "Bot 连接失败",
                            summary = "无法连接到 Telegram Bot API",
                            details = "网络模式：${api.proxyDesc}\n\n报错信息：\n$msg\n\n" +
                                "排查建议：\n" +
                                "1. 确认手机代理（Clash / v2rayNG 等）已开启且节点可用\n" +
                                "2. VPN 模式下「代理地址」直接留空即可；也支持填 http:// 或 socks5:// 地址\n" +
                                "3. 若提示 Unauthorized，请检查 Token 是否完整复制"
                        )
                    )
                }
            }
        }
    }

    fun parseAndPreviewPack() {
        if (_state.value.isWorking || _state.value.isFetchingPack) return
        val lines = _state.value.linkInput.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            showSnack("请先粘贴贴纸包链接")
            return
        }
        val names = lines.mapNotNull { StickerUtils.parsePackName(it) }
        if (names.isEmpty()) {
            _state.update {
                it.copy(
                    activeError = ErrorReport(
                        title = "链接格式无法识别",
                        summary = "没有检测到有效的 Telegram 贴纸包链接",
                        details = "你输入的内容：\n${lines.joinToString("\n")}\n\n" +
                            "支持的格式：\n" +
                            "• https://t.me/addstickers/xxxx\n" +
                            "• https://t.me/addemoji/xxxx\n" +
                            "• 或直接输入贴纸包短名称"
                    )
                )
            }
            return
        }

        if (names.size > 1) {
            downloadMultiplePacks(names)
            return
        }

        val packName = names.first()
        val api = buildApiOrReportError() ?: return
        thumbJob?.cancel()
        activeJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isFetchingPack = true,
                    loadedPack = null,
                    selectedIndices = emptySet(),
                    linkResults = emptyList(),
                    statusText = "正在解析贴纸包：$packName…",
                    statusLevel = LogLevel.INFO
                )
            }
            addLog("🔍 正在获取贴纸包：$packName（${api.proxyDesc}）")
            try {
                val pack = withContext(Dispatchers.IO) { api.getStickerSet(packName) }
                addLog("📦 解析成功「${pack.title}」共 ${pack.stickers.size} 张", LogLevel.OK)
                _state.update {
                    it.copy(
                        isFetchingPack = false,
                        loadedPack = pack,
                        selectedIndices = pack.stickers.map { st -> st.index }.toSet(),
                        statusText = "已加载「${pack.title}」（${pack.stickers.size} 张），可勾选后保存",
                        statusLevel = LogLevel.OK
                    )
                }
                startThumbnailPreload(api, pack)
            } catch (e: CancellationException) {
                _state.update { it.copy(isFetchingPack = false, statusText = "已取消") }
            } catch (e: Exception) {
                val msg = StickerUtils.redactSecrets(e.message ?: e.toString())
                addLog("❌ 解析 $packName 失败：$msg", LogLevel.ERROR)
                _state.update {
                    it.copy(
                        isFetchingPack = false,
                        statusText = "解析失败",
                        statusLevel = LogLevel.ERROR,
                        activeError = ErrorReport(
                            title = "解析贴纸包失败",
                            summary = "无法获取贴纸包 $packName",
                            details = "网络模式：${api.proxyDesc}\n\n具体报错：\n$msg"
                        )
                    )
                }
            }
        }
    }

    private fun startThumbnailPreload(api: TelegramApi, pack: StickerPack) {
        thumbJob?.cancel()
        thumbJob = viewModelScope.launch(Dispatchers.IO) {
            val thumbDir = File(appContext.cacheDir, "thumbs/${StickerUtils.safeName(pack.name)}")
            thumbDir.mkdirs()
            val sem = Semaphore(4)
            pack.stickers.forEach { st ->
                val thumbId = st.thumbFileId ?: return@forEach
                launch {
                    sem.withPermit {
                        if (!isActive) return@withPermit
                        val dst = File(thumbDir, "t_${st.index}.webp")
                        try {
                            if (!dst.exists() || dst.length() == 0L) {
                                api.downloadFile(thumbId, dst, retries = 0)
                            }
                            if (dst.exists() && dst.length() > 0L) {
                                _state.update { s ->
                                    val cur = s.loadedPack ?: return@update s
                                    if (cur.name != pack.name) return@update s
                                    val updated = cur.stickers.map { item ->
                                        if (item.index == st.index) item.copy(localThumbPath = dst.absolutePath)
                                        else item
                                    }
                                    s.copy(loadedPack = cur.copy(stickers = updated))
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
    }

    fun downloadSelectedFromLoadedPack() {
        if (_state.value.isWorking) return
        val pack = _state.value.loadedPack ?: return
        val chosen = pack.stickers.filter { it.index in _state.value.selectedIndices }
        if (chosen.isEmpty()) {
            showSnack("请至少勾选 1 张贴纸")
            return
        }
        val api = buildApiOrReportError() ?: return
        val opt = prefs.toConvertOptions()
        val keepRaw = _state.value.keepRaw
        val customImgDir = _state.value.customImageDirUri
        val customRawDir = _state.value.customRawDirUri

        activeJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isWorking = true,
                    progressCurrent = 0,
                    progressTotal = chosen.size,
                    linkResults = emptyList(),
                    statusText = "正在下载转换 0/${chosen.size}…",
                    statusLevel = LogLevel.INFO
                )
            }
            val workDir = File(appContext.cacheDir, "work_${System.currentTimeMillis()}").apply { mkdirs() }
            val rawDir = File(workDir, "raw").apply { mkdirs() }
            val outDir = File(workDir, "out").apply { mkdirs() }
            val albumName = StickerUtils.safeName(pack.title)
            val imgBaseLabel = GallerySaver.formatTreeUriDisplay(customImgDir, GallerySaver.DEFAULT_IMAGE_LABEL)
            val rawBaseLabel = GallerySaver.formatTreeUriDisplay(customRawDir, GallerySaver.DEFAULT_RAW_LABEL)
            val albumDisplay = "$imgBaseLabel/$albumName"
            val rawDisplay = if (keepRaw) "$rawBaseLabel/$albumName" else null

            addLog("▶ 开始处理「${pack.title}」已选 ${chosen.size} 张 → $albumDisplay")
            if (rawDisplay != null) {
                addLog("💾 同时保存原始文件 → $rawDisplay")
            }

            val results = mutableListOf<ConvertedResult>()
            val errors = mutableListOf<String>()
            var ok = 0
            var fail = 0

            try {
                withContext(Dispatchers.IO) {
                    chosen.forEachIndexed { idx, st ->
                        if (!isActive) throw CancellationException()
                        val filePrefix = String.format(Locale.US, "%03d", st.index)
                        val rawFile = File(rawDir, "$filePrefix${st.kind.ext}")
                        try {
                            api.downloadFile(st.fileId, rawFile)
                            if (keepRaw) {
                                GallerySaver.saveRawFile(appContext, rawFile, albumName, customRawDir)
                            }
                            val converted = StickerConverter.convertFile(rawFile, outDir, opt, workDir)
                            val saved = GallerySaver.saveImage(
                                appContext, converted, albumName, customImgDir, st.emoji
                            )
                            results.add(saved)
                            ok++
                            addLog(
                                "  [$filePrefix] ${st.emoji} → ${saved.displayName} (${StickerUtils.formatSize(saved.sizeBytes)})",
                                LogLevel.OK
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            fail++
                            val emsg = "第 ${st.index} 张（${st.kind.label}）：${StickerUtils.redactSecrets(e.message ?: e.toString())}"
                            errors.add(emsg)
                            addLog("  [$filePrefix] ❌ ${StickerUtils.redactSecrets(e.message ?: e.toString())}", LogLevel.ERROR)
                        }
                        val doneCount = idx + 1
                        _state.update {
                            it.copy(
                                progressCurrent = doneCount,
                                progressTotal = chosen.size,
                                statusText = "处理中 $doneCount/${chosen.size}（成功 $ok，失败 $fail）",
                                linkResults = results.toList()
                            )
                        }
                    }
                }

                finishBatch(
                    ok = ok,
                    fail = fail,
                    errors = errors,
                    albumDisplay = albumDisplay,
                    rawDisplay = rawDisplay,
                    proxyDesc = api.proxyDesc,
                    isLocal = false
                )
            } catch (_: CancellationException) {
                addLog("⏹ 已取消下载任务", LogLevel.WARN)
                _state.update {
                    it.copy(isWorking = false, statusText = "已取消（已保存 $ok 张）", statusLevel = LogLevel.WARN)
                }
            } finally {
                workDir.deleteRecursively()
            }
        }
    }

    private fun downloadMultiplePacks(names: List<String>) {
        val api = buildApiOrReportError() ?: return
        val opt = prefs.toConvertOptions()
        val keepRaw = _state.value.keepRaw
        val customImgDir = _state.value.customImageDirUri
        val customRawDir = _state.value.customRawDirUri
        val imgBaseLabel = GallerySaver.formatTreeUriDisplay(customImgDir, GallerySaver.DEFAULT_IMAGE_LABEL)
        val rawBaseLabel = GallerySaver.formatTreeUriDisplay(customRawDir, GallerySaver.DEFAULT_RAW_LABEL)

        activeJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isWorking = true,
                    loadedPack = null,
                    linkResults = emptyList(),
                    progressCurrent = 0,
                    progressTotal = names.size,
                    statusText = "准备批量下载 ${names.size} 个贴纸包…",
                    statusLevel = LogLevel.INFO
                )
            }
            val workDir = File(appContext.cacheDir, "multi_${System.currentTimeMillis()}").apply { mkdirs() }
            val results = mutableListOf<ConvertedResult>()
            val errors = mutableListOf<String>()
            var ok = 0
            var fail = 0
            try {
                withContext(Dispatchers.IO) {
                    for (name in names) {
                        if (!isActive) throw CancellationException()
                        addLog("🔍 获取贴纸包：$name")
                        val pack = try {
                            api.getStickerSet(name)
                        } catch (e: Exception) {
                            fail++
                            val emsg = "贴纸包 $name：${StickerUtils.redactSecrets(e.message ?: e.toString())}"
                            errors.add(emsg)
                            addLog("❌ $emsg", LogLevel.ERROR)
                            continue
                        }
                        val albumName = StickerUtils.safeName(pack.title)
                        val rawDir = File(workDir, "${albumName}_raw").apply { mkdirs() }
                        val outDir = File(workDir, "${albumName}_out").apply { mkdirs() }
                        addLog("📦 「${pack.title}」共 ${pack.stickers.size} 张 → $imgBaseLabel/$albumName")
                        pack.stickers.forEachIndexed { i, st ->
                            if (!isActive) throw CancellationException()
                            val prefix = String.format(Locale.US, "%03d", st.index)
                            val rawFile = File(rawDir, "$prefix${st.kind.ext}")
                            try {
                                api.downloadFile(st.fileId, rawFile)
                                if (keepRaw) {
                                    GallerySaver.saveRawFile(appContext, rawFile, albumName, customRawDir)
                                }
                                val converted = StickerConverter.convertFile(rawFile, outDir, opt, workDir)
                                val saved = GallerySaver.saveImage(
                                    appContext, converted, albumName, customImgDir, st.emoji
                                )
                                results.add(saved)
                                ok++
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                fail++
                                val errText = StickerUtils.redactSecrets(e.message ?: e.toString())
                                errors.add("[${pack.name} #$prefix] $errText")
                                addLog("  [$prefix] ❌ $errText", LogLevel.ERROR)
                            }
                            _state.update {
                                it.copy(
                                    progressCurrent = i + 1,
                                    progressTotal = pack.stickers.size,
                                    statusText = "${pack.title}：${i + 1}/${pack.stickers.size}（共成功 $ok）",
                                    linkResults = results.toList()
                                )
                            }
                        }
                    }
                }
                finishBatch(
                    ok = ok,
                    fail = fail,
                    errors = errors,
                    albumDisplay = "$imgBaseLabel/",
                    rawDisplay = if (keepRaw) "$rawBaseLabel/" else null,
                    proxyDesc = api.proxyDesc,
                    isLocal = false
                )
            } catch (_: CancellationException) {
                addLog("⏹ 已取消批量下载", LogLevel.WARN)
                _state.update {
                    it.copy(isWorking = false, statusText = "已取消（已保存 $ok 张）", statusLevel = LogLevel.WARN)
                }
            } finally {
                workDir.deleteRecursively()
            }
        }
    }

    // ------------------------------------------------------------ 本地文件 & 文件夹扫描
    fun addLocalUris(uris: List<Uri>) {
        val resolver = appContext.contentResolver
        val added = mutableListOf<LocalInputFile>()
        val skipped = mutableListOf<String>()
        val existing = _state.value.localFiles.map { it.uri }.toMutableSet()

        for (uri in uris) {
            if (uri in existing) continue
            val name = queryFileName(resolver, uri) ?: "sticker_${System.currentTimeMillis()}"
            val dotIdx = name.lastIndexOf('.')
            val ext = if (dotIdx >= 0) name.substring(dotIdx).lowercase(Locale.US) else ""
            if (ext in StickerUtils.SUPPORTED_EXT) {
                added.add(LocalInputFile(uri, name, ext))
                existing.add(uri)
            } else {
                skipped.add(name)
            }
        }

        if (added.isNotEmpty()) {
            _state.update { s ->
                s.copy(
                    localFiles = s.localFiles + added,
                    snackMessage = "已添加 ${added.size} 个文件"
                )
            }
            addLog("➕ 添加了 ${added.size} 个本地文件")
        }
        if (skipped.isNotEmpty()) {
            addLog("⚠ 已忽略不支持的文件：${skipped.take(3).joinToString("、")}", LogLevel.WARN)
            if (added.isEmpty()) {
                showSnack("仅支持 .webp / .webm / .tgs / .mp4 文件")
            }
        }
    }

    fun addLocalFolder(treeUri: Uri) {
        if (_state.value.isScanningFolder || _state.value.isWorking) return
        viewModelScope.launch {
            _state.update { it.copy(isScanningFolder = true) }
            val folderLabel = GallerySaver.formatTreeUriDisplay(treeUri.toString(), "所选文件夹")
            addLog("📂 正在扫描文件夹：$folderLabel …")
            try {
                val found = withContext(Dispatchers.IO) {
                    val root = DocumentFile.fromTreeUri(appContext, treeUri)
                        ?: throw IllegalStateException("无法读取所选文件夹")
                    val list = mutableListOf<LocalInputFile>()
                    fun walk(dir: DocumentFile, depth: Int) {
                        if (depth > 6) return
                        dir.listFiles().sortedBy { it.name?.lowercase(Locale.US) ?: "" }.forEach { child ->
                            if (child.isDirectory) {
                                walk(child, depth + 1)
                            } else if (child.isFile) {
                                val name = child.name ?: return@forEach
                                val dotIdx = name.lastIndexOf('.')
                                val ext = if (dotIdx >= 0) name.substring(dotIdx).lowercase(Locale.US) else ""
                                if (ext in StickerUtils.SUPPORTED_EXT) {
                                    list.add(LocalInputFile(child.uri, name, ext))
                                }
                            }
                        }
                    }
                    walk(root, 0)
                    list
                }

                val existing = _state.value.localFiles.map { it.uri }.toSet()
                val newlyAdded = found.filterNot { it.uri in existing }
                _state.update { s ->
                    s.copy(
                        isScanningFolder = false,
                        localFiles = s.localFiles + newlyAdded,
                        snackMessage = if (newlyAdded.isNotEmpty()) {
                            "从文件夹添加了 ${newlyAdded.size} 个文件"
                        } else {
                            "该文件夹里没有找到新的 .webp/.webm/.tgs/.mp4 文件"
                        }
                    )
                }
                addLog("✔ 文件夹扫描完成：新增 ${newlyAdded.size} 个文件", LogLevel.OK)
            } catch (e: Exception) {
                val msg = StickerUtils.redactSecrets(e.message ?: e.toString())
                addLog("❌ 扫描文件夹失败：$msg", LogLevel.ERROR)
                _state.update {
                    it.copy(
                        isScanningFolder = false,
                        activeError = ErrorReport("扫描文件夹失败", "无法读取文件夹内容", msg)
                    )
                }
            }
        }
    }

    fun removeLocalFile(uri: Uri) {
        _state.update { s -> s.copy(localFiles = s.localFiles.filterNot { it.uri == uri }) }
    }

    fun clearLocalFiles() {
        _state.update { it.copy(localFiles = emptyList()) }
    }

    fun convertLocalFiles() {
        if (_state.value.isWorking) return
        val files = _state.value.localFiles
        if (files.isEmpty()) {
            showSnack("请先选择要转换的文件或文件夹")
            return
        }
        val opt = prefs.toConvertOptions()
        val customImgDir = _state.value.customImageDirUri
        val imgBaseLabel = GallerySaver.formatTreeUriDisplay(customImgDir, GallerySaver.DEFAULT_IMAGE_LABEL)

        activeJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isWorking = true,
                    progressCurrent = 0,
                    progressTotal = files.size,
                    localResults = emptyList(),
                    statusText = "正在转换本地文件 0/${files.size}…",
                    statusLevel = LogLevel.INFO
                )
            }
            val workDir = File(appContext.cacheDir, "local_${System.currentTimeMillis()}").apply { mkdirs() }
            val inDir = File(workDir, "in").apply { mkdirs() }
            val outDir = File(workDir, "out").apply { mkdirs() }
            val albumName = "本地转换_${folderFmt.format(Date())}"
            val albumDisplay = "$imgBaseLabel/$albumName"
            addLog("▶ 开始本地转换 ${files.size} 个文件 → $albumDisplay")

            val results = mutableListOf<ConvertedResult>()
            val errors = mutableListOf<String>()
            var ok = 0
            var fail = 0

            try {
                withContext(Dispatchers.IO) {
                    files.forEachIndexed { idx, item ->
                        if (!isActive) throw CancellationException()
                        try {
                            val localCopy = StickerUtils.uniqueFile(
                                inDir,
                                StickerUtils.safeName(item.displayName.substringBeforeLast('.')),
                                item.ext
                            )
                            appContext.contentResolver.openInputStream(item.uri)?.use { inp ->
                                localCopy.outputStream().use { out -> inp.copyTo(out) }
                            } ?: throw IllegalStateException("无法读取文件：${item.displayName}")

                            val converted = StickerConverter.convertFile(localCopy, outDir, opt, workDir)
                            val saved = GallerySaver.saveImage(appContext, converted, albumName, customImgDir)
                            results.add(saved)
                            ok++
                            addLog(
                                "  ✔ ${item.displayName} → ${saved.displayName} (${StickerUtils.formatSize(saved.sizeBytes)})",
                                LogLevel.OK
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            fail++
                            val errText = StickerUtils.redactSecrets(e.message ?: e.toString())
                            errors.add("${item.displayName}：$errText")
                            addLog("  ❌ ${item.displayName}：$errText", LogLevel.ERROR)
                        }
                        val done = idx + 1
                        _state.update {
                            it.copy(
                                progressCurrent = done,
                                progressTotal = files.size,
                                statusText = "本地转换中 $done/${files.size}（成功 $ok，失败 $fail）",
                                localResults = results.toList()
                            )
                        }
                    }
                }
                finishBatch(
                    ok = ok,
                    fail = fail,
                    errors = errors,
                    albumDisplay = albumDisplay,
                    rawDisplay = null,
                    proxyDesc = null,
                    isLocal = true
                )
            } catch (_: CancellationException) {
                addLog("⏹ 已取消本地转换", LogLevel.WARN)
                _state.update {
                    it.copy(isWorking = false, statusText = "已取消（已完成 $ok 个）", statusLevel = LogLevel.WARN)
                }
            } finally {
                workDir.deleteRecursively()
            }
        }
    }

    private fun finishBatch(
        ok: Int,
        fail: Int,
        errors: List<String>,
        albumDisplay: String,
        rawDisplay: String?,
        proxyDesc: String?,
        isLocal: Boolean
    ) {
        addLog("🎉 完成：成功 $ok，失败 $fail → $albumDisplay", if (fail > 0 && ok == 0) LogLevel.ERROR else LogLevel.OK)
        when {
            ok > 0 && fail == 0 -> {
                _state.update {
                    it.copy(
                        isWorking = false,
                        statusText = "已保存 $ok 张（$albumDisplay）",
                        statusLevel = LogLevel.OK,
                        lastAlbumPath = albumDisplay,
                        lastRawPath = rawDisplay,
                        snackMessage = "🎉 完成！已保存 $ok 张"
                    )
                }
            }
            ok > 0 && fail > 0 -> {
                val detail = buildString {
                    if (proxyDesc != null) appendLine("网络模式：$proxyDesc\n")
                    appendLine("已成功保存 $ok 张到：$albumDisplay")
                    if (rawDisplay != null) appendLine("原始文件已保存到：$rawDisplay")
                    appendLine("以下 $fail 项转换失败：\n")
                    errors.take(20).forEach { appendLine("• $it") }
                    if (errors.size > 20) appendLine("…另有 ${errors.size - 20} 条报错")
                }
                _state.update {
                    it.copy(
                        isWorking = false,
                        statusText = "部分失败：成功 $ok，失败 $fail",
                        statusLevel = LogLevel.WARN,
                        lastAlbumPath = albumDisplay,
                        lastRawPath = rawDisplay,
                        activeError = ErrorReport(
                            title = if (isLocal) "本地转换部分失败" else "下载转换部分失败",
                            summary = "成功 $ok 张，失败 $fail 张",
                            details = detail
                        )
                    )
                }
            }
            fail > 0 -> {
                val detail = buildString {
                    if (proxyDesc != null) appendLine("网络模式：$proxyDesc\n")
                    appendLine("具体报错：")
                    errors.take(25).forEach { appendLine("• $it") }
                    if (errors.size > 25) appendLine("…另有 ${errors.size - 25} 条报错")
                }
                _state.update {
                    it.copy(
                        isWorking = false,
                        statusText = "处理失败（共 $fail 项出错）",
                        statusLevel = LogLevel.ERROR,
                        activeError = ErrorReport(
                            title = if (isLocal) "本地转换失败" else "贴纸下载失败",
                            summary = "没有成功转换任何贴纸（共 $fail 项出错）",
                            details = detail
                        )
                    )
                }
            }
            else -> {
                _state.update { it.copy(isWorking = false, statusText = "就绪", statusLevel = LogLevel.INFO) }
            }
        }
    }

    fun cancelActiveTask() {
        activeJob?.cancel()
        runCatching { FFmpegKit.cancel() }
    }

    private fun queryFileName(resolver: android.content.ContentResolver, uri: Uri): String? {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
