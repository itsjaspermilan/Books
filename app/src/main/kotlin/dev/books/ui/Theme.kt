package dev.books.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Material 3 Expressive theme; colours follow the wallpaper (Material You) and dark mode. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BooksTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(primary = Color(0xFFFFB59A), onPrimary = Color(0xFF561F0A), primaryContainer = Color(0xFF723520), onPrimaryContainer = Color(0xFFFFDBCF), secondary = Color(0xFFE7BDB0), secondaryContainer = Color(0xFF5D4036), tertiary = Color(0xFFD9C58D), surface = Color(0xFF1A110E), surfaceContainer = Color(0xFF271D1A), background = Color(0xFF1A110E))
        else -> lightColorScheme(primary = Color(0xFF8F4C33), onPrimary = Color.White, primaryContainer = Color(0xFFFFDBCF), onPrimaryContainer = Color(0xFF380D00), secondary = Color(0xFF77574C), secondaryContainer = Color(0xFFFFDBCF), tertiary = Color(0xFF6B5E2F), surface = Color(0xFFFFF8F6), surfaceContainer = Color(0xFFFCEAE4), background = Color(0xFFFFF8F6))
    }
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), content = content)
}
