package com.workbuddy.audiobook.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.workbuddy.audiobook.AppViewModel
import com.workbuddy.audiobook.Book
import com.workbuddy.audiobook.Chapter
import com.workbuddy.audiobook.NoteEntry
import com.workbuddy.audiobook.R
import com.workbuddy.audiobook.Screen

/** 独立 Composable：摆动动画只重组装饰层，不触发整页重组。 */
@Composable
private fun BoxScope.AnimatedDecor() {
    val swayTop by rememberInfiniteTransition(label = "topSprig").animateFloat(
        initialValue = -2f, targetValue = 2.5f,
        animationSpec = infiniteRepeatable(tween(9000), RepeatMode.Reverse),
        label = "topSway"
    )
    val swayBottom by rememberInfiniteTransition(label = "bottomSprig").animateFloat(
        initialValue = 2.5f, targetValue = -2f,
        animationSpec = infiniteRepeatable(tween(11000), RepeatMode.Reverse),
        label = "bottomSway"
    )
    VineDecor(
        Modifier.size(200.dp).align(Alignment.TopEnd).offset(x = 44.dp, y = (-26).dp)
            .rotate(swayTop),
        0.5f
    )
    VineDecor(
        Modifier.size(220.dp, 180.dp).align(Alignment.BottomStart)
            .offset(x = (-66).dp, y = 40.dp).alpha(0.38f)
            .rotate(swayBottom),
        1f
    )
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val tick by vm.tick.collectAsState()
    val sheet by vm.sheet.collectAsState()
    val confirm by vm.confirm.collectAsState()
    val progress by vm.cloudProgress.collectAsState()
    val toast by vm.toastState.collectAsState()
    // tick 驱动可变数据模型重绘
    LaunchedEffect(tick) {}

    MaterialTheme(
        colorScheme = lightColorScheme(
            background = T.bg, surface = Color.White, primary = T.primary,
            onPrimary = Color.White, onBackground = T.ink, onSurface = T.ink
        ),
        typography = AppTypography
    ) {
        Box(Modifier.fillMaxSize().background(T.bg)) {
            // 详情页保持克制，不叠加装饰藤蔓
            if (vm.screen != Screen.DETAIL) AnimatedDecor()

            Column(
                Modifier.fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // 顶栏透明，无分割线/阴影，与背景无缝融合
                TopBar(vm)
                Box(Modifier.weight(1f)) {
                    when (vm.screen) {
                        Screen.SHELF -> ShelfScreen(vm)
                        Screen.FORM -> FormScreen(vm)
                        Screen.CHAPTERS -> ChaptersScreen(vm)
                        Screen.DETAIL -> DetailScreen(vm)
                        Screen.SETTINGS -> SettingsScreen(vm)
                    }
                }
                if (vm.screen == Screen.DETAIL) Dock(vm)
            }

            if (vm.screen == Screen.DETAIL && vm.recording) {
                RecStrip(vm, Modifier.align(Alignment.TopCenter).padding(top = 120.dp))
            }

            SheetLayer(vm, sheet)
            ConfirmLayer(vm, confirm)
            ToastLayer(vm, toast)
            ProgressLayer(vm, progress)
        }
    }
}

// ---------- 顶栏 ----------

