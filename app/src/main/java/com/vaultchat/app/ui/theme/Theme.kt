package com.vaultchat.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection

val VaultBg = Color(0xFF05070D)
val VaultSurface = Color(0xFF0E1420)
val VaultSurface2 = Color(0xFF161E2E)
val VaultAccent = Color(0xFF4F8CFF)
val VaultText = Color(0xFFE8ECF5)
val VaultMuted = Color(0xFF8A94A8)

private val Dark = darkColorScheme(
    primary = VaultAccent, onPrimary = Color.White,
    background = VaultBg, onBackground = VaultText,
    surface = VaultSurface, onSurface = VaultText,
    surfaceVariant = VaultSurface2, onSurfaceVariant = VaultMuted,
    error = Color(0xFFFF5A6A),
)
private val Light = lightColorScheme(
    primary = Color(0xFF2F6BFF), background = Color(0xFFF4F6FB), surface = Color.White,
)

/** ثيم VAULT + اتجاه RTL للعربية. */
@Composable
fun VaultTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
    }
}
