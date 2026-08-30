package com.starpiece.docunote.presentation.compose.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Docunote Material 3 Typography Scale
 *
 * Material 3 권장 타이포그래피 스케일을 따릅니다.
 * Display, Headline, Title, Body, Label 총 5가지 카테고리로 구성됩니다.
 *
 * 사용 예시:
 * - Display: 큰 헤드라인 (온보딩, 랜딩 페이지)
 * - Headline: 섹션 제목
 * - Title: 카드 제목, 다이얼로그 제목
 * - Body: 본문 텍스트
 * - Label: 버튼, 탭, 작은 라벨
 */
val DocunoteTypography = Typography(
    // ========================================
    // Display: 큰 헤드라인 (랜딩 페이지, 온보딩)
    // ========================================
    displayLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.25).sp
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = 0.sp
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.sp
    ),

    // ========================================
    // Headline: 섹션 제목
    // ========================================
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp
    ),

    // ========================================
    // Title: 카드 제목, 다이얼로그 제목
    // ========================================
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),

    // ========================================
    // Body: 본문 텍스트
    // ========================================
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    ),

    // ========================================
    // Label: 버튼, 탭, 라벨
    // ========================================
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
)

/**
 * [DocunoteTypography] 의 15 스타일 메트릭 템플릿(size/line-height/tracking/weight)에
 * chrome 폰트 패밀리 [sans] 를 주입해 조립합니다.
 *
 * 메트릭은 템플릿을 그대로 유지하고 `fontFamily` 만 교체하는 순수 함수입니다.
 *
 * @param sans chrome 전 텍스트에 적용할 SANS [FontFamily]
 * @return 15 스타일 전부에 [sans] 가 주입된 [Typography]
 */
fun buildDocunoteTypography(sans: FontFamily): Typography = Typography(
    displayLarge = DocunoteTypography.displayLarge.copy(fontFamily = sans),
    displayMedium = DocunoteTypography.displayMedium.copy(fontFamily = sans),
    displaySmall = DocunoteTypography.displaySmall.copy(fontFamily = sans),
    headlineLarge = DocunoteTypography.headlineLarge.copy(fontFamily = sans),
    headlineMedium = DocunoteTypography.headlineMedium.copy(fontFamily = sans),
    headlineSmall = DocunoteTypography.headlineSmall.copy(fontFamily = sans),
    titleLarge = DocunoteTypography.titleLarge.copy(fontFamily = sans),
    titleMedium = DocunoteTypography.titleMedium.copy(fontFamily = sans),
    titleSmall = DocunoteTypography.titleSmall.copy(fontFamily = sans),
    bodyLarge = DocunoteTypography.bodyLarge.copy(fontFamily = sans),
    bodyMedium = DocunoteTypography.bodyMedium.copy(fontFamily = sans),
    bodySmall = DocunoteTypography.bodySmall.copy(fontFamily = sans),
    labelLarge = DocunoteTypography.labelLarge.copy(fontFamily = sans),
    labelMedium = DocunoteTypography.labelMedium.copy(fontFamily = sans),
    labelSmall = DocunoteTypography.labelSmall.copy(fontFamily = sans)
)
