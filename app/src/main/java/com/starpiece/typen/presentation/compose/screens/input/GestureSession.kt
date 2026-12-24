package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.unit.IntSize
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.SelectionEdge
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.domain.layout.model.PointPx

/**
 * gesture 하나의 실행 상태 — 첫 down 마다 새로 만들고 이 gesture 의 모든 펌프가 함께 쓴다. 액션을 실행하는 처리기는 이 묶음에서
 * 자기 몫만 받는다. 그리는 중의 상태는 여기 없고 그리기 처리기([DrawingHandler])가 갖는다.
 *
 * @property tap 텍스트 조작이 위치를 해석할 문서와 tap 기록.
 * @property selectionDrag 텍스트 선택 드래그.
 * @property placement 이미지 배치 고스트 끌기.
 */
internal class GestureSession(
    val tap: TapSession,
    val selectionDrag: SelectionDragSession,
    val placement: PlacementGestureSession
) {
    /** 지금 끌고 있는 element 또는 묶음. 놓거나 취소하면 비운다([takeManipulation]). */
    var manipulation: ManipulationTarget? = null

    /**
     * 선택 드래그가 마지막으로 처리한 프레임의 change — 펌프가 합성 이벤트(중단 · 가장자리 tick)를 실행할 때 새 포인터 change 가 없어
     * 이것을 다시 쓴다. 드래그가 첫 펌프에서 시작되고 중단이 둘째 펌프에서 주입될 수 있어 펌프가 아니라 gesture 에 둔다.
     */
    var lastDragChange: PointerInputChange? = null

    /** 끌던 대상을 꺼내고 비운다 — 확정 · 원복이 한 번만 일어나게 한다. */
    fun takeManipulation(): ManipulationTarget? = manipulation.also { manipulation = null }
}

/**
 * 끌고 있는 대상 — 잡을 때 element 나 올가미 묶음 가운데 하나로 정해지고, 이후의 끌기 · 놓기 · 취소는 대상을 가리지 않고 이리로 온다.
 */
internal interface ManipulationTarget {
    /**
     * @param pos 포인터 위치(화면 px).
     * @param rotationSnap 이 프레임의 회전에 스냅을 적용하는가. 회전이 아니면 쓰지 않는다.
     */
    fun dragTo(pos: PointPx, rotationSnap: Boolean)

    /** 놓기 — 확정한다. */
    fun release()

    /** 취소 — 끌기 전으로 되돌린다. */
    fun cancel()
}

/**
 * 텍스트 조작의 위치 해석 기준과 tap 기록 — gesture 하나.
 */
internal class TapSession {
    /**
     * 이 gesture 가 직전 tap 사슬을 이었을 때(다중 tap) 사슬 첫 tap 이 잡은 해석 기준 문서([TapChain.basis]) — down 에서
     * 사슬 판정과 함께 정해지고, 다중 tap 이 새로 잡는 대신 이 문서로 위치를 해석한다. 사슬을 잇지 않은 gesture 는 `null`.
     */
    var chainBasis: Document? = null

    /**
     * 잉크 경로 첫머리가 편집형 칸 확정 훅 바로 앞에서 잡은 화면 문서 — 손가락 펜 판정이 이 gesture 를 tap · long-press 로
     * 엔진에 넘기면 텍스트 처리기가 이 문서로 위치를 해석한다(훅이 down 에서 불려 판정 때 화면은 이미 확정 뒤 문서다).
     * 잉크 경로를 지나지 않은 gesture 는 `null`.
     */
    var inkStartBasis: Document? = null

    /**
     * 이 gesture 가 tap 으로 끝났을 때(커서 배치나 다중 tap 선택을 실제로 dispatch 했을 때)만 남는 up 시각 · 위치 — 다음 tap
     * 사슬([TapChain])의 기준점이 된다. tap 이 아닌 종료(드래그 · long-press · 페이지 밖 tap 등)는 `null` 로 남아 사슬을 끊는다.
     */
    var tapNote: TapNote? = null
}

/**
 * 이벤트를 받는 쪽이 텍스트 선택 드래그에 대해 알아야 하는 것 전부.
 */
internal interface SelectionDragSignal {
    /** 드래그가 실제로 성립해 진행 중인가. 핸들 기준점이 사라졌거나 단어가 선택되지 않았으면 잡기가 성립하지 않는다. */
    val dragActive: Boolean

    /** 드래그가 외부에서 끊겨 엔진에 취소를 넣어야 하는가. 한 번 읽으면 내려간다. */
    fun takeAbort(): Boolean

    /**
     * 포인터가 가장자리 밴드에 머물러 자동 스크롤을 이어야 하면, 이동 이벤트로 다시 넣을 화면 px 위치. 아니면 `null`.
     *
     * 무장은 잡은 뒤 포인터가 밴드 **밖**에 한 번이라도 있었을 때만 선다 — 잡은 지점이 이미 밴드 안이면 정지한 손가락에서 스크롤이
     * 시작되지 않는다.
     */
    fun edgeTickPointer(): PointPx?
}

