package com.nuanban.app.ui.role

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuanban.app.ui.theme.FeishuBlue
import com.nuanban.app.ui.theme.FeishuSubText

@Composable
fun RoleScreen(onChoose: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("暖伴", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = FeishuBlue)
        Spacer(Modifier.height(8.dp))
        Text("远程帮家里人用手机", fontSize = 16.sp, color = FeishuSubText)
        Spacer(Modifier.height(48.dp))

        RoleCard(
            title = "我是老人",
            subtitle = "让孩子远程帮我",
            filled = true,
            onClick = { onChoose("elder") },
        )
        Spacer(Modifier.height(16.dp))
        RoleCard(
            title = "我帮别人",
            subtitle = "远程协助家里老人",
            filled = false,
            onClick = { onChoose("helper") },
        )
    }
}

@Composable
private fun RoleCard(title: String, subtitle: String, filled: Boolean, onClick: () -> Unit) {
    val container = if (filled) FeishuBlue else MaterialTheme.colorScheme.surface
    val titleColor = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (filled) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else FeishuSubText
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth().height(110.dp),
    ) {
        Column(
            Modifier.fillMaxSize().padding(start = 24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = titleColor)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, fontSize = 15.sp, color = subColor)
        }
    }
}
