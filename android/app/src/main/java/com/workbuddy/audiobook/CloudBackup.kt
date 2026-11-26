package com.workbuddy.audiobook

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class GithubCfg(
    val repo: String = "",
    val branch: String = "",
    val path: String = "backups",
    val token: String = ""
)

data class DavCfg(val url: String = "", val user: String = "", val pass: String = "")

/** Token / 密码用 EncryptedSharedPreferences 持久化，不写入备份 ZIP。 */
class CloudConfigStore(context: Context) {
    private val prefs: SharedPreferences = try {
        val master = MasterKey.Builder(context).build()
        EncryptedSharedPreferences.create(
            context, "cloud_config", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        // 设备不支持 Tink 时仍可用（配置仅存本机，不进备份）
        context.getSharedPreferences("cloud_config_fallback", Context.MODE_PRIVATE)
    }

    fun github(): GithubCfg = GithubCfg(
        repo = prefs.getString("gh_repo", "") ?: "",
        branch = prefs.getString("gh_branch", "") ?: "",
        path = normalizeBackupPath(prefs.getString("gh_path", "backups") ?: "backups"),
        token = prefs.getString("gh_token", "") ?: ""
    )

    fun dav(): DavCfg = DavCfg(
        url = prefs.getString("dav_url", "") ?: "",
        user = prefs.getString("dav_user", "") ?: "",
        pass = prefs.getString("dav_pass", "") ?: ""
    )

    fun saveGithub(c: GithubCfg) {
        prefs.edit().putString("gh_repo", c.repo).putString("gh_branch", c.branch)
            .putString("gh_path", normalizeBackupPath(c.path)).putString("gh_token", c.token).apply()
    }

    fun saveDav(c: DavCfg) {
        prefs.edit().putString("dav_url", c.url).putString("dav_user", c.user)
            .putString("dav_pass", c.pass).apply()
    }

    fun lastBackupAt(): Long = prefs.getLong("last_backup_at", 0L)

    fun markBackup() {
        prefs.edit().putLong("last_backup_at", System.currentTimeMillis()).apply()
    }

    /** 首次产生用户数据的时刻，作为备份提醒的计时起点（预置示例数据不计）。 */
    fun usageStartAt(): Long = prefs.getLong("usage_start_at", 0L)

    fun markUsageStart() {
        if (usageStartAt() != 0L) return
        prefs.edit().putLong("usage_start_at", System.currentTimeMillis()).apply()
    }
}

fun normalizeRepo(v: String): String {
    val s = v.trim().split(Regex("[?#]"))[0].trimEnd('/')
    val m = Regex("github\\.com[:/]([^/]+)/([^/]+)$", RegexOption.IGNORE_CASE).find(s)
    if (m != null) return "${m.groupValues[1]}/${m.groupValues[2].replace(Regex("\\.git$", RegexOption.IGNORE_CASE), "")}"
    return s.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
}

fun normalizeBackupPath(v: String): String {
    var p = v.trim().trim('/')
    if (p.endsWith(".zip", true)) p = p.replace(Regex("/[^/]+$"), "")
    return p.ifBlank { "backups" }
}

fun maskSecret(v: String): String = when {
    v.isBlank() -> "未保存"
    v.length > 10 -> v.take(4) + "…" + v.takeLast(4)
    else -> "已保存"
}

object CloudBackup {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private suspend fun execute(req: Request): Response = suspendCancellableCoroutine { cont ->
        val call = client.newCall(req)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
        cont.invokeOnCancellation { call.cancel() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun repoBase(repo: String): String {
        val seg = repo.split('/').filter { it.isNotBlank() }
        if (seg.size != 2) throw IllegalArgumentException("仓库格式应为 用户名/仓库名")
        return "https://api.github.com/repos/${enc(seg[0])}/${enc(seg[1])}"
    }

    private fun contentsUrl(repo: String, path: String): String {
        val tail = path.split('/').filter { it.isNotBlank() }.joinToString("/") { enc(it) }
        return "${repoBase(repo)}/contents/$tail"
    }

    private fun headers(token: String): Headers.Builder = Headers.Builder()
        .add("Authorization", "Bearer $token")
        .add("Accept", "application/vnd.github+json")
        .add("X-GitHub-Api-Version", "2022-11-28")
        .add("User-Agent", "TengJi-Android")

    fun ghError(status: Int, what: String): String = when (status) {
        401 -> "$what：Token 无效或已过期"
        403 -> "$what：Token 权限不足或被限流"
        404 -> "$what：仓库不存在、分支不存在或 Token 无权访问"
        413, 422 -> "$what：文件过大（GitHub 单文件上限 100MB）"
        else -> "$what：HTTP $status"
    }

    private fun jsonObject(response: Response, what: String): JSONObject = response.use { r ->
        val body = r.body?.string() ?: throw IllegalArgumentException("$what：返回内容为空")
        try {
            JSONObject(body)
        } catch (e: Exception) {
            throw IllegalArgumentException("$what：返回内容不是 JSON（可能被代理或缓存改写）")
        }
    }

    /** 校验 Token 并返回其所属用户名。 */
    suspend fun validateToken(token: String): String {
        if (token.isBlank()) throw IllegalArgumentException("请先填写 Token")
        val res = execute(Request.Builder().url("https://api.github.com/user").headers(headers(token).build()).build())
        return res.use {
            if (!it.isSuccessful) throw IllegalArgumentException(ghError(it.code, "Token 校验失败"))
            val body = it.body?.string() ?: "{}"
            try { JSONObject(body).optString("login", "") } catch (_: Exception) { "" }
        }
    }

    suspend fun repoInfo(cfg: GithubCfg): JSONObject {
        if (cfg.token.isBlank() || cfg.repo.isBlank()) throw IllegalArgumentException("请先填写 Token 和仓库")
        val url = repoBase(cfg.repo)
        val res = execute(Request.Builder().url(url).headers(headers(cfg.token).build()).build())
        if (res.isSuccessful) return jsonObject(res, "仓库信息")
        val status = res.code
        res.close()
        if (status == 404) {
            val anon = execute(Request.Builder().url(url).header("User-Agent", "TengJi-Android").build())
            val anonOk = anon.isSuccessful
            anon.close()
            validateToken(cfg.token)
            if (anonOk) throw IllegalArgumentException("Token 无权访问该仓库：请在 Fine-grained Token 中授权此仓库，或 Classic Token 勾选 repo")
            throw IllegalArgumentException("Token 有效，但访问不到该仓库：检查用户名/仓库名是否正确；私有仓库需先授权 Token")
        }
        throw IllegalArgumentException(ghError(status, "仓库检查失败"))
    }

    suspend fun resolveBranch(cfg: GithubCfg, info: JSONObject): String {
        val fallback = info.optString("default_branch", "main")
        val want = cfg.branch.ifBlank { fallback }
        val r = execute(Request.Builder().url("${repoBase(cfg.repo)}/branches/${enc(want)}").headers(headers(cfg.token).build()).build())
        val ok = r.isSuccessful
        r.close()
        return if (!ok && fallback.isNotBlank() && want != fallback) fallback else want
    }

    suspend fun listRepoNames(token: String): List<String> {
        validateToken(token)
        val url = "https://api.github.com/user/repos?per_page=100&sort=updated&affiliation=owner,collaborator,organization_member"
        val res = execute(Request.Builder().url(url).headers(headers(token).build()).build())
        val text = res.use { it.body?.string() ?: "[]" }
        val arr = try { JSONArray(text) } catch (e: Exception) { JSONArray() }
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("full_name", "")
            if (name.isNotBlank()) out += name
        }
        return out
    }

