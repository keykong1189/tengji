package com.workbuddy.audiobook.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workbuddy.audiobook.AppViewModel
import com.workbuddy.audiobook.CloudProgress
import com.workbuddy.audiobook.ConfirmState
import com.workbuddy.audiobook.DavCfg
import com.workbuddy.audiobook.GithubCfg
import com.workbuddy.audiobook.SheetState
import com.workbuddy.audiobook.ToastState
import com.workbuddy.audiobook.maskSecret
import com.workbuddy.audiobook.normalizeBackupPath
import com.workbuddy.audiobook.normalizeRepo

@Composable
fun SheetLayer(vm: AppViewModel, state: SheetState) {
    when (state) {
        SheetState.None -> Unit
        SheetState.Speed -> SpeedPop(vm)
        else -> BottomSheet(vm, state)
    }
}

@Composable
private fun BottomSheet(vm: AppViewModel, state: SheetState) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(Color(0x52000000))
                .clickable { vm.dismissSheet() }
        )
        BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            val enter = remember { Animatable(1f) }
            LaunchedEffect(Unit) { enter.animateTo(0f, tween(250)) }
            Column(
                Modifier.fillMaxWidth().offset(y = (enter.value * maxHeight.value).dp)
                    .softShadow(8.dp, T.sheet).clip(T.sheet).background(T.bg)
                    .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 22.dp)
                    .imePadding()
            ) {
            when (state) {
                is SheetState.Prompt -> PromptBody(vm, state)
                is SheetState.Options -> OptionsBody(vm, state)
                SheetState.Search -> SearchBody(vm)
                is SheetState.Help -> HelpBody(vm, state)
                is SheetState.GithubConfig -> GithubBody(vm, state)
                is SheetState.WebdavConfig -> WebdavBody(vm, state)
                is SheetState.RepoList -> RepoListBody(vm, state)
                is SheetState.EntryActions -> EntryActionsBody(vm, state)
                else -> Unit
            }
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = T.ink, modifier = Modifier.padding(bottom = 14.dp))
}

@Composable
private fun SheetHint(text: String) {
    Text(text, fontSize = 12.sp, color = T.muted, modifier = Modifier.padding(top = 10.dp))
}

@Composable
private fun TabularInput(value: String, hint: String, multiline: Boolean, onChange: (String) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg by animateColorAsState(
        targetValue = if (focused) T.fieldFocus else T.field,
        animationSpec = tween(180), label = "sheetFieldBg"
    )
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        BasicTextField(
            value = value, onValueChange = onChange,
            textStyle = TextStyle(fontFamily = T.sans, fontSize = 16.sp, color = T.ink),
            singleLine = !multiline, maxLines = if (multiline) 8 else 1,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(hint, fontSize = 16.sp, color = T.hint)
                inner()
            }
        )
    }
}

@Composable
private fun SheetButton(text: String, primary: Boolean = false, danger: Boolean = false, click: () -> Unit) {
    val bg = if (danger) Color(0xFFF7E7E3) else if (primary) T.primary else Color(0xFFEDEDE9)
    val fg = if (danger) T.red else if (primary) Color.White else T.muted
    Box(
        Modifier.softShadow(2.dp, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp)).background(bg)
            .pressable(onClick = click).padding(horizontal = 20.dp, vertical = 9.dp)
    ) {
        Text(text, fontSize = 14.sp, color = fg)
    }
}

@Composable
private fun CloseButton(vm: AppViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        SheetButton("关闭") { vm.dismissSheet() }
    }
}

// ---------- prompt ----------

@Composable
private fun PromptBody(vm: AppViewModel, state: SheetState.Prompt) {
    var text by remember(state.title, state.initial) { mutableStateOf(state.initial) }
    SheetTitle(state.title)
    TabularInput(text, if (state.multiline) "写下此刻的想法…" else "输入内容", state.multiline) { text = it }
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (state.deletable) {
            SheetButton("删除注释", danger = true) {
                vm.dismissSheet()
                state.onDelete?.invoke()
            }
        }
        Spacer(Modifier.weight(1f))
        SheetButton("取消") { vm.dismissSheet() }
        Spacer(Modifier.width(8.dp))
        SheetButton("保存", primary = true) {
            vm.dismissSheet()
            state.onSave(text.trim())
        }
    }
}

// ---------- 选项菜单 ----------

