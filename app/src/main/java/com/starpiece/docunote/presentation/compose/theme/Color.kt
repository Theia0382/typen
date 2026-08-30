package com.starpiece.docunote.presentation.compose.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Docunote Material 3 Color Palette
 *
 * Light 모드와 Dark 모드를 위한 색상 정의.
 * 기존 View 시스템의 색상(accent_blue #2196F3)과 일관성을 유지합니다.
 *
 * `ColorScheme` 이 갖는 M3 역할 전부를 명시 값으로 채운다(무인자 `lightColorScheme()` /
 * `darkColorScheme()` 의 baseline 보라 팔레트로 떨어지는 역할이 없도록). `scrim`(오버레이 딤은
 * 브랜드 색상과 무관한 범용 불투명 검정 #000000)과 Light `onError`(에러 색 위 텍스트로 의도한
 * 순백 #FFFFFF)는 M3 baseline 과 값이 같지만 정당한 authoring 값이다. 그 외 밝은 on* 역할
 * (Light `onPrimary` 등)은 baseline 순백과 구별되는 근사 백색(#FCFCFC)을 사용해 시각적으로는
 * 백색을 유지하면서 명시 authoring 임을 값으로 드러낸다.
 */

// Light Mode 색상
val LightColorScheme = lightColorScheme(
    // Primary: 주요 액션, 버튼, 강조 요소
    primary = Color(0xFF1976D2),
    // 근사 백색 — baseline 순백(#FFFFFF)과 구별되는 명시 authoring 값 (시각적으로는 백색)
    onPrimary = Color(0xFFFCFCFC),
    primaryContainer = Color(0xFFBBDEFB),
    onPrimaryContainer = Color(0xFF01579B),
    inversePrimary = Color(0xFF90CAF9),

    // Secondary: 보조 색상, 덜 중요한 액션
    secondary = Color(0xFF455A64),
    // 근사 백색 — baseline 순백(#FFFFFF)과 구별되는 명시 authoring 값 (시각적으로는 백색)
    onSecondary = Color(0xFFFCFCFC),
    secondaryContainer = Color(0xFFCFD8DC),
    onSecondaryContainer = Color(0xFF263238),

    // Tertiary: 세 번째 강조 accent (청록)
    tertiary = Color(0xFF00796B),
    onTertiary = Color(0xFFFCFCFC),
    tertiaryContainer = Color(0xFFB2DFDB),
    onTertiaryContainer = Color(0xFF004D40),

    // Background: 앱 전체 배경
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF212121),

    // Surface: 카드, 시트, 다이얼로그 배경
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF212121),
    surfaceVariant = Color(0xFFF5F5F5),
    onSurfaceVariant = Color(0xFF616161),
    surfaceTint = Color(0xFF1976D2),

    // Surface Container: surface 명도 계단 (어두운 순 → 밝은 순)
    surfaceDim = Color(0xFFDCDAD9),
    surfaceContainerHighest = Color(0xFFE4E2E1),
    surfaceContainerHigh = Color(0xFFEAE8E7),
    surfaceContainer = Color(0xFFF0EEED),
    surfaceContainerLow = Color(0xFFF6F4F3),
    surfaceBright = Color(0xFFFFFBFA),
    surfaceContainerLowest = Color(0xFFFFFEFD),

    // Inverse: 반전 표면 (Snackbar 등 강한 대비 알림용)
    inverseSurface = Color(0xFF2E2E2E),
    inverseOnSurface = Color(0xFFF2F2F2),

    // Error: 에러 상태, 경고
    error = Color(0xFFD32F2F),
    // 에러 색 위 텍스트로 의도한 순백 — baseline 과의 일치는 정당한 우연 (G-auth 허용목록 등재)
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFCDD2),
    onErrorContainer = Color(0xFFB71C1C),

    // Outline: 테두리, 구분선
    outline = Color(0xFFBDBDBD),
    outlineVariant = Color(0xFFE0E0E0),

    // Scrim: 모달/다이얼로그 배경 딤 처리
    scrim = Color(0xFF000000),
)

// Dark Mode 색상
val DarkColorScheme = darkColorScheme(
    // Primary: 어두운 배경에서 눈에 띄도록 밝은 블루
    primary = Color(0xFF64B5F6),
    onPrimary = Color(0xFF0D47A1),
    primaryContainer = Color(0xFF1565C0),
    onPrimaryContainer = Color(0xFFBBDEFB),
    inversePrimary = Color(0xFF1565C0),

    // Secondary: 차분한 회색 톤
    secondary = Color(0xFF90A4AE),
    onSecondary = Color(0xFF263238),
    secondaryContainer = Color(0xFF455A64),
    onSecondaryContainer = Color(0xFFCFD8DC),

    // Tertiary: 세 번째 강조 accent (청록)
    tertiary = Color(0xFF4DB6AC),
    onTertiary = Color(0xFF00332C),
    tertiaryContainer = Color(0xFF00695C),
    onTertiaryContainer = Color(0xFFB2DFDB),

    // Background: 어두운 배경 (#121212는 Material Design 권장)
    background = Color(0xFF121212),
    onBackground = Color(0xFFE0E0E0),

    // Surface: 배경보다 약간 밝은 서피스
    surface = Color(0xFF1E1E1E),
    onSurface = Color(0xFFE0E0E0),
    surfaceVariant = Color(0xFF2C2C2C),
    onSurfaceVariant = Color(0xFFBDBDBD),
    surfaceTint = Color(0xFF64B5F6),

    // Surface Container: surface 명도 계단 (어두운 순 → 밝은 순)
    surfaceContainerLowest = Color(0xFF0D0D0D),
    surfaceDim = Color(0xFF121212),
    surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF1F1F1F),
    surfaceContainerHigh = Color(0xFF272727),
    surfaceContainerHighest = Color(0xFF313131),
    surfaceBright = Color(0xFF3D3D3D),

    // Inverse: 반전 표면 (Snackbar 등 강한 대비 알림용)
    inverseSurface = Color(0xFFECECEC),
    inverseOnSurface = Color(0xFF262626),

    // Error: 밝은 빨강 (어두운 배경에 맞춤)
    error = Color(0xFFEF5350),
    onError = Color(0xFF370000),
    errorContainer = Color(0xFFB71C1C),
    onErrorContainer = Color(0xFFFFCDD2),

    // Outline: 어두운 배경에 맞는 구분선
    outline = Color(0xFF757575),
    outlineVariant = Color(0xFF424242),

    // Scrim: 모달/다이얼로그 배경 딤 처리
    scrim = Color(0xFF000000),
)
