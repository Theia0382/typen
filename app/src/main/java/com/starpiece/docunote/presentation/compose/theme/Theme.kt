package com.starpiece.docunote.presentation.compose.theme

import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/**
 * Docunote Material 3 Theme
 *
 * Material 3 디자인 시스템을 구현하는 최상위 테마 함수입니다.
 * Color, Typography, Shape를 통합하여 일관된 디자인을 제공합니다.
 *
 * @param darkTheme Dark 모드 활성화 여부 (기본값: 시스템 설정 따름)
 * @param dynamicColor Dynamic Color 활성화 여부 (Android 12 이상, 기본값: false)
 * @param content 테마가 적용될 Composable 콘텐츠
 *
 * 사용 예시:
 * ```kotlin
 * DocunoteTheme {
 *     Surface {
 *         MyScreen()
 *     }
 * }
 * ```
 *
 * Dark 모드 강제 활성화:
 * ```kotlin
 * DocunoteTheme(darkTheme = true) {
 *     MyScreen()
 * }
 * ```
 */
@Composable
fun DocunoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        // Android 12 이상에서 Dynamic Color 지원
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context)
            else dynamicLightColorScheme(context)
        }
        // Dark 모드
        darkTheme -> DarkColorScheme
        // Light 모드 (기본)
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = rememberDocunoteTypography(),
        shapes = DocunoteShapes,
        content = content
    )
}

/**
 * assets/fonts 의 Noto Sans CJK KR 을 로드해 chrome SANS [FontFamily][androidx.compose.ui.text.font.FontFamily] 를
 * 구성하고, [buildDocunoteTypography] 로 15 스타일에 주입한 [Typography] 를 반환합니다.
 *
 * `Font(path, assetManager)` 가 [AssetManager][android.content.res.AssetManager] 를 요구해 top-level
 * 상수로 만들 수 없으므로, 현재 [LocalContext] 의 asset manager 로 패밀리를 조립하는 Composable 로 둡니다.
 */
@Composable
private fun rememberDocunoteTypography(): Typography {
    val assets = LocalContext.current.assets
    val sans = remember(assets) { buildDocunoteSansFontFamily(assets) }
    return remember(sans) { buildDocunoteTypography(sans) }
}

// ========================================
// Preview Functions
// ========================================

/**
 * DocunoteTheme Preview
 *
 * Light와 Dark 모드 모두에서 테마가 올바르게 적용되는지 확인합니다.
 * Typography 스케일, Color Scheme, Shape System의 조합을 시각적으로 검증합니다.
 */
@Preview(name = "Light Theme", showBackground = true)
@Preview(name = "Dark Theme", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ThemePreview() {
    DocunoteTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Typography Preview
                Text(
                    text = "Display Large",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Headline Medium",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Title Large",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Body Large - 본문 텍스트",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Label Medium",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Color & Shape Preview
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary,
                            shape = MaterialTheme.shapes.medium
                        )
                )
            }
        }
    }
}

/**
 * Color Palette Preview
 *
 * 주요 색상 팔레트를 한눈에 확인할 수 있는 Preview입니다.
 */
@Preview(name = "Color Palette - Light", showBackground = true)
@Preview(name = "Color Palette - Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ColorPalettePreview() {
    DocunoteTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Primary
                Box(
                    modifier = Modifier
                        .size(width = 200.dp, height = 60.dp)
                        .background(MaterialTheme.colorScheme.primary)
                )
                Text(
                    text = "Primary Color",
                    style = MaterialTheme.typography.bodyMedium
                )

                // Secondary
                Box(
                    modifier = Modifier
                        .size(width = 200.dp, height = 60.dp)
                        .background(MaterialTheme.colorScheme.secondary)
                )
                Text(
                    text = "Secondary Color",
                    style = MaterialTheme.typography.bodyMedium
                )

                // Surface
                Box(
                    modifier = Modifier
                        .size(width = 200.dp, height = 60.dp)
                        .background(MaterialTheme.colorScheme.surface)
                )
                Text(
                    text = "Surface Color",
                    style = MaterialTheme.typography.bodyMedium
                )

                // Error
                Box(
                    modifier = Modifier
                        .size(width = 200.dp, height = 60.dp)
                        .background(MaterialTheme.colorScheme.error)
                )
                Text(
                    text = "Error Color",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
