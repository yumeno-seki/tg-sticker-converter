package com.tgsticker.converter.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException

object GallerySaver {

    const val DEFAULT_IMAGE_LABEL = "系统相册 Pictures/TG贴纸转换"
    const val DEFAULT_RAW_LABEL = "内部存储/Download/TG贴纸原始文件"

    fun mimeTypeFor(file: File): String = when (file.extension.lowercase()) {
        "gif" -> "image/gif"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "webm" -> "video/webm"
        "mp4" -> "video/mp4"
        "tgs" -> "application/x-tgsticker"
        else -> "application/octet-stream"
    }

    /**
     * 把 SAF 目录树 URI 转成用户可读的路径字符串，例如：内部存储/Pictures/我的表情
     */
    fun formatTreeUriDisplay(uriStr: String, defaultLabel: String): String {
        if (uriStr.isBlank()) return defaultLabel
        return try {
            val uri = Uri.parse(uriStr)
            val docId = DocumentsContract.getTreeDocumentId(uri)
            val parts = docId.split(":", limit = 2)
            if (parts.size == 2) {
                val root = if (parts[0].equals("primary", ignoreCase = true)) "内部存储" else parts[0]
                val sub = parts[1].trimStart('/')
                if (sub.isEmpty()) root else "$root/$sub"
            } else {
                docId
            }
        } catch (_: Exception) {
            uriStr
        }
    }

    /**
     * 尝试把主存储 SAF tree URI 映射成物理目录，用于触发 MediaScanner 刷新相册索引。
     */
    private fun resolvePrimaryPhysicalDir(treeUri: Uri): File? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parts = docId.split(":", limit = 2)
            if (parts.size == 2 && parts[0].equals("primary", ignoreCase = true)) {
                @Suppress("DEPRECATION")
                File(Environment.getExternalStorageDirectory(), parts[1])
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveFileToSafTree(
        context: Context,
        treeUri: Uri,
        subFolder: String,
        sourceFile: File,
        mime: String
    ): Uri {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("无法访问自定义保存目录，请在设置中重新选择文件夹")
        if (!rootDoc.canWrite()) {
            throw IOException("自定义保存目录没有写入权限，请在设置中重新授权该文件夹")
        }
        val safeSub = StickerUtils.safeName(subFolder)
        val subDoc = rootDoc.findFile(safeSub)?.takeIf { it.isDirectory }
            ?: rootDoc.createDirectory(safeSub)
            ?: throw IOException("无法在自定义目录中创建子文件夹：$safeSub")

        // 避免重名覆盖
        val base = sourceFile.nameWithoutExtension
        val ext = sourceFile.extension
        var targetName = sourceFile.name
        var idx = 1
        while (subDoc.findFile(targetName) != null) {
            targetName = "${base}_$idx.$ext"
            idx++
        }

        val created = subDoc.createFile(mime, targetName)
            ?: throw IOException("无法在自定义目录中创建文件：$targetName")
        context.contentResolver.openOutputStream(created.uri)?.use { out ->
            sourceFile.inputStream().use { it.copyTo(out) }
        } ?: throw IOException("无法打开自定义目录输出流")

        // 若目标位于主存储，尝试通知相册扫描新图片
        if (mime.startsWith("image/")) {
            resolvePrimaryPhysicalDir(treeUri)?.let { physBase ->
                val physFile = File(File(physBase, safeSub), targetName)
                if (physFile.exists()) {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(physFile.absolutePath),
                        arrayOf(mime),
                        null
                    )
                }
            }
        }
        return created.uri
    }

