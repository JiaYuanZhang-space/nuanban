package com.nuanban.app.ui.helper

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.nuanban.app.data.Peer

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HelperHomeScreen(vm: HelperViewModel) {
    val state by vm.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { vm.ensureRegistered(android.os.Build.MODEL) }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { vm.onScanned(it) }
    }

    var menuPeer by remember { mutableStateOf<Peer?>(null) }   // 长按弹出的操作对象
    var renamePeer by remember { mutableStateOf<Peer?>(null) } // 正在重命名的对象

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("我家的人", fontSize = 28.sp)
        Text("本机：${android.os.Build.MODEL}  编号 ${state.deviceId?.takeLast(6) ?: "…"}", fontSize = 16.sp)
        Button(
            onClick = {
                scanLauncher.launch(ScanOptions().setOrientationLocked(false).setPrompt("对准老人手机上的码"))
            },
            modifier = Modifier.fillMaxWidth().height(80.dp)
        ) { Text("扫码绑定老人", fontSize = 22.sp) }

        Text("点击拨打 · 长按可改名/删除", fontSize = 14.sp, color = Color.Gray)

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.peers) { p ->
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .combinedClickable(
                            onClick = { com.nuanban.app.helper.CallActivity.start(context, p.deviceId) },
                            onLongClick = { menuPeer = p },
                        ),
                ) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        Text("帮 ${state.displayName(p)}  ·  编号 ${p.deviceId.takeLast(6)}", fontSize = 20.sp)
                    }
                }
            }
        }
        state.error?.let { Text("出错：$it", fontSize = 18.sp) }
    }

    // 长按操作菜单
    menuPeer?.let { p ->
        AlertDialog(
            onDismissRequest = { menuPeer = null },
            title = { Text(state.displayName(p)) },
            text = { Text("编号 ${p.deviceId.takeLast(6)}") },
            confirmButton = {
                TextButton(onClick = { renamePeer = p; menuPeer = null }) { Text("改名") }
            },
            dismissButton = {
                TextButton(onClick = { vm.deletePeer(p.deviceId); menuPeer = null }) {
                    Text("删除", color = Color.Red)
                }
            },
        )
    }

    // 重命名对话框
    renamePeer?.let { p ->
        var input by remember(p.deviceId) { mutableStateOf(state.displayName(p)) }
        AlertDialog(
            onDismissRequest = { renamePeer = null },
            title = { Text("改名") },
            text = {
                OutlinedTextField(value = input, onValueChange = { input = it }, singleLine = true,
                    label = { Text("给老人起个名字，如 妈妈") })
            },
            confirmButton = {
                TextButton(onClick = { vm.setAlias(p.deviceId, input); renamePeer = null }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renamePeer = null }) { Text("取消") } },
        )
    }
}