    suspend fun upload(cfg: GithubCfg, branch: String, name: String, zip: ByteArray) {
        val content = Base64.encodeToString(zip, Base64.NO_WRAP)
        val body = JSONObject().apply {
            put("message", "Backup $name")
            put("content", content)
            put("branch", branch)
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val url = "${contentsUrl(cfg.repo, "${normalizeBackupPath(cfg.path)}/$name")}"
        val req = Request.Builder().url(url).headers(headers(cfg.token).build()).put(body).build()
        val res = execute(req)
        res.use {
            if (!it.isSuccessful) throw IllegalArgumentException(ghError(it.code, "上传失败"))
        }
    }

    suspend fun latest(cfg: GithubCfg): Pair<ByteArray, String> {
        val info = repoInfo(cfg)
        val branch = resolveBranch(cfg, info)
        val dir = normalizeBackupPath(cfg.path)
        val url = "${contentsUrl(cfg.repo, dir)}?ref=${enc(branch)}&per_page=1000&t=${System.currentTimeMillis()}"
        val res = execute(Request.Builder().url(url).headers(headers(cfg.token).build()).build())
        val listText = res.use {
            if (it.code == 404) throw IllegalArgumentException("仓库备份目录中还没有文件")
            if (!it.isSuccessful) throw IllegalArgumentException(ghError(it.code, "读取备份目录失败"))
            it.body?.string() ?: "[]"
        }
        val arr = try { JSONArray(listText) } catch (e: Exception) { JSONArray() }
        val zips = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "")
            if (name.endsWith(".zip", true)) zips += BackupZip.sortKey(name) to name
        }
        val newest = zips.sortedWith(compareByDescending<Pair<String, String>> { it.first }.thenByDescending { it.second })
            .firstOrNull()?.second ?: throw IllegalArgumentException("备份目录中没有 ZIP 文件")
        val rawUrl = "${contentsUrl(cfg.repo, "$dir/$newest")}?ref=${enc(branch)}&t=${System.currentTimeMillis()}"
        val rawReq = Request.Builder().url(rawUrl).headers(
            headers(cfg.token).removeAll("Accept")
                .add("Accept", "application/vnd.github.raw+json").build()
        ).build()
        val rawRes = execute(rawReq)
        val bytes = rawRes.use {
            if (!it.isSuccessful) throw IllegalArgumentException(ghError(it.code, "下载备份失败"))
            it.body?.bytes() ?: ByteArray(0)
        }
        return bytes to newest
    }

