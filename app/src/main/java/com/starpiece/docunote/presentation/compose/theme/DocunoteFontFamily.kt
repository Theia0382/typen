package com.starpiece.docunote.presentation.compose.theme

import android.content.res.AssetManager
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.starpiece.docunote.presentation.layout.FontResolver

/**
 * assets/fonts 의 Noto Sans CJK KR(Regular/Bold) 로 chrome UI 전용 Compose SANS [FontFamily] 를 구성합니다.
 *
 * 경로 상수는 [FontResolver] 의 콘텐츠/캔버스 Typeface 브리지와 동일 자산 파일을 공유합니다(폰트 단일 소스).
 * chrome 타이포스케일은 M3 관례상 단일 UI 폰트(SANS)만 사용하므로, SERIF/MONOSPACE 는 이 파일이
 * 구성하지 않습니다 — 콘텐츠·캔버스 폰트는 [FontResolver] 가 전담합니다.
 *
 * @param assetManager 폰트 자산을 로드할 [AssetManager]
 * @return Regular(400)+Bold(700) 를 묶은 chrome SANS [FontFamily]
 */
fun buildDocunoteSansFontFamily(assetManager: AssetManager): FontFamily = FontFamily(
    Font(
        path = FontResolver.ASSET_NOTO_SANS_CJK_REGULAR,
        assetManager = assetManager,
        weight = FontWeight.Normal
    ),
    Font(
        path = FontResolver.ASSET_NOTO_SANS_CJK_BOLD,
        assetManager = assetManager,
        weight = FontWeight.Bold
    )
)