@Composable
private fun TopBar(vm: AppViewModel) {
    val detailScrolled by vm.detailScrolled.collectAsState()
    Box(
        Modifier.fillMaxWidth().height(48.dp)
            .padding(start = 18.dp, top = 10.dp, end = 22.dp, bottom = 6.dp)
    ) {
        Row(
            Modifier.align(Alignment.CenterStart).height(32.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (vm.screen) {
                Screen.SHELF -> TopText("创建") { vm.openBookForm(null) }
                else -> IconBtn(R.drawable.ic_back, 20.dp) { vm.back() }
            }
        }
        val brand = when (vm.screen) {
            Screen.SHELF -> "MY LIBRARY"
            Screen.SETTINGS -> "SETTINGS"
            Screen.DETAIL -> if (detailScrolled) (vm.currentChapter()?.title ?: "") else ""
            else -> ""
        }
        androidx.compose.material3.Text(
            brand,
            fontSize = 13.sp, color = T.muted, maxLines = 1, letterSpacing = 0.18.em,
            modifier = Modifier.align(Alignment.Center).offset(y = 1.dp)
        )
        Row(
            Modifier.align(Alignment.CenterEnd).height(32.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (vm.screen) {
                Screen.SHELF -> {
                    IconBtn(R.drawable.ic_search, 18.dp) { vm.openSearch() }
                    Spacer(Modifier.width(16.dp))
                    if (vm.editMode) {
                        TopText("完成") { vm.toggleEditMode() }
                    } else {
                        TopText("设置") { vm.go(Screen.SETTINGS) }
                    }
                }
                Screen.CHAPTERS -> {
                    TopText("导出") { vm.currentBook()?.let { vm.exportMenu(it) } }
                    Spacer(Modifier.width(20.dp))
                    TopText(if (vm.chapterManage) "完成" else "管理") { vm.toggleChapterManage() }
                    Spacer(Modifier.width(20.dp))
                    TopText("编辑") { vm.currentBook()?.let { vm.openBookForm(it) } }
                }
                Screen.DETAIL -> {
                    if (!detailScrolled) {
                        TopText(vm.rateLabel()) { vm.openSpeed() }
                        Spacer(Modifier.width(16.dp))
                        Row(
                            Modifier.clickable { vm.toggleStarOnly() }.offset(y = 1.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_star_outline), null,
                                tint = T.greenDeep, modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            androidx.compose.material3.Text(
                                if (vm.starOnly) "全部" else "星标",
                                fontSize = 13.sp, fontWeight = FontWeight.Normal, color = T.greenDeep
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        TopText(if (vm.detailEdit) "完成" else "编辑") { vm.toggleDetailEdit() }
                    }
                }
                else -> {}
            }
        }
    }
}

@Composable
private fun TopText(text: String, click: () -> Unit) {
    androidx.compose.material3.Text(
        text, fontSize = 13.sp, fontWeight = FontWeight.Normal, color = T.greenDeep, maxLines = 1,
        modifier = Modifier.clickable { click() }
            .padding(vertical = 6.dp, horizontal = 6.dp).offset(y = 1.dp)
    )
}

@Composable
private fun IconBtn(res: Int, size: androidx.compose.ui.unit.Dp, click: () -> Unit) {
    Icon(
        painterResource(res), null, tint = T.greenDeep,
        modifier = Modifier.size(size).clickable { click() }
    )
}

// ---------- 书架 ----------

@Composable
private fun ShelfScreen(vm: AppViewModel) {
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll)
            .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 96.dp)
    ) {
        if (vm.books.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(top = 80.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painterResource(R.drawable.ic_book), null,
                    tint = T.muted.copy(alpha = 0.5f), modifier = Modifier.size(46.dp)
                )
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.Text("书架还是空的", fontSize = 16.sp, color = T.muted)
                androidx.compose.material3.Text("点击左上角「创建」添加第一本书", fontSize = 12.sp, color = T.muted)
            }
        }
        vm.books.chunked(2).forEach { chunk ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                chunk.forEach { b ->
                    Column(Modifier.weight(1f)) {
                        BookTile(vm, b)
                        // 与封面左边缘严格对齐，标题与辅助信息之间留出呼吸感
                        Column(Modifier.padding(top = 12.dp)) {
                            androidx.compose.material3.Text(
                                b.title, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                color = T.ink, maxLines = 1
                            )
                            androidx.compose.material3.Text(
                                "${b.author} · ${vm.totalRecords(b)} 条记录",
                                fontSize = 11.sp, fontWeight = FontWeight.Light,
                                color = T.muted, maxLines = 1,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
                if (chunk.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookTile(vm: AppViewModel, b: Book) {
    val colors = T.coverColors(b.id)
    Box(
        Modifier.fillMaxWidth().aspectRatio(3f / 4f).softShadow(4.dp, T.organic)
            .combinedClickable(
                onClick = { if (!vm.editMode) vm.openBook(b.id) },
                onLongClick = { vm.enterEditMode() }
            )
    ) {
        // 封面本体单独裁剪，徽标放在外层才不会被切掉
        Box(
            Modifier.fillMaxSize().clip(T.organic)
                .background(Brush.linearGradient(colors, start = Offset.Zero, end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)))
        ) {
            if (b.cover.isNotBlank()) {
                vm.dataUrlBitmap(b.cover)?.let { bitmap ->
                    Image(
                        bitmap.asImageBitmap(), null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().alpha(0.92f)
                    )
                }
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x1F000000)))
                )
            )
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                androidx.compose.material3.Text(
                    b.title, fontSize = 17.sp, fontFamily = T.hand, fontWeight = FontWeight.Bold,
                    color = Color.White, maxLines = 2,
                    style = TextStyle(
                        fontFamily = T.hand, fontWeight = FontWeight.Bold,
                        shadow = Shadow(color = Color(0x33000000), blurRadius = 6f)
                    )
                )
                androidx.compose.material3.Text(
                    b.author.ifBlank { "读书录音与笔记" }, fontSize = 10.sp, fontFamily = T.hand,
                    color = Color.White, modifier = Modifier.padding(top = 1.dp), maxLines = 1
                )
            }
        }
        if (b.imported) {
            Box(
                Modifier.align(Alignment.TopStart).padding(8.dp)
                    .clip(RoundedCornerShape(8.dp)).background(Color(0x99000000))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                androidx.compose.material3.Text("导入", fontSize = 11.sp, color = Color.White)
            }
        }
        if (vm.editMode) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(4.dp)
                    .size(34.dp).clip(T.pill).background(T.red)
                    .clickable { vm.deleteBook(b) },
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Text("×", fontSize = 20.sp, color = Color.White)
            }
        }
    }
}

