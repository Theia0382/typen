package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PageId
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.domain.handwriting.model.EraserSize
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.gesture.FingerPenTouch

/**
 * 획 지우개. 지우개 도구와 스타일러스의 지우개 입력(지우개 끝 · 측면 버튼)이 서로 다른 설정을 쓰므로, 설정은 그리기를 시작할 때 받는다.
 */
internal class EraserInputHandler(
    private val mapping: ScreenPageMapping,
    private val handwriting: HandwritingViewModel
) {
    /** [config] 로 지우는 그리기 하나. */
    fun configured(config: PenConfig): DrawingHandler = EraserDrawing(mapping, handwriting, config)

    /** 지우개 커서를 숨긴다. 떠 있지 않으면 아무 일도 하지 않는다. */
    fun hideCursor() = handwriting.clearEraserCursor()
}

/**
 * 지우개로 문지르기.
 *
 * - **대상 페이지** — 첫 점의 페이지로 고정한다. 다른 페이지로 넘어간 프레임은 지우지 않고 커서를 숨긴다. 그 점은 다른 페이지 기준이라
 *   대상 페이지에 얹으면 엉뚱한 획을 지우고 커서가 튄다. 문서 밖 프레임은 지우지도 숨기지도 않는다.
 * - **반경** — [EraserSize.radiusEmu] 하나로 낸다. 프레임마다 한 번 계산한 값을 지우기와 커서에 함께 넘겨, 보이는 원과 지워지는 범위가
 *   같다. 필압 반영을 끄면 필압을 넘기지 않아 내내 같은 값이다.
 * - **미루기** — 손가락 판정을 기다리는 동안에는 지우지 않고 (중심 · 반경)을 순서대로 쌓는다. 잉크 · 점이면 쌓인 순서대로 지우고, tap ·
 *   long-press · 두 번째 손가락 · 취소면 버린다. 커서는 기다리는 동안에도 따라온다.
 * - **끝** — 어떻게 끝나든 커서를 내리고 이 문지르기에서 지운 획을 Undo 한 단위로 확정한다(ADR-0297). 이미 지운 획은 취소에서도
 *   되살리지 않는다. 입력 코루틴이 취소돼도 커서 원이 남지 않는다.
 *
 * 획을 그리지 않으므로 진행 중 획은 늘 비어 있다. 취소 · 손 뗌의 [HandwritingViewModel.cancelLiveStroke] 는 그 상태를 지키는 정리다.
 */
private class EraserDrawing(
    private val mapping: ScreenPageMapping,
    private val handwriting: HandwritingViewModel,
    private val config: PenConfig
) : DrawingHandler {
    override val log = DrawingLogText(
        path = "runEraserPath",
        gate = "runStrokePath penType=${config.penType}",
        yielded = "mid-stroke",
        cancelled = "cancelLiveStroke"
    )

    /**
     * 문지르는 중 — [start] 마다 새로 만든다.
     *
     * @property deferred 미룬 지우기(중심 · 반경 EMU). 미루지 않으면 null.
     */
    private class Rub(val target: PageId, var deferred: MutableList<DeferredErase>?)

    /** 미룬 지우기 하나 — 중심(owner page-local EMU)과 반경. 쌍(`Pair`)으로 담으면 [Emu] 가 객체로 감싸진다. */
    private class DeferredErase(val center: PointEMU, val radiusEmu: Emu)

    private lateinit var rub: Rub

    override fun start(hit: PageLocalHit, sample: DrawingSample, undecided: Boolean) {
        rub = Rub(target = hit.pageId, deferred = if (undecided) mutableListOf() else null)
        val radiusEmu = radiusFor(sample.pressure)
        eraseOrDefer(hit.point, radiusEmu)
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                INPUT_LOG_TAG,
                "runEraserPath first frame: targetPageId=${hit.pageId.raw}, " +
                    "pageLocalEMU=(${hit.point.x}, ${hit.point.y}), " +
                    "radiusEmu=${radiusEmu.value}, pressure=${sample.pressure}, " +
                    "pressureEnabled=${config.eraserPressureEnabled}, deferred=$undecided"
            )
        }
    }

    override fun move(sample: DrawingSample) {
        val hit = mapping.pageLocalAt(sample.pos) ?: return
        if (hit.pageId == rub.target) {
            eraseOrDefer(hit.point, radiusFor(sample.pressure))
        } else {
            handwriting.clearEraserCursor()
        }
    }

    override fun inkDecided(sample: DrawingSample) = eraseDeferred("ink", sample)

    override fun release(sample: DrawingSample, verdict: FingerPenTouch.Verdict?) {
        eraseDeferred("up", sample)
        handwriting.cancelLiveStroke()
        handwriting.clearEraserCursor()
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(INPUT_LOG_TAG, "runEraserPath up — cancelLiveStroke: targetPageId=${rub.target.raw}")
        }
    }

    override fun longPress(): LongPressEnd {
        discardDeferred("long-press")
        handwriting.withdrawEraserCursor()
        return LongPressEnd.HandToEngine
    }

    override fun withdraw() {
        discardDeferred("TAP")
        handwriting.withdrawEraserCursor()
    }

    override fun yielding() = discardDeferred("yield")

    override fun cancel() {
        discardDeferred("cancel")
        handwriting.cancelLiveStroke()
    }

    override fun ended() {
        handwriting.clearEraserCursor()
        handwriting.endErasing()
    }

    private fun radiusFor(pressure: Float): Emu =
        EraserSize.radiusEmu(config.baseWidth, pressure.takeIf { config.eraserPressureEnabled })

    /** 지우거나 미루고, 같은 중심 · 반경으로 커서를 옮긴다. */
    private fun eraseOrDefer(center: PointEMU, radiusEmu: Emu) {
        val deferred = rub.deferred
        if (deferred != null) deferred += DeferredErase(center, radiusEmu) else erase(center, radiusEmu)
        handwriting.updateEraserCursor(ownerPageId = rub.target, center = center, radiusEmu = radiusEmu)
    }

    private fun erase(center: PointEMU, radiusEmu: Emu) = handwriting.eraseStrokeElementsAt(
        pageId = rub.target,
        eraserCenterX = center.x,
        eraserCenterY = center.y,
        eraserRadius = radiusEmu
    )

    /** 미룬 지우기를 순서대로 하고, 이후는 바로 지운다. 미루는 중이 아니면 아무 일도 하지 않는다. */
    private fun eraseDeferred(reason: String, sample: DrawingSample) {
        val deferred = rub.deferred ?: return
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                INPUT_LOG_TAG,
                "runEraserPath deferred flush n=${deferred.size} ($reason) elapsed=${sample.elapsedMillis} moved=${sample.movedPx}"
            )
        }
        rub.deferred = null
        deferred.forEach { erase(it.center, it.radiusEmu) }
    }

    private fun discardDeferred(reason: String) {
        val deferred = rub.deferred ?: return
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(INPUT_LOG_TAG, "runEraserPath deferred discarded n=${deferred.size} ($reason)")
        }
        rub.deferred = null
    }
}
