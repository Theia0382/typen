package com.starpiece.docunote.presentation.compose.screens.components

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.R

/**
 * 이미지 배치 모드 안내 배너 — "이미지를 넣을 위치를 누르세요" 와 취소 버튼.
 *
 * 편집 캔버스 영역 상단 중앙에 내용 크기로 뜬다(캔버스 입력을 되도록 가리지 않는다). 배치 모드인 동안만
 * 호출자가 합성한다. 취소는 배치 모드를 끝내는 입력 중 하나다(Back · Esc · 도구 전환과 같은 처분 —
 * 호출자가 [onCancel] 에 잇는다).
 *
 * @param onCancel 취소 버튼 탭 콜백.
 * @param modifier 배치 modifier (호출자가 상단 중앙 정렬·여백을 준다).
 */
@Composable
internal fun ImagePlacementBanner(
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.testTag(ImagePlacementBannerTestTags.BANNER),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.image_placement_banner_message),
                style = MaterialTheme.typography.bodyMedium
            )
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag(ImagePlacementBannerTestTags.CANCEL)
            ) {
                Text(text = stringResource(R.string.image_placement_banner_cancel))
            }
        }
    }
}

/** [ImagePlacementBanner] 의 테스트 태그. */
internal object ImagePlacementBannerTestTags {
    const val BANNER = "imagePlacementBanner"
    const val CANCEL = "imagePlacementBannerCancel"
}
