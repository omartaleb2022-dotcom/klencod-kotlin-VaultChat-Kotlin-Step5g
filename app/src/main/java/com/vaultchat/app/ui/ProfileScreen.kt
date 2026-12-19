package com.vaultchat.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(vm: AppViewModel, peer: String, from: Screen) {
    BackHandler { vm.goBack() }
    val people by vm.people.collectAsState()
    val u = people[peer]
    var zoom by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = { vm.goBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } },
            )
        },
    ) { pad ->
        if (u == null) {
            Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.clickable { zoom = true }) { Avatar(u.photo, u.name, 128.dp) }
            Spacer(Modifier.height(16.dp))
            VerifiedName(u.name, u.verified, size = 22.sp)
            Spacer(Modifier.height(4.dp))
            Text(displayId(u.code), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            if (u.bio.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Text(u.bio, textAlign = TextAlign.Center, fontSize = 15.sp)
            }
            Spacer(Modifier.height(24.dp))
            Button(onClick = { vm.chatFromProfile(peer, from) }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Icon(Icons.Filled.Chat, null); Spacer(Modifier.width(8.dp)); Text("محادثة")
            }
        }
    }

    if (zoom && u != null) {
        val bmp = remember(u.photo) { decodeDataUrl(u.photo) }
        if (bmp != null) Dialog(onDismissRequest = { zoom = false }) {
            Image(
                bitmap = bmp.asImageBitmap(), contentDescription = u.name, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().clickable { zoom = false },
            )
        }
    }
}
