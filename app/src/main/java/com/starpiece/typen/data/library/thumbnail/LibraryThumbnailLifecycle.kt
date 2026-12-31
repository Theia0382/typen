package com.starpiece.typen.data.library.thumbnail

import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.core.document.body.BodyStore
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.repository.DocumentRepository
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.files.FileOperationException
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Library 항목 썸네일의 수명 — 항목별 생성 등록부 · 생성 1건 · 확보 · 렌더 규약 폐기 · 삭제 정리.
 *
 * [com.starpiece.typen.data.library.LocalLibraryRepository] 가 생성자 안에서 만들어 쓰는 내부 부품이다
 * (포트가 아니다). 썸네일 의미론과 항목 의미론을 클래스 경계로 가른다 — 썸네일 쪽은 이 클래스가, 항목
 * 목록 · 인덱스는 저장소가 소유한다. 이 클래스는 저장소 잠금을 모른다. 생성이 끝나 항목에 반영할 때는
 * [commitGenerated] 를 부르고, 저장소가 그 안에서 자기 잠금을 잡는다.
 *
 * # 디스크 배치
 *
 * - 최종 파일 `cacheDir/library/thumbnails/{itemId}.webp`
 * - 원자 교체 전 스테이징 `cacheDir/library/thumbnails/{itemId}.webp.tmp`
 * - 렌더 규약 버전 마커 `cacheDir/library/thumbnails/.render-contract`
 *
 * # 실패 기억
 *
 * 로드(메모리 부족 같은 `Error` 포함)나 렌더가 실패한 항목은 [failed] 에 기억해 두고, [ensure] 가 본문을 다시
 * 로드하지 않고 바로 `null` 을 돌려준다 — Library 그리드는 화면 밖 카드를 버렸다가 다시 합성하므로, 기억이
 * 없으면 손상된 문서를 스크롤할 때마다 전체 로드 · 렌더를 반복한다. 기억은 새 생성 요청([launch] — 편집 저장 ·
 * 생성 · Import · 확보), 생성 성공, 삭제([discard])에서 버린다. 디스크에 남기지 않는다 — 프로세스가 다시
 * 시작하면 한 번 다시 시도한다.
 *
 * # 잠금 규칙
 *
 * [launch] 가 등록하는 작업은 [commitGenerated] 안에서 저장소 잠금을 잡는다. 따라서 등록된 작업을
 * 기다리는 [ensure] · [awaitIdle] 는 저장소 잠금 **밖**에서만 불러야 한다 — 잠금 안에서 기다리면 자기
 * 자신을 기다리는 교착이 될 수 있다. [launch] 자체는 시작만 하고 기다리지 않으므로 잠금 안에서 불러도 된다.
 *
 * @property applicationScope 생성 작업을 띄우는 앱 수명 스코프 — 요청한 화면 · 연산이 끝나도 생성은 끝까지 간다
 * @property generator [Document] → WEBP 생성기 (렌더 + 부호화)
 * @property cacheDir 앱 캐시 디렉터리 — 썸네일 디스크 캐시의 루트
 * @property dispatcher 생성 작업과 [ensure] 의 파일 존재 확인 I/O 디스패처
 * @property documentRepository [ensure] 가 디스크 파일이 없을 때 본문을 로드하는 문서 저장소
 * @property fileManager 스테이징 파일로 최종 파일을 원자 교체하는 파일 연산
 * @property sourcePathOf 항목 id → 본문 파일 경로. 항목이 없으면 `null` — [ensure] 가 `null` 을 돌려준다
 * @property commitGenerated 원자 교체를 마친 뒤 부르는 항목 반영(인자는 항목 id). 항목이 없으면 `false` 를
 *   돌려주고, 이 클래스가 방금 만든 최종 파일을 지운다
 * @property logger 썸네일 생성 · 정리 실패를 남기는 로깅 포트(저장소가 받은 포트)
 */
