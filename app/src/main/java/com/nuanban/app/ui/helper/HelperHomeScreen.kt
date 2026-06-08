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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.nuanban.app.data.Peer
import com.nuanban.app.ui.theme.FeishuRed
import com.nuanban.app.ui.theme.FeishuSubText

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HelperHomeScreen(vm: HelperViewModel, onSwitch: () -> Unit = {}) {
    val state by vm.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { vm.load() }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { vm.bind(it) }
    }

    var menuPeer by remember { mutableStateOf<Peer?>(null) }
    var renamePeer by remember { mutableStateOf<Peer?>(null) }
    var showInput by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("我家的人", fontSize = 26.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = onSwitch) { Text("切换身份", fontSize = 14.sp) }
        }
        Text("本机 ${android.os.Build.MODEL}", fontSize = 13.sp, color = FeishuSubText)

        Button(
            onClick = {
                scanLauncher.launch(
                    ScanOptions()
                        .setOrientationLocked(true)
                        .setCaptureActivity(com.nuanban.app.helper.PortraitCaptureActivity::class.java)
                        .setBeepEnabled(false)
                        .setPrompt("对准老人手机上的码")
                )
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("＋ 扫码绑定老人", fontSize = 18.sp) }

        OutlinedButton(
            onClick = { showInput = true },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text("输入编号绑定", fontSize = 16.sp) }

        if (state.peers.isNotEmpty()) {
            Text("点击拨打 · 长按改名或删除", fontSize = 13.sp, color = FeishuSubText)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.peers) { p ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = { com.nuanban.app.helper.CallActivity.start(context, p.deviceId) },
                            onLongClick = { menuPeer = p },
                        ),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(state.displayName(p), fontSize = 20.sp, fontWeight = FontWeight.Medium)
                            Text("编号 ${p.deviceId.takeLast(6)}", fontSize = 13.sp, color = FeishuSubText)
                        }
                        Text("拨打", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp,
                            fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        state.error?.let { Text("出错：$it", fontSize = 14.sp, color = FeishuRed) }
    }

    if (showInput) {
        var input by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showInput = false },
            title = { Text("输入老人编号") },
            text = {
                OutlinedTextField(value = input, onValueChange = { input = it }, singleLine = true,
                    label = { Text("粘贴或输入老人手机上的编号") })
            },
            confirmButton = {
                TextButton(onClick = { vm.bind(input); showInput = false }) { Text("绑定") }
            },
            dismissButton = { TextButton(onClick = { showInput = false }) { Text("取消") } },
        )
    }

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
                    Text("删除", color = FeishuRed)
                }
            },
        )
    }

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
