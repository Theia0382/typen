package com.starpiece.typen.core.formula

import com.starpiece.typen.core.document.formula.FormulaDiagnostic
import com.starpiece.typen.core.document.formula.FormulaFailureKind
import com.starpiece.typen.core.document.formula.FormulaLayoutKey
import com.starpiece.typen.core.document.formula.FormulaRequest
import com.starpiece.typen.core.document.formula.FormulaTypesetResult
import com.starpiece.typen.core.document.formula.FormulaTypesetter
import com.starpiece.typen.core.formula.engine.FormulaEngineBinding
import com.starpiece.typen.core.formula.engine.FormulaRecordDecoder
import com.starpiece.typen.platform.logging.api.Logger
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.formula.engine.TypstNativeBinding

/**
 * typst 엔진(네이티브 라이브러리)으로 수식을 조판하는 [FormulaTypesetter] 구현.
 *
 * # 작업자
 *
 * 엔진 World 는 작업자 스레드 하나가 소유하고, 그 스레드에서만 만들고 쓰고 해제한다. 요청은 그 작업자에 직렬로 들어가고
 * 호출자는 [timeoutMillis] 까지 기다린다. 엔진 안 계산은 밖에서 멈출 수 없으므로 시간 제한은 기다림을 끊는 것이고, 시간을
 * 넘긴 작업자는 버려 교체한다(ADR-0285):
 *
 * - 상태는 현재 작업자 0 · 1 개와 버린 작업자 0 · 1 개다 — 동시에 엔진을 계산 중인 작업자는 최대 2 개다. 엔진이 조판 안에서
 *   쓰는 공용 병렬 풀은 작업자와 별개다(수와 수명은 엔진이 정한다).
 * - 시간 초과가 나면 버린 작업자가 없거나 이미 끝났을 때 현재 작업자를 버린 작업자로 옮기고(돌던 계산이 끝나면 World 를
 *   해제하고 스레드가 끝난다), 다음 요청이 새 작업자 · 새 World 를 만든다.
 * - 버린 작업자가 아직 돌고 있으면 새 작업자를 만들지 않고 현재 작업자를 "막힘" 으로 둔다. 막힌 동안의 요청은 기다리지 않고
 *   곧바로 시간 초과다. 버린 작업자가 끝나면 막힌 작업자가 아직 돌고 있으면 그것을 버린 작업자로 옮기고, 이미 끝났으면
 *   막힘만 풀어 그대로 쓴다. 곧 버린 계산이 끝날 때까지는 정상 수식도 시간 초과로 실패한다.
 * - 기다리는 중 호출 스레드가 인터럽트되면 작업자는 시간 초과와 같이 처분하고 [InterruptedException] 을 다시 던진다.
 * - 엔진 패닉(패닉 레코드 · 형식에 맞지 않는 레코드 · World 생성 실패 · 엔진 호출 예외)이면 작업자가 자기 스레드에서 World 만
 *   해제하고 현재 작업자로 남는다 — 다음 요청(이미 줄 선 요청 포함)은 새 World 로 받는다. 패닉 처분은 호출자가 결과를 읽는지와
 *   무관하다. 작업자 스레드를 바꾸는 것은 시간 초과와 인터럽트뿐이다.
 *
 * 상태 전이는 잠금 하나로 직렬화한다 — 여러 스레드가 부를 수 있다.
 *
 * # 적재
 *
 * 첫 요청에서 엔진을 적재한다. 적재하지 못하면(라이브러리가 없는 ABI 의 기기) 그 뒤 모든 요청이
 * [FormulaFailureKind.ENGINE_UNAVAILABLE] 이다.
 *
 * # 결과 키
 *
 * 성공 결과의 [FormulaLayoutKey] 는 이 어댑터가 채운다 — 소스 · 폰트 digest, 표시 형식, 글자 크기, 엔진 판.
 *
 * @param fonts 엔진에 등록하는 수식 · 본문 폰트.
 * @param logger World 생성 · 패닉 · 작업자 교체를 남기는 로깅 포트.
 * @param timeoutMillis 호출당 조판 시간 제한 — 앱 구성은 [DEFAULT_TIMEOUT_MILLIS].
 * @param engine 엔진을 부르는 seam — 앱 구성은 [TypstNativeBinding].
 * @param decoder 엔진 레코드 v1 을 조판 결과로 푸는 해독기.
 */
