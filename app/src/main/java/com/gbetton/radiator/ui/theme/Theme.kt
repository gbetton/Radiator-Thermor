package com.gbetton.radiator.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColors = darkColorScheme()

/**
 * App-wide Material 3 theme. Uses dynamic colors on Android 12+ and the
 * default Material palette on older versions.
 *
 * The app is always dark, whatever the system setting, to match its night
 * background (decision recorded on issue #17).
 */
@Composable
fun RadiatorTheme(content: @Composable () -> Unit) {
    val colorScheme =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicDarkColorScheme(LocalContext.current) else DarkColors
    MaterialTheme(colorScheme = colorScheme, content = content)
}