    /**
     * 保存转换结果（PNG / GIF）到系统相册或用户自定义的 SAF 目录，
     * 并保留一份缓存副本供即时预览与一键分享到 QQ / 微信。
     */
    fun saveImage(
        context: Context,
        sourceFile: File,
        albumName: String,
        customDirUriStr: String = "",
        emoji: String = ""
    ): ConvertedResult {
        val safeAlbum = StickerUtils.safeName(albumName)
        val mime = mimeTypeFor(sourceFile)
        val fileName = sourceFile.name

        val savedUri: Uri? = if (customDirUriStr.isNotBlank()) {
            saveFileToSafTree(context, Uri.parse(customDirUriStr), safeAlbum, sourceFile, mime)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/TG贴纸转换/$safeAlbum"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("无法写入系统相册（MediaStore 返回空）")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { it.copyTo(out) }
                } ?: throw IOException("无法打开相册输出流")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            uri
        } else {
            @Suppress("DEPRECATION")
            val pics = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            val dir = File(pics, "TG贴纸转换/$safeAlbum").apply { mkdirs() }
            val dst = StickerUtils.uniqueFile(dir, sourceFile.nameWithoutExtension, ".${sourceFile.extension}")
            sourceFile.copyTo(dst, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(dst.absolutePath), arrayOf(mime), null)
            Uri.fromFile(dst)
        }

        // 保留缓存副本供 FileProvider 即时预览与分享到 QQ/微信
        val shareDir = File(context.cacheDir, "converted/$safeAlbum").apply { mkdirs() }
        val shareCopy = StickerUtils.uniqueFile(
            shareDir,
            sourceFile.nameWithoutExtension,
            ".${sourceFile.extension}"
        )
        sourceFile.copyTo(shareCopy, overwrite = true)

        return ConvertedResult(
            displayName = fileName,
            emoji = emoji,
            mimeType = mime,
            sizeBytes = sourceFile.length(),
            galleryUri = savedUri,
            shareFilePath = shareCopy.absolutePath
        )
    }

    /**
     * 保存原始贴纸文件（.webp / .webm / .tgs）到 Download/TG贴纸原始文件/<pack>/ 或用户自定义 SAF 目录。
     */
    fun saveRawFile(
        context: Context,
        rawFile: File,
        albumName: String,
        customRawDirUriStr: String = ""
    ) {
        val safeAlbum = StickerUtils.safeName(albumName)
        val mime = mimeTypeFor(rawFile)
        val fileName = rawFile.name

        if (customRawDirUriStr.isNotBlank()) {
            saveFileToSafTree(context, Uri.parse(customRawDirUriStr), safeAlbum, rawFile, mime)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/TG贴纸原始文件/$safeAlbum"
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("无法保存原始文件到下载目录（MediaStore.Downloads 返回空）")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    rawFile.inputStream().use { it.copyTo(out) }
                } ?: throw IOException("无法打开原始文件输出流")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val dir = File(dl, "TG贴纸原始文件/$safeAlbum").apply { mkdirs() }
            val dst = StickerUtils.uniqueFile(dir, rawFile.nameWithoutExtension, ".${rawFile.extension}")
            rawFile.copyTo(dst, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(dst.absolutePath), arrayOf(mime), null)
        }
    }

    fun shareFile(context: Context, result: ConvertedResult) {
        val file = File(result.shareFilePath)
        val uri = if (file.exists()) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else {
            result.galleryUri ?: return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = result.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享贴纸到 QQ / 微信"))
    }

    fun shareMultiple(context: Context, results: List<ConvertedResult>) {
        if (results.isEmpty()) return
        if (results.size == 1) {
            shareFile(context, results.first())
            return
        }
        val uris = ArrayList<Uri>(results.size)
        for (r in results) {
            val f = File(r.shareFilePath)
            val u = if (f.exists()) {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            } else {
                r.galleryUri
            }
            if (u != null) uris.add(u)
        }
        if (uris.isEmpty()) return
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享 ${uris.size} 张贴纸到 QQ / 微信"))
    }

    /**
     * 优先用刚保存的第一张贴纸的 URI 唤起系统相册直接定位查看（左右滑可看整包），
     * 若无具体 URI 则打开系统图库主界面。
     */
    fun openInGallery(context: Context, firstResult: ConvertedResult?) {
        if (firstResult != null) {
            val targetUri = firstResult.galleryUri?.takeIf { it.scheme == "content" }
                ?: File(firstResult.shareFilePath).takeIf { it.exists() }?.let {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
                }
            if (targetUri != null) {
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(targetUri, firstResult.mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (runCatching { context.startActivity(viewIntent) }.isSuccess) {
                    return
                }
            }
        }
        // 兜底直接打开系统图库应用
        val galleryApp = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_APP_GALLERY)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(galleryApp) }.isSuccess) return

        val fallback = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}