@Composable
private fun OptionsBody(vm: AppViewModel, state: SheetState.Options) {
    SheetTitle(state.title)
    state.options.forEach { opt ->
        Column(
            Modifier.fillMaxWidth().padding(bottom = 10.dp)
                .softShadow(2.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp)).background(Color.White)
                .border(1.dp, T.cardLine, RoundedCornerShape(16.dp))
                .pressRow(T.greenSoft, opt.click)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Text(opt.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = T.ink)
            if (opt.sub.isNotBlank()) Text(opt.sub, fontSize = 11.sp, color = T.muted, modifier = Modifier.padding(top = 2.dp))
        }
    }
    if (state.hint.isNotBlank()) SheetHint(state.hint)
    if (state.showClose) {
        Spacer(Modifier.height(12.dp))
        CloseButton(vm)
    }
}

// ---------- 长按卡片：底部抽屉操作 ----------

@Composable
private fun EntryActionsBody(vm: AppViewModel, state: SheetState.EntryActions) {
    val e = state.entry
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(2.dp))
        Text("记录操作", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = T.ink)
        Text(
            e.text.take(28), fontSize = 11.sp, fontWeight = FontWeight.Light,
            color = T.muted, maxLines = 1, modifier = Modifier.padding(top = 4.dp)
        )
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            EntryActionCell("倍速", T.greenDeep, {
                vm.dismissSheet()
                vm.openSpeed()
            }) {
                Text(
                    vm.rateLabel(), fontSize = 15.sp,
                    fontWeight = FontWeight.Bold, color = T.greenDeep
                )
            }
            EntryActionCell(if (e.starred) "取消星标" else "星标", T.greenDeep, {
                vm.dismissSheet()
                vm.toggleStar(e)
            }) {
                androidx.compose.material3.Icon(
                    androidx.compose.ui.res.painterResource(com.workbuddy.audiobook.R.drawable.ic_star_outline),
                    null, tint = T.greenDeep, modifier = Modifier.size(24.dp)
                )
            }
            EntryActionCell("编辑", T.greenDeep, {
                vm.dismissSheet()
                vm.openEntryEditor(e)
            }) {
                androidx.compose.material3.Icon(
                    androidx.compose.ui.res.painterResource(com.workbuddy.audiobook.R.drawable.ic_edit),
                    null, tint = T.greenDeep, modifier = Modifier.size(24.dp)
                )
            }
            EntryActionCell("删除", T.red, {
                vm.dismissSheet()
                vm.deleteEntry(e)
            }) {
                androidx.compose.material3.Icon(
                    androidx.compose.ui.res.painterResource(com.workbuddy.audiobook.R.drawable.ic_trash),
                    null, tint = T.red, modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun EntryActionCell(
    label: String,
    tint: Color,
    click: () -> Unit,
    icon: @Composable () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(72.dp).clickable(onClick = click)
    ) {
        Box(
            Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(T.field),
            contentAlignment = Alignment.Center
        ) { icon() }
        Spacer(Modifier.height(8.dp))
        Text(label, fontSize = 12.sp, color = tint, maxLines = 1)
    }
}

// ---------- 搜索 ----------

@Composable
private fun SearchBody(vm: AppViewModel) {
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try { focusRequester.requestFocus() } catch (_: Exception) {}
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        SheetTitle("全局搜索")
        Box(
            Modifier.size(30.dp).clip(T.pill).background(T.field)
                .clickable { vm.dismissSheet() },
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Icon(
                androidx.compose.ui.res.painterResource(com.workbuddy.audiobook.R.drawable.ic_close),
                null, tint = T.muted, modifier = Modifier.size(16.dp)
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color.White)
            .border(1.dp, T.cardLine.copy(alpha = 0.5f), RoundedCornerShape(15.dp))
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(com.workbuddy.audiobook.R.drawable.ic_search),
            null, tint = T.green, modifier = Modifier.size(18.dp)
        )
        BasicTextField(
            value = query, onValueChange = { query = it },
            textStyle = TextStyle(fontSize = 14.sp, color = T.ink),
            singleLine = true,
            modifier = Modifier.weight(1f).padding(start = 10.dp).focusRequester(focusRequester),
            decorationBox = { inner ->
                if (query.isEmpty()) Text("搜索书名、章节、感想或注释", fontSize = 14.sp, color = T.hint)
                inner()
            }
        )
    }
    Box(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
        val q = query.trim()
        if (q.isEmpty()) {
            Text("输入书名、章节、感想或注释关键词", fontSize = 12.sp, color = T.muted, modifier = Modifier.padding(vertical = 16.dp))
        } else {
            val results = vm.search(query)
            if (results.isEmpty()) {
                Text("没有找到相关内容", fontSize = 13.sp, color = T.muted, modifier = Modifier.padding(vertical = 16.dp))
            } else {
                results.forEach { hit ->
                    Column(
                        Modifier.fillMaxWidth().clickable { vm.openHit(hit) }
                            .padding(vertical = 12.dp, horizontal = 4.dp)
                    ) {
                        Text(hit.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = T.ink)
                        Text(hit.sub, fontSize = 11.sp, color = T.greenDeep, modifier = Modifier.padding(top = 2.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE7E9E6)))
                }
            }
        }
    }
}