/**
 * 텍스트 선택 드래그(핸들 잡기 · long-press 유지)의 실행 상태 — gesture 하나.
 *
 * 순수 엔진은 드래그 중이라는 상태와 액션만 내고, 잡은 끝 · 잡기 오프셋 · 외부 소거 관측 · 가장자리 스크롤 무장은 이 상태가 갖는다.
 * 쓰는 쪽은 [TextInputHandler] 하나이고, 이벤트를 받는 쪽은 [SelectionDragSignal] 만 읽는다.
 *
 * @property downPx 이 gesture 의 첫 down 화면 px 위치 — 핸들을 직접 잡는 두 계기(핸들 위에서 오래 누름 · slop 을 넘은 이동)에서
 *   잡기 오프셋의 기준점이 늘 down 위치이게 한다(editor Spec §24.9).
 * @param viewportSizeProvider 현재 viewport 크기(px).
 * @param edgeBandPx 가장자리 밴드 폭(화면 px).
 */
internal class SelectionDragSession(
    val downPx: PointPx,
    private val viewportSizeProvider: () -> IntSize,
    private val edgeBandPx: Float
) : SelectionDragSignal {
    /** 잡은 선택 끝. 잡기가 성립하지 않았으면 `null`. */
    var edge: SelectionEdge? = null

    /** 잡은 순간의 `downPx − 기준점 화면 px`. 매 프레임 포인터에서 빼, 잡는 순간 선택이 튀지 않게 한다. */
    var grabOffsetPx: PointPx? = null

    /** 직전 프레임의 포인터 위치(화면 px). */
    var lastPointerPx: PointPx? = null

    /** 직전에 스스로 dispatch 한 뒤의 선택 — 외부 소거를 값 비교로 알아내는 기준. */
    var lastSelfSelection: Selection? = null

    /** 가장자리 자동 스크롤 무장. */
    var edgeArmed: Boolean = false

    /** 마지막 가장자리 스텝의 시각(ms). 밴드에 들어온 첫 프레임에 기동하고 밴드를 벗어나면 `null` 로 되돌린다. */
    var lastEdgeStepUptimeMs: Long? = null

    /** 외부 소거 · 잡기 미성립을 관측했다 — 펌프가 다음 반복에서 취소를 넣는다. */
    var aborted: Boolean = false

    /** 이 gesture 의 `GestureContext.tapCount` — 실기기 로그 앵커 `tapCount=` 값의 원천이고 판정에는 쓰지 않는다. */
    var tapCount: Int = 1

    override var dragActive: Boolean = false

    override fun takeAbort(): Boolean = aborted.also { aborted = false }

    override fun edgeTickPointer(): PointPx? {
        if (!edgeArmed) return null
        val pointer = lastPointerPx ?: return null
        return pointer.takeIf { edgeVector(Offset(it.x, it.y), viewportSizeProvider(), edgeBandPx) != null }
    }
}

/**
 * 이미지 배치 고스트 끌기의 점 — 고스트 페이지와 그 페이지 기준 page-local 중심점.
 *
 * [point] 는 페이지 밖일 수 있다(교차축 회색 · 페이지 사이 간격 · 문서 주축 범위 밖의 끌기 — 음수 포함). 페이지 안으로 붙이는
 * 것은 배치 산식(`ImagePlacement.place`)의 몫이다.
 *
 * @property pageId 고스트 페이지.
 * @property point [pageId] 기준 page-local EMU 중심점 (무절단).
 */
internal data class PlacementPoint(
    val pageId: PageId,
    val point: PointEMU
)

/**
 * 이미지 배치 고스트 끌기의 실행 상태 — gesture 하나.
 *
 * 순수 엔진은 배치 액션만 산출하고, 누르기가 페이지 안에서 시작했는지(활성)와 마지막 점은 이 상태가 갖는다. 전이는 순수
 * 메서드이며 콜백 호출은 [PlacementInputHandler] 가 반환값을 보고 한다.
 *
 * - [start] — 시작 점이 있으면(페이지 안 누르기) 활성 + 그 점을 돌려준다. 없으면 비활성 — 이 gesture 의
 *   이후 이동·종료는 아무것도 내지 않는다(밖에서 눌러 안으로 끌어 들어와도 고스트를 만들지 않는다).
 * - [move] — 활성이고 점이 있으면 마지막 점을 갱신하고 돌려준다. 점이 없으면(빈 문서 · owner 미발견)
 *   그 프레임을 건너뛴다(마지막 점 유지).
 * - [end] — 활성이면 비활성으로 바꾸고 마지막 점(확정 인자)을 돌려준다.
 * - [cancel] — 활성이었는지를 돌려주고 비활성으로 바꾼다(호출자가 true 일 때 고스트를 거둔다).
 */
internal class PlacementGestureSession {
    /** 누르기가 페이지 안에서 시작해 아직 끝나지 않았는지. */
    var active: Boolean = false
        private set

    /** 마지막 고스트 점 (비활성이면 의미 없음). */
    var last: PlacementPoint? = null
        private set

    fun start(point: PlacementPoint?): PlacementPoint? {
        active = point != null
        last = point
        return point
    }

    fun move(point: PlacementPoint?): PlacementPoint? {
        if (!active || point == null) return null
        last = point
        return point
    }

    fun end(): PlacementPoint? {
        if (!active) return null
        active = false
        return last
    }

    fun cancel(): Boolean {
        val wasActive = active
        active = false
        return wasActive
    }
}
