package com.tgsticker.converter.core

import android.net.Uri
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.TreeMap
import java.util.concurrent.TimeUnit

/**
 * B 站公开视频解析、便捷登录（扫码/网页Cookie）与音视频下载客户端：
 * - 支持任意分享文案、b23.tv / bili2233.cn 短链、BV 号、av 号
 * - 支持官方 Passport 二维码登录 & WebView 登录后账号验证
 * - 实现官方 WBI 签名访问 playurl
 * - 未登录自动合并 720P 直链 MP4 + DASH 音视频流；登录后自动解锁 1080P / 1080P+ / 1080P60 / 4K
 * - 独立支持纯音频提取（M4A 原声无损封装 / FLAC 无损 / WAV 通用，含曲名与 UP 主元数据标签）
 */
object BilibiliApi {

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    const val MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    const val REFERER = "https://www.bilibili.com/"
    const val MOBILE_LOGIN_URL = "https://passport.bilibili.com/h5-app/passport/login"

    private val MIXIN_KEY_ENC_TAB = intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
        27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
        37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
        22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52
    )

    private val BV_REGEX = Regex("""BV[0-9A-Za-z]{10}""")
    private val AV_REGEX = Regex("""(?i)\bav(\d{4,12})\b""")
    private val SHORT_URL_REGEX = Regex("""https?://(?:b23\.tv|bili2233\.cn|acg\.tv)/[A-Za-z0-9_-]+""")
    private val BILI_URL_REGEX = Regex("""https?://(?:www\.|m\.)?bilibili\.com/video/[^\s\u3000]+""")
    private val WBI_FILTER_REGEX = Regex("""[!'()*]""")

    private val QN_LABELS = mapOf(
        127 to "8K 超高清",
        126 to "杜比视界",
        125 to "HDR 真彩",
        120 to "4K 超清",
        116 to "1080P60 高帧率",
        112 to "1080P+ 高码率",
        80 to "1080P 高清",
        64 to "720P 高清",
        32 to "480P 清晰",
        16 to "360P 流畅"
    )

    private val AUDIO_ID_LABELS = mapOf(
        30251 to "Hi-Res 无损",
        30250 to "杜比全景声",
        30280 to "高音质 192K",
        30232 to "标准音质 132K",
        30216 to "省流音质 64K"
    )

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    @Volatile
    private var cachedMixinKey: String? = null
    @Volatile
    private var cachedMixinAt: Long = 0L

    fun looksLikeBilibiliInput(raw: String): Boolean {
        val text = raw.trim()
        if (text.isEmpty()) return false
        return BV_REGEX.containsMatchIn(text) ||
            SHORT_URL_REGEX.containsMatchIn(text) ||
            BILI_URL_REGEX.containsMatchIn(text) ||
            AV_REGEX.containsMatchIn(text)
    }

    fun extractPreviewLabel(raw: String): String? {
        val text = raw.trim()
        BV_REGEX.find(text)?.let { return it.value }
        SHORT_URL_REGEX.find(text)?.let { return it.value.removePrefix("https://").removePrefix("http://") }
        AV_REGEX.find(text)?.let { return "av${it.groupValues[1]}" }
        return null
    }

    /** 统一规范化 Cookie，兼容纯 SESSDATA 值或完整 Cookie 字符串 */
    fun buildCookieHeader(rawCookie: String): String? {
        val clean = rawCookie.trim()
        if (clean.isEmpty()) return null
        return if (clean.contains("SESSDATA=", ignoreCase = true)) {
            clean
        } else {
            "SESSDATA=$clean"
        }
    }

    /** 从多条 Cookie 字符串里提取核心认证字段，避免无关 Cookie 冗余 */
    fun normalizeAuthCookie(rawCookie: String): String {
        val map = LinkedHashMap<String, String>()
        rawCookie.split(";").forEach { seg ->
            val p = seg.trim()
            val eq = p.indexOf('=')
            if (eq > 0) {
                val k = p.substring(0, eq).trim()
                val v = p.substring(eq + 1).trim()
                if (k in setOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5") && v.isNotEmpty()) {
                    map[k] = v
                }
            }
        }
        return if (map.containsKey("SESSDATA")) {
            map.entries.joinToString("; ") { "${it.key}=${it.value}" }
        } else {
            rawCookie.trim()
        }
    }

    private fun newRequest(url: String, cookie: String = ""): Request {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", REFERER)
            .header("Origin", "https://www.bilibili.com")
        buildCookieHeader(cookie)?.let { builder.header("Cookie", it) }
        return builder.build()
    }

    private fun getJson(url: String, cookie: String = ""): JSONObject {
        client.newCall(newRequest(url, cookie)).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("B 站接口返回 HTTP ${resp.code} ${resp.message}")
            }
            return try {
                JSONObject(body)
            } catch (e: Exception) {
                throw IOException("B 站接口返回内容异常：${body.take(180)}", e)
            }
        }
    }

    // =========================================================================
    // 账号校验 & 官方二维码登录
    // =========================================================================

    /** 查询当前 Cookie 对应的 B 站账号信息（昵称、头像、大会员状态） */
    fun fetchAccountInfo(cookie: String): BiliAccountInfo? {
        if (cookie.isBlank()) return null
        val nav = getJson("https://api.bilibili.com/x/web-interface/nav", cookie)
        val data = nav.optJSONObject("data") ?: return null
        if (!data.optBoolean("isLogin", false)) return null
        val mid = data.optLong("mid", 0L)
        val uname = data.optString("uname", "B站用户")
        val rawFace = data.optString("face", "")
        val face = if (rawFace.startsWith("http://")) "https://" + rawFace.removePrefix("http://") else rawFace
        val isVip = data.optInt("vipStatus", 0) == 1
        val vipLabelText = data.optJSONObject("vip_label")?.optString("text").orEmpty().ifBlank {
            if (isVip) "大会员" else "正式会员"
        }
        return BiliAccountInfo(
            mid = mid,
            uname = uname,
            face = face,
            isVip = isVip,
            vipLabel = vipLabelText
        )
    }

    /** 申请一个 B 站官方 Web 扫码登录会话 */
    fun createQrLogin(): BiliQrSession {
        val json = getJson("https://passport.bilibili.com/x/passport-login/web/qrcode/generate")
        if (json.optInt("code", -1) != 0) {
            throw IOException("获取登录二维码失败：${json.optString("message", "未知错误")}")
        }
        val data = json.getJSONObject("data")
        val url = data.getString("url")
        val key = data.getString("qrcode_key")
        return BiliQrSession(url = url, qrcodeKey = key)
    }

    /** 轮询扫码登录状态，并在登录成功时自动提取 SESSDATA 等认证 Cookie */
    fun pollQrLogin(qrcodeKey: String): BiliQrPollResult {
        val req = newRequest(
            "https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=${encodeUri(qrcodeKey)}"
        )
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return BiliQrPollResult(BiliQrPollStatus.ERROR, "网络返回 HTTP ${resp.code}")
            }
            val json = JSONObject(body)
            val data = json.optJSONObject("data")
                ?: return BiliQrPollResult(BiliQrPollStatus.ERROR, "接口返回缺少 data")
            val code = data.optInt("code", -1)
            return when (code) {
                86101 -> BiliQrPollResult(BiliQrPollStatus.WAITING, "等待 B 站 App 扫码…")
                86090 -> BiliQrPollResult(BiliQrPollStatus.SCANNED, "已扫码，请在 B 站 App 点击「确认登录」")
                86038 -> BiliQrPollResult(BiliQrPollStatus.EXPIRED, "二维码已过期，请点击刷新")
                0 -> {
                    val cookieMap = LinkedHashMap<String, String>()
                    // 优先从 Set-Cookie 提取
                    resp.headers("Set-Cookie").forEach { setCookie ->
                        val pair = setCookie.substringBefore(';').trim()
                        val eq = pair.indexOf('=')
                        if (eq > 0) {
                            val k = pair.substring(0, eq).trim()
                            val v = pair.substring(eq + 1).trim()
                            if (k in setOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5") && v.isNotEmpty()) {
                                cookieMap[k] = v
                            }
                        }
                    }
                    // 兜底从 data.url 查询参数提取
                    val cbUrl = data.optString("url")
                    if (!cookieMap.containsKey("SESSDATA") && cbUrl.isNotBlank()) {
                        runCatching {
                            val uri = Uri.parse(cbUrl)
                            listOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5").forEach { k ->
                                uri.getQueryParameter(k)?.takeIf { it.isNotBlank() }?.let { cookieMap[k] = it }
                            }
                        }
                    }
                    val finalCookie = cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
                    if (!finalCookie.contains("SESSDATA=")) {
                        BiliQrPollResult(BiliQrPollStatus.ERROR, "登录成功但未提取到 SESSDATA，请重试")
                    } else {
                        BiliQrPollResult(BiliQrPollStatus.SUCCESS, "登录成功！", finalCookie)
                    }
                }
                else -> BiliQrPollResult(BiliQrPollStatus.ERROR, data.optString("message", "状态异常($code)"))
            }
        }
    }

    // =========================================================================
    // 视频解析与 WBI 签名
    // =========================================================================

    private fun resolveVideoId(rawInput: String): Pair<String?, Long?> {
        val text = rawInput.trim()
        BV_REGEX.find(text)?.let { return it.value to null }
        AV_REGEX.find(text)?.let { return null to it.groupValues[1].toLongOrNull() }

        val shortUrl = SHORT_URL_REGEX.find(text)?.value
            ?: BILI_URL_REGEX.find(text)?.value
            ?: throw IOException("未识别到有效的 B 站视频链接、BV 号或 b23.tv 短链")

        client.newCall(newRequest(shortUrl)).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            BV_REGEX.find(finalUrl)?.let { return it.value to null }
            AV_REGEX.find(finalUrl)?.let { return null to it.groupValues[1].toLongOrNull() }
            val html = resp.body?.string().orEmpty()
            BV_REGEX.find(html)?.let { return it.value to null }
        }
        throw IOException("短链接未能解析出 BV 号（暂仅支持普通投稿视频，不含番剧/直播）")
    }

    private fun getMixinKey(cookie: String): String {
        val now = System.currentTimeMillis()
        val cached = cachedMixinKey
        if (cached != null && now - cachedMixinAt < 25 * 60 * 1000L) {
            return cached
        }
        val nav = getJson("https://api.bilibili.com/x/web-interface/nav", cookie)
        val wbi = nav.optJSONObject("data")?.optJSONObject("wbi_img")
            ?: throw IOException("获取 B 站 WBI 签名密钥失败")
        val imgKey = wbi.optString("img_url").substringAfterLast('/').substringBefore('.')
        val subKey = wbi.optString("sub_url").substringAfterLast('/').substringBefore('.')
        val raw = imgKey + subKey
        if (raw.length < 64) {
            throw IOException("B 站 WBI 密钥长度异常")
        }
        val sb = StringBuilder(32)
        for (i in 0 until 32) {
            sb.append(raw[MIXIN_KEY_ENC_TAB[i]])
        }
        val key = sb.toString()
        cachedMixinKey = key
        cachedMixinAt = now
        return key
    }

    private fun signWbi(params: Map<String, String>, mixinKey: String): String {
        val sorted = TreeMap<String, String>()
        for ((k, v) in params) {
            sorted[k] = WBI_FILTER_REGEX.replace(v, "")
        }
        sorted["wts"] = (System.currentTimeMillis() / 1000L).toString()

        val query = sorted.entries.joinToString("&") { (k, v) ->
            "${encodeUri(k)}=${encodeUri(v)}"
        }
        val wRid = md5Hex(query + mixinKey)
        return "$query&w_rid=$wRid"
    }

    private fun encodeUri(s: String): String =
        URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun md5Hex(s: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** 解析 B 站视频信息、视频清晰度与独立纯音频轨列表 */
    fun fetchVideoInfo(rawInput: String, cookie: String = "", targetCid: Long? = null): BiliVideoInfo {
        val (bvidIn, aidIn) = resolveVideoId(rawInput)
        val viewUrl = when {
            bvidIn != null -> "https://api.bilibili.com/x/web-interface/view?bvid=$bvidIn"
            aidIn != null -> "https://api.bilibili.com/x/web-interface/view?aid=$aidIn"
            else -> throw IOException("无法解析视频 ID")
        }
        val viewJson = getJson(viewUrl, cookie)
        val code = viewJson.optInt("code", -1)
        if (code != 0) {
            val msg = viewJson.optString("message", "未知错误")
            throw IOException("获取视频信息失败（code=$code）：$msg")
        }
        val data = viewJson.getJSONObject("data")
        val bvid = data.getString("bvid")
        val aid = data.optLong("aid", 0L)
        val title = data.optString("title", bvid)
        val rawPic = data.optString("pic", "")
        val coverUrl = if (rawPic.startsWith("http://")) "https://" + rawPic.removePrefix("http://") else rawPic
        val owner = data.optJSONObject("owner")
        val ownerName = owner?.optString("name", "UP主") ?: "UP主"
        val rawFace = owner?.optString("face", "") ?: ""
        val ownerFace = if (rawFace.startsWith("http://")) "https://" + rawFace.removePrefix("http://") else rawFace
        val stat = data.optJSONObject("stat")
        val viewCount = stat?.optLong("view", 0L) ?: 0L
        val likeCount = stat?.optLong("like", 0L) ?: 0L
        val totalDur = data.optInt("duration", 0)

        val pagesArr = data.optJSONArray("pages")
        val pages = mutableListOf<BiliPage>()
        if (pagesArr != null && pagesArr.length() > 0) {
            for (i in 0 until pagesArr.length()) {
                val p = pagesArr.getJSONObject(i)
                pages.add(
                    BiliPage(
                        page = p.optInt("page", i + 1),
                        cid = p.getLong("cid"),
                        partTitle = p.optString("part").ifBlank { "P${i + 1}" },
                        durationSec = p.optInt("duration", totalDur)
                    )
                )
            }
        } else {
            pages.add(BiliPage(1, data.getLong("cid"), title, totalDur))
        }

        val activeCid = targetCid?.takeIf { cid -> pages.any { it.cid == cid } } ?: pages.first().cid
        val bundle = fetchStreamsForCid(bvid, activeCid, cookie)
        return BiliVideoInfo(
            bvid = bvid,
            aid = aid,
            title = title,
            coverUrl = coverUrl,
            ownerName = ownerName,
            ownerFace = ownerFace,
            durationSec = pages.firstOrNull { it.cid == activeCid }?.durationSec ?: totalDur,
            viewCount = viewCount,
            likeCount = likeCount,
            pages = pages,
            selectedCid = activeCid,
            qualities = bundle.qualities,
            audioOptions = bundle.audioOptions,
            lockedHighQualities = bundle.lockedHighQualities
        )
    }

    /** 获取指定 bvid + cid 的视频清晰度 + 独立音频轨列表 */
    fun fetchStreamsForCid(
        bvid: String,
        cid: Long,
        cookie: String
    ): BiliStreamBundle {
        val mixinKey = getMixinKey(cookie)
        val hasCookie = cookie.trim().isNotEmpty()
        val resultMap = LinkedHashMap<Int, BiliQualityOption>()
        val audioList = mutableListOf<BiliAudioOption>()
        val allAcceptLabels = LinkedHashMap<Int, String>()

        // 1. 拉取 DASH 流（含全部视频画质 + 全档位音轨 + 可选 Hi-Res FLAC）
        val dashQs = signWbi(
            mapOf(
                "bvid" to bvid,
                "cid" to cid.toString(),
                "qn" to "127",
                "fnval" to "4048",
                "fnver" to "0",
                "fourk" to "1"
            ),
            mixinKey
        )
        val dashJson = runCatching {
            getJson("https://api.bilibili.com/x/player/wbi/playurl?$dashQs", cookie)
        }.getOrNull()

        if (dashJson != null && dashJson.optInt("code", -1) == 0) {
            val d = dashJson.optJSONObject("data")
            val accQn = d?.optJSONArray("accept_quality")
            val accDesc = d?.optJSONArray("accept_description")
            if (accQn != null && accDesc != null) {
                for (i in 0 until minOf(accQn.length(), accDesc.length())) {
                    allAcceptLabels[accQn.getInt(i)] = accDesc.getString(i)
                }
            }
            val dash = d?.optJSONObject("dash")

            // 检查 Hi-Res 无损音轨（部分视频且大会员可见）
            val flacAudio = dash?.optJSONObject("flac")?.optJSONObject("audio")
            if (flacAudio != null) {
                val u = flacAudio.optString("baseUrl").ifBlank { flacAudio.optString("base_url") }
                if (u.isNotBlank()) {
                    audioList.add(
                        BiliAudioOption(
                            id = flacAudio.optInt("id", 30251),
                            label = "Hi-Res 无损原音",
                            bandwidth = flacAudio.optLong("bandwidth", 0L),
                            audioUrl = u,
                            backups = extractBackups(flacAudio),
                            isFlac = true
                        )
                    )
                }
            }

            // 标准 DASH 音轨（192K / 132K / 64K）
            val audioArr = dash?.optJSONArray("audio")
            if (audioArr != null && audioArr.length() > 0) {
                val seenIds = HashSet<Int>()
                for (i in 0 until audioArr.length()) {
                    val a = audioArr.getJSONObject(i)
                    val id = a.optInt("id", 0)
                    if (!seenIds.add(id)) continue
                    val u = a.optString("baseUrl").ifBlank { a.optString("base_url") }
                    if (u.isBlank()) continue
                    val bw = a.optLong("bandwidth", 0L)
                    val kbps = (bw / 1000L).coerceAtLeast(32L)
                    val label = AUDIO_ID_LABELS[id] ?: "音频 ${kbps}K"
                    audioList.add(
                        BiliAudioOption(
                            id = id,
                            label = label,
                            bandwidth = bw,
                            audioUrl = u,
                            backups = extractBackups(a),
                            isFlac = false
                        )
                    )
                }
            }

            // 按音质从高到低排序（优先 Hi-Res，其次按 ID/码率降序）
            audioList.sortWith(compareByDescending<BiliAudioOption> { it.isFlac }.thenByDescending { it.id }.thenByDescending { it.bandwidth })
            // 封装 MP4 视频时优先选用标准 AAC 最高音轨（防止 FLAC 封装进 MP4 导致部分安卓播放器静音）
            val bestAacForMp4 = audioList.firstOrNull { !it.isFlac } ?: audioList.firstOrNull()

            val videoArr = dash?.optJSONArray("video")
            if (videoArr != null && videoArr.length() > 0) {
                val byQn = LinkedHashMap<Int, MutableList<JSONObject>>()
                for (i in 0 until videoArr.length()) {
                    val v = videoArr.getJSONObject(i)
                    val id = v.optInt("id", 0)
                    byQn.getOrPut(id) { mutableListOf() }.add(v)
                }
                for ((qn, list) in byQn) {
                    val chosen = list.minByOrNull { codecPriority(it.optString("codecs")) } ?: continue
                    val vUrl = chosen.optString("baseUrl").ifBlank { chosen.optString("base_url") }
                    if (vUrl.isBlank()) continue
                    val codecs = chosen.optString("codecs")
                    val codecTag = when {
                        codecs.startsWith("avc", ignoreCase = true) -> "H.264"
                        codecs.startsWith("hvc", ignoreCase = true) || codecs.startsWith("hev", ignoreCase = true) -> "HEVC"
                        codecs.startsWith("av01", ignoreCase = true) -> "AV1"
                        else -> ""
                    }
                    resultMap[qn] = BiliQualityOption(
                        qn = qn,
                        label = allAcceptLabels[qn] ?: QN_LABELS[qn] ?: "${qn}P",
                        mode = BiliStreamMode.DASH,
                        videoUrl = vUrl,
                        videoBackups = extractBackups(chosen),
                        audioUrl = bestAacForMp4?.audioUrl,
                        audioBackups = bestAacForMp4?.backups.orEmpty(),
                        width = chosen.optInt("width", 0),
                        height = chosen.optInt("height", 0),
                        codecLabel = codecTag
                    )
                }
            }
        }

        // 2. 免登录补齐直链 720P MP4（fnval=1）
        if (!hasCookie || !resultMap.containsKey(64)) {
            val mp4Qs = signWbi(
                mapOf(
                    "bvid" to bvid,
                    "cid" to cid.toString(),
                    "qn" to "64",
                    "fnval" to "1",
                    "fnver" to "0",
                    "fourk" to "0",
                    "platform" to "html5",
                    "high_quality" to "1"
                ),
                mixinKey
            )
            val mp4Json = runCatching {
                getJson("https://api.bilibili.com/x/player/wbi/playurl?$mp4Qs", cookie)
            }.getOrNull()
            if (mp4Json != null && mp4Json.optInt("code", -1) == 0) {
                val d = mp4Json.optJSONObject("data")
                val actualQn = d?.optInt("quality", 64) ?: 64
                val durl = d?.optJSONArray("durl")
                if (durl != null && durl.length() > 0) {
                    val first = durl.getJSONObject(0)
                    val url = first.optString("url")
                    if (url.isNotBlank() && !resultMap.containsKey(actualQn)) {
                        resultMap[actualQn] = BiliQualityOption(
                            qn = actualQn,
                            label = (QN_LABELS[actualQn] ?: "${actualQn}P") + "（直链）",
                            mode = BiliStreamMode.MP4_DIRECT,
                            videoUrl = url,
                            videoBackups = extractBackups(first),
                            audioUrl = null,
                            codecLabel = "MP4"
                        )
                    }
                }
            }
        }

        val sortedQualities = resultMap.values.sortedByDescending { it.qn }
        if (sortedQualities.isEmpty() && audioList.isEmpty()) {
            throw IOException("未能获取到可下载的音视频流（可能是充电专属/大会员限定视频，请先登录 B 站账号后重试）")
        }

        val unlockedQns = resultMap.keys
        val locked = allAcceptLabels.entries
            .filter { (qn, _) -> qn !in unlockedQns && qn >= 80 }
            .sortedByDescending { it.key }
            .map { it.value }

        return BiliStreamBundle(
            qualities = sortedQualities,
            audioOptions = audioList,
            lockedHighQualities = locked
        )
    }

    private fun codecPriority(codecs: String): Int {
        val c = codecs.lowercase()
        return when {
            c.startsWith("avc") -> 0
            c.startsWith("hvc") || c.startsWith("hev") -> 1
            c.startsWith("av01") -> 2
            else -> 3
        }
    }

    private fun extractBackups(obj: JSONObject): List<String> {
        val arr: JSONArray = obj.optJSONArray("backupUrl")
            ?: obj.optJSONArray("backup_url")
            ?: return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val u = arr.optString(i)
            if (u.isNotBlank()) list.add(u)
        }
        return list
    }

    // =========================================================================
    // 下载流与 FFmpeg 无损封装 / 音频导出
    // =========================================================================

    fun downloadStream(
        primaryUrl: String,
        backupUrls: List<String>,
        dst: File,
        cookie: String,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        isCancelled: () -> Boolean
    ) {
        val urls = listOf(primaryUrl) + backupUrls
        var lastErr: Exception? = null
        for (url in urls) {
            if (isCancelled()) throw IOException("任务已取消")
            try {
                dst.parentFile?.mkdirs()
                client.newCall(newRequest(url, cookie)).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("CDN 返回 HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IOException("下载响应体为空")
                    val total = body.contentLength()
                    body.byteStream().use { inp ->
                        dst.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var sum = 0L
                            var lastCb = 0L
                            while (true) {
                                if (isCancelled()) throw IOException("任务已取消")
                                val n = inp.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                sum += n
                                val now = System.currentTimeMillis()
                                if (now - lastCb >= 120L || (total > 0 && sum >= total)) {
                                    lastCb = now
                                    onProgress(sum, total)
                                }
                            }
                        }
                    }
                }
                if (dst.exists() && dst.length() > 0L) return
                throw IOException("下载文件为空")
            } catch (e: Exception) {
                dst.delete()
                if (isCancelled()) throw e
                lastErr = e
            }
        }
        throw lastErr ?: IOException("下载流失败")
    }

    fun downloadCover(coverUrl: String, dst: File) {
        downloadStream(
            primaryUrl = coverUrl,
            backupUrls = emptyList(),
            dst = dst,
            cookie = "",
            onProgress = { _, _ -> },
            isCancelled = { false }
        )
    }

    fun muxDashToMp4(videoFile: File, audioFile: File, outMp4: File) {
        val args = arrayOf(
            "-v", "error", "-y",
            "-i", videoFile.absolutePath,
            "-i", audioFile.absolutePath,
            "-c", "copy",
            "-movflags", "+faststart",
            outMp4.absolutePath
        )
        val session = FFmpegKit.executeWithArguments(args)
        if (!ReturnCode.isSuccess(session.returnCode) || !outMp4.exists() || outMp4.length() == 0L) {
            outMp4.delete()
            val tail = session.allLogsAsString.orEmpty().trim().lines().lastOrNull().orEmpty()
            throw IOException("FFmpeg 音视频封装失败：${tail.ifBlank { "未知错误" }}")
        }
    }

    /** 导出纯音频文件（M4A 无损直出 / FLAC 无损 / WAV 通用），同时写入曲名与 UP 主标签 */
    fun exportAudioFile(
        audioFile: File,
        outFile: File,
        format: BiliAudioFormat,
        title: String,
        artist: String,
        sourceIsFlac: Boolean = false
    ) {
        val args = when (format) {
            BiliAudioFormat.M4A -> {
                if (sourceIsFlac) {
                    arrayOf(
                        "-v", "error", "-y",
                        "-i", audioFile.absolutePath,
                        "-vn", "-c:a", "aac", "-b:a", "256k",
                        "-movflags", "+faststart",
                        "-metadata", "title=$title",
                        "-metadata", "artist=$artist",
                        outFile.absolutePath
                    )
                } else {
                    arrayOf(
                        "-v", "error", "-y",
                        "-i", audioFile.absolutePath,
                        "-vn", "-c:a", "copy",
                        "-movflags", "+faststart",
                        "-metadata", "title=$title",
                        "-metadata", "artist=$artist",
                        outFile.absolutePath
                    )
                }
            }
            BiliAudioFormat.FLAC -> {
                if (sourceIsFlac) {
                    arrayOf(
                        "-v", "error", "-y",
                        "-i", audioFile.absolutePath,
                        "-vn", "-c:a", "copy",
                        "-metadata", "title=$title",
                        "-metadata", "artist=$artist",
                        outFile.absolutePath
                    )
                } else {
                    arrayOf(
                        "-v", "error", "-y",
                        "-i", audioFile.absolutePath,
                        "-vn", "-c:a", "flac",
                        "-metadata", "title=$title",
                        "-metadata", "artist=$artist",
                        outFile.absolutePath
                    )
                }
            }
            BiliAudioFormat.WAV -> arrayOf(
                "-v", "error", "-y",
                "-i", audioFile.absolutePath,
                "-vn", "-c:a", "pcm_s16le",
                "-metadata", "title=$title",
                "-metadata", "artist=$artist",
                outFile.absolutePath
            )
        }

        val session = FFmpegKit.executeWithArguments(args)
        if (!ReturnCode.isSuccess(session.returnCode) || !outFile.exists() || outFile.length() == 0L) {
            outFile.delete()
            if (format == BiliAudioFormat.M4A && !sourceIsFlac) {
                audioFile.copyTo(outFile, overwrite = true)
                return
            }
            val tail = session.allLogsAsString.orEmpty().trim().lines().lastOrNull().orEmpty()
            throw IOException("音频封装/转码失败：${tail.ifBlank { "未知错误" }}")
        }
    }
}
