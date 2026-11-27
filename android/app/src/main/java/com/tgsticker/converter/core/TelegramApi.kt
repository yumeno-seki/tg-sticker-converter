package com.tgsticker.converter.core

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

class TelegramApi(
    rawToken: String,
    rawProxy: String = ""
) {
    private val token = rawToken.trim()
    val proxyDesc: String
    private val client: OkHttpClient

    init {
        val builder = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)

        val p = rawProxy.trim()
        if (p.isNotEmpty()) {
            val normalized = if ("://" in p) p else "http://$p"
            if (normalized.lowercase().startsWith("socks")) {
                throw IllegalArgumentException(
                    "手动代理暂不支持 SOCKS（$normalized）。\n" +
                        "提示：手机开启 Clash / v2rayNG 等 VPN 模式时，直接留空代理地址即可自动走代理；" +
                        "如需手动填写，请填写 HTTP 端口（如 127.0.0.1:7890）。"
                )
            }
            val uri = try {
                URI(normalized)
            } catch (e: Exception) {
                throw IllegalArgumentException("代理地址格式无效：$p（示例：127.0.0.1:7890）", e)
            }
            val host = uri.host ?: throw IllegalArgumentException("代理地址缺少主机名：$p")
            val port = if (uri.port > 0) uri.port else 8080
            builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port)))
            proxyDesc = "手动 HTTP 代理 $host:$port"
        } else {
            proxyDesc = "系统网络 / 手机 VPN"
        }

        client = builder.build()
    }

    private fun formatNetError(e: Exception): String {
        return when (e) {
            is SSLException ->
                "SSL/TLS 连接失败（$proxyDesc），请检查代理节点是否正常或手机系统时间 | 详情: ${e.message}"
            is SocketTimeoutException ->
                "连接 Telegram 超时（$proxyDesc），中国大陆网络请先开启手机代理（VPN）或检查节点是否可用 | 详情: ${e.message}"
            is ConnectException ->
                "网络连接被拒绝（$proxyDesc），请确认代理已启动且端口号正确 | 详情: ${e.message}"
            is UnknownHostException ->
                "无法解析 api.telegram.org（$proxyDesc），请检查手机网络或代理连接 | 详情: ${e.message}"
            else ->
                "网络请求失败（$proxyDesc）| 详情: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    private fun apiCall(method: String, params: Map<String, String> = emptyMap()): JSONObject {
        val sb = StringBuilder("https://api.telegram.org/bot$token/$method")
        if (params.isNotEmpty()) {
            sb.append("?")
            sb.append(
                params.entries.joinToString("&") { (k, v) ->
                    "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
                }
            )
        }
        val req = Request.Builder()
            .url(sb.toString())
            .header("User-Agent", "TGStickerConverterAndroid/1.0")
            .build()

        val resp = try {
            client.newCall(req).execute()
        } catch (e: Exception) {
            throw IOException(formatNetError(e), e)
        }

        resp.use { r ->
            val body = r.body?.string().orEmpty()
            val json = try {
                JSONObject(body)
            } catch (e: Exception) {
                throw IOException("Telegram API 返回异常（HTTP ${r.code} ${r.message}）：${body.take(200)}", e)
            }

            if (!json.optBoolean("ok", false)) {
                val desc = json.optString("description", body)
                val friendly = when {
                    "Unauthorized" in desc ->
                        "Bot Token 无效（$desc），请检查是否完整复制"
                    "Not Found" in desc && method != "getStickerSet" ->
                        "Bot Token 格式有误或不存在（$desc），请检查是否复制完整"
                    "STICKERSET_INVALID" in desc ->
                        "贴纸包不存在或已失效（$desc），请核对贴纸包链接"
                    else -> desc
                }
                throw IOException(friendly)
            }
            return json.getJSONObject("result")
        }
    }

    fun getMe(): String {
        val res = apiCall("getMe")
        return res.optString("username", "unknown_bot")
    }

    fun getStickerSet(name: String): StickerPack {
        val res = apiCall("getStickerSet", mapOf("name" to name))
        val title = res.optString("title").ifBlank { name }
        val arr = res.getJSONArray("stickers")
        val items = ArrayList<StickerItem>(arr.length())
        for (i in 0 until arr.length()) {
            val st = arr.getJSONObject(i)
            val isAnim = st.optBoolean("is_animated", false)
            val isVideo = st.optBoolean("is_video", false)
            val kind = when {
                isAnim -> StickerKind.ANIMATED_TGS
                isVideo -> StickerKind.VIDEO_WEBM
                else -> StickerKind.STATIC_WEBP
            }
            val thumbObj = st.optJSONObject("thumbnail") ?: st.optJSONObject("thumb")
            val thumbId = thumbObj?.optString("file_id")?.takeIf { it.isNotBlank() }
                ?: if (kind == StickerKind.STATIC_WEBP) st.getString("file_id") else null
            items.add(
                StickerItem(
                    index = i + 1,
                    fileId = st.getString("file_id"),
                    thumbFileId = thumbId,
                    emoji = st.optString("emoji", ""),
                    kind = kind
                )
            )
        }
        return StickerPack(name = name, title = title, stickers = items)
    }

    fun downloadFile(fileId: String, dst: File, retries: Int = 1): File {
        val info = apiCall("getFile", mapOf("file_id" to fileId))
        val filePath = info.getString("file_path")
        val url = "https://api.telegram.org/file/bot$token/$filePath"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "TGStickerConverterAndroid/1.0")
            .build()

        var lastErr: Exception? = null
        for (attempt in 0..retries) {
            try {
                dst.parentFile?.mkdirs()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) {
                        throw IOException("下载文件失败：HTTP ${r.code} ${r.message}")
                    }
                    val stream = r.body?.byteStream() ?: throw IOException("下载返回内容为空")
                    dst.outputStream().use { out ->
                        stream.copyTo(out)
                    }
                }
                if (dst.exists() && dst.length() > 0) return dst
                throw IOException("下载的文件为空")
            } catch (e: Exception) {
                dst.delete()
                lastErr = if (e is IOException && e.message?.contains(proxyDesc) == true) {
                    e
                } else if (e is IOException && e.message?.startsWith("下载") == true) {
                    e
                } else {
                    IOException(formatNetError(e), e)
                }
                if (attempt < retries) {
                    Thread.sleep(600)
                }
            }
        }
        throw lastErr ?: IOException("下载失败")
    }
}
