package dev.orbit.launcher.install

import dev.orbit.launcher.BuildConfig
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class UpdateInfo(val code: Int, val name: String, val url: String, val sha256: String, val notes: String)

/** Канал обновлений: CI кладёт сюда каждую сборку ветки dev */
object Updater {

    private const val FEED = "https://github.com/CoreQQ/orbit-launcher/releases/download/live/version.json"

    /** null — установлена последняя версия. Нет сети или файла — исключение. */
    suspend fun check(): UpdateInfo? {
        val o = JSONObject(Downloader.fetchText(FEED))
        val info = UpdateInfo(
            code = o.getInt("code"),
            name = o.getString("name"),
            url = o.getString("url"),
            sha256 = o.getString("sha256"),
            notes = o.optString("notes").trim(),
        )
        require(info.url.startsWith("https://")) { "небезопасная ссылка" }
        return info.takeIf { it.code > BuildConfig.VERSION_CODE }
    }

    fun matches(file: File, sha256: String): Boolean {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }.equals(sha256, ignoreCase = true)
    }
}
