package com.tgsticker.converter.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

object GallerySaver {

    // 清晰分类的默认保存目录
    const val DEFAULT_IMAGE_LABEL = "系统相册 Pictures/TG贴纸转换"
    const val DEFAULT_RAW_LABEL = "内部存储/Download/TG贴纸原始文件"
    const val DEFAULT_VIDEO_LABEL = "系统相册 Movies/B站下载/视频"
    const val DEFAULT_AUDIO_LABEL = "系统音乐 Music/B站下载/音频"
    const val DEFAULT_BILI_COVER_LABEL = "系统相册 Pictures/B站下载/封面"

    fun mimeTypeFor(file: File): String = when (file.extension.lowercase()) {
        "gif" -> "image/gif"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "webm" -> "video/webm"
        "mp4" -> "video/mp4"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "tgs" -> "application/x-tgsticker"
        else -> "application/octet-stream"
    }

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
        val targetDir = if (subFolder.isNotBlank()) {
            val safeSub = StickerUtils.safeName(subFolder)
            rootDoc.findFile(safeSub)?.takeIf { it.isDirectory }
                ?: rootDoc.createDirectory(safeSub)
                ?: throw IOException("无法在自定义目录中创建子文件夹：$safeSub")
        } else {
            rootDoc
        }

        val base = sourceFile.nameWithoutExtension
        val ext = sourceFile.extension
        var targetName = sourceFile.name
        var idx = 1
        while (targetDir.findFile(targetName) != null) {
            targetName = "${base}_$idx.$ext"
            idx++
        }

        val created = targetDir.createFile(mime, targetName)
            ?: throw IOException("无法在自定义目录中创建文件：$targetName")
        context.contentResolver.openOutputStream(created.uri)?.use { out ->
            sourceFile.inputStream().use { it.copyTo(out) }
        } ?: throw IOException("无法打开自定义目录输出流")

