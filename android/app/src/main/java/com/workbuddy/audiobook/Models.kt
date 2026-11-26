package com.workbuddy.audiobook

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

fun uid(): String = UUID.randomUUID().toString().replace("-", "")

data class NoteEntry(
    var id: String = uid(),
    var type: String = "text",
    var text: String = "",
    var audio: String = "",
    var duration: Int = 0,
    var note: String = "",
    var starred: Boolean = false,
    var createdAt: Long = System.currentTimeMillis()
)

data class Chapter(
    var id: String = uid(),
    var title: String = "第一章",
    var entries: MutableList<NoteEntry> = mutableListOf()
)

data class Book(
    var id: String = uid(),
    var title: String = "",
    var author: String = "",
    var desc: String = "",
    var cover: String = "",
    var imported: Boolean = false,
    var chapters: MutableList<Chapter> = mutableListOf()
)

object Store {
    fun parse(root: JSONObject): MutableList<Book> {
        val out = mutableListOf<Book>()
        val arr = root.optJSONArray("books") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val chapters = mutableListOf<Chapter>()
            val ca = o.optJSONArray("chapters")
            if (ca != null) {
                for (j in 0 until ca.length()) {
                    val co = ca.optJSONObject(j) ?: continue
                    val entries = mutableListOf<NoteEntry>()
                    val ea = co.optJSONArray("entries")
                    if (ea != null) {
                        for (k in 0 until ea.length()) {
                            val eo = ea.optJSONObject(k) ?: continue
                            entries.add(
                                NoteEntry(
                                    id = eo.optString("id", uid()),
                                    type = eo.optString("type", "text"),
                                    text = eo.optString("text", ""),
                                    audio = eo.optString("audio", ""),
                                    duration = eo.optInt("duration", 0),
                                    note = eo.optString("note", ""),
                                    starred = eo.optBoolean("starred", false),
                                    createdAt = eo.optLong("createdAt", System.currentTimeMillis())
                                )
                            )
                        }
                    }
                    chapters.add(Chapter(co.optString("id", uid()), co.optString("title", "未命名章节"), entries))
                }
            }
            out.add(
                Book(
                    id = o.optString("id", uid()),
                    title = o.optString("title", "未命名"),
                    author = o.optString("author", ""),
                    desc = o.optString("desc", ""),
                    cover = o.optString("cover", ""),
                    imported = o.optBoolean("imported", false),
                    chapters = chapters
                )
            )
        }
        return out
    }

    fun toJson(books: List<Book>): JSONObject {
        val root = JSONObject()
        root.put("app", "藤记")
        root.put("version", 2)
        val arr = JSONArray()
        books.forEach { b ->
            val bo = JSONObject()
            bo.put("id", b.id)
            bo.put("title", b.title)
            bo.put("author", b.author)
            bo.put("desc", b.desc)
            bo.put("cover", b.cover)
            bo.put("imported", b.imported)
            val ca = JSONArray()
            b.chapters.forEach { c ->
                val co = JSONObject()
                co.put("id", c.id)
                co.put("title", c.title)
                val ea = JSONArray()
                c.entries.forEach { e ->
                    val eo = JSONObject()
                    eo.put("id", e.id)
                    eo.put("type", e.type)
                    eo.put("text", e.text)
                    eo.put("audio", e.audio)
                    eo.put("duration", e.duration)
                    eo.put("note", e.note)
                    eo.put("starred", e.starred)
                    eo.put("createdAt", e.createdAt)
                    ea.put(eo)
                }
                co.put("entries", ea)
                ca.put(co)
            }
            bo.put("chapters", ca)
            arr.put(bo)
        }
        root.put("books", arr)
        return root
    }

    fun seed(): MutableList<Book> {
        val now = System.currentTimeMillis()
        return mutableListOf(
            Book(
                id = "book-1", title = "慢慢读，慢慢想", author = "林间",
                desc = "关于阅读、时间与自我的一次安静记录。",
                chapters = mutableListOf(
                    Chapter(
                        id = "ch-1-a", title = "第一章",
                        entries = mutableListOf(
                            NoteEntry(id = "e1", type = "text", text = "读到这一段时，忽然觉得慢下来本身也是一种进展。", createdAt = now - 3600000, starred = true),
                            NoteEntry(id = "e2", type = "text", text = "朗读时留意停顿，声音会把意思带得更远。", createdAt = now - 7200000, note = "下次试试更慢的语速。")
                        )
                    )
                )
            ),
            Book(id = "book-2", title = "山与海之间", author = "远行客", desc = "旅行笔记与途中听到的声音。", chapters = mutableListOf(Chapter(title = "第一章"))),
            Book(id = "book-3", title = "给自己的信", author = "佚名", chapters = mutableListOf(Chapter(title = "第一章")))
        )
    }
}
