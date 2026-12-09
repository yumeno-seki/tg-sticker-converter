package com.tgsticker.converter.core

import android.net.Uri
import java.io.File
import java.util.Locale

data class ConvertOptions(
    val size: Int = 300,       // 动图最大边长，0 = 保持原尺寸
    val fps: Int = 15,         // 动图帧率，0 = 保持原帧率
    val whiteBg: Boolean = false,
    val maxGifSizeKb: Int = 0  // 动图体积上限（KB），0 = 不限；如 500 或 1024 适配微信
)

enum class StickerKind(val ext: String, val label: String) {
    STATIC_WEBP(".webp", "静态"),
    ANIMATED_TGS(".tgs", "矢量动图"),
    VIDEO_WEBM(".webm", "视频动图")
}

data class StickerItem(
    val index: Int,
    val fileId: String,
    val thumbFileId: String?,
    val emoji: String,
    val kind: StickerKind,
    val localThumbPath: String? = null
)

data class StickerPack(
    val name: String,
    val title: String,
    val stickers: List<StickerItem>
)

data class LocalInputFile(
    val uri: Uri,
    val displayName: String,
    val ext: String
)

data class ConvertedResult(
    val displayName: String,
    val emoji: String,
    val mimeType: String,
    val sizeBytes: Long,
    val galleryUri: Uri?,
    val shareFilePath: String
)

// ============================================================================
// Bilibili 账号、扫码登录、视频与纯音频下载数据模型
// ============================================================================
data class BiliAccountInfo(
    val mid: Long,
    val uname: String,
    val face: String,
    val isVip: Boolean,
    val vipLabel: String
)

data class BiliQrSession(
    val url: String,
    val qrcodeKey: String
)

enum class BiliQrPollStatus {
    WAITING,
    SCANNED,
    EXPIRED,
    SUCCESS,
    ERROR
}

data class BiliQrPollResult(
    val status: BiliQrPollStatus,
    val message: String,
    val cookie: String? = null
)

enum class BiliDownloadMode {
    VIDEO,
    AUDIO
}

enum class BiliAudioFormat(val ext: String, val label: String, val desc: String) {
    M4A(".m4a", "M4A 原声", "无损封装 · 体积小"),
    FLAC(".flac", "FLAC 无损", "高保真无损"),
    WAV(".wav", "WAV 通用", "全播放器兼容")
}

data class BiliPage(
    val page: Int,
    val cid: Long,
    val partTitle: String,
    val durationSec: Int
)

enum class BiliStreamMode {
    DASH,       // 视频流 + 音频流，FFmpeg 无损封装 MP4
    MP4_DIRECT, // 直链 MP4，无需混流（未登录也能下 720P）
    AUDIO_ONLY  // 仅音频
}

data class BiliQualityOption(
    val qn: Int,
    val label: String,
    val mode: BiliStreamMode,
    val videoUrl: String?,
    val videoBackups: List<String> = emptyList(),
    val audioUrl: String?,
    val audioBackups: List<String> = emptyList(),
    val width: Int = 0,
    val height: Int = 0,
    val codecLabel: String = ""
)

data class BiliAudioOption(
    val id: Int,
    val label: String,
    val bandwidth: Long,
    val audioUrl: String,
    val backups: List<String> = emptyList(),
    val isFlac: Boolean = false
)

data class BiliStreamBundle(
    val qualities: List<BiliQualityOption>,
    val audioOptions: List<BiliAudioOption>,
    val lockedHighQualities: List<String>
)

data class BiliVideoInfo(
    val bvid: String,
    val aid: Long,
    val title: String,
    val coverUrl: String,
    val ownerName: String,
    val ownerFace: String,
    val durationSec: Int,
    val viewCount: Long,
    val likeCount: Long,
    val pages: List<BiliPage>,
    val selectedCid: Long,
    val qualities: List<BiliQualityOption>,
    val audioOptions: List<BiliAudioOption> = emptyList(),
    val lockedHighQualities: List<String> = emptyList()
)

data class BiliDownloadResult(
    val title: String,
    val displayName: String,
    val qualityLabel: String,
    val mimeType: String,
    val sizeBytes: Long,
    val savedUri: Uri?,
    val shareFilePath: String,
    val coverUrl: String,
    val isVideo: Boolean,
    val savePathDisplay: String = ""
)

enum class ClipboardKind { TELEGRAM_PACK, BILIBILI_VIDEO }

enum class LogLevel { INFO, OK, WARN, ERROR }

data class LogEntry(
    val time: String,
    val message: String,
    val level: LogLevel = LogLevel.INFO
)

data class ErrorReport(
    val title: String,
    val summary: String,
    val details: String
)

object StickerUtils {
    val SUPPORTED_EXT = setOf(".webp", ".webm", ".tgs", ".mp4")

    private val PACK_LINK_REGEX = Regex("""(?:addstickers|addemoji)/([A-Za-z0-9_]+)""")
    private val PACK_QUERY_REGEX = Regex("""[?&]set=([A-Za-z0-9_]+)""")
    private val PACK_PLAIN_REGEX = Regex("""^[A-Za-z0-9_]+$""")
    private val UNSAFE_NAME_REGEX = Regex("""[\\/:*?"<>|\r\n\t]+""")
    private val TOKEN_REDACT_REGEX = Regex("""bot\d+:[A-Za-z0-9_-]{10,}""")
    private val SESSDATA_REDACT_REGEX = Regex("""(?i)SESSDATA=[^;\s]+""")

    fun parsePackName(raw: String): String? {
        val link = raw.trim()
        if (link.isEmpty()) return null
        PACK_LINK_REGEX.find(link)?.let { return it.groupValues[1] }
        PACK_QUERY_REGEX.find(link)?.let { return it.groupValues[1] }
        if (PACK_PLAIN_REGEX.matches(link)) return link
        return null
    }

    fun redactSecrets(text: String): String {
        val s1 = TOKEN_REDACT_REGEX.replace(text, "bot***:***")
        return SESSDATA_REDACT_REGEX.replace(s1, "SESSDATA=***")
    }

    fun safeName(s: String): String {
        val cleaned = UNSAFE_NAME_REGEX.replace(s, "_").trim(' ', '.')
        return cleaned.take(80).ifEmpty { "stickers" }
    }

    fun uniqueFile(dir: File, baseName: String, extWithDot: String): File {
        var f = File(dir, "$baseName$extWithDot")
        if (!f.exists()) return f
        var i = 1
        while (true) {
            f = File(dir, "${baseName}_$i$extWithDot")
            if (!f.exists()) return f
            i++
        }
    }

    fun formatSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "${bytes / 1024} KB"
            bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun formatDuration(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
        } else {
            String.format(Locale.US, "%02d:%02d", m, sec)
        }
    }

    fun formatCount(n: Long): String {
        return when {
            n >= 100_000_000L -> String.format(Locale.US, "%.1f亿", n / 100_000_000.0)
            n >= 10_000L -> String.format(Locale.US, "%.1f万", n / 10_000.0)
            else -> n.toString()
        }
    }
}