        if (mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/")) {
            resolvePrimaryPhysicalDir(treeUri)?.let { physBase ->
                val parent = if (subFolder.isNotBlank()) File(physBase, StickerUtils.safeName(subFolder)) else physBase
                val physFile = File(parent, targetName)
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
     * 保存转换结果（PNG / GIF）到系统相册 Pictures/TG贴纸转换/<albumName>/ 或用户自定义 SAF 目录
     */
    fun saveImage(
        context: Context,
        sourceFile: File,
        albumName: String,
        customDirUriStr: String = "",
        emoji: String = "",
        rootCategoryFolder: String = "TG贴纸转换"
    ): ConvertedResult {
        val safeAlbum = StickerUtils.safeName(albumName)
        val mime = mimeTypeFor(sourceFile)
        val fileName = sourceFile.name

        val savedUri: Uri? = if (customDirUriStr.isNotBlank()) {
            saveFileToSafTree(context, Uri.parse(customDirUriStr), safeAlbum, sourceFile, mime)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relPath = if (safeAlbum.isNotBlank()) {
                "${Environment.DIRECTORY_PICTURES}/$rootCategoryFolder/$safeAlbum"
            } else {
                "${Environment.DIRECTORY_PICTURES}/$rootCategoryFolder"
            }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, relPath)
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
            val dir = File(pics, "$rootCategoryFolder/$safeAlbum").apply { mkdirs() }
            val dst = StickerUtils.uniqueFile(dir, sourceFile.nameWithoutExtension, ".${sourceFile.extension}")
            sourceFile.copyTo(dst, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(dst.absolutePath), arrayOf(mime), null)
            Uri.fromFile(dst)
        }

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

    /** 专门保存 B 站高清封面到分类目录 Pictures/B站下载/封面/ */
    fun saveBiliCover(
        context: Context,
        sourceFile: File,
        customImageDirUriStr: String = ""
    ): ConvertedResult {
        return saveImage(
            context = context,
            sourceFile = sourceFile,
            albumName = "封面",
            customDirUriStr = customImageDirUriStr,
            emoji = "",
            rootCategoryFolder = "B站下载"
        )
    }

    /** 保存 B 站扫码登录二维码到相册 Pictures/B站下载/登录二维码/，方便单手机在 B 站 App 扫一扫选图登录 */
    fun saveQrBitmapToGallery(context: Context, bitmap: Bitmap): ConvertedResult {
        val tmpDir = File(context.cacheDir, "bili_qr").apply { mkdirs() }
        val tmpFile = File(tmpDir, "B站登录二维码_${System.currentTimeMillis()}.png")
        FileOutputStream(tmpFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return try {
            saveImage(
                context = context,
                sourceFile = tmpFile,
                albumName = "登录二维码",
                customDirUriStr = "",
                rootCategoryFolder = "B站下载"
            )
        } finally {
            tmpFile.delete()
        }
    }

    /** 保存原始贴纸文件到 Download/TG贴纸原始文件/<albumName>/ 或自定义目录 */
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

    /**
     * 按媒体类型分类保存 B 站下载成果：
     * - 视频 (.mp4)：Movies/B站下载/视频/ 或自定义视频目录/B站视频/
     * - 纯音频 (.m4a/.flac/.wav)：Music/B站下载/音频/（MediaStore.Audio，音乐 App 可直接扫描）或自定义音频目录/B站音频/
     */
    fun saveBiliMedia(
        context: Context,
        sourceFile: File,
        title: String,
        artist: String,
        qualityLabel: String,
        coverUrl: String,
        customVideoDirUriStr: String = "",
        customAudioDirUriStr: String = ""
    ): BiliDownloadResult {
        val mime = mimeTypeFor(sourceFile)
        val isVideo = mime.startsWith("video/")
        val fileName = sourceFile.name
        val customDir = if (isVideo) customVideoDirUriStr else customAudioDirUriStr

        val savePathDisplay: String
        val savedUri: Uri? = if (customDir.isNotBlank()) {
            val subFolder = if (isVideo) "B站视频" else "B站音频"
            val baseLabel = formatTreeUriDisplay(customDir, if (isVideo) DEFAULT_VIDEO_LABEL else DEFAULT_AUDIO_LABEL)
            savePathDisplay = "$baseLabel/$subFolder"
            saveFileToSafTree(context, Uri.parse(customDir), subFolder, sourceFile, mime)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            if (isVideo) {
                savePathDisplay = DEFAULT_VIDEO_LABEL
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, mime)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/B站下载/视频")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("无法写入系统相册（MediaStore.Video 返回空）")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { it.copyTo(out) }
                    } ?: throw IOException("无法打开视频输出流")
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
                uri
            } else {
                savePathDisplay = DEFAULT_AUDIO_LABEL
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.TITLE, title)
                    put(MediaStore.Audio.Media.ARTIST, artist)
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/B站下载/音频")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("无法保存音频到音乐目录（MediaStore.Audio 返回空）")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { it.copyTo(out) }
                    } ?: throw IOException("无法打开音频输出流")
                    values.clear()
                    values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
                uri
            }
        } else {
            @Suppress("DEPRECATION")
            val baseDir = Environment.getExternalStoragePublicDirectory(
                if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC
            )
            savePathDisplay = if (isVideo) DEFAULT_VIDEO_LABEL else DEFAULT_AUDIO_LABEL
            val dir = File(baseDir, if (isVideo) "B站下载/视频" else "B站下载/音频").apply { mkdirs() }
            val dst = StickerUtils.uniqueFile(dir, sourceFile.nameWithoutExtension, ".${sourceFile.extension}")
            sourceFile.copyTo(dst, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(dst.absolutePath), arrayOf(mime), null)
            Uri.fromFile(dst)
        }

        val sharePath = if (savedUri?.scheme == "file") savedUri.path.orEmpty() else ""
        return BiliDownloadResult(
            title = title,
            displayName = fileName,
            qualityLabel = qualityLabel,
            mimeType = mime,
            sizeBytes = sourceFile.length(),
            savedUri = savedUri,
            shareFilePath = sharePath,
            coverUrl = coverUrl,
            isVideo = isVideo,
            savePathDisplay = savePathDisplay
        )
    }

    private fun resolveShareUri(context: Context, result: BiliDownloadResult): Uri? {
        if (result.savedUri?.scheme == "content") return result.savedUri
        val f = File(result.shareFilePath)
        if (f.exists()) {
            return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
        }
        return result.savedUri
    }

    fun openBiliMedia(context: Context, result: BiliDownloadResult) {
        val uri = resolveShareUri(context, result) ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, result.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "选择播放器打开")) }
    }

    fun shareBiliMedia(context: Context, result: BiliDownloadResult) {
        val uri = resolveShareUri(context, result) ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = result.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "分享到其他应用")) }
    }
}
