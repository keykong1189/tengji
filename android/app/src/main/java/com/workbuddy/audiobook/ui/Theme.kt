package com.workbuddy.audiobook.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object T {
    // 字体全部随包内置，不依赖手机系统字体
    val sans = FontFamily(
        Font(com.workbuddy.audiobook.R.font.app_sans_regular, FontWeight.Normal),
        Font(com.workbuddy.audiobook.R.font.app_sans_medium, FontWeight.Medium),
        Font(com.workbuddy.audiobook.R.font.app_sans_bold, FontWeight.Bold)
    )
    // 手写体只用于页面大标题与书籍封面文字
    val hand = FontFamily(Font(com.workbuddy.audiobook.R.font.app_hand, FontWeight.Normal))

    // 高级极简：拒绝纯白纯黑，统一低饱和护眼色板
    val bg = Color(0xFFF7F6F2)
    val ink = Color(0xFF2C3E50)
    val muted = Color(0xFF8C8C8C)
    val green = Color(0xFF7A9D96)
    val primary = Color(0xFF6E8E87) // 主按钮：比强调色更克的莫兰迪灰绿
    val greenDeep = Color(0xFF3F645E)
    val greenSoft = Color(0xFFE6EFEB)
    val field = Color(0xFFF1F1ED)       // 输入框浅灰底（无下划线）
    val fieldFocus = Color(0xFFE7EFEC)
    val red = Color(0xFFA9675E) // 低饱和砖红，替代刺眼亮红
    val line = Color(0xFFE9E7E1)
    val cardLine = Color(0xFFEDEBE5)
    val hint = Color(0xFFB6B5B0)

    // 卡片分类微色差
    val readCard = Color(0xFFF1F5F8)   // 朗读：偏灰蓝
    val thoughtCard = Color(0xFFFDF8EC) // 感想：极淡米黄
    val textCard = Color.White          // 纯文本：纯白
    val sheetBg = Color(0xFFFFFFFF)

    val organic = RoundedCornerShape(
        topStart = 20.dp, topEnd = 24.dp, bottomEnd = 19.dp, bottomStart = 22.dp
    )
    val card = RoundedCornerShape(18.dp)
    val sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val pill = RoundedCornerShape(999.dp)

    val grads = listOf(
        listOf(Color(0xFF879E98), Color(0xFF5C7771)),
        listOf(Color(0xFFB49A86), Color(0xFF8A6F5C)),
        listOf(Color(0xFF8C9BB2), Color(0xFF5C6B88)),
        listOf(Color(0xFFA88F9E), Color(0xFF7B6274)),
        listOf(Color(0xFF9AA98B), Color(0xFF6C7C5E))
    )

    fun coverColors(id: String) = grads[(id.lastOrNull()?.code ?: 0) % grads.size]
}

/** 全局字体：正文/列表/按钮一律内置无衬线；手写体仅在个别大标题与封面显式指定。 */
val AppTypography = Typography().copy(
    displayLarge = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Bold, color = T.ink),
    displayMedium = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Bold, color = T.ink),
    displaySmall = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Bold, color = T.ink),
    headlineLarge = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Bold, color = T.ink),
    headlineMedium = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Bold, color = T.ink),
    headlineSmall = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Bold, color = T.ink),
    titleLarge = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Bold, color = T.ink),
    titleMedium = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Medium, color = T.ink),
    titleSmall = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Medium, color = T.ink),
    bodyLarge = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Normal, color = T.ink, fontSize = 14.sp),
    bodyMedium = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Normal, color = T.ink, fontSize = 13.sp),
    bodySmall = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Light, color = T.muted, fontSize = 11.sp),
    labelLarge = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Medium, color = T.ink),
    labelMedium = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Normal, color = T.ink),
    labelSmall = TextStyle(fontFamily = T.sans, fontWeight = FontWeight.Light, color = T.muted)
)

/** 极轻柔弥散阴影：低透明度深墨灰，不用黑色硬边框。 */
fun Modifier.softShadow(elevation: Dp = 3.dp, shape: Shape = T.organic): Modifier = this.shadow(
    elevation = elevation,
    shape = shape,
    clip = false,
    ambientColor = Color(0x0A2C3E50),
    spotColor = Color(0x0F2C3E50)
)

/** 按压微动效：按下轻微缩放，松手回弹并执行点击。 */
@Composable
fun Modifier.pressable(scale: Float = 0.97f, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val anim by animateFloatAsState(
        targetValue = if (pressed) scale else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "pressScale"
    )
    this.graphicsLayer(scaleX = anim, scaleY = anim)
        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
}

/** 列表行按下时的柔和背景过渡（替代生硬高亮）。 */
@Composable
fun Modifier.pressRow(pressedColor: Color, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        targetValue = if (pressed) pressedColor else Color.Transparent,
        animationSpec = tween(120), label = "pressRow"
    )
    this.background(bg).clickable(interactionSource = interaction, indication = null, onClick = onClick)
}
