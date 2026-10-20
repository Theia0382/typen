package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.application.notice.UserNotice
import com.starpiece.docunote.application.notice.UserNotifier
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.format.MediaFormat
import com.starpiece.docunote.domain.document.inCompositionOrder
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.displayBoundsEmu
import com.starpiece.docunote.domain.document.model.inkBoundsEmu
import com.starpiece.docunote.domain.document.model.translatedBy
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.ElementPagePlacement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 붙여넣은 결과 — 대상 페이지와 새 element id(합성 순서). 화면이 입력 모드를 올가미로 바꾼 뒤 이 결과로 선택한다.
 *
 * @property pageId 붙인 페이지 (대상이 사라졌으면 폴백으로 귀속된 페이지).
 * @property elementIds 새 element id.
 */
data class PastedElements(val pageId: PageId, val elementIds: List<ElementId>)

/**
 * element 복사 · 잘라내기 · 붙여넣기 — 묶음 · 단일 선택 공통(editor Spec §38, ADR-0301).
 *
 * # 복사
 *
 * 고른 element 의 원본을 작업 디스패처에서 꺼내(`require`) [ClippedElements] 로 쥐고, 메인에서 [ElementClipboard] 에 넣은 뒤
 * 시스템 클립보드에 표지를 쓴다. 원본을 읽지 못하면 클립보드를 바꾸지 않고 알린다. 잘라내기는 복사가 끝난 뒤 호출자의 삭제를
 * 부른다(복사가 실패하면 지우지 않는다).
 *
 * # 붙여넣기
 *
 * 표지가 시스템 클립보드의 최신 클립이고 쥔 묶음의 표지와 같을 때만 붙인다. 붙인 element 는 새 id 이고, 획은 새 원본 키(같은
 * 원본 인스턴스를 새 키로 고정 — 같은 키 획 둘은 저장이 거부한다), 이미지는 같은 문서면 같은 원본 키(이미 상주하지 않을 때만
 * 다시 고정), 다른 문서면 새 키로 고정한다. 묶음 표시 경계의 중심을 누른 점(없으면 페이지 가운데)에 놓고, 합집합 잉크 경계가
 * 페이지를 벗어나면 [ElementPagePlacement.translationInto] 로 최소한 들인다. [EditorCommand.AddOverlays] 한 번 — Undo 항목
 * 하나다. 각 element 는 자기 겹침 층의 맨 위에 원래 상대 순서로 들어간다.
 *
 * @param editorViewModel 문서 · 원본 저장소 · 명령 dispatch.
 * @param clipboard 앱 수명 element 클립보드.
 * @param marker 시스템 클립보드 표지.
 * @param notifier 복사 실패 알림.
 * @param pageRect 페이지 사각형 (page-local EMU).
 * @param scope 복사 실행 수명.
 * @param workDispatcher 원본을 꺼내는 작업 디스패처.
 */
