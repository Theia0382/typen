package com.starpiece.docunote.application.viewmodel

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.image.ImageEngine
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.LineStyle
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [ImageViewModel] dispatch 정합 단위 테스트 — delete + transform + style path.
 *
 * # 책임 영역
 *
 * `editorViewModel.setDocument(...)` 직접 우회 path 가 폐기되고:
 * - 선택된 [ImageElement] 삭제는 단일 [EditorCommand.RemoveOverlay] dispatch (owner pageId
 *   식별 + RemoveOverlay) 로,
 * - 선택된 [ImageElement] 의 이동 / 크기 조절 / 회전은 완성 element 산출 후 단일
 *   [EditorCommand.ReplaceOverlay] dispatch (owner pageId 식별 + ReplaceOverlay) 로,
 * - 선택된 [ImageElement] 의 스타일 변경은 style 교체 element 산출 후 단일
 *   [EditorCommand.ReplaceOverlay] dispatch (내용-동일 dirty-guard 선두 차단) 로
 *
 * 정합됨을 검증합니다.
 *
 * # 검증 패턴 (동형 — HandwritingViewModelEraserTest)
 *
 * - [EditorViewModel] 은 mockk(relaxed = true) — `dispatch` 호출만 verify.
 * - [ContentResolver] / [ImageEngine] 도 mockk(relaxed = true) — delete / transform
 * path 는 두 의존성을 호출하지 않음 (insert path 만 사용).
 * - `editorViewModel.document` StateFlow 는 [MutableStateFlow] backed 로 stub —
 * [ImageViewModel] init 시점의 `stateIn` eager subscription 정합 (`imageEnabledReorders`).
 *
 * # 검증 시나리오 매트릭스
 *
 * ## delete path (RemoveOverlay)
 * 1. **single dispatch 정상 path** — 선택된 image → 단일 RemoveOverlay dispatch.
 * 2. **선택 영역 없음** — selectImage 호출 0 → deleteSelectedImage → dispatch 0 (early return).
 * 3. **owner page 식별 실패** — selectImage 후 document 안 해당 image 제거 → dispatch 0
 * (findOwnerPageId null path).
 * 4. **multi-page 안 정상 dispatch** — 여러 page 중 정확한 owner page 식별 + 단일 dispatch.
 *
 * ## transform path (ReplaceOverlay)
 * 5. **move** — moveSelectedImage → combine(offset) 산출 element 로 단일 ReplaceOverlay dispatch + setDocument 0.
 * 6. **resize** — resizeSelectedImage → bounds 모서리 재산출(scale identity) 산출 element 로 단일 ReplaceOverlay dispatch.
 * 7. **rotate** — rotateSelectedImage → combine(rotation) 산출 element 로 단일 ReplaceOverlay dispatch.
 * 8. **선택 영역 없음** — selectImage 호출 0 → transform → dispatch 0.
 * 9. **owner page 식별 실패** — transform 산출 후 owner page 없음 → ReplaceOverlay dispatch 0 + 핸들 캐시 무갱신.
 * 10. **핸들 캐시 갱신** — transform 직후 selectedImageElement 가 완성 element 로 동기 갱신.
 *
 * ## style path (ReplaceOverlay)
 * 11. **updateSelectedImageStyle** — 선택 중 새 style → style 교체 element 로 단일 ReplaceOverlay
 * dispatch + selectedImageElement (핸들 캐시) 동기 갱신 + setDocument 0.
 * 12. **내용-동일 dirty-guard** — 선택 element 의 style 과 내용 동일한 값 적용 → dispatch 0
 * (구조적 equality), 내용 상이 값 → dispatch 1, 적용 직후 같은 값 재적용 → 추가 dispatch 0
 * (replace 핸들 캐시 동기 갱신 + 가드 결합).
 * 13. **선택 영역 없음** — selectImage 호출 0 → updateSelectedImageStyle → dispatch 0 + 예외 0
 * (선두 null-guard silent no-op).
 *
 * ## 순서 조정 forward (ReorderOverlay)
 * 14. **forward** — imageEnabledReorders 가 controller 활성 집합을 그대로 노출(무선택 null ·
 * 선택 후 집합), reorderSelectedImage → 단일 ReorderOverlay dispatch.
 *
 * # 비검증 영역 (책임 분리)
 *
 * - **`executeReplaceOverlay` / `executeRemoveOverlay` outcome** (EphemeralPage NoOp /
 * Element not found NoOp 등) — `EditorEngineImpl` 의 책임 영역. 본 test 는 ViewModel
 * dispatch 정확성만 검증.
 * - **transform 제스처 입력 배선 / drag 중 비동기 누적 race** — transform 메서드 직접 호출
 * (제스처 미경유) 로 검증하며, 입력 배선 + 누적 정책은 입력 영역.
 * - **`insertImage` 의 SAF byte 파이프라인** — Content URI → InputStream → media/ sink 등록의
 *   IO 세부는 별도 영역. `insertImage` 가 dispatch 하는 [EditorCommand.AddOverlay] 의
 *   `target` 이 `Target.CaretDisplayPage`(해상형) 인지는 아래 ①-d 구동기 불변 leg 가
 *   검증한다 — 실 해상 결과(표시 권위 pageId 산출)는 도메인 가드
 *   [com.starpiece.docunote.domain.editor.AddOverlayCaretDisplayTargetGuardTest] 가 대조한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImageViewModelTest : BaseTest() {

 private lateinit var editorViewModel: EditorViewModel
 private lateinit var documentFlow: MutableStateFlow<Document>
 private lateinit var imageEngine: ImageEngine
 private lateinit var contentResolver: ContentResolver
 private lateinit var imageViewModel: ImageViewModel

 /** 본 test fixture 의 단일 PermanentPage id. */
 private val pageId: PageId = PageId.generate()

 @Before
 fun setUp() {
 // viewModelScope (Dispatchers.Main) → UnconfinedTestDispatcher 로 교체.
 Dispatchers.setMain(UnconfinedTestDispatcher())

 editorViewModel = mockk(relaxed = true)
 imageEngine = mockk(relaxed = true)
 contentResolver = mockk(relaxed = true)

 documentFlow = MutableStateFlow(emptyDocument())
 every { editorViewModel.document } returns documentFlow.asStateFlow()

 imageViewModel = ImageViewModel(
 imageEngine = imageEngine,
 editorViewModel = editorViewModel,
 contentResolver = contentResolver,
 dpi = 160f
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
 * **R10 primary 2/3 검증** — 선택된 image 의 deleteSelectedImage → 단일 RemoveOverlay dispatch.
 *
 * `editorViewModel.dispatch(EditorCommand.RemoveOverlay(ownerPageId, imageId))` 단일 dispatch
 * — Editor spec §5.4 dispatch 정책 + §11.1 undo/redo 자연 통합.
 */
 @Test
 fun `deleteSelectedImage — 선택된 image 는 단일 RemoveOverlay dispatch`() = runTest {
 // Arrange — single page + single image overlay.
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)

 // Act
 imageViewModel.deleteSelectedImage()

 // Assert — owner pageId + image.id 로 단일 RemoveOverlay dispatch.
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, image.id))
 }
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 2: 선택 영역 없음 → dispatch 0
 // ========================================

 /**
 * `_selectedImageId.value == null` (selectImage 호출 0) → early return → dispatch 0.
 */
 @Test
 fun `deleteSelectedImage — 선택 영역 없음 시 dispatch 0`() = runTest {
 // Arrange — image 가 document 에 존재하지만 selectImage 호출 0.
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 // 의도적으로 selectImage 호출하지 않음.

 // Act
 imageViewModel.deleteSelectedImage()

 // Assert — RemoveOverlay dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 3: owner page 식별 실패 → dispatch 0
 // ========================================

 /**
 * selectImage 후 document 안 해당 image 가 더 이상 존재하지 않으면 (외부 RemoveOverlay
 * 적용 + 상태 동기화 누락 등 race 시나리오) `findOwnerPageId` null → early return → dispatch 0.
 *
 * 본 testcase 는 selectImage 시점의 selectedImageId 만 보존되고 document 가 별도 변경된
 * race 상황을 fixture 로 시뮬레이션.
 */
 @Test
 fun `deleteSelectedImage — owner page 식별 실패 시 dispatch 0`() = runTest {
 // Arrange — image 선택 후 document 에서 image 제거 (race 시나리오).
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)

 // document 에서 image 제거 — owner page 식별 불가.
 documentFlow.value = documentWithOverlays(emptyList())

 // Act
 imageViewModel.deleteSelectedImage()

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
 * `findOwnerPageId` 의 page traversal 로 image 가 속한 정확한 PageId 가 dispatch 인자로
 * 전달됨을 검증.
 */
 @Test
 fun `deleteSelectedImage — multi-page 중 정확한 owner page 식별 + 단일 dispatch`() = runTest {
 // Arrange — 2 개 page, image 가 두 번째 page 에 위치.
 val firstPageId = PageId.generate()
 val secondPageId = PageId.generate()
 val targetImage = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 val otherImage = imageElementAt(left = 2000, top = 2000, right = 3000, bottom = 3000)

 documentFlow.value = multiPageDocument(
 firstPageId = firstPageId,
 firstPageOverlays = listOf(otherImage),
 secondPageId = secondPageId,
 secondPageOverlays = listOf(targetImage)
 )
 imageViewModel.selectImage(targetImage.id)

 // Act
 imageViewModel.deleteSelectedImage()

 // Assert — secondPageId + targetImage.id 로 정확한 dispatch.
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(secondPageId, targetImage.id))
 }
 // 다른 페이지 / 다른 image 와의 우발 dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(firstPageId, targetImage.id))
 }
 verify(exactly = 0) {
 editorViewModel.dispatch(EditorCommand.RemoveOverlay(secondPageId, otherImage.id))
 }
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.RemoveOverlay>())
 }
 }

 // ========================================
 // Test 5: move → ReplaceOverlay dispatch (setDocument 0)
 // ========================================

 /**
 * 선택된 image 의 moveSelectedImage → combine(offset) 산출 element 로 단일 ReplaceOverlay
 * dispatch. setDocument 직접 우회 0.
 *
 * combined transform = IDENTITY.combine(offset(dx, dy)) — offset 합산 (combine 결정론).
 *
 * [ImageElement] 는 reference equality 이므로 dispatch 인자를 slot 으로 capture 하여
 * 필드 단위로 검증 (id / bounds / referenceKey / mimeType 보존 + transform 결합).
 */
 @Test
 fun `moveSelectedImage — combine(offset) 산출 element 로 단일 ReplaceOverlay dispatch`() = runTest {
 // Arrange — single page + single image overlay (IDENTITY transform).
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)

 val captured = slot<EditorCommand.ReplaceOverlay>()
 every { editorViewModel.dispatch(capture(captured)) } returns Unit

 // Act — delta (300, -200) 이동.
 imageViewModel.moveSelectedImage(deltaX = 300, deltaY = -200)

 // Assert — 단일 ReplaceOverlay dispatch + 완성 element 필드 검증.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 assertEquals(pageId, captured.captured.pageId)
 assertImageElementEquals(
 expectedSource = image,
 expectedTransform = image.transform.combine(ElementTransform(offsetX = 300, offsetY = 0)), // 위쪽 변 clamp: top −200 → 0 (닿은 축만 멈춤)
 actual = captured.captured.element
 )
 // setDocument 직접 우회 path 폐기 — 호출 0.
 verify(exactly = 0) { editorViewModel.setDocument(any(), any(), any()) }
 }

 // ========================================
 // Test 6: resize → ReplaceOverlay dispatch
 // ========================================

 /**
 * 선택된 image 의 resizeSelectedImage → bounds 모서리 재산출 산출 element 로 단일 ReplaceOverlay
 * dispatch.
 *
 * D1: bounds 1000x1000 + BOTTOM_RIGHT + delta(100, 100) + rotation 0 → 잡은 꼭짓점 bottomRight 만
 * 이동, 반대편 topLeft 고정 → bounds (0,0,1100,1100). transform.scale 은 identity 유지(bounds 가
 * 크기 SSoT), 회전 0 이라 보정 없음 → transform 은 IDENTITY.
 */
 @Test
 fun `resizeSelectedImage — bounds 모서리 재산출 산출 element 로 단일 ReplaceOverlay dispatch`() = runTest {
 // Arrange — 정사각 bounds + IDENTITY transform.
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)

 val captured = slot<EditorCommand.ReplaceOverlay>()
 every { editorViewModel.dispatch(capture(captured)) } returns Unit

 // Act — BOTTOM_RIGHT corner, delta (100, 100).
 imageViewModel.resizeSelectedImage(HandlePosition.BOTTOM_RIGHT, deltaX = 100, deltaY = 100)

 // Assert — bounds 재산출 (0,0,1100,1100) + scale identity, 회전 0 → 보정 없음.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 assertEquals(pageId, captured.captured.pageId)
 val result = captured.captured.element
 check(result is ImageElement) { "expected ImageElement but got ${result::class.simpleName}" }
 assertEquals(image.id, result.id)
 assertEquals(image.referenceKey, result.referenceKey)
 assertEquals(image.mimeType, result.mimeType)
 assertEquals(image.style, result.style)
 assertEquals(RectEMU(0, 0, 1100, 1100), result.bounds)
 assertEquals(ElementTransform.IDENTITY, result.transform)
 }

 // ========================================
 // Test 7: rotate → ReplaceOverlay dispatch
 // ========================================

 /**
 * 선택된 image 의 rotateSelectedImage → combine(rotation) 산출 element 로 단일 ReplaceOverlay
 * dispatch.
 *
 * combined transform = IDENTITY.combine(rotation(angleDelta)) — rotation 합산 (combine 결정론).
 */
 @Test
 fun `rotateSelectedImage — combine(rotation) 산출 element 로 단일 ReplaceOverlay dispatch`() = runTest {
 // Arrange
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)

 val captured = slot<EditorCommand.ReplaceOverlay>()
 every { editorViewModel.dispatch(capture(captured)) } returns Unit

 // Act — 45도 회전.
 imageViewModel.rotateSelectedImage(angleDelta = 45f)

 // Assert — combine(rotation) 산출 element.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 assertEquals(pageId, captured.captured.pageId)
 assertImageElementEquals(
 expectedSource = image,
 expectedTransform = image.transform.combine(ElementTransform(offsetX = 207, offsetY = 207, rotation = 45f)), // 놓는 순간 page 안으로: 가시 (−207, −207)-(1207, 1207) → (0, 0) (회전은 놓는 순간 page 안으로)
 actual = captured.captured.element
 )
 }

 // ========================================
 // Test 8: 선택 영역 없음 → transform dispatch 0
 // ========================================

 /**
 * `_selectedImageId.value == null` (selectImage 호출 0) → transform early return → dispatch 0.
 */
 @Test
 fun `transform — 선택 영역 없음 시 ReplaceOverlay dispatch 0`() = runTest {
 // Arrange — image 가 document 에 존재하지만 selectImage 호출 0.
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))

 // Act — 선택 없이 transform 시도.
 imageViewModel.moveSelectedImage(deltaX = 100, deltaY = 100)
 imageViewModel.resizeSelectedImage(HandlePosition.BOTTOM_RIGHT, deltaX = 100, deltaY = 100)
 imageViewModel.rotateSelectedImage(angleDelta = 45f)

 // Assert — ReplaceOverlay dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 // ========================================
 // Test 9: owner page 식별 실패 → ReplaceOverlay dispatch 0
 // ========================================

 /**
 * transform 산출 직전 document 에서 image 가 제거되면 (선택과 document 의 비동기 race 등)
 * findImageElement null → early return → ReplaceOverlay dispatch 0 (기존 거동 보존).
 */
 @Test
 fun `transform — image 미존재 시 ReplaceOverlay dispatch 0`() = runTest {
 // Arrange — image 선택 후 document 에서 image 제거 (race 시나리오).
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)

 // document 에서 image 제거 — findImageElement null.
 documentFlow.value = documentWithOverlays(emptyList())

 // Act
 imageViewModel.moveSelectedImage(deltaX = 100, deltaY = 100)

 // Assert — ReplaceOverlay dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 // ========================================
 // Test 10: 핸들 캐시 동기 갱신
 // ========================================

 /**
 * transform 직후 selectedImageElement (핸들 SSoT) 가 완성 element 로 동기 갱신.
 *
 * 핸들 캐시는 dispatch 와 같은 호출 안에서 완성 element 로 갱신된다(이 테스트는
 * EditorViewModel 을 격리하므로 document 반영은 보지 않는다).
 */
 @Test
 fun `transform — 핸들 캐시(selectedImageElement) 가 완성 element 로 동기 갱신`() = runTest {
 // Arrange
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)

 // Act
 imageViewModel.moveSelectedImage(deltaX = 300, deltaY = -200)

 // Assert — 핸들 캐시가 combine(offset) 산출 element 로 갱신 (필드 단위 검증).
 val cached = imageViewModel.selectedImageElement.value
 assertNotNull(cached)
 assertImageElementEquals(
 expectedSource = image,
 expectedTransform = image.transform.combine(ElementTransform(offsetX = 300, offsetY = 0)), // 위쪽 변 clamp: top −200 → 0 (닿은 축만 멈춤)
 actual = cached!!
 )
 }

 // ========================================
 // Test 11: updateSelectedImageStyle → ReplaceOverlay dispatch + 핸들 캐시 동기 갱신
 // ========================================

 /**
 * 선택된 image 의 updateSelectedImageStyle → style 교체 element 로 단일 ReplaceOverlay
 * dispatch. setDocument 직접 우회 0.
 *
 * id / bounds / zOrder / referenceKey / mimeType / transform 는 source 보존, style 만 새
 * 값으로 교체됨을 필드 단위로 검증 (ImageElement reference equality → slot capture).
 * dispatch 직후 selectedImageElement (핸들 SSoT) 도 동일 완성 element 로 동기 갱신됨을 검증.
 */
 @Test
 fun `updateSelectedImageStyle — style 교체 element 로 단일 ReplaceOverlay dispatch + 핸들 캐시 동기 갱신`() = runTest {
 // Arrange — single page + single image overlay (DEFAULT style).
 // 벽과 무관한 스타일 교체 검증 — 새 8pt 선의 잉크(돌출 50,800)가 페이지 안에 들도록 모서리에서 띄운 fixture.
 val image = imageElementAt(left = 1_000_000, top = 1_000_000, right = 1_001_000, bottom = 1_001_000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)

 val captured = slot<EditorCommand.ReplaceOverlay>()
 every { editorViewModel.dispatch(capture(captured)) } returns Unit

 // Act — 빨강 8pt border 의 distinct style 적용.
 val newStyle = ImageStyle(border = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f))
 imageViewModel.updateSelectedImageStyle(newStyle)

 // Assert — 단일 ReplaceOverlay dispatch + style 교체 element 필드 검증.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 assertEquals(pageId, captured.captured.pageId)
 assertImageElementEquals(
 expectedSource = image,
 expectedTransform = image.transform,
 actual = captured.captured.element,
 expectedStyle = newStyle
 )
 // 핸들 캐시 (selectedImageElement) 동기 갱신 — dispatch element 와 동일 인스턴스.
 assertEquals(captured.captured.element, imageViewModel.selectedImageElement.value)
 // setDocument 직접 우회 path 폐기 — 호출 0.
 verify(exactly = 0) { editorViewModel.setDocument(any(), any(), any()) }
 }

 // ========================================
 // Test 12: 내용-동일 dirty-guard → dispatch 0 / 내용-상이 → dispatch 1
 // ========================================

 /**
 * 선택 element 의 style 과 내용 동일한 [ImageStyle] 적용 시 ReplaceOverlay dispatch 0.
 *
 * ReplaceOverlay 는 내용 동일에도 Success + bufferable=false 라 매 호출 1 Undo entry 가
 * 쌓이므로(같은 값 재탭 / 무이동 Slider commit), updateSelectedImageStyle 선두의 내용-동일
 * dirty-guard 가 dispatch 전에 차단함을 검증. 비교가 reference equality 가 아닌 data class
 * 구조적 equality 임을 고정하기 위해 동일 내용의 **별도 인스턴스**를 적용한다. 내용 상이
 * 값은 가드를 통과하여 dispatch 1 (정상 경로 보존).
 *
 * Act 3 은 적용 성공 직후 같은 값 재적용 (같은 값 재탭 연타 모사) — replace 가 핸들 캐시
 * (selectedImageElement) 를 동기 갱신하므로 가드가 **신값 기준**으로 재차 차단해 추가
 * dispatch 0 (캐시 동기 갱신 + 가드 결합 봉인, 재탭 연타 Undo 무오염).
 */
 @Test
 fun `updateSelectedImageStyle — 내용-동일 style 은 dispatch 0, 내용-상이 style 은 dispatch 1`() = runTest {
 // Arrange — DEFAULT style 의 image 선택.
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)

 // Act 1 — 내용 동일 + 별도 인스턴스 (ImageStyle() == ImageStyle.DEFAULT, 참조 상이).
 imageViewModel.updateSelectedImageStyle(ImageStyle())

 // Assert 1 — dirty-guard 차단 → dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }

 // Act 2 — 내용 상이 style.
 imageViewModel.updateSelectedImageStyle(
 ImageStyle(border = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f))
 )

 // Assert 2 — 가드 통과 → 단일 dispatch.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }

 // Act 3 — 적용 성공 직후 같은 값 재적용 (같은 값 재탭 연타 모사).
 //   replace 가 핸들 캐시(selectedImageElement)를 동기 갱신했으므로 가드가 신값 기준으로
 //   재차 차단해야 한다 — 캐시 동기 갱신 회귀 시 이 단언이 RED.
 imageViewModel.updateSelectedImageStyle(
 ImageStyle(border = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f))
 )

 // Assert 3 — dispatch 1 유지 (추가 dispatch 0).
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 // ========================================
 // Test 13: 선택 영역 없음 → updateSelectedImageStyle dispatch 0
 // ========================================

 /**
 * 선택 element 없음 (selectImage 호출 0) 상태의 updateSelectedImageStyle → 선두 null-guard 가
 * silent no-op 으로 흡수 — dispatch 0 + 예외 0.
 */
 @Test
 fun `updateSelectedImageStyle — 선택 영역 없음 시 dispatch 0 silent no-op`() = runTest {
 // Arrange — image 가 document 에 존재하지만 selectImage 호출 0.
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))

 // Act — 예외 없이 조용히 무시되어야 함.
 imageViewModel.updateSelectedImageStyle(
 ImageStyle(border = LineStyle(color = 0xFFFF0000.toInt(), width = 8.0f))
 )

 // Assert — dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 // ========================================
 // crop 종료 트리거 (deselect / 타 element select → commitCrop 선행)
 // ========================================

 /**
 * crop 편집 중(CROPPING) deselectImage 는 진행 중 crop 세션을 단일 ReplaceOverlay 로
 * 커밋한 뒤 선택을 해제한다 (crop 종료 트리거 'deselect').
 */
 @Test
 fun `deselectImage — CROPPING 변경분 있으면 단일 ReplaceOverlay 커밋 선행`() = runTest {
 // Arrange — image 선택 후 crop 진입 + 핸들 drag 로 crop window 변경.
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)
 imageViewModel.beginImageCrop()
 val ctrl = imageViewModel.transformController
 ctrl.beginTransform()
 ctrl.crop(HandlePosition.CROP_TOP_LEFT, PointEMU(0L, 0L), PointEMU(100L, 100L))

 // Act — deselect 가 commitCrop 을 선행.
 imageViewModel.deselectImage()

 // Assert — crop 세션 커밋 = 단일 ReplaceOverlay dispatch.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 /**
 * crop 편집 중이 아닌 일반 deselectImage 는 commitCrop no-op 이라 ReplaceOverlay dispatch 0
 * (신규 commit 선행 배선이 일반 선택 해제에 spurious dispatch 를 유발하지 않음).
 */
 @Test
 fun `deselectImage — 비-CROPPING 은 ReplaceOverlay dispatch 0`() = runTest {
 // Arrange — 선택만 (crop 진입 없음).
 val image = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(image))
 imageViewModel.selectImage(image.id)

 // Act
 imageViewModel.deselectImage()

 // Assert — commitCrop no-op → dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 /**
 * crop 편집 중(CROPPING) 타 이미지로 selectImage 는 진행 중 crop 세션을 단일 ReplaceOverlay 로
 * 커밋한 뒤 선택을 전환한다 (crop 종료 트리거 '타 element select'). deselectImage 와 대칭 —
 * selectImage 의 commitCrop 선행 배선을 독립 봉인 (한쪽만 제거되는 회귀 포착).
 */
 @Test
 fun `selectImage — CROPPING 중 타 이미지 선택은 단일 ReplaceOverlay 커밋 선행`() = runTest {
 // Arrange — image A 선택 후 crop 진입 + 핸들 drag 로 변경. 같은 page 에 image B 도 존재.
 val imageA = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 val imageB = imageElementAt(left = 2000, top = 2000, right = 3000, bottom = 3000)
 documentFlow.value = documentWithOverlays(listOf(imageA, imageB))
 imageViewModel.selectImage(imageA.id)
 imageViewModel.beginImageCrop()
 val ctrl = imageViewModel.transformController
 ctrl.beginTransform()
 ctrl.crop(HandlePosition.CROP_TOP_LEFT, PointEMU(0L, 0L), PointEMU(100L, 100L))

 // Act — image B 로 전환 (crop A 종료 트리거).
 imageViewModel.selectImage(imageB.id)

 // Assert — A 의 crop 세션 커밋 = 단일 ReplaceOverlay dispatch.
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 /**
 * crop 편집 중이 아닌 일반 selectImage(타 이미지 전환)는 commitCrop no-op 이라 ReplaceOverlay
 * dispatch 0 (commit 선행 배선이 일반 선택 전환에 spurious dispatch 를 유발하지 않음).
 */
 @Test
 fun `selectImage — 비-CROPPING 타 이미지 전환은 ReplaceOverlay dispatch 0`() = runTest {
 val imageA = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 val imageB = imageElementAt(left = 2000, top = 2000, right = 3000, bottom = 3000)
 documentFlow.value = documentWithOverlays(listOf(imageA, imageB))
 imageViewModel.selectImage(imageA.id)

 // Act — 일반 전환 (crop 진입 없음).
 imageViewModel.selectImage(imageB.id)

 // Assert — commitCrop no-op → dispatch 0.
 verify(exactly = 0) {
 editorViewModel.dispatch(any<EditorCommand.ReplaceOverlay>())
 }
 }

 /**
 * 완성 [ImageElement] 의 필드 단위 검증 helper.
 *
 * [ImageElement] 는 data class 가 아니라 reference equality 이므로 구조 비교 불가.
 * id / bounds / zOrder / referenceKey / mimeType 는 [expectedSource] 에서 보존되고,
 * transform 은 [expectedTransform] (data class — 구조 동등), style 은 [expectedStyle]
 * (기본 = source 보존, style path 는 교체 값 명시) 로 검증.
 */
 private fun assertImageElementEquals(
 expectedSource: ImageElement,
 expectedTransform: ElementTransform,
 actual: com.starpiece.docunote.domain.document.model.PageElement,
 expectedStyle: ImageStyle = expectedSource.style
 ) {
 check(actual is ImageElement) { "expected ImageElement but got ${actual::class.simpleName}" }
 assertEquals(expectedSource.id, actual.id)
 assertEquals(expectedSource.bounds, actual.bounds)
 assertEquals(expectedSource.zOrder, actual.zOrder)
 assertEquals(expectedSource.referenceKey, actual.referenceKey)
 assertEquals(expectedSource.mimeType, actual.mimeType)
 assertEquals(expectedTransform, actual.transform)
 assertEquals(expectedStyle, actual.style)
 }

 // ========================================
 // ①-d 구동기 불변 leg — insertImage 가 dispatch 하는 target 은 CaretDisplayPage
 // ========================================

 /**
 * **①-d 구동기 불변 leg** — 신 D3=B2 의 실 수리 사슬(`EditorScreen` → [ImageViewModel] →
 * `dispatch`)을 구동기 교체 없이 그대로 재는 leg. `insertImage` 가 dispatch 하는
 * [EditorCommand.AddOverlay] 의 `target` 이 `Target.CaretDisplayPage` (해상형) 임을
 * 단언한다 — ViewModel 은 pageId 를 넘기지 않고, 산출 권위 표지만 dispatch 인자로
 * 전달한다. 그 표지가 실제로 올바른 pageId 로 해상되는지는 도메인 가드
 * ([com.starpiece.docunote.domain.editor.AddOverlayCaretDisplayTargetGuardTest])
 * 가 대조한다 — 이 test 는 `editorViewModel` 이 mockk 라 실 해상을 수행하지 않는다.
 *
 * `BitmapFactory.decodeByteArray` 는 [mockkStatic] 로 치환해 `Options.outWidth`/
 * `outHeight` 만 채워 넣는다(실 픽셀 디코딩은 이 test 의 관심사가 아니다). `insertImage` 의
 * 성공 콜백을 [CountDownLatch] 로 대기해, `Dispatchers.IO` 로의 진짜 스레드 홉이 있어도
 * dispatch 가 관측 가능한 시점까지 결정론적으로 블록한다.
 */
 @Test
 fun `insertImage — dispatch 되는 AddOverlay 의 target 은 CaretDisplayPage (구동기 불변 leg)`() {
 // Arrange — SAF read 성공 경로.
 val uri = mockk<Uri>(relaxed = true)
 val rawBytes = byteArrayOf(1, 2, 3, 4)
 every { contentResolver.getType(uri) } returns "image/png"
 every { contentResolver.openInputStream(uri) } returns ByteArrayInputStream(rawBytes)

 mockkStatic(BitmapFactory::class)
 every {
 BitmapFactory.decodeByteArray(any(), any(), any(), any())
 } answers {
 val options = arg<BitmapFactory.Options>(3)
 options.outWidth = 800
 options.outHeight = 600
 null
 }

 val builtElement = imageElementAt(left = 0, top = 0, right = 800, bottom = 600)
 every {
 imageEngine.buildImage(any(), any(), any(), any(), any())
 } returns builtElement

 val captured = slot<EditorCommand.AddOverlay>()
 every { editorViewModel.dispatch(capture(captured)) } returns Unit

 val latch = CountDownLatch(1)

 try {
 // Act
 imageViewModel.insertImage(uri) { latch.countDown() }
 assertTrue(
 "insertImage 콜백이 시간 내 완료돼야 함",
 latch.await(5, TimeUnit.SECONDS)
 )

 // Assert — ViewModel 은 pageId 를 넘기지 않고 dispatch 시점 도메인 해상 표지만 전달.
 verify(exactly = 1) { editorViewModel.dispatch(any<EditorCommand.AddOverlay>()) }
 assertEquals(
 EditorCommand.AddOverlay.Target.CaretDisplayPage,
 captured.captured.target
 )
 assertEquals(builtElement, captured.captured.element)
 } finally {
 unmockkStatic(BitmapFactory::class)
 }
 }

 // ========================================
 // 순서 조정 forward (ReorderOverlay)
 // ========================================

 /**
 * [ImageViewModel.imageEnabledReorders] 는 controller 활성 집합의 read-only forward 이고,
 * [ImageViewModel.reorderSelectedImage] 는 controller `reorder` 의 thin forward 로 단일
 * [EditorCommand.ReorderOverlay] 를 발행한다.
 */
 @Test
 fun `reorderSelectedImage — imageEnabledReorders forward + 단일 ReorderOverlay dispatch`() = runTest {
 // Arrange — 같은 겹침 층 [I1, I2], I1 선택.
 val i1 = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 val i2 = imageElementAt(left = 0, top = 0, right = 1000, bottom = 1000)
 documentFlow.value = documentWithOverlays(listOf(i1, i2))
 assertEquals(null, imageViewModel.imageEnabledReorders.value)
 imageViewModel.selectImage(i1.id)
 assertEquals(setOf(OverlayReorder.TO_FRONT, OverlayReorder.FORWARD), imageViewModel.imageEnabledReorders.value)

 // Act
 imageViewModel.reorderSelectedImage(OverlayReorder.FORWARD)

 // Assert — owner pageId + i1.id + FORWARD 로 단일 ReorderOverlay dispatch.
 verify(exactly = 1) {
 editorViewModel.dispatch(EditorCommand.ReorderOverlay(pageId, i1.id, OverlayReorder.FORWARD))
 }
 verify(exactly = 1) {
 editorViewModel.dispatch(any<EditorCommand.ReorderOverlay>())
 }
 }

 // ========================================
 // Fixture helpers
 // ========================================

 /**
 * 명시 bounds (Page-local EMU) 의 단일 [ImageElement] fixture.
 *
 * I-PE1 invariant (bounds.width > 0 && bounds.height > 0) 만족을 위해 right > left,
 * bottom > top 을 호출자가 보장해야 합니다.
 */
 private fun imageElementAt(
 left: Int,
 top: Int,
 right: Int,
 bottom: Int
 ): ImageElement {
 require(right > left) { "right > left 필요 — I-PE1 정합" }
 require(bottom > top) { "bottom > top 필요 — I-PE1 정합" }

 // NOTE: left/top/right/bottom(Int) → RectEMU(Long) cascade로 .toLong() 변환.
 return ImageElement(
 id = ElementId.generate(),
 bounds = RectEMU(left = left.toLong(), top = top.toLong(), right = right.toLong(), bottom = bottom.toLong()),
 zOrder = 0,
 referenceKey = "media/img-test.png",
 mimeType = "image/png",
 transform = ElementTransform.IDENTITY
 )
 }

 /**
 * 단일 [PermanentPage] 만 보유하는 Document fixture.
 *
 * @param overlays page.overlays 에 등록할 [ImageElement] 리스트.
 * @param actualPageId 생성된 PermanentPage 의 id. 기본값 = [pageId] (test field).
 */
 private fun documentWithOverlays(
 overlays: List<ImageElement>,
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
 firstPageOverlays: List<ImageElement>,
 secondPageId: PageId,
 secondPageOverlays: List<ImageElement>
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