// ---------- 书籍表单 ----------

@Composable
private fun FormScreen(vm: AppViewModel) {
    val scroll = rememberScrollState()
    val b = vm.books.find { it.id == vm.editingBookId }
    var title by remember(vm.editingBookId) { mutableStateOf(b?.title ?: "") }
    var author by remember(vm.editingBookId) { mutableStateOf(b?.author ?: "") }
    var desc by remember(vm.editingBookId) { mutableStateOf(b?.desc ?: "") }

    Column(
        Modifier.fillMaxSize().verticalScroll(scroll)
            .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 30.dp)
    ) {
        SectionLabel("书籍封面")
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            CoverBox(vm.draftCover) { vm.pickCover() }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                SoftField("书名", "输入书名", title, 18.sp, true) { title = it }
                SoftField("作者", "输入作者", author, 15.sp, false) { author = it }
            }
        }
        // 简介独占整行，不再与书名/作者列对齐
        SoftField("简介", "写点关于这本书的引言…", desc, 14.sp, false, multiline = true) { desc = it }
        Spacer(Modifier.height(32.dp))
        PrimaryButton("保存") { vm.saveBook(title, author, desc) }
    }
}

@Composable
private fun CoverBox(cover: String, click: () -> Unit) {
    Box(
        Modifier.size(132.dp, 176.dp)
            .softShadow(3.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(T.field)
            .clickable { click() }
    ) {
        if (cover.isNotBlank()) {
            decodeBitmap(cover)?.let { bitmap ->
                Image(bitmap.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(8.dp)).background(Color(0x99000000))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    androidx.compose.material3.Text("更换封面", fontSize = 11.sp, color = Color.White)
                }
                return@Box
            }
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.material3.Text("＋", fontSize = 26.sp, color = T.green)
            androidx.compose.material3.Text("选择图片", fontSize = 12.sp, color = T.muted)
            androidx.compose.material3.Text("从相册上传", fontSize = 11.sp, color = T.muted)
        }
    }
}

@Composable
private fun decodeBitmap(url: String) = remember(url) {
    try {
        val bytes = android.util.Base64.decode(url.substring(url.indexOf(',') + 1), android.util.Base64.DEFAULT)
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (e: Exception) { null }
}

@Composable
private fun SoftField(
    label: String, hint: String, value: String, size: androidx.compose.ui.unit.TextUnit,
    bold: Boolean, multiline: Boolean = false, onChange: (String) -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg by animateColorAsState(
        targetValue = if (focused) T.fieldFocus else T.field,
        animationSpec = tween(180), label = "fieldBg"
    )
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        SectionLabel(label)
        Spacer(Modifier.height(8.dp))
        BasicTextField(
            value = value, onValueChange = onChange,
            textStyle = TextStyle(
                fontFamily = T.sans, fontSize = size, color = T.ink,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
            ),
            singleLine = !multiline, maxLines = if (multiline) 8 else 1,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp)).background(bg)
                .then(if (multiline) Modifier.heightIn(min = 132.dp) else Modifier)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    androidx.compose.material3.Text(
                        hint, fontSize = size, fontWeight = FontWeight.Normal, color = T.hint
                    )
                }
                inner()
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    androidx.compose.material3.Text(
        text, fontSize = 12.sp, fontWeight = FontWeight.Light,
        color = T.muted, letterSpacing = 0.06.em
    )
}