class ElementClipboardController(
    private val editorViewModel: EditorViewModel,
    private val clipboard: ElementClipboard,
    private val marker: ElementClipMarker,
    private val notifier: UserNotifier,
    private val pageRect: (PageId) -> RectEMU?,
    private val scope: CoroutineScope,
    private val workDispatcher: CoroutineDispatcher
) {

    /** 쥔 묶음이 시스템 클립보드의 최신 클립인가 — 메뉴의 붙여넣기 항목 · 키 붙여넣기의 갈림. */
    fun hasLatestClip(): Boolean {
        val clip = clipboard.current ?: return false
        return marker.latestToken() == clip.token
    }

    /**
     * [ownerPageId] 페이지의 [elementIds] 를 복사한다. 끝나면(성공) [onCopied] — 잘라내기는 여기서 삭제한다.
     *
     * @param onCopied 복사가 성공한 뒤 메인에서 부른다.
     */
    fun copy(ownerPageId: PageId, elementIds: List<ElementId>, onCopied: () -> Unit = {}) {
        val document = editorViewModel.document.value
        val wanted = elementIds.toSet()
        val elements = (document.findPage(ownerPageId) as? PermanentPage)?.overlays
            ?.inCompositionOrder()
            ?.filter { it.id in wanted }
            .orEmpty()
        if (elements.isEmpty()) return
        val bodies = editorViewModel.bodies
        scope.launch {
            val clip = try {
                withContext(workDispatcher) {
                    val strokeBodies = HashMap<StrokeBodyKey, StrokeBody>()
                    val mediaBodies = HashMap<MediaBodyKey, MediaBody>()
                    for (element in elements) {
                        when (element) {
                            is StrokeElement -> strokeBodies[element.body] = bodies.require(element.body)
                            is ImageElement -> mediaBodies[element.body] = bodies.require(element.body)
                            is ShapeElement -> Unit
                        }
                    }
                    ClippedElements(
                        token = UUID.randomUUID().toString(),
                        elements = elements,
                        strokeBodies = strokeBodies,
                        mediaBodies = mediaBodies,
                        sourceDocumentId = document.id
                    )
                }
            } catch (unavailable: BodyUnavailableException) {
                notifier.notify(UserNotice.CopyFailed)
                return@launch
            }
            clipboard.put(clip)
            marker.write(clip.token)
            onCopied()
        }
    }

    /**
     * 쥔 묶음을 [pageId] 페이지에 붙인다 — 표시 경계 중심을 [point](owner page-local EMU, null 이면 페이지 가운데)에 놓는다.
     *
     * @return 붙인 결과, 붙이지 않았으면(최신 클립이 아님 · 명령 NoOp · 격상 실패) null.
     */
    fun paste(pageId: PageId, point: PointEMU?): PastedElements? {
        if (!hasLatestClip()) return null
        val clip = clipboard.current ?: return null
        val sameDocument = clip.sourceDocumentId == editorViewModel.document.value.id
        val clones = clip.elements.mapNotNull { cloned(it, clip, sameDocument) }
        if (clones.isEmpty()) return null

        val page = pageRect(pageId)
        val display = union(clones.map { it.displayBoundsEmu() })
        val anchor = point ?: page?.let { PointEMU(it.centerX, it.centerY) } ?: PointEMU(display.centerX, display.centerY)
        val toPointX = anchor.x - display.centerX
        val toPointY = anchor.y - display.centerY
        val ink = union(clones.map { it.inkBoundsEmu() })
        val intoPage = page?.let {
            ElementPagePlacement.translationInto(
                RectEMU(ink.left + toPointX, ink.top + toPointY, ink.right + toPointX, ink.bottom + toPointY),
                it
            )
        } ?: PointEMU(0L, 0L)
        val placed = clones.map { it.translatedBy(toPointX + intoPage.x, toPointY + intoPage.y) }

        editorViewModel.dispatch(EditorCommand.AddOverlays(EditorCommand.AddOverlay.Target.Page(pageId), placed))
        val ids = placed.map { it.id }
        val owner = editorViewModel.document.value.findOwnerPageId(ids.first()) ?: return null
        return PastedElements(owner, ids)
    }

    /**
     * 붙일 사본 — 새 id, 획은 새 원본 키 고정, 이미지는 같은 문서면 같은 키 · 다른 문서면 새 키 고정. 원본 · 형식을 찾지 못한
     * element 는 null(붙이지 않는다). 포괄 갈래가 없어 새 [PageElement] 종류는 이 분기에서 복제 규칙을 정해야 컴파일된다.
     *
     * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
     */
    private fun cloned(element: PageElement, clip: ClippedElements, sameDocument: Boolean): PageElement? = when (element) {
        is StrokeElement -> {
            val body = clip.strokeBodies[element.body]
            if (body == null) {
                null
            } else {
                val key = BodyKeys.newStroke()
                editorViewModel.bodyPinning.pin(key, body)
                StrokeElement(
                    id = ElementId.generate(),
                    bounds = element.bounds,
                    zOrder = element.zOrder,
                    penType = element.penType,
                    color = element.color,
                    baseWidth = element.baseWidth,
                    body = key,
                    lod = element.lod
                )
            }
        }
        is ImageElement -> {
            val body = clip.mediaBodies[element.body]
            val key = when {
                body == null -> null
                sameDocument -> element.body.also { if (editorViewModel.bodies.peek(it) == null) editorViewModel.bodyPinning.pin(it, body) }
                else -> MediaFormat.ofMimeType(element.mimeType)?.let { format ->
                    BodyKeys.newMedia(format).also { editorViewModel.bodyPinning.pin(it, body) }
                }
            }
            key?.let {
                ImageElement(
                    id = ElementId.generate(),
                    bounds = element.bounds,
                    zOrder = element.zOrder,
                    body = it,
                    mimeType = element.mimeType,
                    lod = element.lod,
                    transform = element.transform,
                    style = element.style
                )
            }
        }
        is ShapeElement -> ShapeElement(
            id = ElementId.generate(),
            bounds = element.bounds,
            zOrder = element.zOrder,
            shapeType = element.shapeType,
            geometry = element.geometry,
            style = element.style,
            transform = element.transform
        )
    }

    private fun union(rects: List<RectEMU>): RectEMU = RectEMU(
        left = rects.minOf { it.left },
        top = rects.minOf { it.top },
        right = rects.maxOf { it.right },
        bottom = rects.maxOf { it.bottom }
    )
}
