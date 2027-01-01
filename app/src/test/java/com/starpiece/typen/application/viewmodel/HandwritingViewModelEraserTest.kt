package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.RectEMU
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testCreateStroke
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.Emu

/**
 * [HandwritingViewModel.eraseStrokeElementsAt] 단위 테스트
 *
 * # 책임 영역
 *
 * `editorViewModel.setDocument(...)` 를 직접 부르지 않고 교차 [StrokeElement] 마다 [EditorCommand.RemoveOverlay] 를
 * dispatch 하는지(지운 획이 화면에서 바로 사라진다), 그리고 그 dispatch 를 지우개 Undo group 이 감싸는지 — 교차가 있을
 * 때만 첫 dispatch 직전 [EditorViewModel.beginEraseGroup], 문지르기 끝 [HandwritingViewModel.endErasing] 은
 * [EditorViewModel.commitEraseGroup] — 를 검증합니다. Undo 단위 자체(Undo 한 번에 문지르기 전체 복원)는 실 엔진으로
 * [HandwritingViewModelEraseUndoGroupTest] 가 봅니다.
 *
 * # 검증 패턴
 *
 * - [EditorViewModel] 은 mockk(relaxed = true) — `dispatch` 와 지우개 group 여닫기 호출만 verify.
 * - `editorViewModel.document` StateFlow 는 [MutableStateFlow] backed 로 stub — 각 test 가 지우기 전 문서를
 * [documentWithOverlays] 로 넣는다.
 * - eraser 좌표는 Page-local EMU. fixture stroke 는 명시 좌표로 교차 / 비교차 영역 분리.
 *
 * # 검증 시나리오 매트릭스
 *
 * 1. **교차 획마다 dispatch** — 3 stroke 가 동시에 교차하는 단일 gesture →
 * `dispatch(RemoveOverlay)` 정확히 3 회 호출, 각 호출의 `elementId` 가 교차 stroke 와 1:1.
 * 2. **단일 stroke 교차** — 1 stroke 교차 → 단일 dispatch.
 * 3. **영역 외 stroke 0 dispatch** — eraser 가 모든 stroke 와 비교차 → dispatch 0 회.
 * 4. **빈 overlays page** — overlays empty → dispatch 0 회 (early return).
 * 5. **Page not found** — `pageId` 가 Document 에 부재 → dispatch 0 회 (warning log only).
 * 6. **Long boundary** — Long 경계 좌표에서 선분-원 산술이 overflow 없이 교차를 판정.
 * 7. **잉크 가장자리 히트** (G2-1 ~ G2-4) — 지우개 원이 획의 보이는 잉크에 닿는지의 경계를 손으로 계산한
 * 리터럴 거리로 잰다: 형광펜 잉크 안·밖(G2-1 · G2-2), 압력 펜 선분은 양끝 반폭 중 큰 값(G2-3), 그 여유는
 * 획 전체가 아니라 선분마다 정해진다(G2-4).
 * 8. **지우개 Undo group 여닫기** — 교차가 있으면 첫 dispatch 직전 group 열기, 교차가 없으면 열지 않음, 문지르기 끝은
 * group 확정. Main 을 멈춘 dispatcher 로 바꿔도 지우기 호출이 돌아오기 전에 열기 · dispatch 가 끝난다(대조: 같은
 * dispatcher 를 비운 뒤에도 각 1 회).
 *
 * # 비검증 영역 (책임 분리)
 *
 * - **`OverlayEditing.remove` outcome** (EphemeralPage NoOp / Element not found NoOp 등) —
 * `EditorEngineImpl` 의 책임 영역. 본 test 는 ViewModel dispatch 정확성만 검증.
 * - 1 ~ 6 은 fixture 좌표로 교차/비교차를 명백히 분리해 판정 경계를 피한다 — 경계는 7 이 잰다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HandwritingViewModelEraserTest : BaseTest() {

 private lateinit var editorViewModel: EditorViewModel
 private lateinit var documentFlow: MutableStateFlow<Document>
 private lateinit var handwritingViewModel: HandwritingViewModel

 /** 본 test fixture 의 단일 PermanentPage id. */
 private val pageId: PageId = PageId.generate()

 @Before
 fun setUp() {
 // Main 은 즉시 실행 dispatcher — Main 을 멈춘 dispatcher 로 바꾸는 Test 8 의 기준 상태다.
 Dispatchers.setMain(UnconfinedTestDispatcher())

 editorViewModel = mockk(relaxed = true)
 // documentFlow 는 mutable. 각 test 가 documentWithOverlays(...) 헬퍼로 초기화.
 documentFlow = MutableStateFlow(emptyDocument())
 every { editorViewModel.document } returns documentFlow.asStateFlow()
 // 획 원본은 테스트 공용 저장소에서 찾고 고정한다.
 every { editorViewModel.bodies } returns TestBodies.store
 every { editorViewModel.bodyPinning } returns TestBodies.store

 handwritingViewModel = HandwritingViewModel(editorViewModel)
 }

 @After
 fun tearDown() {
 Dispatchers.resetMain()
 }

 // ========================================
 // Test 1: 교차 획마다 RemoveOverlay dispatch
 // ========================================

 /**
 * 3 stroke 동시 교차 → 각 stroke 별 단일 RemoveOverlay dispatch — 지운 획은 화면에서 바로 사라진다. Undo 기록을
 * 문지르기 1 단위로 합치는 것은 지우개 group 의 몫이다(Editor spec §10.7).
 */
 @Test
 fun `eraseStrokeElementsAt — 다중 교차 stroke 는 각각 RemoveOverlay 개별 dispatch`() = runTest {
 // Arrange — 3 stroke 모두 (0, 0) 영역에서 교차.
 val stroke1 = strokeElementAt(startX = 0L, startY = 0L, endX = 100L, endY = 100L)
 val stroke2 = strokeElementAt(startX = 50L, startY = 50L, endX = 150L, endY = 150L)
 val stroke3 = strokeElementAt(startX = 20L, startY = 20L, endX = 80L, endY = 80L)
 documentFlow.value = documentWithOverlays(listOf(stroke1, stroke2, stroke3))

 // Act — eraser 가 모든 stroke 와 교차하는 충분히 큰 반경.
 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(50L),
 eraserCenterY = Emu(50L),
 eraserRadius = Emu(200L)
 )

 // Assert — 각 stroke 별 단일 RemoveOverlay dispatch (multi dispatch loop).
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, stroke1.id))
 }
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, stroke2.id))
 }
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, stroke3.id))
 }
 // 총 dispatch 횟수 = 교차 stroke 수.
 verify(exactly = 3) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 2: 단일 stroke 정합
 // ========================================

 @Test
 fun `eraseStrokeElementsAt — 단일 교차 stroke 는 단일 RemoveOverlay dispatch`() = runTest {
 // Arrange — stroke 1 개만 교차 영역에 위치.
 val intersecting = strokeElementAt(startX = 0L, startY = 0L, endX = 100L, endY = 100L)
 val outside = strokeElementAt(startX = 10000L, startY = 10000L, endX = 10100L, endY = 10100L)
 documentFlow.value = documentWithOverlays(listOf(intersecting, outside))

 // Act
 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(50L),
 eraserCenterY = Emu(50L),
 eraserRadius = Emu(100L)
 )

 // Assert — intersecting 만 dispatch, outside 는 영향 없음.
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, intersecting.id))
 }
 verify(exactly = 0) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, outside.id))
 }
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 3: 영역 외 stroke 0 dispatch
 // ========================================

 @Test
 fun `eraseStrokeElementsAt — 모든 stroke 비교차 시 dispatch 0`() = runTest {
 // Arrange — 모든 stroke 가 eraser 와 멀리 떨어진 위치.
 val far1 = strokeElementAt(startX = 10000L, startY = 10000L, endX = 10100L, endY = 10100L)
 val far2 = strokeElementAt(startX = 20000L, startY = 20000L, endX = 20100L, endY = 20100L)
 documentFlow.value = documentWithOverlays(listOf(far1, far2))

 // Act — eraser 좌표는 (50, 50), 반경 100.
 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(50L),
 eraserCenterY = Emu(50L),
 eraserRadius = Emu(100L)
 )

 // Assert — RemoveOverlay dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 4: 빈 overlays page
 // ========================================

 @Test
 fun `eraseStrokeElementsAt — 빈 overlays page 는 dispatch 0`() = runTest {
 // Arrange — overlays empty.
 documentFlow.value = documentWithOverlays(emptyList())

 // Act
 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(50L),
 eraserCenterY = Emu(50L),
 eraserRadius = Emu(100L)
 )

 // Assert — early return path, dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 5: Page not found
 // ========================================

 @Test
 fun `eraseStrokeElementsAt — Page not found 시 dispatch 0`() = runTest {
 // Arrange — Document 에 fixture pageId 가 부재 (다른 PageId 의 Page 만 보유).
 val otherPageId = PageId.generate()
 val stroke = strokeElementAt(startX = 0L, startY = 0L, endX = 100L, endY = 100L)
 documentFlow.value = documentWithOverlays(
 overlays = listOf(stroke),
 actualPageId = otherPageId
 )

 // Act — 부재 pageId 로 호출.
 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(50L),
 eraserCenterY = Emu(50L),
 eraserRadius = Emu(100L)
 )

 // Assert — Page 미발견 early return, dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 6: Long boundary — segmentIntersectsCircle Double widening 회귀
 // ========================================

 /**
 * **— Long boundary Eraser 회귀 검증**.
 *
 * 안 `segmentIntersectsCircle` 영역의 산술 path 가 Long → Double widening
 * (`(dx * dx + dy * dy).toDouble()`) 으로 격상된 변경 안 회귀 안전성 검증.
 *
 * **회귀 검증 path**:
 * - eraser radius / center 좌표가 Long boundary 영역 (`Long.MAX_VALUE / 4` 이상) 일 때,
 * `b * b ~ 10^28` 영역 안 Long overflow 가 Double widening 안 안전 해소됨을 검증.
 * - 본 testcase 가 PASS = Double widening 안 회귀 0. 본 testcase 가 fail (예: Long 자연
 * 산술 안 overflow) = `segmentIntersectsCircle` 회귀 발생.
 *
 * **검증 의도**:
 * - eraser center `(Long.MAX_VALUE / 4, Long.MAX_VALUE / 4)` + radius `Long.MAX_VALUE / 8` —
 * `b * b - 4ac` 산술 안 ~10^28 영역 (Long.MAX_VALUE = 9.2e18 초과) overflow 위험 영역.
 * - Double widening (15 digits precision) 안 산술 안전성 보장.
 * - 본 testcase 안 stroke 가 eraser 영역 안 위치 — 교차 결과 정합 검증 (dispatch 정확성 + 부수
 * 효과 — 산술 안전 검증의 본질).
 */
 @Test
 fun `eraseStrokeElementsAt — Long boundary 좌표 (segmentIntersectsCircle Double widening 회귀)`() = runTest {
 // Arrange — Long.MAX_VALUE / 4 영역 안 eraser center + stroke 정합
 // eraser center = (Long.MAX_VALUE / 4, Long.MAX_VALUE / 4)
 // eraser radius = Long.MAX_VALUE / 8 (보장: eraserBounds 산술 안 +-radius 안 overflow 안전)
 // stroke endpoints = eraser center 에서 strokeOffset 떨어진 짧은 획 (Long boundary 영역 안 교차 보장)
 val boundaryCenter: Long = Long.MAX_VALUE / 4
 val boundaryRadius: Long = Long.MAX_VALUE / 8
 // stroke 시작점 — eraser center 에서 radius 의 절반 떨어진 곳(radius 안 — 교차 보장, 중심과의 차가 Long 큰 값)
 val strokeOffset: Long = boundaryRadius / 2 // < radius — 교차 보장
 // 획 길이 — 획 원본은 원점(bounds 좌상단) 기준 상대 좌표라 Int 범위 안이어야 한다
 val strokeLength: Long = 1_000_000L
 val intersecting = strokeElementAt(
 startX = boundaryCenter - strokeOffset,
 startY = boundaryCenter - strokeOffset,
 endX = boundaryCenter - strokeOffset + strokeLength,
 endY = boundaryCenter - strokeOffset + strokeLength
 )
 documentFlow.value = documentWithOverlays(listOf(intersecting))

 // Act — Long boundary 영역 안 eraser 호출
 // (segmentIntersectsCircle 안 `b * b ~ 10^28` 영역 Double widening 안 산술)
 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(boundaryCenter),
 eraserCenterY = Emu(boundaryCenter),
 eraserRadius = Emu(boundaryRadius)
 )

 // Assert — Long boundary 영역 안 정상 교차 판정 (Double widening 안 산술 회귀 0)
 // 본 testcase 가 PASS = Double widening 안 회귀 0 보장.
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, intersecting.id))
 }
 }

 // ========================================
 // 잉크 가장자리 히트 — 원이 보이는 잉크에 닿으면 지운다
 // ========================================
 //
 // 판정 반경 = 지우개 반경 + 그 선분 양끝 잉크 반폭 중 큰 값. 기대 거리는 손으로 계산한 리터럴이다
 // (1pt = 12,700 EMU). 획은 (1,000,000, 1,000,000) → (2,000,000, 1,000,000) 수평선이고 지우개 중심은 그
 // 중점 위로 d 만큼 떨어져 있다 — 중심선까지 최단 거리 = d.

 /**
 * **G2-1** — 형광펜 크기 10 획(잉크 30pt, 반폭 15pt = 190,500 EMU), 지우개 반경 6pt(76,200 EMU),
 * 중심선 거리 20pt(254,000 EMU). 원이 보이는 잉크 안에 있으므로 지워진다 — 76,200 + 190,500 = 266,700 ≥ 254,000.
 * 중심선 기준이면 254,000 > 76,200 이라 지워지지 않는다.
 */
 @Test
 fun `G2-1 eraser touching only the visible ink of a highlighter stroke erases it`() = runTest {
 val stroke = horizontalStroke(PenType.HIGHLIGHTER, baseWidth = 10f, startPressure = 0.5f, endPressure = 0.5f)
 documentFlow.value = documentWithOverlays(listOf(stroke))

 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(1_500_000L),
 eraserCenterY = Emu(1_000_000L + 254_000L),
 eraserRadius = Emu(76_200L)
 )

 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, stroke.id))
 }
 }

 /**
 * **G2-2 (대조)** — G2-1 과 같은 획·반경, 거리만 22pt(279,400 EMU) — 잉크 밖(279,400 > 266,700)이라 지우지 않는다.
 */
 @Test
 fun `G2-2 eraser just outside the visible ink of a highlighter stroke does not erase it`() = runTest {
 val stroke = horizontalStroke(PenType.HIGHLIGHTER, baseWidth = 10f, startPressure = 0.5f, endPressure = 0.5f)
 documentFlow.value = documentWithOverlays(listOf(stroke))

 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(1_500_000L),
 eraserCenterY = Emu(1_000_000L + 279_400L),
 eraserRadius = Emu(76_200L)
 )

 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 /**
 * **G2-3** — 압력 펜 크기 10 획, 시작점 필압 1.0(굵기 10pt, 반폭 5pt = 63,500 EMU) · 끝점 필압 0.0(굵기 2pt,
 * 반폭 1pt), 지우개 반경 6pt. 선분 판정 반경 = 76,200 + max(63,500, 12,700) = 139,700(11pt).
 * 거리 10.5pt(133,350 EMU) → 지워짐, 11.5pt(146,050 EMU) → 안 지워짐.
 */
 @Test
 fun `G2-3 pressure pen segment uses the larger endpoint half width`() = runTest {
 val inside = horizontalStroke(PenType.PRESSURE_PEN, baseWidth = 10f, startPressure = 1.0f, endPressure = 0.0f)
 documentFlow.value = documentWithOverlays(listOf(inside))
 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(1_500_000L),
 eraserCenterY = Emu(1_000_000L + 133_350L),
 eraserRadius = Emu(76_200L)
 )
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, inside.id))
 }

 val outside = horizontalStroke(PenType.PRESSURE_PEN, baseWidth = 10f, startPressure = 1.0f, endPressure = 0.0f)
 documentFlow.value = documentWithOverlays(listOf(outside))
 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(1_500_000L),
 eraserCenterY = Emu(1_000_000L + 146_050L),
 eraserRadius = Emu(76_200L)
 )
 verify(exactly = 0) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, outside.id))
 }
 }

 /**
 * **G2-4** — 잉크 여유는 획 전체가 아니라 선분마다 정해진다. 압력 펜 크기 10 의 3점 획
 * (1,000,000 → 2,000,000 → 3,000,000, y = 1,000,000) — 필압 0.0 · 0.0 · 1.0 이라 앞 선분은 양끝 반폭 1pt,
 * 뒤 선분만 큰 쪽 반폭 5pt. 지우개 반경 6pt, 중심은 앞 선분 중점 위 9pt(114,300 EMU).
 * - 앞 선분 판정 반경 = 76,200 + 12,700 = 88,900(7pt) < 114,300 → 닿지 않음.
 * - 뒤 선분까지 최단 거리 = 점 (2,000,000, 1,000,000) 까지 √(500,000² + 114,300²) ≈ 512,898 > 76,200 + 63,500
 * = 139,700(11pt) → 닿지 않음.
 * 획 전체 반폭 상한 5pt 를 모든 선분에 쓰면 76,200 + 63,500 = 139,700 ≥ 114,300 이라 가는 잉크 옆 2pt 틈에서
 * 지워진다 — 이 leg 가 그 과대 판정을 막는다.
 * 비공허 대조: 같은 획, 뒤 선분 중점(2,500,000) 위 10pt(127,000 EMU) → 139,700 ≥ 127,000 이라 지워진다.
 */
 @Test
 fun `G2-4 ink allowance is per segment not the whole stroke maximum`() = runTest {
 fun thinThenThickStroke() = testCreateStroke(
 points = listOf(
 StrokePoint(x = Emu(1_000_000L), y = Emu(1_000_000L), pressure = 0.0f, timestamp = 0L),
 StrokePoint(x = Emu(2_000_000L), y = Emu(1_000_000L), pressure = 0.0f, timestamp = 1L),
 StrokePoint(x = Emu(3_000_000L), y = Emu(1_000_000L), pressure = 1.0f, timestamp = 2L)
 ),
 penType = PenType.PRESSURE_PEN,
 color = 0xFF000000.toInt(),
 baseWidth = 10f
 )

 val besideThin = thinThenThickStroke()
 documentFlow.value = documentWithOverlays(listOf(besideThin))
 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(1_500_000L),
 eraserCenterY = Emu(1_000_000L + 114_300L),
 eraserRadius = Emu(76_200L)
 )
 verify(exactly = 0) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, besideThin.id))
 }

 val besideThick = thinThenThickStroke()
 documentFlow.value = documentWithOverlays(listOf(besideThick))
 handwritingViewModel.eraseStrokeElementsAt(
 pageId = pageId,
 eraserCenterX = Emu(2_500_000L),
 eraserCenterY = Emu(1_000_000L + 127_000L),
 eraserRadius = Emu(76_200L)
 )
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, besideThick.id))
 }
 }

 // ========================================
 // Test 8: 지우개 Undo group 여닫기
 // ========================================

 @Test
 fun `eraseStrokeElementsAt — 교차가 있으면 첫 dispatch 직전에 지우개 group 을 연다`() = runTest {
 val stroke = strokeElementAt(startX = 0L, startY = 0L, endX = 100L, endY = 100L)
 documentFlow.value = documentWithOverlays(listOf(stroke))

 handwritingViewModel.eraseStrokeElementsAt(pageId = pageId, eraserCenterX = Emu(50L), eraserCenterY = Emu(50L), eraserRadius = Emu(100L))

 verify(exactly = 1) { editorViewModel.beginEraseGroup() }
 verifyOrder {
 editorViewModel.beginEraseGroup()
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, stroke.id))
 }
 }

 @Test
 fun `eraseStrokeElementsAt — 교차가 없으면 지우개 group 을 열지 않는다`() = runTest {
 val far = strokeElementAt(startX = 10000L, startY = 10000L, endX = 10100L, endY = 10100L)
 documentFlow.value = documentWithOverlays(listOf(far))

 handwritingViewModel.eraseStrokeElementsAt(pageId = pageId, eraserCenterX = Emu(50L), eraserCenterY = Emu(50L), eraserRadius = Emu(100L))

 verify(exactly = 0) { editorViewModel.beginEraseGroup() }
 verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>()) }
 }

 @Test
 fun `endErasing — 지우개 group 확정을 부른다`() = runTest {
 handwritingViewModel.endErasing()

 verify(exactly = 1) { editorViewModel.commitEraseGroup() }
 verify(exactly = 0) { editorViewModel.beginEraseGroup() }
 }

 /**
 * 지우기는 코루틴 없이 호출 스택에서 끝난다 — 열기 · 지우기 명령이 호출이 돌아오기 전에 일어나야, 입력 어댑터가 그 뒤에 부르는
 * 끝 확정이 이 문지르기의 지움을 모두 담는다. Main 을 멈춘 dispatcher 로 바꿔 두고(advance 없음) 반환 직후를 본다.
 */
 @Test
 fun `eraseStrokeElementsAt — Main 이 멈춰 있어도 반환 전에 group 열기와 dispatch 를 끝낸다`() {
 Dispatchers.setMain(StandardTestDispatcher())
 val stroke = strokeElementAt(startX = 0L, startY = 0L, endX = 100L, endY = 100L)
 documentFlow.value = documentWithOverlays(listOf(stroke))

 handwritingViewModel.eraseStrokeElementsAt(pageId = pageId, eraserCenterX = Emu(50L), eraserCenterY = Emu(50L), eraserRadius = Emu(100L))

 verify(exactly = 1) { editorViewModel.beginEraseGroup() }
 verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, stroke.id)) }
 }

 /**
 * 대조 — 같은 멈춘 dispatcher 를 비운 뒤에도 열기 · dispatch 는 각 1 회다. 위 테스트가 반환 시점 말고 다른 이유(교차 판정 ·
 * fixture)로 실패하지 않음을 가른다.
 */
 @Test
 fun `대조 - Main 을 비운 뒤에도 group 열기와 dispatch 는 각 1 회다`() {
 val main = StandardTestDispatcher()
 Dispatchers.setMain(main)
 val stroke = strokeElementAt(startX = 0L, startY = 0L, endX = 100L, endY = 100L)
 documentFlow.value = documentWithOverlays(listOf(stroke))

 handwritingViewModel.eraseStrokeElementsAt(pageId = pageId, eraserCenterX = Emu(50L), eraserCenterY = Emu(50L), eraserRadius = Emu(100L))
 main.scheduler.advanceUntilIdle()

 verify(exactly = 1) { editorViewModel.beginEraseGroup() }
 verify(exactly = 1) { editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, stroke.id)) }
 }

 // ========================================
 // Fixture helpers
 // ========================================

 /**
 * 명시 좌표 범위 (Page-local EMU) 의 단일 [StrokeElement] fixture.
 *
 * I-PE1 invariant (bounds.width > 0 && bounds.height > 0) 만족을 위해 endX > startX,
 * endY > startY 를 호출자가 보장해야 합니다. points = (start, end) 2 개 — 선분 교차
 * 알고리즘의 최소 점 수 충족.
 */
 private fun strokeElementAt(
 startX: Long,
 startY: Long,
 endX: Long,
 endY: Long
 ): StrokeElement {
 require(endX > startX) { "endX > startX 필요 — I-PE1 정합" }
 require(endY > startY) { "endY > startY 필요 — I-PE1 정합" }

 return testStroke(
 id = ElementId.generate(),
 bounds = RectEMU(left = Emu(startX), top = Emu(startY), right = Emu(endX), bottom = Emu(endY)),
 zOrder = 0,
 penType = PenType.PEN,
 color = 0xFF000000.toInt(),
 baseWidth = 2.0f,
 points = listOf(
 StrokePoint(x = Emu(startX), y = Emu(startY), pressure = 1.0f, timestamp = 0L),
 StrokePoint(x = Emu(endX), y = Emu(endY), pressure = 1.0f, timestamp = 1L)
 )
 )
 }

 /**
 * (1,000,000, 1,000,000) → (2,000,000, 1,000,000) 수평 2점 획 — 잉크 가장자리 히트 가드용.
 * [StrokeElement.create] 가 높이 0 인 bounds 를 [RectEMU.EPSILON] 으로 보정한다.
 */
 private fun horizontalStroke(
 penType: PenType,
 baseWidth: Float,
 startPressure: Float,
 endPressure: Float
 ): StrokeElement = testCreateStroke(
 points = listOf(
 StrokePoint(x = Emu(1_000_000L), y = Emu(1_000_000L), pressure = startPressure, timestamp = 0L),
 StrokePoint(x = Emu(2_000_000L), y = Emu(1_000_000L), pressure = endPressure, timestamp = 1L)
 ),
 penType = penType,
 color = 0xFF000000.toInt(),
 baseWidth = baseWidth
 )

 /**
 * 단일 [PermanentPage] 만 보유하는 Document fixture.
 *
 * @param overlays page.overlays 에 등록할 [StrokeElement] 리스트.
 * @param actualPageId 생성된 PermanentPage 의 id. 기본값 = [pageId] (test field).
 * Test 5 (Page not found) 만 다른 PageId 지정.
 */
 private fun documentWithOverlays(
 overlays: List<StrokeElement>,
 actualPageId: PageId = pageId
 ): Document {
 val base = Document.createEmpty()
 val basePage = base.pages.first() as PermanentPage
 val customPage = PermanentPage(
 id = actualPageId,
 pageSettings = PageSettings.DEFAULT,
 overlays = overlays,
 flow = basePage.flow,
 ephemeralPageIds = emptyList()
 )
 return Document(
 id = base.id,
 pages = listOf<Page>(customPage),
 metadata = null
 )
 }

 /** 기본 empty Document — setUp 의 documentFlow 초기 값. */
 private fun emptyDocument(): Document = documentWithOverlays(emptyList())
}
