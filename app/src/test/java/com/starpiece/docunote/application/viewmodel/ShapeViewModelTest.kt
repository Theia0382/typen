package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.domain.layout.model.HandlePosition
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

/**
 * [ShapeViewModel] dispatch 정합 단위 테스트 — delete + style/transform path.
 *
 * # 책임 영역
 *
 * `editorViewModel.setDocument(...)` 직접 우회 path 가 폐기되고:
 * - 선택된 [ShapeElement] 삭제는 단일 [EditorCommand.RemoveOverlay] dispatch (owner pageId
 *   식별 + RemoveOverlay) 로,
 * - 선택된 [ShapeElement] 의 스타일 변경 / 이동 / 크기 조절 / 회전은 완성 element 산출 후
 *   단일 [EditorCommand.ReplaceOverlay] dispatch (owner pageId 식별 + ReplaceOverlay) 로
 *
 * 정합됨을 검증합니다.
 *
 * # 검증 패턴 (동형 — ImageViewModelTest)
 *
 * - [EditorViewModel] 은 mockk(relaxed = true) — `dispatch` 호출만 verify.
 * - [ShapeEngine] 도 mockk(relaxed = true) — delete / style / transform path 는 ShapeEngine
 * 호출 없음 (builder 는 `commitShape` 의 영역).
 * - `editorViewModel.document` StateFlow 는 [MutableStateFlow] backed 로 stub —
 * [ShapeViewModel] init 시점의 `stateIn` eager subscription 정합 (`shapeEnabledReorders`).
 * - [ShapeElement] 는 data class 가 아니라 reference equality 이므로 dispatch 인자를 slot 으로
 * capture 하여 필드 단위로 검증.
 *
 * # 검증 시나리오 매트릭스
 *
 * ## delete path (RemoveOverlay)
 * 1. **single dispatch 정상 path** — 선택된 shape → 단일 RemoveOverlay dispatch.
 * 2. **선택 영역 없음** — selectShape 호출 0 → deleteSelectedShape → dispatch 0 (early return).
 * 3. **owner page 식별 실패** — selectShape 후 document 안 해당 shape 제거 → dispatch 0
 * (findOwnerPageId null path).
 * 4. **multi-page 안 정상 dispatch** — 여러 page 중 정확한 owner page 식별 + 단일 dispatch.
 *
 * ## style/transform path (ReplaceOverlay)
 * 5. **updateSelectedStyle** — updateSelectedStyle → style 교체 element 로 단일 ReplaceOverlay
 * dispatch + setDocument 0.
 * 6. **move** — moveSelectedShape → combine(offset) 산출 element 로 단일 ReplaceOverlay dispatch.
 * 7. **resize** — resizeSelectedShape → geometry/bounds 재산출 element 로 단일 ReplaceOverlay dispatch.
 * 8. **rotate** — rotateSelectedShape → combine(rotation) 산출 element 로 단일 ReplaceOverlay dispatch.
 * 9. **선택 영역 없음** — selectShape 호출 0 → style/transform → dispatch 0.
 * 10. **owner page 식별 실패** — transform 산출 후 owner page 없음 → ReplaceOverlay dispatch 0 + 핸들 캐시 무갱신.
 * 11. **핸들 캐시 갱신** — transform 직후 selectedShapeElement 가 완성 element 로 동기 갱신.
 * 12. **미존재 id 선택 백업 0** — 미존재 id selectShape 후 deselect 시 사용자 스타일 무revert.
 *
 * ## style 경로 dirty-guard / 비승계
 * 13. **내용-동일 dirty-guard** — 선택 element 의 style 과 내용 동일한 값 적용 → dispatch 0
 * (구조적 equality), 내용 상이 값 → dispatch 1, 적용 직후 같은 값 재적용 → 추가 dispatch 0
 * (replace 핸들 캐시 동기 갱신 + 가드 결합).
 * 14. **deselect 후 silent no-op** — deselect 직후 updateSelectedStyle → dispatch 0 + 예외 0
 * (선두 null-guard 최종 방어선).
 * 15. **비승계** — 선택 중 updateSelectedStyle 은 currentStyle(다음-그리기 기본 스타일) 무접촉.
 * 16. **deselect 복원** — 선택 중 updateSelectedStyle 후 deselect 시 선택 전 스타일 복원.
 *
 * ## 순서 조정 forward (ReorderOverlay)
 * 17. **forward** — shapeEnabledReorders 가 controller 활성 집합을 그대로 노출(무선택 null ·
 * 선택 후 집합), reorderSelectedShape → 단일 ReorderOverlay dispatch.
 *
 * # 비검증 영역 (책임 분리)
 *
 * - **`executeReplaceOverlay` / `executeRemoveOverlay` outcome** (EphemeralPage NoOp /
 * Element not found NoOp 등) — `EditorEngineImpl` 의 책임 영역. 본 test 는 ViewModel
 * dispatch 정확성만 검증.
 * - **transform 제스처 입력 배선 / drag 중 비동기 누적 race** — transform 메서드 직접 호출
 * (제스처 미경유) 로 검증하며, 입력 배선 + 누적 정책은 입력 영역.
 * - **`commitShape` AddOverlay path** — ShapeEngine builder + AddOverlay dispatch 별도 영역.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShapeViewModelTest : BaseTest() {

 private lateinit var editorViewModel: EditorViewModel
 private lateinit var documentFlow: MutableStateFlow<Document>
 private lateinit var shapeEngine: ShapeEngine
 private lateinit var shapeViewModel: ShapeViewModel

 /** 본 test fixture 의 단일 PermanentPage id. */
 private val pageId: PageId = PageId.generate()

 @Before
 fun setUp() {
 // viewModelScope (Dispatchers.Main) → UnconfinedTestDispatcher 로 교체.
 Dispatchers.setMain(UnconfinedTestDispatcher())

 editorViewModel = mockk(relaxed = true)
 shapeEngine = mockk(relaxed = true)

 documentFlow = MutableStateFlow(emptyDocument())
 every { editorViewModel.document } returns documentFlow.asStateFlow()

 shapeViewModel = ShapeViewModel(
 shapeEngine = shapeEngine,
 editorViewModel = editorViewModel
 )
 }

 @After
 fun tearDown() {
 Dispatchers.resetMain()
 }

 // ========================================
 // Test 1: single dispatch 정상 path (R10 primary)
 // ========================================

 /**
 * **R10 primary 3/3 검증** — 선택된 shape 의 deleteSelectedShape → 단일 RemoveOverlay dispatch.
 *
 * `editorViewModel.dispatch(EditorCommand.RemoveOverlay(ownerPageId, shapeId))` 단일 dispatch
 * — Editor spec §5.4 dispatch 정책 (단일 dispatch 로 Undo/Redo/snapshot/autoSave 자연 통합).
 */
 @Test
 fun `deleteSelectedShape — 선택된 shape 는 단일 RemoveOverlay dispatch`() = runTest {
 // Arrange — single page + single shape overlay.
 val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.selectShape(shape.id)

 // Act
 shapeViewModel.deleteSelectedShape()

 // Assert — owner pageId + shape.id 로 단일 RemoveOverlay dispatch.
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, shape.id))
 }
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 2: 선택 영역 없음 → dispatch 0
 // ========================================

 /**
 * `_selectedShapeId.value == null` (selectShape 호출 0) → early return → dispatch 0.
 */
 @Test
 fun `deleteSelectedShape — 선택 영역 없음 시 dispatch 0`() = runTest {
 // Arrange — shape 가 document 에 존재하지만 selectShape 호출 0.
 val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(shape))
 // 의도적으로 selectShape 호출하지 않음.

 // Act
 shapeViewModel.deleteSelectedShape()

 // Assert — RemoveOverlay dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 3: owner page 식별 실패 → dispatch 0
 // ========================================

 /**
 * selectShape 후 document 안 해당 shape 가 더 이상 존재하지 않으면 (외부 RemoveOverlay
 * 적용 + 상태 동기화 누락 등 race 시나리오) `findOwnerPageId` null → early return → dispatch 0.
 *
 * 본 testcase 는 selectShape 시점의 selectedShapeId 만 보존되고 document 가 별도 변경된
 * race 상황을 fixture 로 시뮬레이션.
 *
 * **주의**: `selectShape` 는 내부 `findShapeElement` 로 element 조회 후 selectedShapeId 를
 * 설정하므로 fixture 안 shape 가 document 에 존재해야 selectShape 가 동작. selectShape
 * 호출 후 document 를 갱신하여 race 시나리오를 시뮬레이션합니다.
 */
 @Test
 fun `deleteSelectedShape — owner page 식별 실패 시 dispatch 0`() = runTest {
 // Arrange — shape 선택 후 document 에서 shape 제거 (race 시나리오).
 val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.selectShape(shape.id)

 // document 에서 shape 제거 — owner page 식별 불가.
 documentFlow.value = documentWithOverlays(emptyList())

 // Act
 shapeViewModel.deleteSelectedShape()

 // Assert — findOwnerPageId null → dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 4: multi-page 안 정상 dispatch
 // ========================================

 /**
 * 여러 [PermanentPage] 중 정확한 owner page 식별 + 단일 RemoveOverlay dispatch.
 *
 * `findOwnerPageId` 의 page traversal 로 shape 가 속한 정확한 PageId 가 dispatch 인자로
 * 전달됨을 검증.
 */
 @Test
 fun `deleteSelectedShape — multi-page 중 정확한 owner page 식별 + 단일 dispatch`() = runTest {
 // Arrange — 2 개 page, shape 가 두 번째 page 에 위치.
 val firstPageId = PageId.generate()
 val secondPageId = PageId.generate()
 val targetShape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 val otherShape = shapeElementAt(left = 2000, top = 2000, right = 3000, bottom = 3000)

 documentFlow.value = multiPageDocument(
 firstPageId = firstPageId,
 firstPageOverlays = listOf(otherShape),
 secondPageId = secondPageId,
 secondPageOverlays = listOf(targetShape)
 )
 shapeViewModel.selectShape(targetShape.id)

 // Act
 shapeViewModel.deleteSelectedShape()

 // Assert — secondPageId + targetShape.id 로 정확한 dispatch.
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(secondPageId, targetShape.id))
 }
 // 다른 페이지 / 다른 shape 와의 우발 dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(firstPageId, targetShape.id))
 }
 verify(exactly = 0) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(secondPageId, otherShape.id))
 }
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 5: updateSelectedStyle → ReplaceOverlay dispatch (setDocument 0)
 // ========================================

 /**
 * 선택된 shape 의 updateSelectedStyle → style 교체 element 로 단일 ReplaceOverlay dispatch.
 * setDocument 직접 우회 0.
 *
 * id / bounds / zOrder / shapeType / geometry / transform 는 source 보존, style 만 새 값으로
 * 교체됨을 필드 단위로 검증 (ShapeElement reference equality → slot capture).
 */
 @Test
 fun `updateSelectedStyle — style 교체 element 로 단일 ReplaceOverlay dispatch`() = runTest {
 // Arrange — single page + single shape overlay (DEFAULT style).
 // 벽과 무관한 스타일 교체 검증 — 새 8pt 선의 잉크(돌출 50,800)가 페이지 안에 들도록 모서리에서 띄운 fixture.
 val shape = shapeElementAt(left = 1_000_000, top = 1_000_000, right = 1_001_000, bottom = 1_001_000)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.selectShape(shape.id)

 val captured = slot<EditorCommand.ReplaceOverlay>()
 every { editorViewModel.dispatch(capture(captured)) } returns Unit

 // Act — 두께 8.0 의 distinct style 적용.
 val newStyle = ShapeStyle(lineStyle = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f))
 shapeViewModel.updateSelectedStyle(newStyle)

 // Assert — 단일 ReplaceOverlay dispatch + style 교체 element 필드 검증.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 assertEquals(pageId, captured.captured.pageId)
 assertShapeElementEquals(
 expectedSource = shape,
 expectedGeometry = shape.geometry,
 expectedBounds = shape.bounds,
 expectedStyle = newStyle,
 expectedTransform = shape.transform,
 actual = captured.captured.element
 )
 // setDocument 직접 우회 path 폐기 — 호출 0.
 verify(exactly = 0) { editorViewModel.setDocument(any(), any(), any()) }
 }

 // ========================================
 // Test 6: move → ReplaceOverlay dispatch (setDocument 0)
 // ========================================

 /**
 * 선택된 shape 의 moveSelectedShape → combine(offset) 산출 element 로 단일 ReplaceOverlay
 * dispatch. setDocument 직접 우회 0.
 *
 * combined transform = IDENTITY.combine(offset(dx, dy)). bounds / geometry / style 는 source
 * 보존 (move 는 transform 만 결합).
 */
 @Test
 fun `moveSelectedShape — combine(offset) 산출 element 로 단일 ReplaceOverlay dispatch`() = runTest {
 // Arrange — single page + single shape overlay (IDENTITY transform).
 // 잉크(기본 2pt 돌출 12,700)가 왼쪽·위쪽 벽에 닿는 위치 — 벽과 무관한 검증이 잉크 벽 평행 이동에 가리지 않게.
 val shape = shapeElementAt(left = 12_700, top = 12_700, right = 13_700, bottom = 13_700)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.selectShape(shape.id)

 val captured = slot<EditorCommand.ReplaceOverlay>()
 every { editorViewModel.dispatch(capture(captured)) } returns Unit

 // Act — delta (300, -200) 이동.
 shapeViewModel.moveSelectedShape(deltaX = 300, deltaY = -200)

 // Assert — 단일 ReplaceOverlay dispatch + 완성 element 필드 검증.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 assertEquals(pageId, captured.captured.pageId)
 assertShapeElementEquals(
 expectedSource = shape,
 expectedGeometry = shape.geometry,
 expectedBounds = shape.bounds,
 expectedStyle = shape.style,
 expectedTransform = shape.transform.combine(ElementTransform(offsetX = 300, offsetY = 0)), // 잉크 벽 clamp: 잉크 top 12,700 − 200 − 12,700 = −200 → 0 (닿은 축만 멈춤 · 잉크 경계 판정)
 actual = captured.captured.element
 )
 // setDocument 직접 우회 path 폐기 — 호출 0.
 verify(exactly = 0) { editorViewModel.setDocument(any(), any(), any()) }
 }

 // ========================================
 // Test 7: resize → ReplaceOverlay dispatch (geometry/bounds 재산출)
 // ========================================

 /**
 * 선택된 shape 의 resizeSelectedShape → geometry 재계산 + bounds 재산출 element 로 단일
 * ReplaceOverlay dispatch.
 *
 * RECTANGLE, 정점 [(12,700,12,700),(13,700,13,700)] (잉크가 왼쪽·위쪽 벽에 닿는 위치 — 기본 2pt 돌출
 * 12,700), BOTTOM_RIGHT handle, delta(100, 100), rotation 0 → newTopLeft=(12,700,12,700),
 * newBottomRight=(13,800,13,800) → geometry 정점 [(12,700,12,700),(13,800,13,800)],
 * bounds (12,700,12,700,13,800,13,800). rotation 0 이고 잉크가 페이지 안이므로 transform 보정 없음
 * (IDENTITY 보존).
 */
 @Test
 fun `resizeSelectedShape — geometry∕bounds 재산출 element 로 단일 ReplaceOverlay dispatch`() = runTest {
 // Arrange — 정사각 RECTANGLE + IDENTITY transform.
 // 잉크(기본 2pt 돌출 12,700)가 왼쪽·위쪽 벽에 닿는 위치 — 벽과 무관한 검증이 잉크 벽 평행 이동에 가리지 않게.
 val shape = shapeElementAt(left = 12_700, top = 12_700, right = 13_700, bottom = 13_700)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.selectShape(shape.id)

 val captured = slot<EditorCommand.ReplaceOverlay>()
 every { editorViewModel.dispatch(capture(captured)) } returns Unit

 // Act — BOTTOM_RIGHT corner, delta (100, 100).
 shapeViewModel.resizeSelectedShape(HandlePosition.BOTTOM_RIGHT, deltaX = 100, deltaY = 100)

 // Assert — geometry 정점 [(12,700,12,700),(13,800,13,800)] + bounds (12,700,12,700,13,800,13,800).
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 assertEquals(pageId, captured.captured.pageId)
 val expectedGeometry = ShapeGeometry(
 vertices = listOf(PointEMU(12_700L, 12_700L), PointEMU(13_800L, 13_800L))
 )
 assertShapeElementEquals(
 expectedSource = shape,
 expectedGeometry = expectedGeometry,
 expectedBounds = RectEMU(left = 12_700L, top = 12_700L, right = 13_800L, bottom = 13_800L),
 expectedStyle = shape.style,
 expectedTransform = shape.transform,
 actual = captured.captured.element
 )
 }

 // ========================================
 // Test 8: rotate → ReplaceOverlay dispatch
 // ========================================

 /**
 * 선택된 shape 의 rotateSelectedShape → combine(rotation) 산출 element 로 단일 ReplaceOverlay
 * dispatch.
 *
 * combined transform = IDENTITY.combine(rotation(angleDelta)). bounds / geometry / style 는
 * source 보존 (rotate 는 transform 만 결합).
 */
 @Test
 fun `rotateSelectedShape — combine(rotation) 산출 element 로 단일 ReplaceOverlay dispatch`() = runTest {
 // Arrange
 // 잉크(기본 2pt 돌출 12,700)가 왼쪽·위쪽 벽에 닿는 위치 — 벽과 무관한 검증이 잉크 벽 평행 이동에 가리지 않게.
 val shape = shapeElementAt(left = 12_700, top = 12_700, right = 13_700, bottom = 13_700)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.selectShape(shape.id)

 val captured = slot<EditorCommand.ReplaceOverlay>()
 every { editorViewModel.dispatch(capture(captured)) } returns Unit

 // Act — 45도 회전.
 shapeViewModel.rotateSelectedShape(angleDelta = 45f)

 // Assert — combine(rotation) 산출 element.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 assertEquals(pageId, captured.captured.pageId)
 assertShapeElementEquals(
 expectedSource = shape,
 expectedGeometry = shape.geometry,
 expectedBounds = shape.bounds,
 expectedStyle = shape.style,
 expectedTransform = shape.transform.combine(ElementTransform(offsetX = 208, offsetY = 208, rotation = 45f)), // 놓는 순간 page 안으로: 가시 (12,492, 12,492)-(13,907, 13,907) (12,492.89 절사), 잉크(돌출 12,700) (−208, −208, …) → (0, 0) (회전은 놓는 순간 page 안으로 · 잉크 경계 판정)
 actual = captured.captured.element
 )
 }

 // ========================================
 // Test 9: 선택 영역 없음 → style/transform dispatch 0
 // ========================================

 /**
 * `_selectedShapeId.value == null` (selectShape 호출 0) → style/transform early return → dispatch 0.
 */
 @Test
 fun `style∕transform — 선택 영역 없음 시 ReplaceOverlay dispatch 0`() = runTest {
 // Arrange — shape 가 document 에 존재하지만 selectShape 호출 0.
 val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(shape))

 // Act — 선택 없이 style/transform 시도.
 shapeViewModel.updateSelectedStyle(ShapeStyle(lineStyle = LineStyle(width = 8.0f)))
 shapeViewModel.moveSelectedShape(deltaX = 100, deltaY = 100)
 shapeViewModel.resizeSelectedShape(HandlePosition.BOTTOM_RIGHT, deltaX = 100, deltaY = 100)
 shapeViewModel.rotateSelectedShape(angleDelta = 45f)

 // Assert — ReplaceOverlay dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 // ========================================
 // Test 10: owner page 식별 실패 → ReplaceOverlay dispatch 0
 // ========================================

 /**
 * transform 산출 직전 document 에서 shape 가 제거되면 (선택과 document 의 비동기 race 등)
 * findShapeElement null → early return → ReplaceOverlay dispatch 0 (기존 거동 보존).
 */
 @Test
 fun `transform — shape 미존재 시 ReplaceOverlay dispatch 0`() = runTest {
 // Arrange — shape 선택 후 document 에서 shape 제거 (race 시나리오).
 val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.selectShape(shape.id)

 // document 에서 shape 제거 — findShapeElement null.
 documentFlow.value = documentWithOverlays(emptyList())

 // Act
 shapeViewModel.moveSelectedShape(deltaX = 100, deltaY = 100)

 // Assert — ReplaceOverlay dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 // ========================================
 // Test 11: 핸들 캐시 동기 갱신
 // ========================================

 /**
 * transform 직후 selectedShapeElement (핸들 SSoT) 가 완성 element 로 동기 갱신.
 *
 * 핸들 캐시는 dispatch 와 같은 호출 안에서 완성 element 로 갱신된다(이 테스트는
 * EditorViewModel 을 격리하므로 document 반영은 보지 않는다).
 */
 @Test
 fun `transform — 핸들 캐시(selectedShapeElement) 가 완성 element 로 동기 갱신`() = runTest {
 // Arrange
 // 잉크(기본 2pt 돌출 12,700)가 왼쪽·위쪽 벽에 닿는 위치 — 벽과 무관한 검증이 잉크 벽 평행 이동에 가리지 않게.
 val shape = shapeElementAt(left = 12_700, top = 12_700, right = 13_700, bottom = 13_700)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.selectShape(shape.id)

 // Act
 shapeViewModel.moveSelectedShape(deltaX = 300, deltaY = -200)

 // Assert — 핸들 캐시가 combine(offset) 산출 element 로 갱신 (필드 단위 검증).
 val cached = shapeViewModel.selectedShapeElement.value
 assertNotNull(cached)
 assertShapeElementEquals(
 expectedSource = shape,
 expectedGeometry = shape.geometry,
 expectedBounds = shape.bounds,
 expectedStyle = shape.style,
 expectedTransform = shape.transform.combine(ElementTransform(offsetX = 300, offsetY = 0)), // 잉크 벽 clamp: 잉크 top 12,700 − 200 − 12,700 = −200 → 0 (닿은 축만 멈춤 · 잉크 경계 판정)
 actual = cached!!
 )
 }

 // ========================================
 // Test 12: 미존재 id selectShape 시 스타일 백업 0 (deselect 시 currentStyle 무revert)
 // ========================================

 /**
 * 존재하지 않는 id 로 selectShape 호출 시 [ShapeViewModel] 의 스타일 백업이 일어나지 않음을
 * 검증.
 *
 * `ElementTransformController.select` 는 element 부재 시 no-op 으로 조용히 실패한다. selectShape
 * 가 select *이전* 에 무조건 백업하면, 미존재 id 선택 시도 후 setStyle 로 바꾼 사용자 스타일이
 * 이후 정상 select→deselect 시점에 stale 백업으로 조용히 revert 된다. 백업을 select 성공
 * (selectedId non-null) 시점에만 수행하도록 하여 이 회귀를 차단한다.
 *
 * 시나리오: (1) 미존재 id selectShape → 백업 0 (2) setStyle 로 사용자 스타일 변경 (3) 존재
 * shape 정상 selectShape → 이 시점에만 백업(=사용자 스타일) (4) deselectShape → 사용자 스타일
 * 복원 (revert 아님). currentStyle 이 사용자 선택값으로 유지되어야 한다.
 */
 @Test
 fun `selectShape — 미존재 id 선택 후 deselect 시 사용자 스타일 무revert`() = runTest {
 // Arrange — document 에 shape 하나 존재, 초기 currentStyle = DEFAULT.
 val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(shape))

 val nonexistentId = ElementId.generate()
 val userStyle = ShapeStyle(lineStyle = LineStyle(color = 0xFF00FF00.toInt(), width = 12.0f))

 // Act
 // 1. 미존재 id selectShape — select no-op, 백업도 0 이어야 함.
 shapeViewModel.selectShape(nonexistentId)
 assertEquals(null, shapeViewModel.selectedShapeId.value)

 // 2. 사용자가 스타일 변경.
 shapeViewModel.setStyle(userStyle)
 assertEquals(userStyle, shapeViewModel.currentStyle.value)

 // 3. 존재 shape 정상 선택 (이 시점에만 userStyle 이 백업되어야 함).
 shapeViewModel.selectShape(shape.id)
 assertEquals(shape.id, shapeViewModel.selectedShapeId.value)

 // 4. 선택 해제 — 백업(userStyle)으로 복원.
 shapeViewModel.deselectShape()

 // Assert — 사용자 스타일이 stale DEFAULT 백업으로 revert 되지 않고 유지됨.
 assertEquals(userStyle, shapeViewModel.currentStyle.value)
 }

 // ========================================
 // Test 13: 내용-동일 dirty-guard → dispatch 0 / 내용-상이 → dispatch 1
 // ========================================

 /**
 * 선택 element 의 style 과 내용 동일한 [ShapeStyle] 적용 시 ReplaceOverlay dispatch 0.
 *
 * ReplaceOverlay 는 내용 동일에도 Success + bufferable=false 라 매 호출 1 Undo entry 가
 * 쌓이므로(같은 값 재탭 / 무이동 Slider commit), updateSelectedStyle 선두의 내용-동일
 * dirty-guard 가 dispatch 전에 차단함을 검증. 비교가 reference equality 가 아닌 data class
 * 구조적 equality 임을 고정하기 위해 동일 내용의 **별도 인스턴스**를 적용한다. 내용 상이
 * 값은 가드를 통과하여 dispatch 1 (정상 경로 보존).
 *
 * Act 3 은 적용 성공 직후 같은 값 재적용 (같은 값 재탭 연타 모사) — replace 가 핸들 캐시
 * (selectedShapeElement) 를 동기 갱신하므로 가드가 **신값 기준**으로 재차 차단해 추가
 * dispatch 0 (캐시 동기 갱신 + 가드 결합 봉인, 재탭 연타 Undo 무오염).
 */
 @Test
 fun `updateSelectedStyle — 내용-동일 style 은 dispatch 0, 내용-상이 style 은 dispatch 1`() = runTest {
 // Arrange — DEFAULT style 의 shape 선택.
 val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.selectShape(shape.id)

 // Act 1 — 내용 동일 + 별도 인스턴스 (ShapeStyle() == ShapeStyle.DEFAULT, 참조 상이).
 shapeViewModel.updateSelectedStyle(ShapeStyle())

 // Assert 1 — dirty-guard 차단 → dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }

 // Act 2 — 내용 상이 style.
 shapeViewModel.updateSelectedStyle(
 ShapeStyle(lineStyle = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f))
 )

 // Assert 2 — 가드 통과 → 단일 dispatch.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }

 // Act 3 — 적용 성공 직후 같은 값 재적용 (같은 값 재탭 연타 모사).
 //   replace 가 핸들 캐시(selectedShapeElement)를 동기 갱신했으므로 가드가 신값 기준으로
 //   재차 차단해야 한다 — 캐시 동기 갱신 회귀 시 이 단언이 RED.
 shapeViewModel.updateSelectedStyle(
 ShapeStyle(lineStyle = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f))
 )

 // Assert 3 — dispatch 1 유지 (추가 dispatch 0).
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 // ========================================
 // Test 14: deselect 후 updateSelectedStyle → silent no-op (최종 방어선)
 // ========================================

 /**
 * deselect 직후 updateSelectedStyle 호출 (drag 중 deselect 후 late commit 모사) 시
 * 선두 null-guard 가 silent no-op 으로 흡수 — dispatch 0 + 예외 0.
 *
 * deselect 가 hub 판정과 VM 진입 사이에 끼어드는 초미세 윈도우의 최종 방어선 정책 고정.
 */
 @Test
 fun `updateSelectedStyle — deselect 직후 호출 시 dispatch 0 silent no-op`() = runTest {
 // Arrange — 선택 후 즉시 deselect.
 val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.selectShape(shape.id)
 shapeViewModel.deselectShape()

 // Act — 예외 없이 조용히 무시되어야 함.
 shapeViewModel.updateSelectedStyle(
 ShapeStyle(lineStyle = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f))
 )

 // Assert — dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 // ========================================
 // Test 15: 비승계 — updateSelectedStyle 은 currentStyle 무접촉
 // ========================================

 /**
 * 선택 중 updateSelectedStyle 은 선택 element 에만 적용되고 currentStyle(다음-그리기 기본
 * 스타일) 은 불변 — 선택-element 편집의 다음-그리기 비승계(완전 독립) 회귀 가드.
 *
 * 선택 전 비-DEFAULT 사용자 스타일 S0 를 설정해 S0 / element.style(DEFAULT) / 적용값
 * (빨강 8pt) 세 값을 pairwise 상이하게 구성한다 — "적용값을 currentStyle 로 누설" 과
 * "element.style 을 currentStyle 로 복사" 두 승계 회귀 변종 모두 oracle 이 판별한다.
 */
 @Test
 fun `updateSelectedStyle — currentStyle(다음-그리기 스타일) 은 불변`() = runTest {
 // Arrange — 선택 전 비-DEFAULT 사용자 스타일 S0 설정 후 관찰값 보존.
 val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(shape))
 shapeViewModel.setStyle(
 ShapeStyle(lineStyle = LineStyle(color = 0xFF00FF00.toInt(), width = 12.0f))
 )
 val styleBefore = shapeViewModel.currentStyle.value
 shapeViewModel.selectShape(shape.id)

 // Act — 내용 상이 style 로 선택 element 편집.
 shapeViewModel.updateSelectedStyle(
 ShapeStyle(lineStyle = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f))
 )

 // Assert — 다음-그리기 스타일 무접촉.
 assertEquals(styleBefore, shapeViewModel.currentStyle.value)
 }

 // ========================================
 // Test 16: deselect 복원 — 선택 전 스타일 복원 거동 유지
 // ========================================

 /**
 * 선택 전 스타일 S0 → 선택 → updateSelectedStyle → deselect 후 currentStyle 이 S0 으로
 * 복원됨을 검증 — 선택 중 스타일 백업/복원 메커니즘이 선택-element 편집과 독립으로
 * 유지되는 회귀 가드.
 */
 @Test
 fun `updateSelectedStyle 후 deselect — currentStyle 은 선택 전 값으로 복원`() = runTest {
 // Arrange — 선택 전 사용자 스타일 S0 설정.
 val shape = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(shape))
 val s0 = ShapeStyle(lineStyle = LineStyle(color = 0xFF00FF00.toInt(), width = 12.0f))
 shapeViewModel.setStyle(s0)
 shapeViewModel.selectShape(shape.id)

 // Act — 선택 element 편집 후 deselect.
 shapeViewModel.updateSelectedStyle(
 ShapeStyle(lineStyle = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f))
 )
 shapeViewModel.deselectShape()

 // Assert — S0 복원.
 assertEquals(s0, shapeViewModel.currentStyle.value)
 }

 /**
 * 완성 [ShapeElement] 의 필드 단위 검증 helper.
 *
 * [ShapeElement] 는 data class 가 아니라 reference equality 이므로 구조 비교 불가.
 * id / zOrder / shapeType 는 [expectedSource] 에서 보존되고, geometry / bounds / style /
 * transform 은 각 caller (updateStyle / move / resize / rotate) 의 산출 기대값으로 검증.
 */
 private fun assertShapeElementEquals(
 expectedSource: ShapeElement,
 expectedGeometry: ShapeGeometry,
 expectedBounds: RectEMU,
 expectedStyle: ShapeStyle,
 expectedTransform: ElementTransform,
 actual: com.starpiece.docunote.domain.document.model.PageElement
 ) {
 check(actual is ShapeElement) { "expected ShapeElement but got ${actual::class.simpleName}" }
 assertEquals(expectedSource.id, actual.id)
 assertEquals(expectedSource.zOrder, actual.zOrder)
 assertEquals(expectedSource.shapeType, actual.shapeType)
 assertEquals(expectedGeometry, actual.geometry)
 assertEquals(expectedBounds, actual.bounds)
 assertEquals(expectedStyle, actual.style)
 assertEquals(expectedTransform, actual.transform)
 }

 // ========================================
 // 순서 조정 forward (ReorderOverlay)
 // ========================================

 /**
 * [ShapeViewModel.shapeEnabledReorders] 는 controller 활성 집합의 read-only forward 이고,
 * [ShapeViewModel.reorderSelectedShape] 는 controller `reorder` 의 thin forward 로 단일
 * [EditorCommand.ReorderOverlay] 를 발행한다.
 */
 @Test
 fun `reorderSelectedShape — shapeEnabledReorders forward + 단일 ReorderOverlay dispatch`() = runTest {
 // Arrange — 같은 겹침 층 [S1, S2], S1 선택.
 val s1 = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 val s2 = shapeElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(s1, s2))
 assertEquals(null, shapeViewModel.shapeEnabledReorders.value)
 shapeViewModel.selectShape(s1.id)
 assertEquals(setOf(OverlayReorder.TO_FRONT, OverlayReorder.FORWARD), shapeViewModel.shapeEnabledReorders.value)

 // Act
 shapeViewModel.reorderSelectedShape(OverlayReorder.FORWARD)

 // Assert — owner pageId + s1.id + FORWARD 로 단일 ReorderOverlay dispatch.
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.ReorderOverlay(pageId, s1.id, OverlayReorder.FORWARD))
 }
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReorderOverlay>())
 }
 }

 // ========================================
 // Fixture helpers
 // ========================================

 /**
 * 명시 bounds (Page-local EMU) 의 단일 [ShapeElement] fixture (RECTANGLE).
 *
 * I-PE1 invariant (bounds.width > 0 && bounds.height > 0) 만족을 위해 right > left,
 * bottom > top 을 호출자가 보장해야 합니다. geometry 는 RECTANGLE 기본 형태 (좌상단 /
 * 우하단 두 꼭짓점).
 */
 private fun shapeElementAt(
 left: Int,
 top: Int,
 right: Int,
 bottom: Int
 ): ShapeElement {
 require(right > left) { "right > left 필요 — I-PE1 정합" }
 require(bottom > top) { "bottom > top 필요 — I-PE1 정합" }

 // NOTE: left/top/right/bottom(Int) → PointEMU/RectEMU(Long) cascade로 .toLong() 변환.
 val geometry = ShapeGeometry(
 vertices = listOf(
 PointEMU(left.toLong(), top.toLong()),
 PointEMU(right.toLong(), bottom.toLong())
 )
 )

 return ShapeElement(
 id = ElementId.generate(),
 bounds = RectEMU(left = left.toLong(), top = top.toLong(), right = right.toLong(), bottom = bottom.toLong()),
 zOrder = 0,
 shapeType = ShapeType.RECTANGLE,
 geometry = geometry,
 style = ShapeStyle.DEFAULT,
 transform = ElementTransform.IDENTITY
 )
 }

 /**
 * 단일 [PermanentPage] 만 보유하는 Document fixture.
 *
 * @param overlays page.overlays 에 등록할 [ShapeElement] 리스트.
 * @param actualPageId 생성된 PermanentPage 의 id. 기본값 = [pageId] (test field).
 */
 private fun documentWithOverlays(
 overlays: List<ShapeElement>,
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

 /**
 * 2 개의 [PermanentPage] 를 보유하는 Document fixture — multi-page traversal 검증용.
 *
 * 두 번째 page 는 자체 [com.starpiece.docunote.domain.document.model.TextFlow] owner 로
 * 독립 — I-D2 (pages[0] = PermanentPage) + I-D6 (PageId 유일) + I-TF1 (TextFlow owner 단일)
 * 자연 만족.
 */
 private fun multiPageDocument(
 firstPageId: PageId,
 firstPageOverlays: List<ShapeElement>,
 secondPageId: PageId,
 secondPageOverlays: List<ShapeElement>
 ): Document {
 // 첫 page = createEmpty 의 page 시그니처 보존 (flow / ephemeralPageIds).
 val base = Document.createEmpty()
 val basePage = base.pages.first() as PermanentPage
 val firstPage = PermanentPage(
 id = firstPageId,
 pageSettings = PageSettings.DEFAULT,
 overlays = firstPageOverlays,
 flow = basePage.flow,
 ephemeralPageIds = emptyList()
 )

 // 두 번째 page = 별도 createEmpty 의 flow (독립 TextFlow owner).
 val base2 = Document.createEmpty()
 val basePage2 = base2.pages.first() as PermanentPage
 val secondPage = PermanentPage(
 id = secondPageId,
 pageSettings = PageSettings.DEFAULT,
 overlays = secondPageOverlays,
 flow = basePage2.flow,
 ephemeralPageIds = emptyList()
 )

 return Document(
 id = base.id,
 pages = listOf<Page>(firstPage, secondPage),
 metadata = null
 )
 }

 /** 기본 empty Document — setUp 의 documentFlow 초기 값. */
 private fun emptyDocument(): Document = documentWithOverlays(emptyList())
}
