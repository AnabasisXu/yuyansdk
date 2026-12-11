package com.yuyan.imemodule.manager

import android.os.Build
import androidx.preference.PreferenceManager
import com.yuyan.imemodule.BuildConfig
import com.yuyan.imemodule.R
import com.yuyan.imemodule.application.Launcher
import com.yuyan.imemodule.database.DataBaseKT
import com.yuyan.imemodule.database.entry.Clipboard
import com.yuyan.imemodule.database.entry.SkbFun
import com.yuyan.imemodule.prefs.AppPrefs
import com.yuyan.imemodule.utils.errorRuntime
import com.yuyan.imemodule.utils.extract
import com.yuyan.imemodule.utils.withTempDir
import com.yuyan.imemodule.utils.versionCodeCompat
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.encodeToStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonPrimitive
import com.yuyan.inputmethod.PhraseStore
import com.yuyan.inputmethod.core.Rime
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream

/**
 * 用户配置导出/导入。
 *
 * 新格式是单个 JSON 文件，包含偏好、工具栏顺序、剪贴板和常用语。
 * 旧版 zip（shared_prefs + databases + external）仍可导入。
 */
object UserDataManager {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    data class Metadata(
        val packageName: String,
        val versionCode: Long,
        val versionName: String,
        val exportTime: Long,
        val format: String = "yuyan-config/1"
    )

    @Serializable
    data class PrefEntry(val key: String, val type: String, val value: JsonElement)

    @Serializable
    data class ToolbarEntry(val name: String, val isKeep: Int, val position: Int)

    @Serializable
    data class ClipboardEntry(val content: String, val isKeep: Int, val time: Long)

    @Serializable
    data class PhraseEntry(val codes: List<String>, val content: String, val keep: Boolean)

    @Serializable
    data class Config(
        val metadata: Metadata,
        val prefs: List<PrefEntry> = emptyList(),
        val toolbar: List<ToolbarEntry> = emptyList(),
        val clipboard: List<ClipboardEntry> = emptyList(),
        val phrases: List<PhraseEntry> = emptyList(),
    )

    private val sharedPrefsDir = File(Launcher.instance.context.applicationInfo.dataDir, "shared_prefs")
    private val dataBasesDir = File(Launcher.instance.context.applicationInfo.dataDir, "databases")
    private val externalDir = Launcher.instance.context.getExternalFilesDir(null)!!

    @OptIn(ExperimentalSerializationApi::class)
    fun export(dest: OutputStream, timestamp: Long = System.currentTimeMillis()): Result<Unit> = runCatching {
        val context = Launcher.instance.context
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val prefEntries = ArrayList<PrefEntry>()
        for ((key, value) in prefs.all) {
            if (value == null) continue
            prefEntries.add(PrefEntry(key, prefType(value), prefValue(value)))
        }
        val dao = DataBaseKT.instance.skbFunDao()
        val toolbar = ArrayList<ToolbarEntry>()
        dao.getALlBarMenu().forEach { toolbar.add(ToolbarEntry(it.name, it.isKeep, it.position)) }
        dao.getAllMenu().forEach { toolbar.add(ToolbarEntry(it.name, it.isKeep, it.position)) }
        val clipboard = ArrayList<ClipboardEntry>()
        DataBaseKT.instance.clipboardDao().getAll().forEach {
            clipboard.add(ClipboardEntry(it.content, it.isKeep, it.time))
        }
        val phrases = ArrayList<PhraseEntry>()
        Rime.getInstance()
        PhraseStore.list().forEach { phrases.add(PhraseEntry(it.codes, it.content, it.keep)) }
        val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val config = Config(
            metadata = Metadata(
                pkgInfo.packageName,
                pkgInfo.versionCodeCompat,
                BuildConfig.versionName,
                timestamp
            ),
            prefs = prefEntries,
            toolbar = toolbar,
            clipboard = clipboard,
            phrases = phrases
        )
        json.encodeToStream(config, dest)
    }

