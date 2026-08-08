package com.starpiece.docunote.presentation.compose.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Docunote Material 3 Shape System
 *
 * Material 3 Shape System을 따르는 모서리 반경 정의.
 * 작은 컴포넌트부터 큰 컴포넌트까지 일관된 라운딩을 제공합니다.
 *
 * 사용 예시:
 * - ExtraSmall: 작은 뱃지, 인디케이터 (2dp)
 * - Small: 버튼, 칩, 작은 컴포넌트 (4dp)
 * - Medium: 카드, 입력 필드 (8dp)
 * - Large: 다이얼로그, 바텀 시트 (20dp)
 * - ExtraLarge: 모달, 큰 컨테이너 (32dp)
 */
val DocunoteShapes = Shapes(
    // ExtraSmall: 작은 뱃지, 인디케이터
    extraSmall = RoundedCornerShape(2.dp),

    // Small: 버튼, 칩, 작은 컴포넌트
    small = RoundedCornerShape(4.dp),

    // Medium: 카드, 입력 필드
    medium = RoundedCornerShape(8.dp),

    // Large: 다이얼로그, 바텀 시트
    large = RoundedCornerShape(20.dp),

    // ExtraLarge: 모달, 큰 컨테이너
    extraLarge = RoundedCornerShape(32.dp)
)
