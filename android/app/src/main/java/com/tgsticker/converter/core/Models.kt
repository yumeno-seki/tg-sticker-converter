package com.tgsticker.converter.core

import android.net.Uri
import java.io.File

data class ConvertOptions(
    val size: Int = 300,       // 动图最大边长，0 = 保持原尺寸
    val fps: Int = 15,         // 动图帧率，0 = 保持原帧率
    val whiteBg: Boolean = false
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

    fun parsePackName(raw: String): String? {
        val link = raw.trim()
        if (link.isEmpty()) return null
        PACK_LINK_REGEX.find(link)?.let { return it.groupValues[1] }
        PACK_QUERY_REGEX.find(link)?.let { return it.groupValues[1] }
        if (PACK_PLAIN_REGEX.matches(link)) return link
        return null
    }

    fun safeName(s: String): String {
        val cleaned = UNSAFE_NAME_REGEX.replace(s, "_").trim(' ', '.')
        return cleaned.ifEmpty { "stickers" }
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
            bytes < 1024 -> "${bytes} B"
            bytes < 1024 * 1024 -> "${bytes / 1024} KB"
            else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        }
    }
}
