package com.workbuddy.audiobook

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen { SHELF, FORM, CHAPTERS, DETAIL, SETTINGS }

data class SheetOpt(val title: String, val sub: String = "", val click: () -> Unit)

sealed class SheetState {
    data object None : SheetState()
    data class Prompt(
        val title: String, val initial: String, val multiline: Boolean,
        val onSave: (String) -> Unit,
        val deletable: Boolean = false,
        val onDelete: (() -> Unit)? = null
    ) : SheetState()
    data class Options(
        val title: String, val options: List<SheetOpt>, val hint: String = "",
        val showClose: Boolean = true
    ) : SheetState()
    data object Search : SheetState()
    data class Help(val lines: List<String>) : SheetState()
    data class GithubConfig(val mode: String) : SheetState()
    data class WebdavConfig(val mode: String) : SheetState()
    data class RepoList(val repos: List<String>, val mode: String = "backup") : SheetState()
    data object Speed : SheetState()
    data class EntryActions(val entry: NoteEntry) : SheetState()
}

data class ConfirmState(
    val title: String, val message: String,
    val okLabel: String = "确定", val cancelLabel: String = "取消",
    val onOk: () -> Unit, val onCancel: () -> Unit = {}
)

data class ToastState(
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val id: Long = 0L
)

data class CloudProgress(
    val stage: String, val message: String,
    val running: Boolean = true, val error: Boolean = false
)

data class SearchHit(
    val title: String, val sub: String,
    val bookId: String, val chapterId: String? = null, val entryId: String? = null
)

/** Activity 侧提供系统能力：权限、SAF、图片选择。 */
interface UiBridge {
    fun pickImage()
    fun createDocument(name: String, mime: String, tag: String)
    fun openDocument()
    fun requestRecordPermissions()
}

class AppViewModel(private val app: Application) : AndroidViewModel(app) {

    var bridge: UiBridge? = null

    private val _tick = MutableStateFlow(0)
    val tick: StateFlow<Int> = _tick

    private val _sheet = MutableStateFlow<SheetState>(SheetState.None)
    val sheet: StateFlow<SheetState> = _sheet

    private val _confirm = MutableStateFlow<ConfirmState?>(null)
    val confirm: StateFlow<ConfirmState?> = _confirm

    private val _cloudProgress = MutableStateFlow<CloudProgress?>(null)
    val cloudProgress: StateFlow<CloudProgress?> = _cloudProgress

    private val _toast = MutableStateFlow<ToastState?>(null)
    val toastState: StateFlow<ToastState?> = _toast
    private var toastSeq = 0

    private val _recSeconds = MutableStateFlow(0)
    val recSeconds: StateFlow<Int> = _recSeconds

    private val _detailScrolled = MutableStateFlow(false)
    val detailScrolled: StateFlow<Boolean> = _detailScrolled

    fun setDetailScrolled(v: Boolean) { _detailScrolled.value = v }

    private val configStore = CloudConfigStore(app)
    private val _ghCfg = MutableStateFlow(configStore.github())
    val ghCfg: StateFlow<GithubCfg> = _ghCfg
    private val _davCfg = MutableStateFlow(configStore.dav())
    val davCfg: StateFlow<DavCfg> = _davCfg

    var books: MutableList<Book> = mutableListOf()
        private set
    var screen: Screen = Screen.SHELF
        private set
    private val backStack = mutableListOf<Screen>()

    var currentBookId: String? = null
        private set
    var currentChapterId: String? = null
        private set
    var editingBookId: String? = null
        private set

    var editMode = false
        private set
    var chapterManage = false
        private set
    var detailEdit = false
        private set
    var starOnly = false
        private set
    val selected = mutableSetOf<String>()
    var focusEntryId: String? = null
        private set

    var playingId: String? = null
        private set
    var audioPaused = false
        private set
    var playbackRate = 1f
        private set
    var lastPosition = 0
        private set
    var lastDuration = 0
        private set
    var recording = false
        private set
    var recordingKind = "read"
        private set
    var activeAction = "read"
        private set
    var draftCover = ""
        private set

    private var recStartedAt = 0L
    private var timerJob: Job? = null
    private val dataFile get() = File(app.filesDir, "data.json")
    private val pendingWrites = mutableMapOf<String, ByteArray>()
    private val audioCache = mutableMapOf<String, File>()
    private var progressSeq = 0
    private var backupReminderShown = false

    init {
        books = try {
            if (dataFile.exists()) Store.parse(JSONObject(dataFile.readText())) else Store.seed()
        } catch (e: Exception) {
            Store.seed()
        }
        if (!dataFile.exists()) persist()
    }

