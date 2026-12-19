package com.vaultchat.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vaultchat.app.data.UserProfile
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(vm: AppViewModel) {
    BackHandler { vm.goBack() }
    val st by vm.search.collectAsState()
    val me by vm.me.collectAsState()
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { delay(200); runCatching { focus.requestFocus() } }
    LaunchedEffect(q) { delay(250); vm.search(q) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.goBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } },
                title = {
                    OutlinedTextField(
                        value = q, onValueChange = { q = it }, singleLine = true,
                        placeholder = { Text("ID أو @اسم مستخدم أو اسم", fontSize = 14.sp) },
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val noResult = st.done && st.local.isEmpty() && st.global == null
            when {
                q.isBlank() -> Hint("ابحث برمز الشخص (8 أرقام) أو اسمه أو @اسم المستخدم")
                st.loading && st.local.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                noResult -> Hint("ما لقيت أي مستخدم")
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    if (st.local.isNotEmpty()) {
                        item { Head("الناس اللي معك") }
                        items(st.local, key = { "l" + it.uid }) { u -> PersonRow(u, vm, self = false) }
                    }
                    st.global?.let { g ->
                        item { if (st.local.isNotEmpty()) Head("نتيجة الـ ID / اليوزر") }
                        item(key = "g" + g.uid) { PersonRow(g, vm, self = g.uid == me?.uid) }
                    }
                    if (st.loading) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) } }
                }
            }
        }
    }
}

@Composable private fun Hint(t: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(t, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun Head(t: String) {
    Text(t, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp))
}

@Composable
private fun PersonRow(u: UserProfile, vm: AppViewModel, self: Boolean) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !self) { vm.openChat(u.uid) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.clickable(enabled = !self) { vm.openProfile(u.uid) }) { Avatar(u.photo, u.name, 52.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            VerifiedName(u.name, u.verified)
            Text(
                if (self) "أنت" else u.bio.ifBlank { displayId(u.code) },
                fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!self) FilledTonalIconButton(onClick = { vm.openChat(u.uid) }) { Icon(Icons.Filled.Chat, "محادثة") }
    }
}