// ---------- 帮助 ----------

@Composable
private fun HelpBody(vm: AppViewModel, state: SheetState.Help) {
    SheetTitle("备份帮助文档")
    Box(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
        state.lines.forEach { line ->
            if (line.isEmpty()) {
                Spacer(Modifier.height(8.dp))
            } else {
                val heading = !line.startsWith("•") && !line[0].isDigit() && line.length <= 12
                Text(
                    line,
                    fontSize = if (heading) 15.sp else 13.sp,
                    fontWeight = if (heading) FontWeight.Bold else FontWeight.Normal,
                    color = if (heading) T.ink else Color(0xFF556164),
                    modifier = Modifier.padding(bottom = if (heading) 6.dp else 2.dp)
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    CloseButton(vm)
}

// ---------- GitHub 配置 ----------

@Composable
private fun GithubBody(vm: AppViewModel, state: SheetState.GithubConfig) {
    val cfg by vm.ghCfg.collectAsState()
    SheetTitle(if (state.mode == "import") "从 GitHub 导入" else "GitHub 备份")
    ConfigField("仓库", "用户名/仓库名", cfg.repo) { vm.updateGithub(cfg.copy(repo = normalizeRepo(it))) }
    ConfigField("分支（留空自动检测）", "默认分支", cfg.branch) { vm.updateGithub(cfg.copy(branch = it)) }
    ConfigField("备份目录（每次自动生成带时间戳的 ZIP）", "backups", cfg.path) {
        vm.updateGithub(cfg.copy(path = normalizeBackupPath(it)))
    }
    ConfigField("Personal Access Token", "github_pat_… 或 ghp_…", cfg.token, password = true) {
        vm.updateGithub(cfg.copy(token = it.replace(Regex("(?i)^Bearer\\s+"), "")))
    }
    SheetHint("Token 状态：${maskSecret(cfg.token)}　已加密保存在本机，无需每次输入。")
    Spacer(Modifier.height(14.dp))
    ActionRow(if (state.mode == "import") "从 GitHub 导入" else "备份到 GitHub") {
        if (state.mode == "import") vm.githubImport() else vm.githubUpload()
    }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetButton("测试连接") { vm.testGithub() }
        SheetButton("可访问仓库") { vm.listGithubRepos(state.mode) }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetButton("保存配置") { vm.saveGithubConfig() }
        SheetButton("清除 Token", danger = true) { vm.updateGithub(cfg.copy(token = "")) }
        SheetButton("关闭") { vm.dismissSheet() }
    }
    SheetHint("私有仓库：Fine-grained Token 需授权该仓库并把 Contents 设为读/写；Classic Token 需 repo 范围。可直接粘贴仓库网址。Token 仅存本机；单文件上限 100MB。")
}

@Composable
private fun WebdavBody(vm: AppViewModel, state: SheetState.WebdavConfig) {
    val cfg by vm.davCfg.collectAsState()
    SheetTitle(if (state.mode == "import") "从网盘导入" else "网盘 WebDAV 备份")
    ConfigField("WebDAV 地址（含文件名）", "https://dav.example.com/backup.zip", cfg.url) { vm.updateDav(cfg.copy(url = it)) }
    ConfigField("账号", "WebDAV 账号", cfg.user) { vm.updateDav(cfg.copy(user = it)) }
    ConfigField("密码 / 应用密码", "应用密码", cfg.pass, password = true) { vm.updateDav(cfg.copy(pass = it)) }
    SheetHint("密码状态：${maskSecret(cfg.pass)}　已加密保存在本机。")
    Spacer(Modifier.height(14.dp))
    ActionRow(if (state.mode == "import") "从网盘导入" else "上传到网盘") {
        if (state.mode == "import") vm.webdavImport() else vm.webdavUpload()
    }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetButton("清除密码", danger = true) { vm.updateDav(cfg.copy(pass = "")) }
        SheetButton("关闭") { vm.dismissSheet() }
    }
    SheetHint("地址必须完整到 .zip 文件。百度网盘 / 阿里云盘没有官方 WebDAV，需 AList / OpenList 桥接。")
}

@Composable
private fun RepoListBody(vm: AppViewModel, state: SheetState.RepoList) {
    SheetTitle("Token 可访问的仓库")
    if (state.repos.isEmpty()) {
        Text("Token 没有可见仓库。请检查 Token 授权的账号或仓库范围。", fontSize = 13.sp, color = T.muted)
    } else {
        Box(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            state.repos.forEach { repo ->
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp)
                        .softShadow(2.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp)).background(Color.White)
                        .border(1.dp, T.cardLine, RoundedCornerShape(16.dp))
                        .clickable {
                            val cfg = vm.ghCfg.value
                            vm.updateGithub(cfg.copy(repo = repo))
                            vm.githubConfig(state.mode)
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Text(repo, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = T.ink)
                    Text("点击使用此仓库", fontSize = 11.sp, color = T.muted, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    SheetButton("返回") { vm.githubConfig(state.mode) }
}

@Composable
private fun ConfigField(label: String, hint: String, value: String, password: Boolean = false, onChange: (String) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg by animateColorAsState(
        targetValue = if (focused) T.fieldFocus else T.field,
        animationSpec = tween(180), label = "configFieldBg"
    )
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Light, color = T.muted)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            BasicTextField(
                value = value, onValueChange = onChange,
                textStyle = TextStyle(fontFamily = T.sans, fontSize = 15.sp, color = T.ink),
                singleLine = true, maxLines = 1,
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else KeyboardType.Text),
                interactionSource = interaction,
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (value.isEmpty()) Text(hint, fontSize = 15.sp, color = T.hint)
                    inner()
                }
            )
        }
    }
}