    /**
     * 备份提醒以「用户开始使用」或「上次备份」为计时起点，满 7 天才提示；
     * 全新安装且尚未产生任何用户数据时（只有预置示例）不提示。
     */
    private fun maybeBackupReminder() {
        if (backupReminderShown) return
        val last = configStore.lastBackupAt()
        val used = configStore.usageStartAt()
        val base = if (last > 0L) last else used
        if (base == 0L || System.currentTimeMillis() - base <= 7 * 86400000L) return
        backupReminderShown = true
        toastWithAction("距上次备份已超过 7 天", "去备份") { backupMenu("backup") }
    }

    // ---------- 基础状态 ----------

    private fun refresh() { _tick.value++ }

    private fun persist() {
        try {
            dataFile.writeText(Store.toJson(books).toString())
        } catch (e: Exception) {
            toast("保存失败，请检查存储空间")
        }
    }

    /** 任何用户数据变更都视为「开始使用」，记录一次计时起点（仅首次生效）。 */
    private fun commit() {
        configStore.markUsageStart()
        persist()
        refresh()
    }

    fun toast(msg: String) = showToast(msg, null, null, 2200L)

    fun toastWithAction(msg: String, actionLabel: String, action: () -> Unit) =
        showToast(msg, actionLabel, action, 5000L)

    private fun showToast(
        msg: String, actionLabel: String?, action: (() -> Unit)?, duration: Long
    ) {
        val seq = ++toastSeq
        _toast.value = ToastState(msg, actionLabel, action, seq.toLong())
        viewModelScope.launch {
            delay(duration)
            if (toastSeq == seq) _toast.value = null
        }
    }

    fun dismissToast() {
        toastSeq++
        _toast.value = null
    }

    fun runToastAction() {
        val current = _toast.value ?: return
        current.onAction?.invoke()
        dismissToast()
    }

    fun openSearch() { _sheet.value = SheetState.Search }
    fun openSpeed() { _sheet.value = SheetState.Speed }
    fun setActiveAction(action: String) { activeAction = action; refresh() }

    fun dismissSheet() { _sheet.value = SheetState.None }
    fun dismissConfirm() { _confirm.value = null }
    fun dismissProgress() { if (_cloudProgress.value?.running == false) _cloudProgress.value = null }

    private fun confirm(title: String, msg: String, onOk: () -> Unit,
                        okLabel: String = "确定", cancelLabel: String = "取消", onCancel: () -> Unit = {}) {
        _confirm.value = ConfirmState(title, msg, okLabel, cancelLabel, onOk, onCancel)
    }

    /** 原型 navigate()：离开详情页停止播放并重置详情态。 */
    private fun leaveDetail() {
        if (screen != Screen.DETAIL) return
        stopAudio()
        detailEdit = false
        selected.clear()
        starOnly = false
        focusEntryId = null
        _detailScrolled.value = false
    }

    fun go(next: Screen) {
        leaveDetail()
        backStack += screen
        screen = next
        if (next == Screen.SETTINGS) maybeBackupReminder()
        refresh()
    }

    fun back() {
        if (backStack.isNotEmpty()) {
            leaveDetail()
            screen = backStack.removeAt(backStack.lastIndex)
            refresh()
        }
    }

    fun backToShelf() {
        leaveDetail()
        backStack.clear()
        screen = Screen.SHELF
        refresh()
    }

    fun openBook(id: String) {
        currentBookId = id
        currentChapterId = currentBook()?.chapters?.firstOrNull()?.id
        focusEntryId = null
        go(Screen.CHAPTERS)
    }

    fun openChapter(id: String) {
        currentChapterId = id
        focusEntryId = null
        go(Screen.DETAIL)
    }

    fun openBookForm(book: Book?) {
        editingBookId = book?.id
        draftCover = book?.cover ?: ""
        go(Screen.FORM)
    }

    fun currentBook(): Book? = books.find { it.id == currentBookId }
    fun currentChapter(): Chapter? = currentBook()?.chapters?.find { it.id == currentChapterId }
    fun totalRecords(b: Book): Int = b.chapters.sumOf { it.entries.size }

    fun toggleEditMode() { editMode = !editMode; refresh() }
    fun enterEditMode() { if (!editMode) { editMode = true; refresh() } }

    fun dataPath(): String = File(app.filesDir, "data.json").absolutePath

