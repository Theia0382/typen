package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ModifierInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createSimpleDocument
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.compose.util.drawInvalidationIsolation
import com.starpiece.docunote.presentation.rendering.PageViewport
import io.mockk.every
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [caret_isolation_absence_discriminator_detects_when_present] 가 호스팅하는 대조 노드의 태그
 * (파라미터 overload — `drawInvalidationIsolation()`).
 */
private const val ISOLATION_PRESENT_PROBE_TAG = "isolation_present_probe_canvas"

/**
 * [caret_isolation_absence_discriminator_detects_block_overload] 가 호스팅하는 대조 노드의 태그
 * (block overload — `Modifier.graphicsLayer { }`).
 */
private const val ISOLATION_BLOCK_PROBE_TAG = "isolation_block_probe_canvas"

/**
 * 격리 원소 판별식 — modifier 원소의 클래스 단순 이름이 `GraphicsLayerElement` 로 끝나는지.
 *
 * 접미사 family 판별이라 Compose UI 가 compositing layer 를 만드는 원소 타입 전부를 덮는다
 * (`GraphicsLayerElement` = 파라미터 overload, `BlockGraphicsLayerElement` =
 * `graphicsLayer { }` block overload, `ShadowGraphicsLayerElement` = `shadow()`). 이름을 하나씩
 * 열거하는 denylist 는 열거에서 빠진 부여 경로로 조용히 새므로 채택하지 않는다.
 */
private fun ModifierInfo.isIsolationElement(): Boolean =
    modifier.javaClass.simpleName.endsWith("GraphicsLayerElement")

