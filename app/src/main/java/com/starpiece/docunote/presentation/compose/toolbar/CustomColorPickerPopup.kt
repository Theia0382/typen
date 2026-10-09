package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * 색상 팔레트 모달 창 안의 커스텀 색 편집 카드 — [HsvColorField](Hue 슬라이더 + SV 면)와
 * [HexColorField] 를 한 데 묶는다. 호출부([ColorPaletteSelector])가 [PaletteModalWindow] 로
 * 감싸 focus·dim·바깥 탭 닫기·`Back`·`Esc`·일시정지 닫힘을 제공하므로, 이 컴포저블 자신은
 * 창을 만들지 않는 카드 콘텐츠일 뿐이다.
 *
 * **폭** — 그리드 카드([ColorPalettePopup])와 같은 외곽 폭 [PopupOuterWidth] · 좌우 안쪽 여백
 * [PopupContentPadding] 을 스스로 정한다. 창 골격은 카드를 폭 제약 없이 재므로, 폭을 정하지
 * 않으면 폭을 채우는 색 고르기 면 · Hue 슬라이더가 제 최소 폭으로 오그라든다. 세로 여백은 더하지
 * 않는다 — 색상 코드 입력 중 키보드가 배치 영역을 줄여도 카드 높이가 가능한 한 들어가게 한다.
 *
 * **수명** — `pickerRgb` 는 이 카드가 화면에 떠 있는 구간 한정 임시 UI 상태다. [currentColor] 를
 * key 로 재정렬되므로, 카드를 다시 열거나(그리드 → "사용자 지정…") 자기 확정이 되먹여져
 * [currentColor] 가 바뀌면 그 값을 새 base 로 다시 시작한다.
 *
 * **커밋** — 표면 알파 합성 산식 [composeSurfaceColor] 는 호출부([ColorPaletteSelector])가
 * 적용한다 — 이 컴포저블은 RGB 만 [onPickerCommit] 으로 올린다(미리보기 칩만 이 컴포저블 안에서
 * 직접 합성해 보여준다). 색상 코드 필드는 유효 6자리가 되는 순간 commit 하고, 색 고르기 면은
 * 손을 떼어 끝난 제스처마다 commit 한다 — 두 표면 모두 확정 키 없이 조작 단위 종료 = commit 1회다.
 * 시스템 터치 취소로 끝난 색 고르기 면 · Hue 제스처는 commit 하지 않는다(끌기 전 값 — [HsvColorField]).
 * commit 후에도 카드는 유지된다(연속 미세조정 허용 — commit 이 카드를 닫지 않는다).
 *
 * **닫기** — 헤더의 닫기 버튼(X, CD "사용자 지정 색 닫기")이 유일한 카드 내부 닫기 수단이며
 * [onClose] 를 부른다. 그 밖의 닫기 수단(바깥 탭·`Back`·`Esc`·일시정지)은 이 카드를 감싸는
 * [PaletteModalWindow] 가 전담하고, 호출부가 그 결과로 이 컴포저블 호출 자체를 그만둔다 — 이
 * 컴포저블은 자신의 가시성을 소유하지 않는다.
 *
 * **최근 사용 색 기록** — 이 카드가 열려 있는 동안의 마지막 커밋값 기록·플러시는 호출부
 * ([ColorPaletteSelector])의 책임이다. 이 컴포저블은 [onPickerCommit] 으로 RGB 를 올릴 뿐, 대기값을
 * 스스로 보관하지 않는다.
 *
 * @param currentColor 카드가 (재)열릴 때의 기준색 — 피커 초기값
 * @param customAlpha 미리보기 칩에 합성할 alpha
 * @param onPickerCommit 손을 떼어 끝난 색 고르기 면 제스처 또는 색상 코드 유효 6자리 시점의 RGB 커밋 콜백
 * @param onClose 카드 헤더의 닫기 버튼(X) 콜백
 * @param modifier [Modifier]
 */
@Composable
internal fun CustomColorPickerPopup(
    currentColor: Int,
    customAlpha: Int,
    onPickerCommit: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickerRgb by remember(currentColor) { mutableStateOf(currentColor and 0x00FFFFFF) }

    fun commitFromPicker(rgb: Int) {
        pickerRgb = rgb
        onPickerCommit(rgb)
    }

    Column(
        modifier = modifier
            .testTag("palettePicker-editor")
            .width(PopupOuterWidth)
            .padding(horizontal = PopupContentPadding),
        verticalArrangement = Arrangement.spacedBy(ToolbarDimens.SwatchGridGap),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "사용자 지정 색",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = onClose) {
                Icon(imageVector = Icons.Default.Close, contentDescription = "사용자 지정 색 닫기")
            }
        }
        SwatchVisual(
            color = composeSurfaceColor(customAlpha, pickerRgb),
            diameter = ToolbarDimens.SwatchVisualDiameter,
            drawOutline = true,
            // 미리보기 칩은 색-파생이 아닌 고정 의미 태그를 쓴다(1노드 1태그).
            modifier = Modifier.testTag("palettePicker-preview"),
            tag = null,
        )
        HsvColorField(
            color = pickerRgb,
            onColorChanged = ::commitFromPicker,
        )
        HexColorField(
            color = pickerRgb,
            onColorChanged = ::commitFromPicker,
        )
    }
}
