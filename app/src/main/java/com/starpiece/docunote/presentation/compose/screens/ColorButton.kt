package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * 색상 선택 버튼
 *
 * Phase 3 Stage 8: DrawTab UI 구현
 *
 * 원형 색상 버튼으로, 선택 상태에 따라 시각적 피드백을 제공합니다.
 *
 * **시각적 특성**:
 * - 크기: 48dp 원형
 * - 선택 상태: 굵은 테두리 (3dp) + 체크 아이콘
 * - 비선택 상태: 얇은 테두리 (1dp)
 * - 체크 아이콘 색상: 배경 밝기에 따라 자동 조정 (명도 기반)
 *
 * **접근성**:
 * - 터치 영역 충분 (48dp ≥ 최소 터치 영역 44dp)
 * - 색상만으로 선택 상태를 표시하지 않음 (체크 아이콘 추가)
 * - Dark Theme 지원 (테두리 색상 자동 조정)
 *
 * @param color ARGB 색상 값 (Int 형식)
 * @param selected 선택 상태
 * @param onClick 클릭 콜백
 * @param modifier Modifier
 */
@Composable
fun ColorButton(
    color: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val composeColor = Color(color)

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(composeColor)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            // 체크 아이콘 색상: 배경 밝기에 따라 자동 조정
            // luminance > 0.5: 밝은 배경 → 검정 아이콘
            // luminance ≤ 0.5: 어두운 배경 → 흰색 아이콘
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "선택됨",
                tint = if (composeColor.luminance() > 0.5f) Color.Black else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

// ===== Previews =====

/**
 * Preview 1: 검정 색상 버튼 (선택됨)
 *
 * 어두운 배경에 흰색 체크 아이콘
 */
@Preview(showBackground = true)
@Composable
fun ColorButtonBlackSelectedPreview() {
    DocunoteTheme {
        ColorButton(
            color = PenColors.BLACK,
            selected = true,
            onClick = {}
        )
    }
}

/**
 * Preview 2: 검정 색상 버튼 (선택 안 됨)
 *
 * 얇은 테두리만 표시
 */
@Preview(showBackground = true)
@Composable
fun ColorButtonBlackUnselectedPreview() {
    DocunoteTheme {
        ColorButton(
            color = PenColors.BLACK,
            selected = false,
            onClick = {}
        )
    }
}

/**
 * Preview 3: 빨강 색상 버튼 (선택됨)
 *
 * 중간 밝기 배경에 흰색 체크 아이콘
 */
@Preview(showBackground = true)
@Composable
fun ColorButtonRedSelectedPreview() {
    DocunoteTheme {
        ColorButton(
            color = PenColors.RED,
            selected = true,
            onClick = {}
        )
    }
}

/**
 * Preview 4: 노랑 형광펜 색상 (선택됨)
 *
 * 밝은 배경에 검정 체크 아이콘
 */
@Preview(showBackground = true)
@Composable
fun ColorButtonYellowHighlighterPreview() {
    DocunoteTheme {
        ColorButton(
            color = 0x80FFFF00.toInt(),  // 반투명 노랑
            selected = true,
            onClick = {}
        )
    }
}

/**
 * Preview 5: Dark Theme (파랑 색상)
 */
@Preview(showBackground = true)
@Composable
fun ColorButtonDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        ColorButton(
            color = PenColors.BLUE,
            selected = true,
            onClick = {}
        )
    }
}