/**
 * [CursorLayer] 의 caret [androidx.compose.foundation.Canvas] 가 draw 무효화 격리 원소를
 * **보유하지 않음**을 봉인하는 caret 측 구조 가드(AC4 재정식) — 원인측(caret) 무격리 원칙의
 * caret leg.
 *
 * # 반전 라벨 — 구조 봉인 ≠ 실효 증명, AC6 pre-fix 증거의 소재
 *
 * 본 가드가 봉인하는 것은 caret 노드에 격리 원소가 **없다**는 구조 사실뿐이다. 격리 철회가
 * 실기기 viewport 전이(pan / zoom / 페이지 점프) 후 caret 미표시 회귀를 실제로 해소하는지의
 * 실효 증명은 본 가드의 범위 밖이다 — 그 회귀는 JVM(Robolectric SW 경로)이 재현하지 않는 draw
 * layer 격리 의미론에 있으므로 원리적으로 관측 불가하며, 1차 판정 근거는 실기기 육안 확인이다.
 *
 * # 판별자 채택 근거 — 원소 타입 축 (값 동치가 아니라 타입)
 *
 * `ModifierInfo.extra != null` 은 판별자로 채택하지 않는다 — plain 노드(격리 원소가 전혀 없는
 * 노드)조차 Compose UI 1.7.3 Robolectric 호스팅 환경에서 `GraphicsLayerOwnerLayer` 를 extra 로
 * 보고하므로(coordinator 가 layer 를 광범위 보유) 이 판별은 pre-fix 에도 GREEN 이 되는 vacuous
 * 오라클이다(실측 근거).
 *
 * 판별식([isIsolationElement])은 `layoutInfo.getModifierInfo()` 의 원소 클래스 단순 이름
 * (`javaClass.simpleName`) 이 `GraphicsLayerElement` 로 **끝나는** 것이 하나도 없음을 단언한다.
 * 값 동치(`contains(Modifier.graphicsLayer())`) 가 아니라 **원소 타입**을 판별 축으로 쓰는 이유는
 * 음성(존재하지 않음) 방향 판별에서 값 동치가 헐거워지기 때문이다 — `graphicsLayer()`(전 필드
 * identity) 재부여만 값 동치 false 를 깨뜨릴 뿐, `graphicsLayer(alpha = 0.99f)` 같은 비-identity
 * 부여는 값 동치가 여전히 false 인 채로 원소는 실재해 containment 판별을 통과하고 latch 가능
 * 표면이 조용히 복원된다. 타입 축은 identity·비-identity 어느 쪽 부여도 동일하게 검출한다.
 *
 * 타입 이름을 하나만 박지 않고 **접미사 family** 로 판별하는 이유는 격리 부여 경로가 하나가
 * 아니기 때문이다 — 파라미터 overload 는 `GraphicsLayerElement` 를, block overload
 * (`Modifier.graphicsLayer { }`, 빈 block = 전 필드 identity) 는 `BlockGraphicsLayerElement` 를,
 * `Modifier.shadow()` 는 `ShadowGraphicsLayerElement` 를 만든다(Compose UI 1.7.3 실측). 단일
 * 이름 판별은 나머지 경로로 latch 가능 표면이 조용히 복원돼도 GREEN 을 유지하므로, 열거
 * denylist 가 아니라 구조적 family 를 쓴다.
 *
 * # 판별자 자가 생존 대조 레그 — 음성 단언의 구조적 약점 해소
 *
 * 음성 단언(원소 없음)은 판별자가 사망해도(Compose 상향, 원소 클래스 개명 등) 항상 GREEN 을
 * 유지하는 vacuous 위험을 구조적으로 갖는다. 같은 파일의 별도 테스트
 * `caret_isolation_absence_discriminator_detects_when_present`(파라미터 overload) 와
 * `caret_isolation_absence_discriminator_detects_block_overload`(block overload) 가 같은
 * 판별식을 격리 원소를 실제로 부여한 독립 노드에 적용해 **검출**을 확인함으로써, 이 실행에서
 * 판별자가 — family 가 덮는 두 부여 경로 각각에 대해 — 살아있음을 양성으로 증명한다. 이 파일
 * 밖(광역 가드)의 GREEN 에 판별자 생존을 암묵 의존하지 않는다.
 *
 * 같은 취지로 반전 판별 단언 자체도 **필터 이전** `getModifierInfo()` 목록의 `isNotEmpty()` 를
 * 먼저 확인한다 — 관측 창(caret 노드가 실제로 보유한 modifier 원소 전체)이 비어 있으면 그 위에서
 * 무엇을 필터링하든 결과는 항상 빈 리스트이므로, 필터 후 `isEmpty()` 단언만으로는 "격리 원소가
 * 없다"와 "관측 자체가 안 됐다"를 구분하지 못한다.
 *
 * # fixture — CursorLayer 직접 호스팅
 *
 * [CursorLayerBlinkRecompositionGuardTest] 와 동일한 조립 수단을 쓴다 — `layoutEngine` 은
 * `mockk(relaxed = true)` + `resolveCaretPosition` 만 스텁(조립 방식 분열 금지). 두
 * early-return(caretPosition null / page culling)을 통과해 caret Canvas 가 실제 배치되는 것이
 * fixture 자가 단언([androidx.compose.ui.test.assertExists])의 대상이다.
 *
 * # 재현 절차 (반전판 — 판별력 유효성 확인)
 *
 * [CursorLayer] 에 `drawInvalidationIsolation()` 호출을 되붙이면 반전 판별 단언이 RED 여야
 * 한다(fixture 자가 단언은 PASS 를 유지한 채 판별 단언만 검출 원소 목록과 함께 실패해야 한다).
 * 이때 `git diff -- app/src/main` 이 그 1행 외의 변경을 보이면 채록은 무효다 — 다른 변경이 섞인
 * RED 는 격리 부재 단언의 유효성을 증명하지 않는다.
 *
 * # Compose UI 버전 전제
 *
 * 본 가드의 판별자(`getModifierInfo` 도달성 + `extra` 비판별 실측)는 Compose UI 1.7.3
 * (Compose BOM 2024.09.03) 기준이다. 상향 시 재확인이 필요할 수 있다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class CursorLayerIsolationAbsenceGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun caret_canvas_does_not_own_invalidation_isolation_element() {
        val document = createSimpleDocument("caret isolation host paragraph")
        val page = document.pages.first() as PermanentPage
        val paragraph = page.flow.paragraphs.first()
        val cursor = Cursor(pageId = page.id, paragraphId = paragraph.id, charOffset = 0)

        val caretPosition = CaretPosition(
            pageId = page.id,
            rect = RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 200_000L),
            baselineOffsetEmu = 160_000L
        )
        val layoutEngine = mockk<LayoutEngine>(relaxed = true)
        every {
            layoutEngine.resolveCaretPosition(document = any(), paragraphId = any(), charOffset = any())
        } returns caretPosition

        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val pageViewports = listOf(PageViewport(page = page, pageTopContentPx = 0f))

        composeTestRule.setContent {
            CursorLayer(
                cursor = cursor,
                document = document,
                layoutEngine = layoutEngine,
                pageViewports = pageViewports,
                dpi = 160f,
                positionCalculator = positionCalculator
            )
        }
        composeTestRule.waitForIdle()

        // fixture 자가 단언 — 두 early-return 을 통과해 caret Canvas 가 실제 배치됐다.
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()

        // 반전 판별 단언 — 격리 원소(원소 타입 family 축)가 하나도 없다. 필터 이전 목록의
        //   isNotEmpty() 를 먼저 확인해 getModifierInfo() 관측 창 자체가 비어 반전 단언이
        //   무의미하게 통과하는 경로(window-empty vacuity)를 차단한다.
        val modifierInfoList = composeTestRule
            .onNodeWithTag(CursorLayerTestTags.CARET_CANVAS)
            .fetchSemanticsNode()
            .layoutInfo
            .getModifierInfo()
        assertWithMessage(
            "getModifierInfo() 관측 창이 비어 있다 — 판별 대상 자체가 없어 반전 단언이 무의미한 " +
                "vacuous 관측이 된다"
        ).that(modifierInfoList).isNotEmpty()
        val isolationElements = modifierInfoList.filter { it.isIsolationElement() }
        assertWithMessage(
            "caret Canvas 가 draw 무효화 격리 원소를 보유한다 — 격리 재부여는 viewport 전이 후 " +
                "caret 미표시 계열 회귀를 되살린다(검출된 원소: " +
                "${isolationElements.map { it.modifier.javaClass.simpleName }})"
        ).that(isolationElements).isEmpty()
    }

    @Test
    fun caret_isolation_absence_discriminator_detects_when_present() {
        composeTestRule.setContent {
            Canvas(
                modifier = Modifier
                    .size(1.dp)
                    .testTag(ISOLATION_PRESENT_PROBE_TAG)
                    .drawInvalidationIsolation()
            ) { /* no-op — 판별자 검출 여부만 확인, draw 본체 불요 */ }
        }
        composeTestRule.waitForIdle()

        // 판별자 자가 생존 대조 (파라미터 overload) — 격리 원소를 실제로 부여한 노드에서는 같은
        //   판별식이 검출한다.
        val detectsIsolationElement = composeTestRule
            .onNodeWithTag(ISOLATION_PRESENT_PROBE_TAG)
            .fetchSemanticsNode()
            .layoutInfo
            .getModifierInfo()
            .any { it.isIsolationElement() }
        assertThat(detectsIsolationElement).isTrue()
    }

    @Test
    fun caret_isolation_absence_discriminator_detects_block_overload() {
        composeTestRule.setContent {
            Canvas(
                modifier = Modifier
                    .size(1.dp)
                    .testTag(ISOLATION_BLOCK_PROBE_TAG)
                    // 빈 block = 전 필드 identity — 파라미터 overload 와 동일한 compositing layer 를
                    //   만들지만 원소 타입은 BlockGraphicsLayerElement 다. family 판별이 이 부여
                    //   경로도 덮음을 양성으로 증명한다(단일 이름 판별이면 여기서 미검출).
                    .graphicsLayer { }
            ) { /* no-op — 판별자 검출 여부만 확인, draw 본체 불요 */ }
        }
        composeTestRule.waitForIdle()

        val detectsBlockOverload = composeTestRule
            .onNodeWithTag(ISOLATION_BLOCK_PROBE_TAG)
            .fetchSemanticsNode()
            .layoutInfo
            .getModifierInfo()
            .any { it.isIsolationElement() }
        assertThat(detectsBlockOverload).isTrue()
    }
}