@Composable
private fun PrimaryButton(text: String, click: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 2.dp)
            .softShadow(3.dp, T.card).clip(T.card).background(T.primary)
            .pressable(onClick = click).padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Text(
            text, fontSize = 14.sp, fontWeight = FontWeight.Normal, color = Color.White
        )
    }
}

// ---------- 章节 ----------

@Composable
private fun ChaptersScreen(vm: AppViewModel) {
    val scroll = rememberScrollState()
    var descExpanded by remember(vm.currentBookId) { mutableStateOf(false) }
    val b = vm.currentBook() ?: return
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll)
            .padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 96.dp)
    ) {
        Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 20.dp)
            .softShadow(3.dp, T.organic).clip(T.organic).background(Color.White)
            .padding(horizontal = 16.dp, vertical = 14.dp)) {
            Column {
                androidx.compose.material3.Text(
                    b.title, fontSize = 20.sp, fontFamily = T.hand,
                    fontWeight = FontWeight.Bold, color = T.ink
                )
                androidx.compose.material3.Text(
                    "${b.author} · ${b.chapters.size} 章 · ${vm.totalRecords(b)} 条记录",
                    fontSize = 12.sp, fontWeight = FontWeight.Light, color = T.muted
                )
                if (b.desc.isNotBlank()) {
                    androidx.compose.material3.Text(
                        b.desc, fontSize = 13.sp, color = T.muted, lineHeight = 1.5.em,
                        maxLines = if (descExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 12.dp, end = 42.dp)
                    )
                    androidx.compose.material3.Text(
                        if (descExpanded) "收起" else "展开",
                        fontSize = 11.sp, fontWeight = FontWeight.Medium, color = T.primary,
                        modifier = Modifier.padding(top = 6.dp)
                            .clickable { descExpanded = !descExpanded }
                            .clip(RoundedCornerShape(8.dp))
                            .background(T.greenSoft.copy(alpha = 0.55f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            // 全页只保留一处极淡装饰
            GrassDecor(
                Modifier.align(Alignment.BottomEnd).size(48.dp, 24.dp),
                0.14f
            )
        }
        androidx.compose.material3.Text("目录", fontSize = 12.sp, color = T.muted, modifier = Modifier.padding(start = 2.dp, bottom = 10.dp))
        Column(Modifier.fillMaxWidth().softShadow(3.dp, T.organic).clip(T.organic).background(Color.White)
            .padding(bottom = 14.dp)) {
            if (b.chapters.isEmpty()) {
                androidx.compose.material3.Text(
                    "还没有章节，点击下方按钮创建", fontSize = 13.sp, color = T.muted,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 26.dp)
                )
            }
            b.chapters.forEachIndexed { idx, c ->
                if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFF1F1EE)).padding(horizontal = 16.dp))
                Row(
                    Modifier.fillMaxWidth().pressRow(T.greenSoft) { if (!vm.chapterManage) vm.openChapter(c.id) }
                        .padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Text(String.format("%02d", idx + 1), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = T.green)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        androidx.compose.material3.Text(c.title, fontSize = 15.sp, color = T.ink)
                        androidx.compose.material3.Text("${c.entries.size} 条记录", fontSize = 11.sp, color = T.muted)
                    }
                    if (vm.chapterManage) {
                        SmallText("改", T.greenDeep) { vm.renameChapter(c) }
                        Spacer(Modifier.width(10.dp))
                        Icon(
                            painterResource(R.drawable.ic_trash), null,
                            tint = Color(0xFFD3A4A4),
                            modifier = Modifier.size(19.dp).clickable { vm.deleteChapter(c) }
                        )
                    } else {
                        Icon(painterResource(R.drawable.ic_chevron), null, tint = Color(0xFFB9C2C0), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        PrimaryButton("＋ 新建章节") { vm.newChapter() }
    }
}

@Composable
private fun SmallText(text: String, color: Color, click: () -> Unit) {
    androidx.compose.material3.Text(text, fontSize = 13.sp, color = color, modifier = Modifier.clickable { click() }.padding(4.dp))
}

// ---------- 详情 ----------

@Composable
private fun DetailScreen(vm: AppViewModel) {
    val b = vm.currentBook() ?: return
    val c = vm.currentChapter() ?: return
    val entries = c.entries.filter { !vm.starOnly || it.starred }.sortedBy { it.createdAt }
    val listState = rememberLazyListState()
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 48 }
    }
    LaunchedEffect(scrolled) { vm.setDetailScrolled(scrolled) }
    LaunchedEffect(vm.focusEntryId, entries.size) {
        val id = vm.focusEntryId ?: return@LaunchedEffect
        val idx = entries.indexOfFirst { it.id == id }
        if (idx >= 0) {
            listState.animateScrollToItem(idx + 1)
            vm.clearFocus()
        }
    }
    Box(Modifier.fillMaxSize()) {
        // 时间轴改为随列表滚动的叶节点 + 虚线，不再单独绘制固定藤蔓
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(start = 46.dp, end = 22.dp),
            contentPadding = PaddingValues(top = 24.dp, bottom = 88.dp)
        ) {
            item {
                Column(Modifier.padding(end = 80.dp, bottom = 14.dp)) {
                    androidx.compose.material3.Text(
                        c.title, fontSize = 24.sp, fontFamily = T.hand,
                        fontWeight = FontWeight.Bold, color = T.ink
                    )
                    androidx.compose.material3.Text(
                        "${b.title}${if (b.author.isNotBlank()) " · ${b.author}" else ""} · ${c.entries.size} 条记录",
                        fontSize = 12.sp, fontWeight = FontWeight.Light, color = T.muted,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            if (entries.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 72.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_book), null,
                            tint = T.muted.copy(alpha = 0.38f), modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        androidx.compose.material3.Text(
                            if (vm.starOnly && c.entries.isNotEmpty()) "还没有星标记录"
                            else "这里还很安静，开始读第一句吧",
                            fontSize = 13.sp, fontWeight = FontWeight.Light, color = T.muted
                        )
                    }
                }
            }
            items(entries, key = { it.id }) { e -> EntryCard(vm, e, e.id == entries.last().id) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryCard(vm: AppViewModel, e: NoteEntry, isLast: Boolean = false) {
    var cardHeightPx by remember { mutableStateOf(0f) }
    Column(
        Modifier.drawBehind {
            // 极细浅灰直线；最后一条只画到卡片中部，避免多余尾巴
            val x = (-18).dp.toPx()
            val endY = if (isLast && cardHeightPx > 0f) cardHeightPx * 0.62f else this.size.height
            drawLine(
                color = T.line,
                start = Offset(x, 0f), end = Offset(x, endY),
                strokeWidth = 1.dp.toPx()
            )
        }
    ) {
        // 时间戳改为卡片左上角的小胶囊
        Box(
            Modifier.padding(start = 0.dp, top = 2.dp, bottom = 8.dp)
                .clip(T.pill).background(Color(0xFFF0F0EC))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Text(
                    vm.timeLabel(e.createdAt), fontSize = 11.sp,
                    fontWeight = FontWeight.Light, color = T.muted
                )
                if (e.starred) {
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        painterResource(R.drawable.ic_star), null,
                        tint = Color(0xFFD8A55F), modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
        val baseBg = when (e.type) {
            "read" -> T.readCard
            "thought" -> T.thoughtCard
            else -> T.textCard
        }
        val focused = vm.focusEntryId == e.id
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.985f else 1f,
            animationSpec = tween(120), label = "cardScale"
        )
        val bg by animateColorAsState(
            targetValue = if (pressed) baseBg.copy(
                red = baseBg.red * 0.96f, green = baseBg.green * 0.96f, blue = baseBg.blue * 0.96f
            ) else baseBg,
            animationSpec = tween(120), label = "cardBg"
        )
        val playing = vm.playingId == e.id && !vm.audioPaused
        val typeIcon = if (e.type == "read") R.drawable.ic_book else R.drawable.ic_bulb
        val typeTint = if (e.type == "read") T.greenDeep else Color(0xFFB8894E)
        Box(
            Modifier.fillMaxWidth().graphicsLayer(scaleX = scale, scaleY = scale)
                .onSizeChanged { cardHeightPx = it.height.toFloat() }
                .softShadow(4.dp, T.organic).clip(T.organic).background(bg)
                .border(1.dp, if (focused) T.green else T.cardLine, T.organic)
                .padding(bottom = 4.dp)
        ) {
            Column(
                Modifier.padding(start = 16.dp, top = 15.dp, end = 16.dp, bottom = 16.dp)
                    .combinedClickable(
                        interactionSource = interaction, indication = null,
                        onClick = {}, onLongClick = { vm.openEntryActions(e) }
                    )
            ) {
                if (e.audio.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(42.dp).softShadow(3.dp, T.pill).clip(T.pill)
                                .background(Color.White).pressable { vm.togglePlay(e) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                                null, tint = T.greenDeep, modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        // 播放中的极简音轨反馈
                        Box(Modifier.width(14.dp), contentAlignment = Alignment.Center) {
                            if (playing) WaveBars()
                        }
                        Column(Modifier.weight(1f).padding(start = 6.dp, end = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    painterResource(typeIcon), null, tint = typeTint,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(9.dp))
                                androidx.compose.material3.Text(
                                    vm.bareTitle(e.text), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                    color = T.ink, maxLines = 1, modifier = Modifier.weight(1f)
                                )
                            }
                            androidx.compose.material3.Text(
                                "${if (e.type == "thought") "感想录音" else "朗读录音"} · ${vm.fmt(e.duration)}",
                                fontSize = 11.sp, fontWeight = FontWeight.Light, color = T.muted,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                    val progress = if (vm.playingId == e.id && vm.lastDuration > 0)
                        (vm.lastPosition.toFloat() / vm.lastDuration.toFloat()).coerceIn(0f, 1f) else 0f
                    AudioProgressBar(vm, e, progress, modifier = Modifier.padding(top = 8.dp))
                } else {
                    androidx.compose.material3.Text(
                        e.text, fontSize = 16.sp, color = T.ink, lineHeight = 1.9.em,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(end = 12.dp)
                    )
                }
            }
            // 右上角操作已收敛到长按菜单，卡片保持干净
            if (e.type == "thought") {
                Row(
                    Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 8.dp)
                        .clip(RoundedCornerShape(12.dp)).background(Color(0xD6FFFDF6))
                        .clickable { vm.editNote(e) }.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(Modifier.size(6.dp).clip(T.pill).background(T.green))
                    androidx.compose.material3.Text("注", fontSize = 11.sp, color = T.greenDeep)
                }
            }
        }
        if (vm.detailEdit) {
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = vm.selected.contains(e.id),
                    onCheckedChange = { vm.toggleSelect(e.id) },
                    colors = CheckboxDefaults.colors(
                        checkedColor = T.green, uncheckedColor = T.muted, checkmarkColor = Color.White
                    ),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                androidx.compose.material3.Text("选择", fontSize = 12.sp, color = T.muted)
                Spacer(Modifier.weight(1f))
                SmallText("编辑", T.greenDeep) {
                    if (e.type == "text") vm.editTextEntry(e) else vm.editEntryTitle(e)
                }
                Spacer(Modifier.width(10.dp))
                SmallText("删除", T.red) { vm.deleteEntry(e) }
            }
        }
        if (e.note.isNotBlank()) {
            Box(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 12.dp)
                    .softShadow(3.dp, T.organic)
                    .clip(T.organic).background(Color(0xFFFFFDF6))
                    .border(1.dp, Color(0xFFEDEBE2), T.organic)
                    .clickable { vm.editNote(e) }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    androidx.compose.material3.Text(
                        e.note, fontSize = 13.sp, color = Color(0xFF5C6668),
                        lineHeight = 1.6.em, modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        painterResource(R.drawable.ic_copy), null, tint = T.muted,
                        modifier = Modifier.size(14.dp).clickable { vm.copy(e.note) }
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** 播放按钮旁的极简音轨反馈。 */
@Composable
private fun WaveBars() {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf(5, 10, 7, 12).forEach { h ->
            Box(
                Modifier.width(2.dp).height(h.dp).clip(T.pill).background(T.green)
            )
        }
    }
}

/** 3dp 极细胶囊进度条：已完成莫兰迪绿，未完成浅灰，点击即时跳转。 */
@Composable
private fun AudioProgressBar(vm: AppViewModel, e: NoteEntry, progress: Float, modifier: Modifier) {
    var local by remember(e.id) { mutableStateOf(progress) }
    var dragging by remember(e.id) { mutableStateOf(false) }
    var holdUntil by remember(e.id) { mutableStateOf(0L) }
    val shown = if (dragging || System.currentTimeMillis() < holdUntil) local else progress
    BoxWithConstraints(
        modifier.fillMaxWidth().height(20.dp)
            .pointerInput(e.id) {
                detectTapGestures { offset ->
                    val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                    local = ratio
                    dragging = false
                    holdUntil = System.currentTimeMillis() + 2500
                    vm.seekTo(e, ratio)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val width = maxWidth
        Box(Modifier.fillMaxWidth().height(3.dp).clip(T.pill).background(Color(0xFFE7E7E4)))
        Box(
            Modifier.width((shown * width.value).dp).height(3.dp).clip(T.pill)
                .background(T.green)
        )
        Box(
            Modifier.size(6.dp).offset(x = ((shown * width.value) - 3f).dp)
                .clip(T.pill).background(T.greenDeep)
        )
    }
}

/** 红点独立 composable：动画只重组这个小节点，避免整页逐帧重组。 */
@Composable
private fun RecordingDot() {
    val alpha by rememberInfiniteTransition(label = "recDot").animateFloat(
        initialValue = 1f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "recDotAlpha"
    )
    Box(Modifier.size(8.dp).clip(T.pill).background(Color(0xFFE07B70).copy(alpha = alpha)))
}

/** 原型 .rec-strip：顶部居中的深色胶囊，不是页内红字提示，也不是弹窗。 */
@Composable
private fun RecStrip(vm: AppViewModel, modifier: Modifier) {
    val seconds by vm.recSeconds.collectAsState()
    Row(
        modifier.softShadow(4.dp, T.pill).clip(T.pill).background(Color(0xE62C3E50))
            .clickable { vm.stopRecord() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RecordingDot()
        androidx.compose.material3.Text("正在录音 ${vm.fmt(seconds)}", fontSize = 13.sp, color = Color.White)
        androidx.compose.material3.Text(
            "完成", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = Modifier.clickable { vm.stopRecord() }
        )
    }
}

@Composable
private fun Dock(vm: AppViewModel) {
    Box(Modifier.fillMaxWidth().padding(bottom = 16.dp), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.height(52.dp).softShadow(4.dp, T.pill).clip(T.pill)
                .background(Color.White.copy(alpha = 0.78f))
                .border(1.dp, Color.White.copy(alpha = 0.5f), T.pill)
        ) {
            Row(
                Modifier.height(52.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (vm.detailEdit) {
                    SelectAction("全选", false) { vm.selectAll() }
                    Spacer(Modifier.width(8.dp))
                    SelectAction("删除所选 (${vm.selected.size})", true) { vm.deleteSelected() }
                } else {
                DockItem(
                    if (vm.recording && vm.currentRecordingKind() == "read") "完成" else "朗读录音",
                    R.drawable.ic_book,
                    (vm.activeAction == "read" && !vm.recording) ||
                        (vm.recording && vm.currentRecordingKind() == "read"),
                    vm.recording && vm.currentRecordingKind() == "read"
                ) {
                    if (vm.recording) vm.stopRecord()
                    else vm.startRecord("read")
                }
                DockItem("感想文本", R.drawable.ic_text, vm.activeAction == "text", false) {
                    vm.setActiveAction("text"); vm.addTextEntry()
                }
                DockItem(
                    if (vm.recording && vm.currentRecordingKind() == "thought") "完成" else "感想录音",
                    R.drawable.ic_mic,
                    (vm.activeAction == "thought" && !vm.recording) ||
                        (vm.recording && vm.currentRecordingKind() == "thought"),
                    vm.recording && vm.currentRecordingKind() == "thought"
                ) {
                    if (vm.recording) vm.stopRecord()
                    else vm.startRecord("thought")
                }
                }
            }
        }
    }
}

@Composable
private fun SelectAction(label: String, danger: Boolean, click: () -> Unit) {
    val bg = if (danger) Color(0xFFF7E7E3) else T.greenSoft
    val fg = if (danger) T.red else T.greenDeep
    Box(
        Modifier.clip(T.pill).background(bg).pressable(onClick = click)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        androidx.compose.material3.Text(label, fontSize = 12.sp, color = fg)
    }
}

@Composable
private fun DockItem(label: String, icon: Int, active: Boolean, danger: Boolean, click: () -> Unit) {
    // 激活底色加深一档；按下时再短暂加深并轻微缩放，反馈更明确
    val accent = if (danger) T.red else T.greenDeep
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        targetValue = when {
            pressed -> accent.copy(alpha = 0.30f)
            active -> accent.copy(alpha = 0.20f)
            else -> Color.Transparent
        },
        animationSpec = tween(120), label = "dockBg"
    )
    val tint by animateColorAsState(
        targetValue = if (active || pressed) accent else T.muted,
        animationSpec = tween(160), label = "dockTint"
    )
    val scaleX by animateFloatAsState(
        targetValue = if (pressed) 0.94f else if (active) 1.05f else 1f,
        animationSpec = tween(160), label = "dockScaleX"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(120), label = "dockScaleY"
    )
    Row(
        Modifier.width(104.dp).height(40.dp).graphicsLayer(scaleX = scaleX, scaleY = scaleY)
            .clip(T.pill).background(bg)
            .clickable(interactionSource = interaction, indication = null, onClick = click)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(painterResource(icon), label, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        androidx.compose.material3.Text(
            label, fontSize = 12.sp, fontWeight = FontWeight.Normal,
            color = tint, maxLines = 1
        )
    }
}

// ---------- 设置 ----------

@Composable
private fun SettingsScreen(vm: AppViewModel) {
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll)
            .padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 40.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 2.dp, top = 8.dp, bottom = 20.dp)) {
            androidx.compose.material3.Text(
                "设置", fontSize = 24.sp, fontFamily = T.hand,
                fontWeight = FontWeight.Bold, color = T.ink
            )
            androidx.compose.material3.Text(
                "所有数据只保存在这台设备上", fontSize = 13.sp,
                fontWeight = FontWeight.Light, color = T.muted,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        SettingsGroup("数据备份") {
            SettingsRow("备份到···", "本地 ZIP 备份，仅备份时联网", R.drawable.ic_down) { vm.backupMenu("backup") }
            SettingsRow("导入备份", "从本地 ZIP 恢复数据", R.drawable.ic_upload) { vm.backupMenu("import") }
            SettingsRow("备份帮助", "备份方式与常见问题", R.drawable.ic_book) { vm.helpSheet() }
        }
        val used = vm.usedBytes()
        SettingsGroup("存储位置") {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                androidx.compose.material3.Text("应用数据", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = T.ink)
                androidx.compose.material3.Text(
                    vm.dataPath(), fontSize = 11.sp, color = T.muted,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(Modifier.height(14.dp))
                androidx.compose.material3.Text("备份 / 导出目录", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = T.ink)
                androidx.compose.material3.Text(
                    vm.exportPath(), fontSize = 11.sp, color = T.muted,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.Text(
                    "data.json、录音与封面保存在应用数据目录；本地 ZIP、Markdown 和录音包保存到上方导出目录。云端备份保存在你配置的 GitHub 仓库或 WebDAV 网盘。当前数据约 ${"%.2f".format(used / 1048576f)} MB。",
                    fontSize = 11.sp, color = T.muted, lineHeight = 1.6.em
                )
            }
        }
        SettingsGroup("关于") {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                androidx.compose.material3.Text("藤记 · Android 版 v2.0.0", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = T.ink)
                androidx.compose.material3.Text("文件系统存储 · 后台录音播放 · 离线运行", fontSize = 11.sp, color = T.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        SettingsGroup("危险操作") {
            SettingsRow("清空全部数据", "删除所有书籍、笔记与录音", R.drawable.ic_trash, danger = true) { vm.clearAll() }
        }
        androidx.compose.material3.Text(
            "Android 版：数据保存在应用私有文件目录，录音与播放使用前台服务，切到后台仍可继续。建议定期导出备份。",
            fontSize = 12.sp, color = T.muted, modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 10.dp)
        )
    }
}

@Composable
private fun SettingsGroup(name: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 22.dp)) {
        SectionLabel(name)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().softShadow(3.dp, T.organic).clip(T.organic).background(Color.White)) { content() }
    }
}

@Composable
private fun SettingsRow(title: String, sub: String, icon: Int, danger: Boolean = false, click: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressRow(T.greenSoft, click).padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            Modifier.weight(1f).align(Alignment.CenterVertically),
            verticalArrangement = Arrangement.Center
        ) {
            androidx.compose.material3.Text(
                title, fontSize = 14.sp, fontWeight = FontWeight.Normal,
                color = if (danger) T.red else T.ink
            )
            androidx.compose.material3.Text(
                sub, fontSize = 11.sp, fontWeight = FontWeight.Light,
                color = T.muted, modifier = Modifier.padding(top = 3.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            painterResource(icon), null,
            tint = if (danger) T.red else T.green,
            modifier = Modifier.size(20.dp).align(Alignment.CenterVertically)
        )
    }
}
