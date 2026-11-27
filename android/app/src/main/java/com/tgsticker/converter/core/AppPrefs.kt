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

    fun toConvertOptions(): ConvertOptions = ConvertOptions(
        size = sizeOption.toIntOrNull() ?: 0,
        fps = fpsOption.toIntOrNull() ?: 0,
        whiteBg = whiteBg
    )
}