internal class LibraryThumbnailLifecycle(
    private val applicationScope: CoroutineScope,
    private val generator: ThumbnailGenerator,
    private val cacheDir: File,
    private val dispatcher: CoroutineDispatcher,
    private val documentRepository: DocumentRepository,
    private val fileManager: FileManager,
    private val sourcePathOf: (itemId: String) -> String?,
    private val commitGenerated: suspend (itemId: String) -> Boolean,
    private val logger: Logger,
) {

    private companion object {
        /** 저장소와 같은 로그 태그 — Library 저장소 · 썸네일 로그를 한 필터로 본다. */
        private const val TAG = "LocalLibraryRepo"

        /** 썸네일 디스크 캐시 루트 (cacheDir) — `cacheDir/library/` 하위 */
        private const val THUMBNAIL_CACHE_ROOT: String = "library"

        /** 썸네일 디렉터리 이름 — `cacheDir/library/thumbnails` */
        private const val THUMBNAIL_RELATIVE_DIR: String = "thumbnails"

        /** 썸네일 파일 확장자 (WEBP_LOSSY) */
        private const val THUMBNAIL_EXTENSION: String = ".webp"

        /** 원자 교체 전 스테이징 tmp 파일 접미사 (`{id}.webp.tmp`) */
        private const val THUMBNAIL_TMP_SUFFIX: String = ".tmp"

        /**
         * 썸네일 **렌더 규약** 버전 — 같은 문서를 그려도 결과 픽셀이 달라지는 변경(예: DPI·fit
         * 산식 변경)이 있을 때마다 +1 한다. 마커 파일 부재는 이 축 도입 이전 세대(=1)로 간주해
         * 1회 purge 를 유발한다.
         *
         * 인덱스 필드 스키마 버전([com.starpiece.typen.data.library.index.LibraryIndexFile.CURRENT_SCHEMA_VERSION])과는
         * 무관한 별도 축이다 — 이름이 "schema" 를 쓰지 않는 이유이기도 하다.
         */
        private const val THUMBNAIL_RENDER_CONTRACT_VERSION = 6

        /**
         * 렌더 규약 버전 마커 파일명. [thumbnailDir] 하위에 위치한다
         * (`cacheDir/library/thumbnails/.render-contract`) — purge 대상과 동거시켜 시스템
         * 캐시 정리로 소실되어도 필요 이상의 위치 오염이 없다.
         */
        private const val THUMBNAIL_RENDER_CONTRACT_MARKER = ".render-contract"
    }

    /**
     * itemId → 진행 중(또는 예정) 썸네일 생성 [Job]. per-id 단일-flight 직렬화의 SSoT.
     *
     * [launch] 가 등록·chain 하고, 완료 시 스스로 제거한다. [awaitIdle] 이 전체 관측에 사용한다.
     */
    private val jobs = ConcurrentHashMap<String, Job>()

    /** 썸네일 로드 · 렌더가 실패한 항목 id — 클래스 KDoc "# 실패 기억". */
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * 썸네일 백그라운드 생성 작업을 [applicationScope] 에 launch 하고, [itemId] 기준
     * per-id 직렬화([jobs] 등록부)에 chain 한다.
     *
     * 즉시 반환하지 않고 [Job] 을 반환한다 — [awaitIdle] / [ensure] 가 이 Job 에 합류할 수 있다.
     * 반환된 Job 자체는 fire-and-forget 호출자(저장소의 생성 · 편집 저장 · Import) 입장에서는
     * launch-only 로 취급된다 (join 하지 않음).
     *
     * # per-id 순차 완주 (latest-wins 아님)
     *
     * 동일 [itemId] 에 대해 연달아 호출되면, 새 Job 은 이전 Job 의 완료([prev.join])를
     * 기다린 뒤에야 자신의 생성을 시작한다 — blocking 렌더·파일 I/O 는 협조적 취소가 걸리지
     * 않아 이전 Job 을 취소하면 반쯤 죽은 writer 를 남길 수 있으므로, 순차 완주가 더 단순하고
     * 안전하다 (마지막 실행이 최신 [document] 스냅샷을 그린다).
     *
     * # `CoroutineStart.LAZY` + 완료 핸들러 등록 순서 — `ConcurrentHashMap` 재진입 회피
     *
     * `jobs.compute` 의 mapping function **안**에서는 새 [Job] 을 생성해 교체하는
     * 것만 한다 (LAZY 라 아직 시작되지 않는다 — 자기 맵 수정 0). `invokeOnCompletion` 등록과
     * `job.start()` 는 반드시 `compute` **밖**에서 순서대로 수행한다. 이미 취소된 [applicationScope]
     * 위에서는 `launch` 가 (LAZY 여부와 무관하게) 즉시 취소 완료된 [Job] 을 반환할 수 있는데,
     * 그 상태에서 `invokeOnCompletion` 을 `compute` 안에서 등록하면 핸들러가 그 자리에서
     * 동기 실행되어 `compute` 진행 중 같은 key 를 `remove` 하게 되고, `ConcurrentHashMap` 은
     * 이를 recursive update 로 간주해 `IllegalStateException` 을 던진다. 등록을 `compute` 밖으로
     * 옮기면 핸들러가 동기 실행되더라도 더 이상 `compute` 호출 스택 안이 아니므로 안전하다.
     *
     * # 교착 방지 규칙
     *
     * [jobs] 에 등록된 [Job] 을 join 하는 코드([ensure] · [awaitIdle] 등)는 반드시 저장소 잠금
     * **밖**에서만 호출해야 한다. 본 함수 자체는 launch 만 하고 join 하지 않으므로 저장소 잠금
     * 안에서 호출되어도 안전하다.
     *
     * # Race 처리
     *
     * 생성 도중 항목이 삭제된 경우: [commitGenerated] 가 `false` 를 돌려주고, 생성된 최종 썸네일
     * 파일을 즉시 정리한다 (orphan 방지, [generate] 내부).
     *
     * @param itemId 대상 항목 ID
     * @param document 썸네일 소스 [Document]
     * # 본문 저장소 보유
     *
     * [bodies] 는 호출자가 이 생성에 넘긴 보유(handle)다 — 생성이 끝나면(성공 · 실패 · 취소) 이 함수가 닫는다. 닫기는 생성
     * 블록의 `finally` 가 아니라 [Job.invokeOnCompletion] 이다: 작업이 `LAZY` 이고, 이미 취소된 [applicationScope] 위에서는
     * 블록이 한 번도 돌지 않은 채 완료될 수 있다(위 절). 호출자는 자기 보유를 따로 닫는다.
     *
     * @param bodies [document] 의 원본 본문 저장소 보유 — 첫 페이지 원본을 읽는다. 이 함수가 넘겨받아 생성이 끝나면 닫는다
     * @return 생성 작업을 감싼 [Job] (등록·chain 완료, 이미 기동됨)
     */
    fun launch(itemId: String, document: Document, bodies: BodyStore): Job {
        // 새 문서로 다시 그리라는 요청 — 이전 실패 기억을 버린다.
        failed.remove(itemId)
        lateinit var job: Job
        // compute 안에서는 LAZY Job 생성·교체만 한다 (자기 맵 수정 0).
        jobs.compute(itemId) { _, prev ->
            applicationScope.launch(dispatcher, start = CoroutineStart.LAZY) {
                prev?.join()
                generate(itemId, document, bodies)
            }.also { job = it }
        }
        job.invokeOnCompletion {
            jobs.remove(itemId, job)
            bodies.close()
        } // 해제 등록 — compute 밖
        job.start() // 결선 완료 후 기동
        return job
    }

    /**
     * 표시 계층이 소비하는 단일-flight 썸네일 보장 — 표시 계층이 요청할 때의 생성도
     * 생성·저장·Import 뒤의 비동기 생성과 같은 [launch] per-id 등록부를 거치게 해, 썸네일
     * 파일의 writer 를 그 등록부 하나로 모으는 축이다.
     *
     * # 동작
     *
     * 1. [jobs] 에 [itemId] 진행 중 Job 이 있으면 합류한다 (완료까지 대기) — 이미
     *    진행 중인 생성이 있으면 그 결과를 그대로 쓴다.
     * 2. [thumbnailFileFor] 파일이 이미 존재하면 그 절대 경로를 즉시 반환한다 (fast path —
     *    렌더 0회). 최종 파일은 [generate] 의 원자 교체로만 생기고 구세대 파일은
     *    [purgeStaleIfNeeded] 가 이미 소거했으므로, 이 시점의 `exists()` 는 '완결된 현세대
     *    WEBP' 와 동치다.
     * 3. 부재 시 [failed] 에 기억된 실패가 있으면 로드하지 않고 `null` 을 반환한다(클래스 KDoc
     *    "# 실패 기억"). 아니면 [sourcePathOf] 로 항목을 찾고(없으면 `null`) [documentRepository] 로 문서를
     *    열고(실패하면 기억하고 `null`), 열기(suspend 지점) 사이에 다른 진입자가 끝냈을 수 있으므로 1·2 를 한 번 더
     *    반복한 뒤, 여전히 부재면 [launch] 를 거쳐 생성을 완주하고(등록부 경유이므로 이 경로도
     *    per-id 직렬화 안이다) 파일을 재확인한다. 생성에는 연 문서 저장소의 보유를 하나 더 넘기고(생성이 끝나면 놓는다),
     *    연 쪽의 보유는 기다림이 끝나거나(취소 포함) 생성 없이 돌아갈 때 닫는다.
     *
     * 동시 진입 2건이 모두 '부재' 로 판정하는 좁은 경합창은 등록부 chain 이 흡수한다 — 렌더가
     * 순차 2회가 될 수는 있으나 tmp 경로·최종 교체는 여전히 per-id 직렬화 안이다.
     *
     * 문서 로드 실패(메모리 부족 같은 `Error` 포함) 또는 렌더 실패 시 `null` 을 반환한다.
     * 취소([CancellationException])는 삼키지 않고 그대로 전파한다.
     *
     * # 교착 방지 규칙
     *
     * 저장소 잠금을 잡지 않은 최상위에서만 부른다 — [launch] 가 반환하는 Job 은 [commitGenerated]
     * 안에서 저장소 잠금을 잡으므로, 잠금 안에서 join 하면 자기 자신을 기다리는 교착이 될 수 있다.
     */
    suspend fun ensure(itemId: String): String? {
        // 1. 진행 중 Job 이 있으면 합류 — 완료 후에는 fast path 가 파일을 찾을 수 있다.
        jobs[itemId]?.join()

        val finalFile = thumbnailFileFor(itemId)

        // 2. fast path — 유효 파일이 이미 있으면 렌더 0회.
        if (withContext(dispatcher) { finalFile.exists() }) {
            return finalFile.absolutePath
        }

        // 3. 부재 — 앞서 실패한 항목이면 다시 로드하지 않는다. 아니면 문서 로드 후 등록부 경유 생성
        // (per-id 직렬화 안).
        if (itemId in failed) return null
        val sourcePath = sourcePathOf(itemId) ?: return null
        val opened = try {
            // 단발 연산 — 썸네일은 첫 페이지 원본만 읽고 남기지 않는다.
            documentRepository.openForOperation(sourcePath)
        } catch (e: CancellationException) {
            // 취소는 협조적으로 전파한다 — 카드가 화면 밖으로 나가 produceState 코루틴이 취소된
            // 경우 이를 삼키면 호출자가 '생성 실패' 로 오인하고 취소 전파가 끊긴다.
            throw e
        } catch (e: Throwable) {
            // 메모리 부족(OutOfMemoryError) 같은 Error 도 로드 실패다 — 여기서 잡지 않으면 실패를 기억하지 못하고
            // Library 카드의 코루틴까지 올라가 앱이 종료된다.
            logger.warning(TAG, "ensureThumbnail: failed to load document for id=$itemId", e)
            failed.add(itemId)
            return null
        }

        opened.use {
            // 4. 문서 열기는 suspend 지점이다 — 그 사이 다른 진입자가 생성을 등록·완주했을 수 있으므로
            // launch 직전에 한 번 더 합류하고 파일을 재확인한다 (동시 진입 시 중복 렌더 축소).
            jobs[itemId]?.join()
            if (withContext(dispatcher) { finalFile.exists() }) {
                return finalFile.absolutePath
            }

            // 생성은 보유를 따로 쥔다 — 이 기다림이 취소되어 연 쪽 보유를 닫아도 생성은 원본을 읽는다.
            launch(itemId, it.document, it.bodies.share()).join()
        }

        return if (withContext(dispatcher) { finalFile.exists() }) finalFile.absolutePath else null
    }

    /**
     * 등록된 전체 썸네일 생성 [Job] 의 완료를 기다린다 (테스트·검증용 관측).
     *
     * 저장소 잠금 **밖**에서만 호출해야 한다 — [launch] 가 chain 하는 Job 은 [commitGenerated]
     * 안에서 저장소 잠금을 잡으므로, 잠금 안에서 부르면 자기 자신을 기다리는 교착이 될 수 있다.
     *
     * 스냅샷 시점의 등록 Job 목록만 join 한다 — join 도중 새로 등록되는 Job 은 대상이 아니다
     * (호출자가 필요 시 재호출).
     */
    suspend fun awaitIdle() {
        // `toList()` 는 크기를 먼저 읽고 원소를 꺼내므로, 그 사이 마지막 Job 이 등록부에서 빠지면 예외가 난다
        ArrayList(jobs.values).forEach { it.join() }
    }

    /**
     * 썸네일 렌더 규약이 바뀐 뒤 남아있는 구세대 비트맵을 1회 소거한다.
     *
     * # 판정
     *
     * [thumbnailDir] 하위 마커 파일([THUMBNAIL_RENDER_CONTRACT_MARKER])의 내용이 현재
     * [THUMBNAIL_RENDER_CONTRACT_VERSION] 과 일치하면 아무 것도 하지 않는다. 마커가 없거나
     * (구세대 또는 최초 실행) 값이 다르면(향후 규약 변경) 디렉터리 전체를 지운 뒤 새 마커를 기록한다.
     *
     * # 멱등성 · 실패 흡수
     *
     * 마커 기록까지 실패 없이 끝나야 다음 호출이 no-op 이 된다 — 기록이 실패하면(디스크
     * 오류 등) 다음 기동에서 동일 판정으로 재시도되며, `deleteRecursively` + `mkdirs` 는
     * 몇 번을 반복해도 최종 상태가 같은 순수 정리 동작이라 재시도 자체가 안전하다. 이 재시도
     * 계약이 성립하려면 실패가 호출자로 전파되면 안 된다 — 전파되면 저장소의 로드 경로
     * 전체가 중단되어 라이브러리 로드 자체가 불능이 되므로, 본 함수는 모든 예외를 로그 후
     * 흡수한다 (인덱스 로드의 방어 규약과 동형).
     *
     * # 스레드
     *
     * 디렉터리 재귀 삭제 · 마커 I/O 는 [Dispatchers.IO] 에서 수행한다 — 본 함수는 저장소 잠금
     * 안에서 불리고 그 잠금 구간은 저장소의 잠금 디스패처 위에서 도는데, 그 디스패처가 주입값(테스트
     * 디스패처 등)이어도 블로킹 디렉터리 I/O 는 IO 에서 하기 위해서다.
     *
     * # 호출 지점
     *
     * 저장소 로드 경로의 **첫 문장**에서만 부른다 — 그래야 purge 가 목록의 첫 방출과 모든 [launch]
     * 보다 먼저 끝난다(근거는 저장소 `performLoadAndReconcile` KDoc).
     */
    suspend fun purgeStaleIfNeeded() = withContext(Dispatchers.IO) {
        try {
            val dir = thumbnailDir()
            val marker = File(dir, THUMBNAIL_RENDER_CONTRACT_MARKER)
            if (marker.isFile &&
                marker.readText().trim() == THUMBNAIL_RENDER_CONTRACT_VERSION.toString()
            ) {
                return@withContext
            }
            dir.deleteRecursively()
            dir.mkdirs()
            marker.writeText(THUMBNAIL_RENDER_CONTRACT_VERSION.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 흡수 — 마커 미기록 상태로 남아 다음 기동에서 동일 판정으로 재시도된다.
            logger.warning(TAG, "Failed to purge stale thumbnails; will retry on next load", e)
        }
    }

    /**
     * 항목 삭제 훅 — [itemId] 의 디스크 썸네일 · 실패 기억을 지운다 (멱등). 파일 정리 실패는
     * 로그만 남긴다(삭제의 핵심 흐름과 무관).
     */
    fun discard(itemId: String) {
        try {
            val thumbnailFile = thumbnailFileFor(itemId)
            if (thumbnailFile.exists() && !thumbnailFile.delete()) {
                logger.warning(TAG, "Failed to delete thumbnail file: ${thumbnailFile.absolutePath}")
            }
        } catch (e: Exception) {
            // 썸네일 정리 실패는 핵심 흐름과 무관 — 로그만
            logger.warning(TAG, "Thumbnail cleanup failed for id=$itemId", e)
        }
        failed.remove(itemId)
    }

    /**
     * 썸네일 1건을 실제로 생성한다 — [launch] 가 chain 하는 본문.
     *
     * # 원자 교체 (webp tmp→rename)
     *
     * per-id 직렬화 덕에 id 당 tmp 파일 1개로 충분하다. [ThumbnailGenerator] (Presentation)
     * 에는 tmp 파일을 넘겨 렌더+인코딩만 위임하고 ([ThumbnailGenerator] 계약 무변경), 성공 시
     * 본 함수(Data)가 [FileManager.moveReplacing] 으로 최종 경로를 원자 교체한다 — 렌더러가 파일
     * 수명·교체 정책을 갖지 않는 것이 SRP 정합이고, 교체 절차 자체는 원자 쓰기([FileManager.writeAtomic])와
     * 같은 정의를 공유한다(DRY). tmp 와 최종 파일이 동일 디렉터리라
     * 항상 동일 파일시스템 내 rename 이다. 교체가 실패하면 예외를 흡수하고 썸네일을 갱신하지
     * 않는다 — 본 코루틴은 [applicationScope] 에서 실행되므로 예외가 탈출하면 앱 크래시가 된다.
     *
     * # 재생성 staleness 무효화
     *
     * [commitGenerated] 로 저장소가 항목의 썸네일 완료 시각을 갱신한다 — 카드 표시 계층은 (경로가 같아도) 이 필드
     * 변화로 재조회하고, 메모리 캐시는 이 완료 시각을 키에 넣어 옛 세대를 돌려주지 않는다.
     *
     * # 실패 기억
     *
     * 렌더 실패(생성기 `false`) · 원자 교체 실패는 [failed] 에 기억하고, 교체에 성공하면 기억을 버린다.
     */
    private suspend fun generate(itemId: String, document: Document, bodies: BodyLookup) {
        val finalFile = thumbnailFileFor(itemId)
        val tmpFile = thumbnailTmpFileFor(itemId)

        val ok = generator.generate(document, bodies, tmpFile)
        if (!ok) {
            // 실패 시 항목의 썸네일 완료 시각은 그대로 (lazy fallback)
            failed.add(itemId)
            if (tmpFile.exists() && !tmpFile.delete()) {
                logger.warning(TAG, "Failed to delete leftover thumbnail tmp file: ${tmpFile.absolutePath}")
            }
            logger.warning(TAG, "Thumbnail generation returned false for itemId=$itemId")
            return
        }

        try {
            fileManager.moveReplacing(tmpFile, finalFile)
        } catch (e: FileOperationException) {
            // 교체 실패는 흡수한다 — 본 코루틴은 applicationScope(CoroutineExceptionHandler 미보유)
            // 에서 실행되므로 예외가 탈출하면 앱 크래시가 된다. 썸네일 미갱신 = 기존 lazy fallback 계약.
            logger.error(TAG, "Failed to replace thumbnail file for itemId=$itemId", e)
            failed.add(itemId)
            if (tmpFile.exists() && !tmpFile.delete()) {
                logger.warning(TAG, "Failed to delete leftover thumbnail tmp file: ${tmpFile.absolutePath}")
            }
            return
        }

        failed.remove(itemId)

        // 재생성 staleness 무효화 — 저장소가 자기 잠금 안에서 항목의 완료 시각을 갱신한다.
        if (!commitGenerated(itemId)) {
            // 생성 도중 삭제됨 → orphan 파일 정리
            logger.info(TAG, "Item $itemId removed during thumbnail generation; cleaning up orphan file")
            if (finalFile.exists() && !finalFile.delete()) {
                logger.warning(TAG, "Failed to delete orphan thumbnail file: ${finalFile.absolutePath}")
            }
        }
    }

    /**
     * 썸네일 디스크 캐시 디렉터리 ([File]) — `cacheDir/library/thumbnails`.
     *
     * [thumbnailFileFor] / [thumbnailTmpFileFor] / [purgeStaleIfNeeded] 가 공유하는 단일 경로 SSoT.
     */
    private fun thumbnailDir(): File = File(cacheDir, "$THUMBNAIL_CACHE_ROOT/$THUMBNAIL_RELATIVE_DIR")

    /**
     * 주어진 [itemId] 에 해당하는 디스크 썸네일 파일 ([File]) 을 반환한다
     *
     * 경로: `cacheDir/library/thumbnails/{itemId}.webp`
     */
    private fun thumbnailFileFor(itemId: String): File =
        File(thumbnailDir(), "$itemId$THUMBNAIL_EXTENSION")

    /**
     * [itemId] 의 원자 교체 전 스테이징 tmp 파일 ([File]).
     *
     * 경로: `cacheDir/library/thumbnails/{itemId}.webp.tmp` — [thumbnailFileFor] 와 동일
     * 디렉터리이므로 [generate] 의 원자 교체가 항상 동일 파일시스템 내 rename 이 된다.
     * per-id 직렬화([launch] chain) 덕에 동일 id 의 두 생성이 동시에 같은 tmp 경로를 건드리지 않는다.
     */
    private fun thumbnailTmpFileFor(itemId: String): File =
        File(thumbnailDir(), "$itemId$THUMBNAIL_EXTENSION$THUMBNAIL_TMP_SUFFIX")
}