    private fun prefType(value: Any): String = when (value) {
        is Boolean -> "boolean"
        is Int -> "int"
        is Long -> "long"
        is Float -> "float"
        is String -> "string"
        is Set<*> -> "string_set"
        else -> "string"
    }

    private fun prefValue(value: Any): JsonElement = when (value) {
        is Boolean -> JsonPrimitive(value)
        is Int -> JsonPrimitive(value)
        is Long -> JsonPrimitive(value)
        is Float -> JsonPrimitive(value)
        is String -> JsonPrimitive(value)
        is Set<*> -> buildJsonArray { value.filterIsInstance<String>().forEach { add(JsonPrimitive(it)) } }
        else -> JsonPrimitive(value.toString())
    }

    /** 读文件头判断格式：zip 以 PK\x03\x04 开头，其余按 JSON 处理。 */
    fun import(src: InputStream): Result<Metadata> = runCatching {
        val input = if (src is BufferedInputStream) src else BufferedInputStream(src)
        input.mark(8)
        val head = ByteArray(4)
        val read = input.read(head)
        input.reset()
        val isZip = read == 4 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()
        if (isZip) importLegacyZip(input) else importJson(input)
    }

    private fun importJson(src: InputStream): Metadata {
        val config = json.decodeFromString<Config>(src.bufferedReader().readText())
        val prefs = PreferenceManager.getDefaultSharedPreferences(Launcher.instance.context)
        prefs.edit().apply {
            config.prefs.forEach { entry ->
                when (entry.type) {
                    "boolean" -> putBoolean(entry.key, entry.value.jsonPrimitive.boolean)
                    "int" -> putInt(entry.key, entry.value.jsonPrimitive.content.toInt())
                    "long" -> putLong(entry.key, entry.value.jsonPrimitive.content.toLong())
                    "float" -> putFloat(entry.key, entry.value.jsonPrimitive.content.toFloat())
                    "string_set" -> putStringSet(
                        entry.key,
                        (entry.value as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }?.toSet().orEmpty()
                    )
                    else -> putString(entry.key, entry.value.jsonPrimitive.content)
                }
            }
        }.apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            AppPrefs.getInstance().syncToDeviceEncryptedStorage()
        }

        val dao = DataBaseKT.instance.skbFunDao()
        dao.deleteAll()
        config.toolbar.forEach { dao.insert(SkbFun(name = it.name, isKeep = it.isKeep, position = it.position)) }
        SkbMenuOrderManager.invalidate()

        val clipboardDao = DataBaseKT.instance.clipboardDao()
        clipboardDao.deleteAll()
        config.clipboard.forEach {
            clipboardDao.insert(Clipboard(content = it.content, isKeep = it.isKeep, time = it.time))
        }

        Rime.getInstance()
        Rime.clearPhrases()
        config.phrases.filter { it.codes.isNotEmpty() && it.content.isNotEmpty() }.forEach {
            Rime.addPhrase(it.codes.joinToString(","), it.content, it.keep)
        }

        return config.metadata
    }

    private fun copyDir(source: File, target: File) {
        val exists = source.exists()
        val isDir = source.isDirectory
        if (exists && isDir) {
            source.copyRecursively(target, overwrite = true)
        } else {
            source.toString()
        }
    }

    private fun importLegacyZip(src: InputStream): Metadata = runCatching {
        ZipInputStream(src).use { zipStream ->
            withTempDir { tempDir ->
                val metadataFile = zipStream.extract(tempDir).find { it.name == "metadata.json" }
                    ?: errorRuntime(R.string.exception_user_data_metadata)
                val metadata = json.decodeFromString<Metadata>(metadataFile.readText())
                copyDir(File(tempDir, "shared_prefs"), sharedPrefsDir)
                copyDir(File(tempDir, "databases"), dataBasesDir)
                copyDir(File(tempDir, "external"), externalDir)
                metadata
            }
        }
    }.getOrThrow()
}
