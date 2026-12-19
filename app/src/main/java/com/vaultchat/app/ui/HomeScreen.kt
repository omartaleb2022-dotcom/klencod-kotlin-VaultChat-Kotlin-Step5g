package com.vaultchat.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vaultchat.app.data.ChatSummary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class HomeTab(val label: String, val icon: ImageVector) {
    Chats("المحادثات", Icons.Filled.Chat),
    Status("الحالات", Icons.Filled.Circle),
    Games("الألعاب", Icons.Filled.SportsEsports),
    Shop("المتجر", Icons.Filled.Storefront),
    Settings("الإعدادات", Icons.Filled.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: AppViewModel) {
    // التبويب بالـ ViewModel: الرجوع من عارض الحالات يعيد بناء الشاشة وما نبغى يرجع للمحادثات
    val tabIdx by vm.homeTab.collectAsState()
    val tab = HomeTab.entries[tabIdx.coerceIn(0, HomeTab.entries.lastIndex)]
    val chats by vm.chats.collectAsState()
    val statusUnseen by vm.statusUnseen.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("VAULT CHAT", fontWeight = FontWeight.ExtraBold) },
                actions = { IconButton(onClick = { vm.openSearch() }) { Icon(Icons.Filled.Search, "بحث") } },
            )
        },
        bottomBar = {
            NavigationBar {
                HomeTab.entries.forEach { t ->
                    val unread = when (t) { HomeTab.Chats -> chats.sumOf { it.unread }; HomeTab.Status -> statusUnseen; else -> 0 }
                    NavigationBarItem(
                        selected = tab == t, onClick = { vm.setHomeTab(t.ordinal); vm.peekUpl() }, label = { Text(t.label, fontSize = 10.sp, maxLines = 1) },
                        icon = {
                            BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 99) "99+" else "$unread") } }) {
                                Icon(t.icon, contentDescription = t.label)
                            }
                        },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == HomeTab.Chats) FloatingActionButton(onClick = { vm.openSearch() }) { Icon(Icons.Filled.PersonAdd, "محادثة جديدة") }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            UploadBanner(vm)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    HomeTab.Chats -> ChatList(chats, vm)
                    HomeTab.Status -> StatusTab(vm)
                    HomeTab.Settings -> SettingsTab(vm)
                    else -> Soon(tab.label)
                }
            }
        }
    }
}

@Composable
private fun Soon(name: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("$name — قيد التحويل لـ Kotlin (خطوة قادمة)", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChatList(chats: List<ChatSummary>, vm: AppViewModel) {
    val people by vm.people.collectAsState()
    if (chats.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("ما في محادثات بعد — ابحث عن شخص بالزر 👤+", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(chats, key = { it.peer }) { c ->
            val p = people[c.peer]
            Row(
                Modifier.fillMaxWidth().clickable { vm.openChat(c.peer) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(p?.photo.orEmpty(), p?.name.orEmpty())
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    VerifiedName(p?.name.orEmpty(), p?.verified == true)
                    Text(
                        when (c.lastType) { "voice" -> "🎤 رسالة صوتية"; "file" -> "ملف: " + c.last.ifBlank { "📎" }; else -> c.last }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(fmtTime(c.ts), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (c.unread > 0) {
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                                .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp).padding(horizontal = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("${c.unread}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimary) }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
    }
}

@Composable
private fun SettingsTab(vm: AppViewModel) {
    val me by vm.me.collectAsState()
    var name by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var dirty by remember { mutableStateOf(false) }
    // نملأ الحقول من الحساب، وما نكتب فوق اللي عم يعدّله المستخدم
    LaunchedEffect(me?.name, me?.bio) { if (!dirty) { name = me?.name.orEmpty(); bio = me?.bio.orEmpty() } }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) vm.changePhoto(uri) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.clickable { pick.launch("image/*") }) {
            Avatar(me?.photo.orEmpty(), me?.name.orEmpty(), 104.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.PhotoCamera, "تغيير الصورة", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp)) }
        }
        Spacer(Modifier.height(8.dp))
        Text(displayId(me?.code.orEmpty()), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it; dirty = true }, singleLine = true,
            label = { Text("الاسم") }, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = bio, onValueChange = { bio = it; dirty = true }, maxLines = 4,
            label = { Text("نبذة عنك") }, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = { vm.saveProfile(name, bio); dirty = false },
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text("حفظ") }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = { vm.signOut() }, modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) { Text("تسجيل الخروج", color = MaterialTheme.colorScheme.error) }
    }
}

private fun fmtTime(ts: Long): String {
    if (ts <= 0) return ""
    val now = Calendar.getInstance()
    val t = Calendar.getInstance().apply { timeInMillis = ts }
    val sameDay = now.get(Calendar.YEAR) == t.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == t.get(Calendar.DAY_OF_YEAR)
    return SimpleDateFormat(if (sameDay) "HH:mm" else "d/M", Locale.getDefault()).format(Date(ts))
}
