package com.workbuddy.audiobook

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 与 Web 原型 createBackupBlob / restoreFromBytes 二进制兼容的备份格式。 */
object BackupZip {

    data class Built(val bytes: ByteArray, val stamp: String, val count: Int)

    fun stamp(): String = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    fun backupFileName(stamp: String = stamp()): String {
        val time = SimpleDateFormat("HHmmss", Locale.getDefault()).format(Date())
        return "audiobook-backup_${stamp}_${time}_${System.currentTimeMillis().toString().takeLast(4)}.zip"
    }

    fun sortKey(name: String): String {
        val m = Regex("audiobook-backup_(\\d{4}-\\d{2}-\\d{2})_(\\d{6})_(\\d{4})\\.zip", RegexOption.IGNORE_CASE)
            .find(name) ?: return "0000000000000000"
        return m.groupValues[1].replace("-", "") + m.groupValues[2] + m.groupValues[3]
    }

    fun mimeFor(name: String): String = when {
        name.endsWith(".wav", true) -> "audio/wav"
        name.endsWith(".webm", true) -> "audio/webm"
        name.endsWith(".mp3", true) -> "audio/mpeg"
        name.endsWith(".3gp", true) -> "audio/3gpp"
        name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) -> "image/jpeg"
        name.endsWith(".png", true) -> "image/png"
        else -> "application/octet-stream"
    }

    fun dataUrl(bytes: ByteArray, mime: String): String =
        "data:$mime;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}"

    fun bytesOf(dataUrl: String): ByteArray? = try {
        val comma = dataUrl.indexOf(',')
        if (comma < 0) null else Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
    } catch (e: Exception) { null }

    fun audioExt(url: String): String = when {
        url.contains("wav", true) -> "wav"
        url.contains("mpeg", true) -> "mp3"
        url.contains("3gpp", true) -> "3gp"
        else -> "webm"
    }

    fun imageExt(url: String): String = when {
        url.contains("png", true) -> "png"
        else -> "jpg"
    }

    fun zip(files: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            files.forEach { (name, bytes) ->
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val files = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                files[e.name] = z.readBytes()
                z.closeEntry()
            }
        }
        return files
    }

    /** 生成完整备份：data.json + covers/ + audio/，与 Web 原型字段一致。 */
    fun create(books: List<Book>): Built {
        val files = mutableListOf<Pair<String, ByteArray>>()
        val arr = JSONArray()
        books.forEach { b ->
            val bo = JSONObject().apply {
                put("id", b.id)
                put("title", b.title)
                put("author", b.author)
                put("desc", b.desc)
                put("imported", b.imported)
            }
            if (b.cover.startsWith("data:image/")) {
                val name = "covers/${b.id}.${imageExt(b.cover)}"
                bytesOf(b.cover)?.let { files += name to it; bo.put("coverFile", name) }
            } else if (b.cover.isNotBlank()) {
                bo.put("cover", b.cover)
            }
            val ca = JSONArray()
            b.chapters.forEach { c ->
                val co = JSONObject().apply { put("id", c.id); put("title", c.title) }
                val ea = JSONArray()
                c.entries.forEach { e ->
                    val eo = JSONObject().apply {
                        put("id", e.id); put("type", e.type); put("text", e.text)
                        put("duration", e.duration); put("note", e.note)
                        put("starred", e.starred); put("createdAt", e.createdAt)
                    }
                    if (e.audio.startsWith("data:audio/")) {
                        val name = "audio/${e.id}.${audioExt(e.audio)}"
                        bytesOf(e.audio)?.let { files += name to it; eo.put("audioFile", name) }
                    } else if (e.audio.isNotBlank()) {
                        eo.put("audio", e.audio)
                    }
                    ea.put(eo)
                }
                co.put("entries", ea)
                ca.put(co)
            }
            bo.put("chapters", ca)
            arr.put(bo)
        }
        val data = JSONObject().apply {
            put("app", "藤记")
            put("version", 2)
            put(
                "exportedAt",
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }.format(Date())
            )
            put("books", arr)
        }
        files.add(0, "data.json" to data.toString(2).toByteArray(Charsets.UTF_8))
        return Built(zip(files), stamp(), files.size)
    }

    /** 把 GitHub Contents API 的 base64 JSON 响应还原成 ZIP 字节。 */
    fun decodeGithubContent(bytes: ByteArray): ByteArray {
        if (bytes.size > 1 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) return bytes
        val text = String(bytes, Charsets.UTF_8)
        return try {
            val o = JSONObject(text)
            if (o.optString("encoding") == "base64" && o.has("content")) {
                Base64.decode(o.getString("content").replace(Regex("\\s"), ""), Base64.DEFAULT)
            } else bytes
        } catch (e: Exception) { bytes }
    }

    /**
     * 导入：支持 Web 完整备份 ZIP、GitHub base64 JSON、旧版纯 data.json。
     * 语义与 Web 一致：新增书到书架，ID 冲突时分配新 ID，不覆盖已有数据。
     */
    fun restore(bytes: ByteArray, existing: List<Book>): List<Book> {
        var raw = decodeGithubContent(bytes)
        var files = emptyMap<String, ByteArray>()
        if (raw.size > 1 && raw[0] == 'P'.code.toByte() && raw[1] == 'K'.code.toByte()) {
            files = unzip(raw)
            raw = files["data.json"] ?: throw IllegalArgumentException("备份 ZIP 中缺少 data.json，文件可能已损坏")
        }
        val json = try {
            JSONObject(String(raw, Charsets.UTF_8))
        } catch (e: Exception) {
            throw IllegalArgumentException("备份中的 data.json 无法解析，文件可能已损坏")
        }
        hydrate(json, files)
        val parsed = Store.parse(json)
        if (parsed.isEmpty()) throw IllegalArgumentException("备份中没有书籍数据")
        val used = existing.map { it.id }.toMutableSet()
        parsed.forEach { b ->
            if (used.contains(b.id)) b.id = uid()
            used += b.id
            b.imported = true
            if (b.chapters.isEmpty()) b.chapters += Chapter()
        }
        return parsed
    }

    private fun hydrate(json: JSONObject, files: Map<String, ByteArray>) {
        if (files.isEmpty()) return
        val arr = json.optJSONArray("books") ?: return
        for (i in 0 until arr.length()) {
            val bo = arr.optJSONObject(i) ?: continue
            val coverFile = bo.optString("coverFile", "")
            if (coverFile.isNotBlank()) {
                files[coverFile]?.let { bo.put("cover", dataUrl(it, mimeFor(coverFile))) }
            }
            val ca = bo.optJSONArray("chapters") ?: continue
            for (j in 0 until ca.length()) {
                val co = ca.optJSONObject(j) ?: continue
                val ea = co.optJSONArray("entries") ?: continue
                for (k in 0 until ea.length()) {
                    val eo = ea.optJSONObject(k) ?: continue
                    val audioFile = eo.optString("audioFile", "")
                    if (audioFile.isNotBlank()) {
                        files[audioFile]?.let { eo.put("audio", dataUrl(it, mimeFor(audioFile))) }
                    }
                }
            }
        }
    }

    /** 单书录音 ZIP：音频文件 + TSV 文字索引（与 Web 原型一致）。 */
    fun audioZip(book: Book): Pair<ByteArray, Int> {
        val files = mutableListOf<Pair<String, ByteArray>>()
        val manifest = mutableListOf<String>()
        var seq = 0
        book.chapters.forEachIndexed { ci, c ->
            c.entries.forEach { e ->
                if (e.audio.isBlank()) return@forEach
                val bytes = bytesOf(e.audio) ?: return@forEach
                seq++
                val name = "audio/${String.format("%02d", ci + 1)}_${String.format("%03d", seq)}.${audioExt(e.audio)}"
                files += name to bytes
                val kind = if (e.type == "thought") "感想录音" else "朗读录音"
                manifest += listOf(
                    name, c.title,
                    SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(Date(e.createdAt)),
                    String.format("%02d:%02d", e.duration / 60, e.duration % 60),
                    kind,
                    e.text.removePrefix("朗读·").removePrefix("感想·").removePrefix("录音·").trim()
                ).joinToString("\t")
            }
        }
        files += "索引.txt" to ("\uFEFF" + manifest.joinToString("\n")).toByteArray(Charsets.UTF_8)
        return zip(files) to seq
    }
}
