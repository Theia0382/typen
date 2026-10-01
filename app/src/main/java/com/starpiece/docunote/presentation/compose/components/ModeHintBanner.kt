package com.starpiece.docunote.presentation.compose.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * 일시 모드 안내 배너 — 무엇을 하라는 문구와 취소 버튼 한 줄.
 *
 * 한 번 고르거나 놓으면 끝나는 일시 모드(색상 팔레트 스포이드 · 이미지 배치 모드)가 화면 상단 중앙에 띄운다. 내용 크기로만
 * 떠서 아래 입력 표면을 되도록 가리지 않는다. 위치(정렬 · 여백)는 호출자가 [modifier] 로 정하고,
 * 취소가 모드를 어떻게 끝낼지도 호출자가 [onCancel] 에 잇는다.
 *
 * 툴바 패키지와 화면 패키지가 모두 쓸 수 있도록 두 패키지 밖에 둔다.
 *
 * @param message 안내 문구
 * @param cancelLabel 취소 버튼 라벨
 * @param onCancel 취소 버튼 탭 콜백
 * @param modifier 배치 modifier
 */
@Composable
internal fun ModeHintBanner(
    message: String,
    cancelLabel: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.testTag(ModeHintBannerTestTags.BANNER),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag(ModeHintBannerTestTags.CANCEL)
            ) {
                Text(text = cancelLabel)
            }
        }
    }
}

/** [ModeHintBanner] 의 테스트 태그. */
internal object ModeHintBannerTestTags {
    const val BANNER = "modeHintBanner"
    const val CANCEL = "modeHintBannerCancel"
}
