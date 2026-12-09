package com.tgsticker.converter.core

import android.content.Context

class AppPrefs(context: Context) {
    private val sp = context.getSharedPreferences("tg_sticker_prefs", Context.MODE_PRIVATE)

    var token: String
        get() = sp.getString("token", "") ?: ""
        set(v) = sp.edit().putString("token", v).apply()

    var rememberToken: Boolean
        get() = sp.getBoolean("remember_token", true)
        set(v) = sp.edit().putBoolean("remember_token", v).apply()

    var proxy: String
        get() = sp.getString("proxy", "") ?: ""
        set(v) = sp.edit().putString("proxy", v).apply()

    var sizeOption: String
        get() = sp.getString("size", "300") ?: "300"
        set(v) = sp.edit().putString("size", v).apply()

    var fpsOption: String
        get() = sp.getString("fps", "15") ?: "15"
        set(v) = sp.edit().putString("fps", v).apply()

    var whiteBg: Boolean
        get() = sp.getBoolean("white_bg", false)
        set(v) = sp.edit().putBoolean("white_bg", v).apply()

    /** 微信动图体积自动压制上限（KB）：0=不限，500=≤500KB，1024=≤1MB */
    var maxGifSizeKb: Int
        get() = sp.getInt("max_gif_size_kb", 0)
        set(v) = sp.edit().putInt("max_gif_size_kb", v).apply()

    var keepRaw: Boolean
        get() = sp.getBoolean("keep_raw", false)
        set(v) = sp.edit().putBoolean("keep_raw", v).apply()

    /** 自定义图片保存目录的 SAF tree URI，留空则保存到系统相册 Pictures/TG贴纸转换/ */
    var customImageDirUri: String
        get() = sp.getString("custom_image_dir_uri", "") ?: ""
        set(v) = sp.edit().putString("custom_image_dir_uri", v).apply()

    /** 自定义原始文件保存目录的 SAF tree URI，留空则保存到 Download/TG贴纸原始文件/ */
    var customRawDirUri: String
        get() = sp.getString("custom_raw_dir_uri", "") ?: ""
        set(v) = sp.edit().putString("custom_raw_dir_uri", v).apply()

    /** B 站登录 Cookie（通过内置网页登录/扫码登录自动写入，或手动粘贴 SESSDATA） */
    var biliSessdata: String
        get() = sp.getString("bili_sessdata", "") ?: ""
        set(v) = sp.edit().putString("bili_sessdata", v).apply()

    /** 自定义 B 站视频保存目录的 SAF tree URI，留空则保存到 Movies/B站下载/视频/ */
    var customVideoDirUri: String
        get() = sp.getString("custom_video_dir_uri", "") ?: ""
        set(v) = sp.edit().putString("custom_video_dir_uri", v).apply()

    /** 自定义 B 站音频保存目录的 SAF tree URI，留空则保存到 Music/B站下载/音频/ */
    var customAudioDirUri: String
        get() = sp.getString("custom_audio_dir_uri", "") ?: ""
        set(v) = sp.edit().putString("custom_audio_dir_uri", v).apply()

    /** 缓存已登录 B 站账号展示信息 */
    var biliUserMid: Long
        get() = sp.getLong("bili_user_mid", 0L)
        set(v) = sp.edit().putLong("bili_user_mid", v).apply()

    var biliUserName: String
        get() = sp.getString("bili_user_name", "") ?: ""
        set(v) = sp.edit().putString("bili_user_name", v).apply()

    var biliUserFace: String
        get() = sp.getString("bili_user_face", "") ?: ""
        set(v) = sp.edit().putString("bili_user_face", v).apply()

    var biliUserVip: Boolean
        get() = sp.getBoolean("bili_user_vip", false)
        set(v) = sp.edit().putBoolean("bili_user_vip", v).apply()

    var biliUserVipLabel: String
        get() = sp.getString("bili_user_vip_label", "") ?: ""
        set(v) = sp.edit().putString("bili_user_vip_label", v).apply()

    fun saveBiliAccount(info: BiliAccountInfo?) {
        if (info == null) {
            sp.edit()
                .remove("bili_user_mid")
                .remove("bili_user_name")
                .remove("bili_user_face")
                .remove("bili_user_vip")
                .remove("bili_user_vip_label")
                .apply()
        } else {
            sp.edit()
                .putLong("bili_user_mid", info.mid)
                .putString("bili_user_name", info.uname)
                .putString("bili_user_face", info.face)
                .putBoolean("bili_user_vip", info.isVip)
                .putString("bili_user_vip_label", info.vipLabel)
                .apply()
        }
    }

    fun loadCachedBiliAccount(): BiliAccountInfo? {
        if (biliSessdata.isBlank() || biliUserName.isBlank()) return null
        return BiliAccountInfo(
            mid = biliUserMid,
            uname = biliUserName,
            face = biliUserFace,
            isVip = biliUserVip,
            vipLabel = biliUserVipLabel
        )
    }

    fun toConvertOptions(): ConvertOptions = ConvertOptions(
        size = sizeOption.toIntOrNull() ?: 0,
        fps = fpsOption.toIntOrNull() ?: 0,
        whiteBg = whiteBg,
        maxGifSizeKb = maxGifSizeKb
    )
}