@Composable
private fun ActionRow(label: String, click: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().softShadow(3.dp, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp)).background(T.primary)
            .pressable(onClick = click).padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Normal, color = Color.White)
    }
}

// ---------- 倍速 ----------

@Composable
private fun SpeedPop(vm: AppViewModel) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().clickable { vm.dismissSheet() })
        Column(
            Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = 70.dp)
                .softShadow(6.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.95f))
                .border(1.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(14.dp)).padding(6.dp)
        ) {
            listOf(0.75f, 1f, 1.25f, 1.5f).forEach { rate ->
                val active = rate == vm.playbackRate
                Box(
                    Modifier.width(72.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) T.greenSoft else Color.Transparent)
                        .clickable { vm.setRate(rate) }
                        .padding(vertical = 7.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val label = if (rate == rate.toInt().toFloat()) "${rate.toInt()}×" else "${rate}×"
                    Text(label, fontSize = 12.sp, color = if (active) T.greenDeep else T.ink,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

// ---------- 系统确认框 ----------

@Composable
fun ConfirmLayer(vm: AppViewModel, state: ConfirmState?) {
    if (state == null) return
    AlertDialog(
        onDismissRequest = { vm.dismissConfirm() },
        title = { Text(state.title) },
        text = { Text(state.message) },
        confirmButton = {
            TextButton(onClick = { vm.dismissConfirm(); state.onOk() }) { Text(state.okLabel) }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissConfirm(); state.onCancel() }) { Text(state.cancelLabel) }
        }
    )
}

// ---------- 云备份进度 ----------

@Composable
fun ProgressLayer(vm: AppViewModel, p: CloudProgress?) {
    if (p == null) return
    Box(
        Modifier.fillMaxSize().background(Color(0x33000000))
            .clickable { if (!p.running) vm.dismissProgress() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.widthIn(min = 250.dp, max = 320.dp)
                .softShadow(8.dp, RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp)).background(Color.White)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (p.running) {
                CircularProgressIndicator(color = T.green, modifier = Modifier.size(28.dp))
            } else {
                Text(
                    if (p.error) "✕" else "✓",
                    fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    color = if (p.error) T.red else T.green
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(p.stage, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = T.ink)
            Spacer(Modifier.height(6.dp))
            Text(p.message, fontSize = 13.sp, color = T.muted)
            if (!p.running) {
                Spacer(Modifier.height(14.dp))
                SheetButton("知道了") { vm.dismissProgress() }
            }
        }
    }
}

/** 原型 .toast：顶部深色胶囊，可带撤销/去备份动作。 */
@Composable
fun ToastLayer(vm: AppViewModel, state: ToastState?) {
    if (state == null) return
    Box(Modifier.fillMaxSize().padding(top = 72.dp), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xEB2C3E50))
                .clickable { if (state.actionLabel != null) vm.runToastAction() }
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(state.message, fontSize = 13.sp, color = Color.White)
            if (state.actionLabel != null) {
                Text(
                    state.actionLabel, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = Color(0xFFA8D3CB)
                )
            }
        }
    }
}
