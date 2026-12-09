package com.tgsticker.converter.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.github.penfeizhou.animation.loader.FileLoader
import com.github.penfeizhou.animation.webp.decode.WebPDecoder
import com.github.penfeizhou.animation.webp.decode.WebPParser
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object StickerConverter {

    private fun flattenWhite(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(src, 0f, 0f, null)
        return out
    }

    private fun scaleDownIfNeeded(src: Bitmap, maxSize: Int): Bitmap {
        if (maxSize <= 0) return src
        val w = src.width
        val h = src.height
        val longest = max(w, h)
        if (longest <= maxSize) return src
        val scale = maxSize.toFloat() / longest.toFloat()
        val tw = max(1, (w * scale).roundToInt())
        val th = max(1, (h * scale).roundToInt())
        return Bitmap.createScaledBitmap(src, tw, th, true)
    }

    private fun savePng(bmp: Bitmap, dst: File) {
        FileOutputStream(dst).use { out ->
            if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw IOException("PNG 编码失败：${dst.name}")
            }
        }
    }

    private fun encodePngFramesToGif(
        frameDir: File,
        durationsMs: List<Int>,
        dst: File,
        whiteBg: Boolean
    ) {
        if (durationsMs.isEmpty()) throw IOException("没有可编码的动画帧")

        val concatFile = File(frameDir, "concat.txt")
        val sb = StringBuilder()
        for (i in durationsMs.indices) {
            val fname = String.format(Locale.US, "frame_%04d.png", i)
            val sec = max(20, durationsMs[i]) / 1000.0
            sb.append("file '").append(fname).append("'\n")
            sb.append(String.format(Locale.US, "duration %.4f\n", sec))
        }
        val lastFname = String.format(Locale.US, "frame_%04d.png", durationsMs.lastIndex)
        sb.append("file '").append(lastFname).append("'\n")
        concatFile.writeText(sb.toString(), Charsets.UTF_8)

        val graph = if (whiteBg) {
            "[0:v]format=rgb24,split[a][b];" +
                "[a]palettegen=stats_mode=diff[p];" +
                "[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle"
        } else {
            "[0:v]format=rgba,split[a][b];" +
                "[a]palettegen=reserve_transparent=1:stats_mode=diff[p];" +
                "[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle:alpha_threshold=128"
        }

        val args = arrayOf(
            "-v", "error",
            "-y",
            "-f", "concat",
            "-safe", "0",
            "-i", concatFile.absolutePath,
            "-filter_complex", graph,
            "-loop", "0",
            dst.absolutePath
        )
        val session = FFmpegKit.executeWithArguments(args)
        if (!ReturnCode.isSuccess(session.returnCode) || !dst.exists() || dst.length() == 0L) {
            dst.delete()
            val err = session.allLogsAsString?.trim()?.lines()?.lastOrNull()?.take(200)
                ?: session.failStackTrace
                ?: "未知错误"
            throw IOException("GIF 编码失败：$err")
        }
    }

    /**
     * 微信动图体积自动压制（≤ 500 KB / ≤ 1 MB）：
     * 当启用上限且生成的 GIF 超出目标字节数时，渐进降低帧率/尺寸/调色板色数，
     * 在保持清晰透明边缘的前提下尽量压到微信可顺利发送和收藏的体积内。
     */
    private fun enforceGifSizeCap(gifFile: File, opt: ConvertOptions, workDir: File) {
        if (opt.maxGifSizeKb <= 0) return
        val maxBytes = opt.maxGifSizeKb * 1024L
        if (!gifFile.exists() || gifFile.length() <= maxBytes) return

        val baseMaxSize = if (opt.size > 0) opt.size else 320
        val baseFps = if (opt.fps > 0) opt.fps else 15
        val passes = listOf(
            Triple(min(baseMaxSize, 240), min(baseFps, 12), 128),
            Triple(min(baseMaxSize, 200), min(baseFps, 10), 64),
            Triple(min(baseMaxSize, 160), min(baseFps, 8), 48),
            Triple(min(baseMaxSize, 128), min(baseFps, 6), 32)
        )

        var bestFile: File? = null
        var bestSize = gifFile.length()
        val tmpDir = File(workDir, "gifcap_${System.nanoTime()}").apply { mkdirs() }
        try {
            for ((idx, pass) in passes.withIndex()) {
                val (maxDim, fps, colors) = pass
                val candidate = File(tmpDir, "pass_$idx.gif")
                val scaleFilter = "fps=$fps,scale='min($maxDim,iw)':'min($maxDim,ih)':force_original_aspect_ratio=decrease:flags=lanczos"
                val graph = if (opt.whiteBg) {
                    "[0:v]$scaleFilter,format=rgb24,split[a][b];" +
                        "[a]palettegen=max_colors=$colors:stats_mode=diff[p];" +
                        "[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle"
                } else {
                    "[0:v]$scaleFilter,format=rgba,split[a][b];" +
                        "[a]palettegen=max_colors=$colors:reserve_transparent=1:stats_mode=diff[p];" +
                        "[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle:alpha_threshold=128"
                }
                val args = arrayOf(
                    "-v", "error", "-y",
                    "-i", gifFile.absolutePath,
                    "-filter_complex", graph,
                    "-loop", "0",
                    candidate.absolutePath
                )
                val session = FFmpegKit.executeWithArguments(args)
                if (ReturnCode.isSuccess(session.returnCode) && candidate.exists() && candidate.length() > 0L) {
                    val sz = candidate.length()
                    if (sz < bestSize) {
                        bestSize = sz
                        bestFile = candidate
                    }
                    if (sz <= maxBytes) break
                }
            }
            bestFile?.copyTo(gifFile, overwrite = true)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    fun convertWebp(src: File, outDir: File, opt: ConvertOptions, workDir: File): File {
        val baseName = src.nameWithoutExtension
        val isAnimated = try {
            WebPParser.isAWebP(src.absolutePath)
        } catch (_: Exception) {
            false
        }

        if (isAnimated) {
            val decoder = WebPDecoder(FileLoader(src.absolutePath), null)
            val tmpDir = File(workDir, "webp_${System.nanoTime()}").apply { mkdirs() }
            try {
                decoder.bounds
                val count = decoder.frameCount
                if (count > 1) {
                    val durations = ArrayList<Int>(count)
                    for (i in 0 until count) {
                        val rawBmp = decoder.getFrameBitmap(i)
                            ?: throw IOException("无法解码动态 WebP 第 ${i + 1} 帧")
                        val scaled = scaleDownIfNeeded(rawBmp, opt.size)
                        val finalBmp = if (opt.whiteBg) flattenWhite(scaled) else scaled
                        val frameFile = File(tmpDir, String.format(Locale.US, "frame_%04d.png", i))
                        savePng(finalBmp, frameFile)
                        if (finalBmp !== scaled) finalBmp.recycle()
                        if (scaled !== rawBmp) scaled.recycle()

                        val dur = try {
                            decoder.getFrame(i)?.frameDuration ?: 66
                        } catch (_: Exception) {
                            66
                        }
                        durations.add(max(20, dur))
                    }
                    val dst = StickerUtils.uniqueFile(outDir, baseName, ".gif")
                    encodePngFramesToGif(tmpDir, durations, dst, opt.whiteBg)
                    enforceGifSizeCap(dst, opt, workDir)
                    return dst
                }
            } finally {
                try {
                    decoder.stop()
                } catch (_: Exception) {
                }
                tmpDir.deleteRecursively()
            }
        }

        val bmp = BitmapFactory.decodeFile(src.absolutePath)
            ?: throw IOException("无法解码图片：${src.name}")
        return try {
            val finalBmp = if (opt.whiteBg) flattenWhite(bmp) else bmp
            val dst = StickerUtils.uniqueFile(outDir, baseName, ".png")
            savePng(finalBmp, dst)
            if (finalBmp !== bmp) finalBmp.recycle()
            dst
        } finally {
            bmp.recycle()
        }
    }

    fun convertVideo(src: File, outDir: File, opt: ConvertOptions, workDir: File): File {
        val dst = StickerUtils.uniqueFile(outDir, src.nameWithoutExtension, ".gif")
        val chain = mutableListOf<String>()
        if (opt.fps > 0) {
            chain.add("fps=${opt.fps}")
        }
        if (opt.size > 0) {
            chain.add(
                "scale='min(${opt.size},iw)':'min(${opt.size},ih)'" +
                    ":force_original_aspect_ratio=decrease:flags=lanczos"
            )
        }
        chain.add("format=rgba")
        val pre = chain.joinToString(",")

        val graph = if (opt.whiteBg) {
            "[0:v]$pre,split[x][y];[x]drawbox=c=white:t=fill[bg];" +
                "[bg][y]overlay=format=auto,format=rgb24,split[a][b];" +
                "[a]palettegen=stats_mode=diff[p];" +
                "[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle"
        } else {
            "[0:v]$pre,split[a][b];" +
                "[a]palettegen=reserve_transparent=1:stats_mode=diff[p];" +
                "[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle:alpha_threshold=128"
        }

        val decoders: List<String?> = if (src.extension.lowercase(Locale.US) == "webm") {
            listOf("libvpx-vp9", "libvpx", null)
        } else {
            listOf(null)
        }

        var lastErr = "未知错误"
        for (dec in decoders) {
            val args = mutableListOf("-v", "error", "-y")
            if (dec != null) {
                args.add("-c:v")
                args.add(dec)
            }
            args.addAll(
                listOf(
                    "-i", src.absolutePath,
                    "-filter_complex", graph,
                    "-loop", "0",
                    dst.absolutePath
                )
            )
            val session = FFmpegKit.executeWithArguments(args.toTypedArray())
            if (ReturnCode.isSuccess(session.returnCode) && dst.exists() && dst.length() > 0L) {
                enforceGifSizeCap(dst, opt, workDir)
                return dst
            }
            lastErr = session.allLogsAsString?.trim()?.lines()?.lastOrNull()?.take(220)
                ?: session.failStackTrace
                ?: "returnCode=${session.returnCode}"
        }
        dst.delete()
        throw IOException("ffmpeg 视频转换失败：$lastErr")
    }

    fun convertTgs(src: File, outDir: File, opt: ConvertOptions, workDir: File): File {
        val json = try {
            GZIPInputStream(FileInputStream(src)).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            throw IOException("TGS 解压失败（文件可能损坏）：${e.message}", e)
        }

        val result = LottieCompositionFactory.fromJsonStringSync(json, null)
        val comp = result.value
            ?: throw IOException("TGS Lottie 解析失败：${result.exception?.message ?: "未知格式"}")

        val bounds = comp.bounds
        val srcW = max(1, bounds.width())
        val srcH = max(1, bounds.height())
        val targetMax = if (opt.size > 0) opt.size else max(srcW, srcH)
        val scale = targetMax.toFloat() / max(srcW, srcH).toFloat()
        val tw = max(1, (srcW * scale).roundToInt())
        val th = max(1, (srcH * scale).roundToInt())

        val srcFps = if (comp.frameRate > 0f) comp.frameRate else 60f
        val targetFps = min(
            if (opt.fps > 0) opt.fps.toFloat() else srcFps,
            min(srcFps, 50f)
        )
        val step = srcFps / targetFps
        val startFrame = comp.startFrame
        val endFrame = comp.endFrame
        val durMs = max(20, (1000f / targetFps).roundToInt())

        val drawable = LottieDrawable().apply {
            composition = comp
            setBounds(0, 0, srcW, srcH)
        }

        val tmpDir = File(workDir, "tgs_${System.nanoTime()}").apply { mkdirs() }
        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        try {
            val durations = mutableListOf<Int>()
            var f = startFrame
            var idx = 0
            while (f < endFrame - 0.001f && idx < 600) {
                if (opt.whiteBg) {
                    canvas.drawColor(Color.WHITE)
                } else {
                    bmp.eraseColor(Color.TRANSPARENT)
                }
                drawable.frame = f.roundToInt()
                canvas.save()
                canvas.scale(tw.toFloat() / srcW.toFloat(), th.toFloat() / srcH.toFloat())
                drawable.draw(canvas)
                canvas.restore()

                val frameFile = File(tmpDir, String.format(Locale.US, "frame_%04d.png", idx))
                savePng(bmp, frameFile)
                durations.add(durMs)
                f += step
                idx++
            }
            if (durations.isEmpty()) {
                throw IOException("TGS 动画没有可渲染的帧")
            }
            val dst = StickerUtils.uniqueFile(outDir, src.nameWithoutExtension, ".gif")
            encodePngFramesToGif(tmpDir, durations, dst, opt.whiteBg)
            enforceGifSizeCap(dst, opt, workDir)
            return dst
        } finally {
            bmp.recycle()
            tmpDir.deleteRecursively()
        }
    }

    fun convertFile(src: File, outDir: File, opt: ConvertOptions, workDir: File): File {
        outDir.mkdirs()
        return when (src.extension.lowercase(Locale.US)) {
            "webp" -> convertWebp(src, outDir, opt, workDir)
            "webm", "mp4" -> convertVideo(src, outDir, opt, workDir)
            "tgs" -> convertTgs(src, outDir, opt, workDir)
            else -> throw IOException("不支持的格式：.${src.extension}")
        }
    }
}
