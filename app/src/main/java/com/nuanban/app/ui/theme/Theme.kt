package com.nuanban.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 飞书风格配色
val FeishuBlue = Color(0xFF3370FF)
val FeishuBg = Color(0xFFF5F6F7)
val FeishuText = Color(0xFF1F2329)
val FeishuSubText = Color(0xFF8F959E)
val FeishuRed = Color(0xFFF54A45)
val FeishuGreen = Color(0xFF34C724)

private val NuanbanColors = lightColorScheme(
    primary = FeishuBlue,
    onPrimary = Color.White,
    background = FeishuBg,
    onBackground = FeishuText,
    surface = Color.White,
    onSurface = FeishuText,
    surfaceVariant = Color.White,
    error = FeishuRed,
    onError = Color.White,
)

@Composable
fun NuanbanTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = NuanbanColors, content = content)
}