    private fun davAuth(user: String, pass: String): String {
        val raw = "$user:$pass".toByteArray(Charsets.UTF_8)
        return "Basic " + Base64.encodeToString(raw, Base64.NO_WRAP)
    }

    fun validateDavUrl(url: String): String {
        if (url.isBlank()) throw IllegalArgumentException("请先填写网盘 WebDAV 地址")
        val path = url.split('?')[0]
        if (!path.endsWith(".zip", true)) {
            throw IllegalArgumentException("WebDAV 地址需完整到 .zip 文件名，例如 https://dav.jianguoyun.com/dav/backup/audiobook.zip")
        }
        return url
    }

    suspend fun davUpload(cfg: DavCfg, bytes: ByteArray) {
        val url = validateDavUrl(cfg.url)
        val req = Request.Builder().url(url)
            .header("Authorization", davAuth(cfg.user, cfg.pass))
            .put(bytes.toRequestBody("application/zip".toMediaType()))
            .build()
        val res = execute(req)
        res.use {
            if (!it.isSuccessful && it.code !in listOf(200, 201, 204)) {
                throw IllegalArgumentException("上传失败：HTTP ${it.code}（检查地址、应用密码或权限）")
            }
        }
    }

    suspend fun davDownload(cfg: DavCfg): ByteArray {
        val url = validateDavUrl(cfg.url)
        val req = Request.Builder().url(url).header("Authorization", davAuth(cfg.user, cfg.pass)).build()
        val res = execute(req)
        return res.use {
            if (!it.isSuccessful) throw IllegalArgumentException("下载失败：HTTP ${it.code}（检查地址、应用密码或权限）")
            it.body?.bytes() ?: ByteArray(0)
        }
    }
}
