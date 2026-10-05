package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * 조합 구간 표지 Layer Composable — IME 가 아직 확정하지 않은 글자(조합 중인 글자) 아래에 밑줄을 긋는다.
 *
 * # 책임
 *
 * [com.starpiece.docunote.presentation.input.InputMode.TextInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 content-anchored sub-Box 안
 * 자식(다른 시각 Layer 와 sibling)으로 Z 슬롯 2.95(선택 핸들 위 · caret 아래)에 놓여 다음을 한다:
 *
 * 1. **fragment → 화면 rect 변환** — 조합 중인 글자 범위의 줄 사각형([fragments], page-local EMU)을
 *    선택 하이라이트와 같은 함수 [computeSelectionScreenRects] 로 content px 사각형으로 바꾼다.
 *    범위의 기하 질의(화면 `LayoutEngine.resolveSelectionBounds`)는 호출자가 hoist 하며, 이 Layer 는
 *    이미 산출된 [fragments] 만 소비한다. 좌표 산식은 이 파일에 없다.
 * 2. **밑줄 기하** — [computeComposingUnderlineSegments] 가 줄 사각형마다 아래 변 안쪽에 선 하나를 낸다
 *    (줄 박스 아래 끝 — editor Spec §32).
 * 3. **그리기** — caret 과 같은 색 · 두께([EditingMarkStyle])로 선을 긋는다. 글자 서식(색 · 밑줄)과
 *    무관하게 일정하다.
 *
 * 표지는 화면 전용이다 — 렌더 파이프라인(PDF · 썸네일 · 스포이드 그림이 쓰는 경로)은 이 Layer 를
 * 거치지 않는다. 점멸하지 않으므로 caret 의 점멸 · 무효화 규약과 무관하고, draw 무효화 격리 layer 를
 * 두지 않는다([SelectionLayer] 와 같다).
 *
 * page 가 가시 목록 밖이면 그 page 의 선은 그리지 않는다(page culling — [computePageLocalScreenRects]).
 *
 * @param fragments 조합 중인 글자 범위의 줄 사각형 단편(page-local EMU, 호출자가 질의해 hoist 한 결과).
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list.
 * @param positionCalculator page-local EMU → content px 변환 SSoT(`documentToScreenRect`).
 * @param modifier Compose [Modifier] (호출자가 크기 · Z 슬롯을 정한다).
 */
@Composable
fun ComposingUnderlineLayer(
    fragments: List<SelectionFragment>,
    pageViewports: List<PageViewport>,
    positionCalculator: PositionCalculator,
    modifier: Modifier = Modifier
) {
    val segments = remember(fragments, pageViewports, positionCalculator) {
        computeComposingUnderlineSegments(
            computeSelectionScreenRects(fragments, pageViewports, positionCalculator),
            EditingMarkStyle.STROKE_WIDTH_PX
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag(ComposingUnderlineLayerTestTags.UNDERLINE_CANVAS)
    ) {
        segments.forEach { segment ->
            drawLine(
                color = EditingMarkStyle.COLOR,
                start = Offset(segment.startX, segment.y),
                end = Offset(segment.endX, segment.y),
                strokeWidth = EditingMarkStyle.STROKE_WIDTH_PX
            )
        }
    }
}

/**
 * 조합 구간 밑줄 한 줄 — content px.
 *
 * @property startX 선의 왼쪽 끝 x.
 * @property endX 선의 오른쪽 끝 x.
 * @property y 선 중심의 y.
 */
internal data class UnderlineSegment(val startX: Float, val endX: Float, val y: Float)

/**
 * 줄 사각형([rects], content px)마다 밑줄 하나를 낸다 — [ComposingUnderlineLayer] 의 선 기하 전부.
 *
 * 선은 사각형의 왼쪽 끝부터 오른쪽 끝까지 가로로 긋고, 선 중심을 `bottom − strokeWidthPx / 2` 에 둔다 —
 * 선의 아래 끝이 줄 박스 아래 끝에 닿아 다음 줄 박스로 번지지 않는다. 폭이 0 이하인 사각형(줄 끝 경계에서
 * 기하 질의가 낼 수 있다)에는 그릴 것이 없으므로 선을 내지 않는다. 순서는 [rects] 순서를 보존한다.
 *
 * @param rects 줄 사각형 list (content px).
 * @param strokeWidthPx 선 두께(content px).
 */
internal fun computeComposingUnderlineSegments(rects: List<RectPx>, strokeWidthPx: Float): List<UnderlineSegment> =
    rects
        .filter { it.right > it.left }
        .map { UnderlineSegment(startX = it.left, endX = it.right, y = it.bottom - strokeWidthPx / 2f) }

/**
 * [ComposingUnderlineLayer] 내부 노드의 테스트 가시성 태그 — 프로덕션 동작 · 레이아웃에 영향을 주지 않는다.
 *
 * 태그 소유자를 modifier 소유자(본 파일)와 일치시킨다([SelectionLayerTestTags] 와 같은 SRP).
 */
object ComposingUnderlineLayerTestTags {
    /** 조합 구간 밑줄 [Canvas] 태그. */
    const val UNDERLINE_CANVAS: String = "composing_underline_layer_canvas"
}
