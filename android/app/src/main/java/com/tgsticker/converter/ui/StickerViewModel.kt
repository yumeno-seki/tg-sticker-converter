package com.tgsticker.converter.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.arthenica.ffmpegkit.FFmpegKit
import com.tgsticker.converter.core.AppPrefs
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

data class UiState(
    val selectedTab: Int = 0,
    val linkInput: String = "",
    val token: String = "",
    val rememberToken: Boolean = true,
    val proxy: String = "",
    val sizeOption: String = "300",
    val fpsOption: String = "15",
    val whiteBg: Boolean = false,
    val keepRaw: Boolean = false,
    val customImageDirUri: String = "",
    val customRawDirUri: String = "",

    val clipboardLink: String? = null,
    val clipboardPackName: String? = null,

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
            keepRaw = prefs.keepRaw,
            customImageDirUri = prefs.customImageDirUri,
            customRawDirUri = prefs.customRawDirUri
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var activeJob: Job? = null
    private var thumbJob: Job? = null
    private var dismissedClipboardLink: String? = null

    init {
        addLog("✨ TG 贴纸转换器 v1.1 已就绪，支持 .webp / .webm / .tgs / .mp4 → PNG / GIF")
    }

    private fun addLog(msg: String, level: LogLevel = LogLevel.INFO) {
        val entry = LogEntry(timeFmt.format(Date()), msg, level)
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
        _state.update { it.copy(selectedTab = tab) }
    }

    fun updateLinkInput(v: String) {
        _state.update { it.copy(linkInput = v) }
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

    fun updateKeepRaw(v: Boolean) {
        _state.update { it.copy(keepRaw = v) }
        prefs.keepRaw = v
    }

    // ------------------------------------------------------------ 自定义保存路径
    fun setCustomImageDir(treeUri: Uri?) {
        if (treeUri == null) {
            prefs.customImageDirUri = ""
            _state.update { it.copy(customImageDirUri = "", snackMessage = "图片路径已恢复默认（系统相册）") }
            return
        }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { appContext.contentResolver.takePersistableUriPermission(treeUri, flags) }
        val s = treeUri.toString()
        prefs.customImageDirUri = s
        val label = GallerySaver.formatTreeUriDisplay(s, GallerySaver.DEFAULT_IMAGE_LABEL)
        addLog("📁 已设置图片保存路径：$label", LogLevel.OK)
        _state.update { it.copy(customImageDirUri = s, snackMessage = "图片保存路径已更新") }
    }

    fun setCustomRawDir(treeUri: Uri?) {
        if (treeUri == null) {
            prefs.customRawDirUri = ""
            _state.update { it.copy(customRawDirUri = "", snackMessage = "原始文件路径已恢复默认") }
            return
        }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { appContext.contentResolver.takePersistableUriPermission(treeUri, flags) }
        val s = treeUri.toString()
        prefs.customRawDirUri = s
        val label = GallerySaver.formatTreeUriDisplay(s, GallerySaver.DEFAULT_RAW_LABEL)
        addLog("📁 已设置原始文件保存路径：$label", LogLevel.OK)
        _state.update { it.copy(customRawDirUri = s, snackMessage = "原始文件保存路径已更新") }
    }

    // ------------------------------------------------------------ 剪贴板自动检测
    fun onClipboardDetected(clipText: String) {
        val text = clipText.trim()
        if (text.isEmpty()) return
        // 只自动提醒真正的 Telegram 贴纸/表情链接，避免把普通英文单词误判为包名
        val looksLikeTgLink = text.contains("addstickers/", ignoreCase = true) ||
            text.contains("addemoji/", ignoreCase = true) ||
            text.contains("addstickers?set=", ignoreCase = true)
        if (!looksLikeTgLink) return
        val pack = StickerUtils.parsePackName(text) ?: return
        if (text == dismissedClipboardLink || text == _state.value.linkInput.trim()) return
        if (_state.value.loadedPack?.name.equals(pack, ignoreCase = true)) return
        _state.update { it.copy(clipboardLink = text, clipboardPackName = pack) }
    }

    fun acceptClipboardLink() {
        val link = _state.value.clipboardLink ?: return
        dismissedClipboardLink = link
        _state.update {
            it.copy(
                selectedTab = 0,
                linkInput = link,
                clipboardLink = null,
                clipboardPackName = null
            )
        }
        parseAndPreviewPack()
    }

    fun dismissClipboardBanner() {
        dismissedClipboardLink = _state.value.clipboardLink
        _state.update { it.copy(clipboardLink = null, clipboardPackName = null) }
    }

    // ------------------------------------------------------------ 外部 Intent（分享唤起）
    fun handleSharedText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val pack = StickerUtils.parsePackName(trimmed)
        _state.update {
            it.copy(
                selectedTab = 0,
                linkInput = trimmed,
                clipboardLink = null,
                clipboardPackName = null,
                snackMessage = if (pack != null) "已接收贴纸包链接：$pack" else "已填入分享内容"
            )
        }
        if (pack != null && _state.value.token.trim().contains(":")) {
            parseAndPreviewPack()
        }
    }

    fun handleSharedFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _state.update { it.copy(selectedTab = 1) }
        addLocalUris(uris)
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
                        summary = "通过链接下载需要免费的 Telegram Bot Token",
                        details = "获取方法（只需一次，完全免费）：\n" +
                            "1. 切到下方「设置 / 日志」页，点击「打开 @BotFather」\n" +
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
            val msg = e.message ?: "代理配置有误"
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
                val msg = e.message ?: e.toString()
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
                                "2. VPN 模式下「代理地址」直接留空即可\n" +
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
                val msg = e.message ?: e.toString()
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
                            val emsg = "第 ${st.index} 张（${st.kind.label}）：${e.message ?: e}"
                            errors.add(emsg)
                            addLog("  [$filePrefix] ❌ ${e.message ?: e}", LogLevel.ERROR)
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
                            val emsg = "贴纸包 $name：${e.message ?: e}"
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
                                errors.add("[${pack.name} #$prefix] ${e.message ?: e}")
                                addLog("  [$prefix] ❌ ${e.message ?: e}", LogLevel.ERROR)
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
                    snackMessage = "已添加 ${added.size} 个贴纸文件"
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
                            "从文件夹添加了 ${newlyAdded.size} 个贴纸文件"
                        } else {
                            "该文件夹里没有找到新的 .webp/.webm/.tgs/.mp4 文件"
                        }
                    )
                }
                addLog("✔ 文件夹扫描完成：新增 ${newlyAdded.size} 个文件", LogLevel.OK)
            } catch (e: Exception) {
                val msg = e.message ?: e.toString()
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
            showSnack("请先选择要转换的贴纸文件或文件夹")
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
                            errors.add("${item.displayName}：${e.message ?: e}")
                            addLog("  ❌ ${item.displayName}：${e.message ?: e}", LogLevel.ERROR)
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
