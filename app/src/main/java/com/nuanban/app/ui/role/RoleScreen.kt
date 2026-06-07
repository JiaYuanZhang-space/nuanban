package com.nuanban.app.ui.role

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun RoleScreen(onChoose: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("暖伴", fontSize = 40.sp)
        Button(onClick = { onChoose("elder") }, modifier = Modifier.fillMaxWidth().height(96.dp)) {
            Text("我是老人（被帮助）", fontSize = 26.sp)
        }
        Button(onClick = { onChoose("helper") }, modifier = Modifier.fillMaxWidth().height(96.dp)) {
            Text("我帮别人", fontSize = 26.sp)
        }
    }
}