    fun exportPath(): String =
        (app.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS) ?: app.filesDir).absolutePath
    fun toggleChapterManage() { chapterManage = !chapterManage; refresh() }
    fun toggleDetailEdit() { detailEdit = !detailEdit; selected.clear(); refresh() }
    fun toggleStarOnly() { starOnly = !starOnly; refresh() }
    fun toggleSelect(id: String) {
        if (selected.contains(id)) selected.remove(id) else selected.add(id)
        refresh()
    }
    fun clearFocus() { focusEntryId = null }
    fun usedBytes(): Int = try { Store.toJson(books).toString().toByteArray().size } catch (e: Exception) { 0 }

    // ---------- 书籍 / 章节 / 记录 ----------

    fun saveBook(title: String, author: String, desc: String) {
        val t = title.trim()
        if (t.isBlank()) { toast("请输入书名"); return }
        if (editingBookId != null) {
            val b = books.find { it.id == editingBookId }
            if (b != null) {
                b.title = t; b.author = author.trim(); b.desc = desc.trim(); b.cover = draftCover
            }
        } else {
            books += Book(
                title = t, author = author.trim(), desc = desc.trim(),
                cover = draftCover, chapters = mutableListOf(Chapter())
            )
        }
        commit()
        back()
    }

    fun deleteBook(b: Book) {
        val idx = books.indexOf(b)
        confirm("删除书籍", "确定删除《${b.title}》及其全部笔记和录音吗？", {
            books.remove(b)
            commit()
            toastWithAction("已删除", "撤销") {
                books.add(idx.coerceAtLeast(0), b); commit()
            }
        })
    }

    fun deleteChapter(c: Chapter) {
        val b = currentBook() ?: return
        confirm("删除章节", "删除该章节及其全部记录？", {
            val idx = b.chapters.indexOf(c)
            b.chapters.remove(c); commit()
            toastWithAction("章节已删除", "撤销") {
                b.chapters.add(idx.coerceAtLeast(0), c); commit()
            }
        })
    }

    fun renameChapter(c: Chapter) {
        prompt("重命名章节", c.title) { v ->
            val t = v.trim()
            if (t.isBlank()) { toast("请输入章节名"); return@prompt }
            c.title = t; commit()
        }
    }

    fun newChapter() {
        val b = currentBook() ?: return
        prompt("新建章节", "") { v ->
            val t = v.trim()
            if (t.isBlank()) { toast("请输入章节名"); return@prompt }
            b.chapters += Chapter(title = t); commit()
        }
    }

    fun deleteEntry(e: NoteEntry) {
        val c = currentChapter() ?: return
        val idx = c.entries.indexOf(e)
        confirm("删除记录", "确定删除这条记录？", {
            c.entries.remove(e); commit()
            toastWithAction("已删除", "撤销") {
                c.entries.add(idx.coerceAtLeast(0), e); commit()
            }
        })
    }

    fun selectAll() {
        currentChapter()?.entries?.forEach { selected += it.id }
        refresh()
    }

    fun deleteSelected() {
        val c = currentChapter() ?: return
        if (selected.isEmpty()) { toast("请先选择记录"); return }
        val removed = c.entries.filter { selected.contains(it.id) }
        c.entries.removeAll(removed)
        selected.clear()
        commit()
        toastWithAction("已删除 ${removed.size} 条", "撤销") {
            c.entries.addAll(removed); commit()
        }
    }

    fun prompt(title: String, initial: String, multiline: Boolean = false, onSave: (String) -> Unit) {
        _sheet.value = SheetState.Prompt(title, initial, multiline, onSave)
    }

    fun addTextEntry() {
        prompt("添加感想文本", "", multiline = true) { v ->
            val t = v.trim()
            if (t.isBlank()) { toast("请输入感想内容"); return@prompt }
            currentChapter()?.entries?.add(NoteEntry(type = "text", text = t))
            commit()
        }
    }

    fun editTextEntry(e: NoteEntry) {
        prompt("编辑感想", e.text, multiline = true) { v ->
            val t = v.trim()
            if (t.isBlank()) { toast("请输入感想内容"); return@prompt }
            e.text = t; commit()
        }
    }

    fun editNote(e: NoteEntry) {
        _sheet.value = SheetState.Prompt(
            title = "注释",
            initial = e.note,
            multiline = true,
            onSave = { v -> e.note = v.trim(); commit() },
            deletable = e.note.isNotBlank(),
            onDelete = {
                val old = e.note
                e.note = ""
                commit()
                toastWithAction("注释已删除", "撤销") {
                    e.note = old; commit()
                }
            }
        )
    }

    fun editEntryTitle(e: NoteEntry) {
        val prefix = if (e.type == "thought") "感想· " else "朗读· "
        prompt("编辑录音标题", bareTitle(e.text)) { v ->
            val t = v.trim()
            if (t.isBlank()) { toast("请输入录音标题"); return@prompt }
            e.text = prefix + t; commit()
        }
    }

    /** 原型 openEntryEditor：长按卡片打开对应编辑器。 */
    fun openEntryEditor(e: NoteEntry) {
        if (e.type == "text") editTextEntry(e) else editEntryTitle(e)
    }

    /** 长按卡片弹出的底部抽屉：倍速 / 星标 / 编辑 / 删除。 */
    fun openEntryActions(e: NoteEntry) {
        _sheet.value = SheetState.EntryActions(e)
    }

    fun toggleStar(e: NoteEntry) {
        e.starred = !e.starred
        commit()
        toast(if (e.starred) "已加星标" else "已取消星标")
    }

    fun copy(text: String) {
        try {
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("藤记", text))
            toast("已复制")
        } catch (e: Exception) { toast("复制失败") }
    }

    fun clearAll() {
        confirm("危险操作", "确定清空全部数据吗？此操作不可恢复。", {
            leaveDetail()
            books.clear()
            commit()
            backStack.clear()
            screen = Screen.SHELF
            refresh()
        })
    }

    // ---------- 搜索 ----------

    fun search(q: String): List<SearchHit> {
        val needle = q.trim().lowercase(Locale.getDefault())
        if (needle.isBlank()) return emptyList()
        val out = mutableListOf<SearchHit>()
        books.forEach { b ->
            if ("${b.title} ${b.author} ${b.desc}".lowercase(Locale.getDefault()).contains(needle)) {
                out += SearchHit(b.title, "${b.author} · 书籍 · ${b.chapters.size} 章", b.id)
            }
            b.chapters.forEach { c ->
                if (c.title.lowercase(Locale.getDefault()).contains(needle)) {
                    out += SearchHit(c.title, "${b.title} · 章节", b.id, c.id)
                }
                c.entries.forEach { e ->
                    if ("${e.text} ${e.note}".lowercase(Locale.getDefault()).contains(needle)) {
                        out += SearchHit(
                            bareTitle(e.text),
                            "${b.title} · ${c.title} · ${timeLabel(e.createdAt)}" +
                                if (e.starred) " · 星标" else "",
                            b.id, c.id, e.id
                        )
                    }
                }
            }
        }
        return out
    }

    fun openHit(hit: SearchHit) {
        leaveDetail()
        currentBookId = hit.bookId
        hit.chapterId?.let { currentChapterId = it }
        focusEntryId = hit.entryId
        backStack.clear()
        screen = if (hit.entryId != null) Screen.DETAIL else Screen.CHAPTERS
        dismissSheet()
        refresh()
    }

    // ---------- 录音与播放 ----------

    fun startRecord(kind: String) {
        recordingKind = kind
        activeAction = kind
        bridge?.requestRecordPermissions() ?: toast("无法申请麦克风权限")
    }

    fun onRecordPermissionResult(granted: Boolean) {
        if (!granted) { toast("需要麦克风权限才能录音"); return }
        recording = true
        recStartedAt = System.currentTimeMillis()
        _recSeconds.value = 0
        startTimer()
        service(AudioService.ACTION_REC_START) { it.putExtra("kind", recordingKind) }
        refresh()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                _recSeconds.value = ((System.currentTimeMillis() - recStartedAt) / 1000).toInt()
                delay(500)
            }
        }
    }

    fun stopRecord() {
        recording = false
        timerJob?.cancel()
        service(AudioService.ACTION_REC_STOP)
        refresh()
    }

    fun setRate(rate: Float) {
        playbackRate = rate
        service(AudioService.ACTION_RATE) { it.putExtra("rate", rate) }
        dismissSheet()
        refresh()
    }

    fun rateLabel(): String =
        if (playbackRate == playbackRate.toInt().toFloat()) "${playbackRate.toInt()}×" else "${playbackRate}×"

    fun currentRecordingKind(): String = recordingKind

    private fun startEntry(e: NoteEntry, ratio: Float) {
        val file = decodeAudio(e.audio) ?: run { toast("该记录没有音频文件"); return }
        // AudioService 的 ACTION_PLAY 内部会停止旧播放，省一次 stop 往返
        playingId = e.id
        audioPaused = false
        lastDuration = e.duration
        lastPosition = (e.duration * ratio).toInt()
        service(AudioService.ACTION_PLAY) {
            it.putExtra("path", file.absolutePath)
            it.putExtra("rate", playbackRate)
            it.putExtra("id", e.id)
            it.putExtra("seek", lastPosition)
        }
        refresh()
    }

    /** 播放键：同一条录音在播放/暂停间切换，不重新开始。 */
    fun togglePlay(e: NoteEntry) {
        if (playingId == e.id) {
            if (audioPaused) {
                service(AudioService.ACTION_RESUME)
                audioPaused = false
            } else {
                service(AudioService.ACTION_PAUSE)
                audioPaused = true
            }
            refresh()
            return
        }
        startEntry(e, 0f)
    }

    /** 原型：点击进度条即跳转；未播放时先从该位置起播，已播放时只 seek。 */
    fun seekTo(e: NoteEntry, ratio: Float) {
        val r = ratio.coerceIn(0f, 1f)
        if (playingId != e.id || audioPaused) {
            startEntry(e, r)
            return
        }
        val total = if (lastDuration > 0) lastDuration else e.duration
        lastPosition = (total * r).toInt()
        audioPaused = false
        service(AudioService.ACTION_SEEK) { it.putExtra("ratio", r) }
        refresh()
    }

    fun stopAudio() {
        if (playingId != null) service(AudioService.ACTION_STOP)
        playingId = null; audioPaused = false; lastPosition = 0; lastDuration = 0
    }

    fun onAudioEvent(intent: Intent) {
        when (intent.getStringExtra("type") ?: return) {
            "progress" -> {
                val id = intent.getStringExtra("id") ?: ""
                if (id != playingId) return
                lastPosition = intent.getStringExtra("value")?.toIntOrNull() ?: 0
                lastDuration = intent.getStringExtra("value2")?.toIntOrNull() ?: 0
                refresh()
            }
            "ended" -> {
                val id = intent.getStringExtra("id") ?: ""
                if (playingId != null && id != playingId) return
                playingId = null; audioPaused = false; lastPosition = 0; lastDuration = 0
                refresh()
            }
            "record" -> {
                val data = intent.getStringExtra("value") ?: ""
                val duration = intent.getStringExtra("value2")?.toIntOrNull() ?: 1
                recording = false
                timerJob?.cancel()
                if (data.isNotBlank()) {
                    val kind = recordingKind
                    currentChapter()?.entries?.add(
                        NoteEntry(
                            type = kind,
                            text = if (kind == "read") "朗读录音" else "感想录音",
                            audio = data, duration = duration
                        )
                    )
                    commit()
                    toast(if (kind == "read") "朗读录音已插入" else "感想录音已插入")
                } else toast("录音失败")
                refresh()
            }
        }
    }

    private fun service(action: String, extras: (Intent) -> Unit = {}) {
        val i = Intent(app, AudioService::class.java).setAction(action)
        extras(i)
        val needsForeground = action == AudioService.ACTION_PLAY ||
            action == AudioService.ACTION_RESUME ||
            action == AudioService.ACTION_PAUSE ||
            action == AudioService.ACTION_REC_START
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && needsForeground) {
                ContextCompat.startForegroundService(app, i)
            } else app.startService(i)
        } catch (e: Exception) {
            toast("后台服务启动失败：${e.message}")
        }
    }

    // ---------- 图片 / SAF ----------

    fun pickCover() = bridge?.pickImage() ?: toast("无法打开相册")

    fun onPickedImage(uri: Uri) {
        viewModelScope.launch {
            try {
                draftCover = withContext(Dispatchers.IO) { readCover(uri) }
                    ?: run { toast("读取图片失败"); return@launch }
                refresh()
                toast("封面已选择，点保存生效")
            } catch (e: Exception) { toast("读取图片失败：${e.message}") }
        }
    }

    private fun readCover(uri: Uri): String? {
        val src = BitmapFactory.decodeStream(app.contentResolver.openInputStream(uri) ?: return null)
            ?: return null
        val scale = minOf(1f, 720f / maxOf(src.width, src.height))
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createScaledBitmap(src, w, h, true)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        src.recycle(); bmp.recycle()
        return "data:image/jpeg;base64,${Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)}"
    }

    private fun createDoc(name: String, mime: String, tag: String, bytes: ByteArray) {
        pendingWrites[tag] = bytes
        bridge?.createDocument(name, mime, tag) ?: toast("无法打开系统文件选择器")
    }

    fun onDocumentCreated(uri: Uri, tag: String) {
        val bytes = pendingWrites.remove(tag) ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IllegalStateException("无法写入该文件")
                }
                if (tag == "backup") configStore.markBackup()
                toast("已保存到选定位置")
            } catch (e: Exception) { toast("写入失败：${e.message}") }
        }
    }

    fun exportMarkdown(b: Book) {
        val sb = StringBuilder("# ${b.title}\n\n")
        if (b.author.isNotBlank()) sb.append("作者：${b.author}\n")
        if (b.desc.isNotBlank()) sb.append("\n${b.desc}\n")
        sb.append("\n> 导出时间：${timeLabel(System.currentTimeMillis())}\n\n")
        b.chapters.forEachIndexed { ci, c ->
            sb.append("## ${ci + 1}. ${c.title}\n\n")
            val sorted = c.entries.sortedBy { it.createdAt }
            if (sorted.isEmpty()) sb.append("_（暂无记录）_\n\n")
            sorted.forEach { e ->
                val kind = when (e.type) { "text" -> "感想文本"; "thought" -> "感想录音"; else -> "朗读录音" }
                sb.append("- **${timeLabel(e.createdAt)}** · $kind${if (e.starred) " · ★星标" else ""}${if (e.type != "text") " · ${fmt(e.duration)}" else ""}\n")
                sb.append("  ${e.text.replace("\n", "\n  ")}\n")
                if (e.note.isNotBlank()) sb.append("  > 注释：${e.note.replace("\n", "\n  > ")}\n")
                if (e.type != "text") sb.append("  _（音频请通过「备份到···」导出的 ZIP 保留）_\n")
                sb.append("\n")
            }
        }
        createDoc("${safeName(b.title)}_文本.md", "text/markdown", "markdown", sb.toString().toByteArray(Charsets.UTF_8))
    }

    fun exportAudioZip(b: Book) {
        try {
            val (bytes, count) = BackupZip.audioZip(b)
            createDoc("${safeName(b.title)}_录音.zip", "application/zip", "audiozip", bytes)
            if (count == 0) toast("这本书没有录音")
        } catch (e: Exception) { toast("导出失败：${e.message}") }
    }

    fun localBackup() {
        try {
            val built = BackupZip.create(books)
            createDoc(BackupZip.backupFileName(built.stamp), "application/zip", "backup", built.bytes)
            toast("已生成 ${built.count} 个文件的备份，请选择保存位置")
        } catch (e: Exception) { toast("备份失败：${e.message}") }
    }

    fun localImport() = bridge?.openDocument() ?: toast("无法打开系统文件选择器")

    fun onPickedImport(uri: Uri) {
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("无法读取该文件")
                }
                val added = withContext(Dispatchers.IO) { BackupZip.restore(bytes, books) }
                books.addAll(added)
                commit()
                backToShelf()
                toast("已从备份新增 ${added.size} 本书")
            } catch (e: Exception) { toast("导入失败：${e.message}") }
        }
    }

    // ---------- 弹层菜单 ----------

    fun exportMenu(b: Book) {
        _sheet.value = SheetState.Options(
            "导出这本书",
            listOf(
                SheetOpt("导出文本（Markdown）", "书籍、章节、感想与注释，录音以文字清单呈现") {
                    dismissSheet(); exportMarkdown(b)
                },
                SheetOpt("导出录音（ZIP）", "打包这本书的全部音频文件并附文字索引") {
                    dismissSheet(); exportAudioZip(b)
                }
            )
        )
    }

    fun backupMenu(mode: String) {
        val backup = mode == "backup"
        _sheet.value = SheetState.Options(
            if (backup) "备份到···" else "导入备份",
            listOf(
                SheetOpt("本地 ZIP 文件", if (backup) "下载到设备，全程离线" else "从手机/电脑里选择备份文件") {
                    dismissSheet(); if (backup) localBackup() else localImport()
                },
                SheetOpt("GitHub 私有仓库", if (backup) "每次生成带时间戳的 ZIP，保留历史版本" else "使用已保存的 Token 拉取仓库中的最新备份") {
                    _sheet.value = SheetState.GithubConfig(mode)
                },
                SheetOpt("网盘 WebDAV", if (backup) "坚果云等支持 WebDAV 的网盘" else "使用已保存的网盘配置拉取备份") {
                    _sheet.value = SheetState.WebdavConfig(mode)
                }
            ) + if (backup) listOf(
                SheetOpt("查看配置帮助", "GitHub Token 创建、字段说明、常见问题") { helpSheet() }
            ) else emptyList(),
            hint = if (backup) "日常使用不联网；只有点击备份 / 导入时才连接对应服务。"
            else "导入会把备份中的书籍新增到书架，不会删除或覆盖现有数据。"
        )
    }

    fun helpSheet() {
        _sheet.value = SheetState.Help(HELP_LINES)
    }

    fun githubConfig(mode: String) { _sheet.value = SheetState.GithubConfig(mode) }

    fun updateGithub(cfg: GithubCfg) {
        _ghCfg.value = cfg
        configStore.saveGithub(cfg)
    }

    /** 弹层显式「保存配置」按钮：输入已实时保存，此按钮给出明确反馈。 */
    fun saveGithubConfig() {
        updateGithub(ghCfg.value)
        toast("配置已保存")
    }

    fun updateDav(cfg: DavCfg) {
        _davCfg.value = cfg
        configStore.saveDav(cfg)
    }

    // ---------- 云备份 ----------

    private fun stage(s: String, msg: String, running: Boolean = true, error: Boolean = false) {
        _cloudProgress.value = CloudProgress(s, msg, running, error)
    }

    private fun stageDone(seq: Int, success: Boolean) {
        if (success) {
            viewModelScope.launch {
                delay(2500)
                if (progressSeq == seq && _cloudProgress.value?.running == false) _cloudProgress.value = null
            }
        }
    }

    private suspend fun packaging(): Int {
        val seq = ++progressSeq
        stage("正在打包 ZIP", "正在打包 ZIP…")
        return seq
    }

    fun testGithub() = viewModelScope.launch {
        val cfg = ghCfg.value
        try {
            stage("正在校验", "正在校验 Token 与仓库…")
            val result = withContext(Dispatchers.IO) {
                val login = CloudBackup.validateToken(cfg.token)
                val info = CloudBackup.repoInfo(cfg)
                login to info
            }
            val login = result.first.ifBlank { cfg.repo.substringBefore('/') }
            val fullName = result.second.optString("full_name", cfg.repo)
            val visibility = if (result.second.optBoolean("private", false)) "私有" else "公开"
            val detail = "连接成功：$login / $fullName（$visibility）"
            stage("连接成功", detail, running = false)
            toast(detail)
            stageDone(progressSeq, true)
        } catch (e: Exception) {
            stage("校验失败", "校验失败：${e.message}", running = false, error = true)
        }
    }

    fun listGithubRepos(mode: String = "backup") = viewModelScope.launch {
        val cfg = ghCfg.value
        try {
            stage("正在校验", "正在读取可访问仓库…")
            val repos = withContext(Dispatchers.IO) { CloudBackup.listRepoNames(cfg.token) }
            _cloudProgress.value = null
            _sheet.value = SheetState.RepoList(repos, mode)
        } catch (e: Exception) {
            stage("读取失败", "读取失败：${e.message}", running = false, error = true)
        }
    }

    fun githubUpload() = viewModelScope.launch {
        val seq = packaging()
        try {
            val cfg = ghCfg.value
            if (cfg.token.isBlank() || cfg.repo.isBlank()) throw IllegalArgumentException("请先填写 Token 和仓库")
            val built = withContext(Dispatchers.IO) { BackupZip.create(books) }
            stage("正在上传", "正在上传 ${built.count} 个文件到 GitHub…")
            val branch = withContext(Dispatchers.IO) {
                val i = CloudBackup.repoInfo(cfg)
                CloudBackup.resolveBranch(cfg, i)
            }
            val dir = normalizeBackupPath(cfg.path)
            val name = BackupZip.backupFileName(built.stamp)
            withContext(Dispatchers.IO) { CloudBackup.upload(cfg, branch, name, built.bytes) }
            configStore.markBackup()
            stage("上传成功", "上传成功：$dir/$name（${built.count} 个文件）", running = false)
            toast("已备份 ${built.count} 个文件 → $dir/$name")
            stageDone(seq, true)
        } catch (e: Exception) {
            stage("上传失败", "上传失败：${e.message}", running = false, error = true)
        }
    }

    fun githubImport() = viewModelScope.launch {
        val seq = ++progressSeq
        stage("正在下载", "正在从 GitHub 读取最新备份…")
        try {
            val cfg = ghCfg.value
            val (bytes, name) = withContext(Dispatchers.IO) { CloudBackup.latest(cfg) }
            stage("正在导入", "正在导入 $name…")
            val added = withContext(Dispatchers.IO) { BackupZip.restore(bytes, books) }
            books.addAll(added)
            commit()
            backToShelf()
            stage("导入成功", "导入成功：新增 ${added.size} 本书（$name）", running = false)
            toast("已从「$name」新增 ${added.size} 本书")
            stageDone(seq, true)
        } catch (e: Exception) {
            stage("导入失败", "导入失败：${e.message}", running = false, error = true)
        }
    }

    fun webdavUpload() = viewModelScope.launch {
        val seq = packaging()
        try {
            val cfg = davCfg.value
            val built = withContext(Dispatchers.IO) { BackupZip.create(books) }
            stage("正在上传", "正在上传 ${built.count} 个文件到网盘…")
            withContext(Dispatchers.IO) { CloudBackup.davUpload(cfg, built.bytes) }
            configStore.markBackup()
            stage("上传成功", "上传成功：${cfg.url}（${built.count} 个文件）", running = false)
            toast("已备份 ${built.count} 个文件到网盘")
            stageDone(seq, true)
        } catch (e: Exception) {
            stage("上传失败", "上传失败：${e.message}", running = false, error = true)
        }
    }

    fun webdavImport() = viewModelScope.launch {
        val seq = ++progressSeq
        stage("正在下载", "正在从网盘下载备份…")
        try {
            val cfg = davCfg.value
            val bytes = withContext(Dispatchers.IO) { CloudBackup.davDownload(cfg) }
            stage("正在导入", "正在导入网盘备份…")
            val added = withContext(Dispatchers.IO) { BackupZip.restore(bytes, books) }
            books.addAll(added)
            commit()
            backToShelf()
            stage("导入成功", "导入成功：新增 ${added.size} 本书", running = false)
            toast("已从网盘备份新增 ${added.size} 本书")
            stageDone(seq, true)
        } catch (e: Exception) {
            stage("导入失败", "导入失败：${e.message}", running = false, error = true)
        }
    }

    // ---------- 工具 ----------

    fun decodeAudio(dataUrl: String): File? {
        audioCache[dataUrl]?.let { if (it.exists()) return it }
        val comma = dataUrl.indexOf(',')
        if (comma < 0) return null
        val meta = dataUrl.substring(0, comma)
        val ext = BackupZip.audioExt(meta)
        return try {
            val bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
            val f = File(app.cacheDir, "play_${System.currentTimeMillis()}.$ext")
            f.writeBytes(bytes)
            audioCache[dataUrl] = f
            f
        } catch (e: Exception) { null }
    }

    fun dataUrlBitmap(url: String): Bitmap? = try {
        val b = Base64.decode(url.substring(url.indexOf(',') + 1), Base64.DEFAULT)
        BitmapFactory.decodeByteArray(b, 0, b.size)
    } catch (e: Exception) { null }

    fun bareTitle(s: String) = s.removePrefix("朗读·").removePrefix("感想·").removePrefix("录音·").trim('[', ']')
    fun timeLabel(ms: Long): String = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
    fun fmt(sec: Int): String = String.format("%02d:%02d", sec / 60, sec % 60)
    fun safeName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "_")

    companion object {
        val HELP_LINES = listOf(
            "三种备份方式",
            "• 本地 ZIP：下载到手机/电脑，完全离线，最安全。",
            "• GitHub 私有仓库：每次生成带时间戳的 ZIP，历史版本全部保留；导入默认取最新一份。",
            "• 网盘 WebDAV：坚果云等支持 WebDAV 的网盘，同样只在点击时联网。",
            "",
            "日常使用",
            "日常读书、录音、写笔记完全不联网；只有主动点备份 / 导入时才连接服务。",
            "",
            "GitHub 配置",
            "1. 建私有仓库并勾选 Add a README file，确保有初始提交和分支。",
            "2. 头像 → Settings → Developer settings → Personal access tokens → Fine-grained tokens → Generate new token。",
            "3. Repository access 勾选该仓库；Permissions → Contents 设为 Read and write。",
            "4. 仓库填 用户名/仓库名（可直接粘贴仓库网址）；分支留空自动检测；备份目录默认 backups。",
            "5. Token 粘贴 github_pat_… 或 ghp_…，不要带 Bearer 前缀；先点「测试连接」。",
            "6. Classic Token 需勾 repo 范围；组织仓库还要点 Configure SSO。",
            "",
            "WebDAV 配置",
            "地址必须完整到 .zip 文件名，例如 https://dav.jianguoyun.com/dav/backup/audiobook.zip。",
            "密码建议用「应用密码」。百度网盘 / 阿里云盘没有官方 WebDAV，需 AList / OpenList 桥接。",
            "",
            "导入说明",
            "导入会把备份中的书籍新增到书架，不删除或覆盖现有数据。每本导入的书会标记「导入」；ID 冲突时自动分配新 ID。",
            "",
            "常见问题",
            "401 = Token 无效或过期；403 = 权限不足或被限流；404 = 仓库/分支不存在或无权访问；413 / 422 = ZIP 超过 GitHub 单文件上限 100MB。",
            "仓库里有多个备份是故意保留的历史版本；导入会自动选文件名时间戳最新的一份。",
            "",
            "安全说明",
            "Token 和密码用系统加密存储，只保存在本机，不写进备份 ZIP，也不发往 GitHub / 网盘之外的第三方。"
        )
    }
}
