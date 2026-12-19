package com.vaultchat.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AuthScreen(vm: AppViewModel) {
    val busy by vm.busy.collectAsState()
    var signup by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text("VAULT CHAT", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(24.dp))

        TabRow(selectedTabIndex = if (signup) 1 else 0, containerColor = MaterialTheme.colorScheme.background) {
            Tab(selected = !signup, onClick = { signup = false }, text = { Text("دخول") })
            Tab(selected = signup, onClick = { signup = true }, text = { Text("حساب جديد") })
        }
        Spacer(Modifier.height(16.dp))

        if (signup) {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                label = { Text("الاسم") }, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
        }
        OutlinedTextField(
            value = email, onValueChange = { email = it }, singleLine = true,
            label = { Text(if (signup) "البريد الإلكتروني" else "البريد أو اسم المستخدم") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = pass, onValueChange = { pass = it }, singleLine = true,
            label = { Text("كلمة المرور (6 أحرف على الأقل)") },
            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { TextButton(onClick = { showPass = !showPass }) { Text(if (showPass) "إخفاء" else "إظهار", fontSize = 12.sp) } },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(18.dp))

        Button(
            onClick = { if (signup) vm.signUp(email, pass, name) else vm.signIn(email, pass) },
            enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text(if (signup) "إنشاء الحساب" else "دخول", fontSize = 16.sp)
        }
        if (!signup) {
            TextButton(onClick = { vm.forgot(email) }, enabled = !busy) { Text("نسيت كلمة المرور؟") }
        }
    }
}

@Composable
fun VerifyScreen(vm: AppViewModel, email: String) {
    val wait by vm.resendIn.collectAsState()
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text("✉", fontSize = 54.sp)
        Spacer(Modifier.height(12.dp))
        Text("تأكد من بريدك", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("أرسلنا رابط التأكيد إلى", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(email, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            "افتح الرابط من بريدك (وشوف الرسائل غير المرغوبة كمان) وبعدها ارجع هون، رح يكمل تلقائياً.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, fontSize = 13.sp,
        )
        Spacer(Modifier.height(22.dp))
        Button(onClick = { vm.checkVerified(true) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("أكدت البريد") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { vm.resend() }, enabled = wait == 0, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text(if (wait > 0) "إعادة الإرسال بعد $wait ث" else "إعادة إرسال الرابط")
        }
        TextButton(onClick = { vm.cancelVerify() }) { Text("رجوع") }
    }
}