class TypstFormulaTypesetter internal constructor(
    private val fonts: FormulaFontSource,
    private val logger: Logger,
    private val timeoutMillis: Long,
    private val engine: FormulaEngineBinding,
    private val decoder: FormulaRecordDecoder,
) : FormulaTypesetter {

    private val lock = Any()
    private val workerIds = AtomicInteger()

    // 아래 상태는 lock 안에서만 읽고 쓴다
    private var loadAttempted = false
    private var loadFailure: Throwable? = null
    private var engineVersion: String = ""
    private var current: Worker? = null
    private var abandoned: Worker? = null

    /** 현재 작업자가 막힘이면 그 작업자를 묶은(시간을 넘긴) 요청. */
    private var blockedOn: Future<FormulaTypesetResult>? = null

    override fun typeset(request: FormulaRequest): FormulaTypesetResult {
        val sourceDigest = FormulaPiece.sourceDigest(request.source)
        val worker: Worker
        val pending: Future<FormulaTypesetResult>
        synchronized(lock) {
            loadOnce()?.let { failure -> return unavailable(failure) }
            settle()
            if (blockedOn != null) return timedOut()
            worker = current ?: Worker().also { current = it }
            val key = FormulaLayoutKey(
                sourceDigest = sourceDigest,
                display = request.display,
                fontSizeHalfPoints = request.fontSizeHalfPoints,
                fontDigest = fonts.fontDigest,
                engineVersion = engineVersion,
            )
            pending = worker.submit(request, key)
        }

        return try {
            pending.get(timeoutMillis, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            synchronized(lock) { onStuck(worker, pending) }
            logger.warning(TAG, "formula typesetting exceeded ${timeoutMillis}ms on ${worker.name}")
            timedOut()
        } catch (e: InterruptedException) {
            synchronized(lock) { onStuck(worker, pending) }
            throw e
        } catch (e: ExecutionException) {
            // 작업자 밖으로 나온 것 — World 만 해제하고 다시 던진 Error, 또는 엔진 호출 예외 뒤 World 해제가 던진 예외.
            // 어느 쪽이든 핸들은 이미 비었고 작업자는 현재 작업자로 남는다
            logger.error(TAG, "formula engine call failed on ${worker.name}", e.cause)
            engineCallFailed(e.cause)
        }
    }

    /** 첫 호출에서 엔진을 적재한다. 적재 실패면 그 원인을 돌려준다. */
    private fun loadOnce(): Throwable? {
        if (!loadAttempted) {
            loadAttempted = true
            val started = System.nanoTime()
            engine.load()
                .onSuccess {
                    engineVersion = engine.engineVersion()
                    logger.info(TAG, "loaded $engineVersion in ${(System.nanoTime() - started) / 1_000_000}ms")
                }
                .onFailure { loadFailure = it }
            loadFailure?.let { logger.error(TAG, "native formula engine unavailable", it) }
        }
        return loadFailure
    }

    /** 버린 작업자가 끝났으면 그 자리를 비우고, 막힌 현재 작업자를 처분한다. */
    private fun settle() {
        val previous = abandoned ?: return
        if (!previous.isFinished) return
        abandoned = null
        val blocked = blockedOn ?: return
        blockedOn = null
        if (!blocked.isDone) {
            val stuck = current ?: return
            stuck.retire()
            abandoned = stuck
            current = null
        }
    }

    /** [worker] 가 [pending] 에 묶였다 — 시간 초과 · 인터럽트. */
    private fun onStuck(worker: Worker, pending: Future<FormulaTypesetResult>) {
        if (worker !== current || blockedOn != null) return
        val previous = abandoned
        if (previous == null || previous.isFinished) {
            worker.retire()
            abandoned = worker
            current = null
        } else {
            blockedOn = pending
        }
    }

    private fun timedOut() = FormulaTypesetResult.Failure(
        FormulaFailureKind.TIMEOUT,
        listOf(FormulaDiagnostic("formula typesetting exceeded ${timeoutMillis}ms", null)),
    )

    private fun engineCallFailed(cause: Throwable?) = FormulaTypesetResult.Failure(
        FormulaFailureKind.ENGINE_PANIC,
        listOf(FormulaDiagnostic("formula engine call failed: ${cause?.message}", null)),
    )

    private fun unavailable(cause: Throwable) = FormulaTypesetResult.Failure(
        FormulaFailureKind.ENGINE_UNAVAILABLE,
        listOf(FormulaDiagnostic("native formula engine unavailable: ${cause.message}", null)),
    )

    /** 엔진 World 를 소유하는 단일 스레드 작업자. [handle] 은 그 스레드에서만 만지고 해제한다. */
    private inner class Worker {
        val name = "typst-formula-${workerIds.incrementAndGet()}"
        private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, name).apply { isDaemon = true }
        }
        private var handle = 0L
        private var finished: Future<*>? = null

        /** 끝난 작업자 — 버린 뒤 돌던 계산과 World 해제까지 마쳤다. */
        val isFinished: Boolean get() = finished?.isDone == true

        /**
         * [request] 를 이 작업자의 World 로 조판하고 레코드를 [key] 로 해독한다. 엔진 패닉(패닉 레코드 · 형식에 맞지 않는 레코드 ·
         * World 생성 실패 · 엔진 호출 예외)이면 이 스레드에서 World 를 해제한다 — 다음 요청은 새 World 를 만든다. [Error] 는 World 만
         * 해제하고 다시 던진다.
         */
        fun submit(request: FormulaRequest, key: FormulaLayoutKey): Future<FormulaTypesetResult> = executor.submit(Callable {
            try {
                if (handle == 0L) {
                    val started = System.nanoTime()
                    handle = engine.create(fonts.mathFontBytes, fonts.textFontBytes)
                    check(handle != 0L) { "formula engine could not read the fonts" }
                    logger.info(TAG, "$name created the formula engine world in ${(System.nanoTime() - started) / 1_000_000}ms")
                }
                val record = engine.typeset(
                    handle,
                    request.source,
                    request.display,
                    TextFormat.fontSizeFromHalfPoints(request.fontSizeHalfPoints).toDouble(),
                )
                val result = decoder.decode(record, key)
                if (result is FormulaTypesetResult.Failure && result.kind == FormulaFailureKind.ENGINE_PANIC) {
                    logger.error(TAG, "formula engine panicked on $name: ${result.diagnostics.firstOrNull()?.message}")
                    discardWorld()
                }
                result
            } catch (e: Exception) {
                logger.error(TAG, "formula engine call failed on $name", e)
                discardWorld()
                engineCallFailed(e)
            } catch (e: Error) {
                // 원래 Error 를 해제 실패가 가리지 않게
                runCatching { discardWorld() }
                throw e
            }
        })

        /** 돌던 계산이 끝나면 World 를 해제하고 스레드를 끝낸다. */
        fun retire() {
            finished = executor.submit { discardWorld() }
            executor.shutdown()
        }

        /** World 를 해제한다 — 이 작업자 스레드에서만. 핸들을 먼저 비워 해제가 던져도 그 World 를 다시 쓰지 않는다. */
        private fun discardWorld() {
            val released = handle
            if (released == 0L) return
            handle = 0L
            engine.destroy(released)
        }
    }

    companion object {
        private const val TAG = "TypstFormula"

        /** 호출당 조판 시간 제한 — 실기기 수식 1 개 조판 p95 0.34 ~ 0.38ms 대비 충분히 커서 정상 수식은 걸리지 않는다. */
        const val DEFAULT_TIMEOUT_MILLIS = 1_000L
    }
}
