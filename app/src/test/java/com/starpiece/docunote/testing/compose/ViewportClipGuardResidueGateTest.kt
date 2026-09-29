package com.starpiece.docunote.testing.compose

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * [ViewportClipGuardAssertions] 파일의 측정·등식·상수 심볼과
 * [com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline] 의 사본이
 * 저장소 전역에 다시 자라나지 않았음을 상시 검사한다.
 *
 * # 왜 저장소 전역인가
 *
 * 사본이 다시 생기는 형태는 소비 가드 패키지 안에서만 일어나지 않는다 — 새 Gradle 모듈이나
 * 새 가드 파일처럼 오늘의 스캔 범위 밖에서 생겨날 수도 있다. `git ls-files` 로 저장소 전체를
 * 우주로 삼으면 그 미래 경로까지 구조적으로 덮는다. 실행 디렉터리를 옮기지 않는다 — Gradle
 * 단위 테스트 작업 디렉터리(모듈 루트)에서 `git ls-files` 를 그대로 실행해도 저장소 전역
 * 결과가 그대로 나온다(경로는 `--full-name` 으로 저장소 루트 상대로 안정화된다). 파일을 여는
 * 절대 경로 기저만 `git rev-parse --show-toplevel` 로 별도로 구한다 — worktree 에서도 그
 * worktree 자신의 루트를 정확히 반환한다.
 *
 * # 5축 판별식 — 정확 등호가 아니라 소유자 pin
 *
 * 우주가 저장소 전역 `.kt` 전부라 우주 크기 자체를 정확 등호로 고정하면 이 게이트와 무관한
 * 파일 증감마다 깨진다. 대신 우주 크기는 하한([MIN_SCANNED_KT_FILES])으로만 붕괴를
 * 검출하고, 실제 판별은 **각 축이 잡아야 할 패턴이 정해진 소유자 파일에서만 정확히 몇 번
 * 나타나는지**를 pin 한다 — 소유자 밖에서 하나라도 나오면 사본이다.
 *
 * 다섯 축은 서로 다른 재사본 형태를 잡는다(하나가 놓치면 다른 하나가 잡도록 겹치지 않게
 * 분업한다):
 * - **축 1 — 측정 경로 구조**: [AXIS_1_MEASUREMENT_PATH_REGEX]. 이름을 바꿔 다시 짠 fork 도
 *   같은 측정 경로 문자열(`findRootCoordinates().localBoundingBoxOf(…clipBounds…)`)을 쓰면
 *   이름과 무관하게 걸린다.
 * - **축 2 — `RenderingPipeline` 대역 선언**: [AXIS_2_RENDERING_PIPELINE_DECLARATION_REGEX],
 *   test 소스셋([TEST_SOURCE_SET_PREFIXES]) 경로에만 적용한다(main 은 실 구현을 정당 보유해
 *   대상 밖). 심볼명 뒤가 아니라 상위 타입 선언 꼬리(`: RenderingPipeline {`)에 앵커를 둬,
 *   생성자 파라미터 목록이나 개행으로 나뉜 선언도 놓치지 않는다. 소유자는 세 파일이다 —
 *   `app/src/test` 의 `NoOpRenderingPipeline.kt` · `RenderingFixtures.kt` 에 더해,
 *   `app/src/androidTest` 의 `EditorCanvasReleaseGateInstrumentedTest.kt` 가 선언하는
 *   `RecordingRenderingPipeline` 도 정당한 소유자다: androidTest 소스셋은 `app/src/test` 를
 *   컴파일 의존으로 참조할 수 없어 그 소스셋의 no-op 대역을 재사용하지 못하고,
 *   `RecordingRenderingPipeline` 은 그 no-op 의 사본도 아니다 — 아무것도 안 그리는 no-op 과
 *   달리 `renderViewport` 호출마다 전달된 `skipElementIds` 와 호출 횟수를 기록하는 별개
 *   오라클이라서다.
 * - **축 3 — 이름 축(무음 shadow 차단)**: [AXIS_3_NAME_REGEX]. Kotlin 은 같은 파일 스코프
 *   안에 동명 선언이 있으면 로컬 선언이 공용 import 를 컴파일 경고 없이 가린다 — 이 무음
 *   shadow 가 가장 유력한 재사본 형태다. `private` 수식어 유무와 무관하게 성립하므로 이
 *   정규식도 수식어를 요구하지 않는다.
 * - **축 4 — 실패 메시지 리터럴(인라인 재복제 차단)**: [AXIS_4_LITERAL_PRECONDITION_COLLAPSE]·
 *   [AXIS_4_LITERAL_VIEWPORT_BOX_MISMATCH]. 함수 선언도 측정 경로 문자열도 없이 메시지
 *   문자열째로 인라인 복제된 형태는 축 1·축 3 어디에도 걸리지 않는다.
 * - **축 5 — 로컬 tolerance 재도입 차단**: [AXIS_5_LOCAL_TOLERANCE_REGEX]. 공용 별칭 상수
 *   대신 가드 로컬에 동일한 값(1.5)의 tolerance 상수를 되살리는 회귀는 축 1·2·3 어디에도
 *   걸리지 않는 사각이었다 — 값이 같은 재도입만 잡는다(다른 값으로 바꾸면 그 자체가 의도적
 *   반경 확장이고, 그 경우 기존 오라클 등식 판정이 흔들리므로 신호가 남는다). 소유자는
 *   [CLEARANCE_GUARD_FILE_NAME] 하나다 — 텍스트 컨텍스트 메뉴 핸들 여유 가드가 같은 값의
 *   로컬 tolerance 를 정당 소유한다(Popup `LayoutParams.y` 대 anchor 노드 `localToRoot` 환산
 *   비교라는 다른 측정 경로의 반올림 허용이며, 이 가드가 지키는 clip 등식 별칭의 용도 반경
 *   밖이다).
 *
 * 다섯 축 모두의 실패 메시지에 같은 처분 안내를 싣는다 — [DISPOSITION_GUIDANCE]. 병렬로 진행
 * 중인 다른 이슈가 새 test 파일을 추가하다 이 게이트를 건드리는 경우, 그 처분은 이 파일이
 * 아니라 그 이슈가 진다: 정당한 신규 정의처면 소유자 pin 을 갱신하고, 사본이면 공용 참조로
 * 바꾼다.
 *
 * # 이름 열거가 denylist 가 아닌 이유
 *
 * 열거형 판별을 피하는 일반 규율은 "열거에서 빠진 경로로 조용히 새는" 실패를 배격한다. 축 3
 * 이 잡는 실패 모드(무음 shadow)는 정의상 **동명 재선언**이어야 성립하므로, 열거된 이름 자체가
 * 그 실패 모드의 구조적 특성이다 — 이름을 바꿔서 짠 사본은 shadow 가 아니라 fork 이고, 그중
 * 측정 경로를 보유한 fork 는 축 1 이, 실패 메시지 문면을 보유한 fork 는 축 4 가 이름과
 * 무관하게 잡는다. 즉 다섯 축이 겹치지 않게 분업해 열거의 빈틈을 **상당 부분** 메우되, 아래
 * 사각은 남는다.
 *
 * # 남는 사각 (정직한 명기 — 이 게이트가 못 잡는 형태)
 *
 * - **다중 상위 타입 선언**(`: RenderingPipeline, Foo {` 처럼 `RenderingPipeline` 뒤에 다른
 *   상위 타입이 이어지는 형태)은 축 2 의 꼬리 앵커 밖이다. 다만 그 형태의 지배적 재사본(이름을
 *   유지한 no-op 대역)은 축 3 이 선언 형태와 무관하게 잡는다.
 * - **측정 경로도 공용 실패 메시지 리터럴도 버린 개명 fork**(등식만 새 이름·새 메시지로 재작성)
 *   는 다섯 축 **전부의 밖**이다. 이 형태의 방어 소유는 이 게이트가 아니라, 공용 파일 KDoc 의
 *   SSoT 절(정의처를 하나로 묶는다는 규약)과 소비 가드의 양성 대조 레그다.
 * - **값을 바꾼 로컬 tolerance 재도입**(예: `= 1.6`)은 축 5 의 값 pin 밖이다 — 무관 도메인
 *   감응 0 과 맞바꾼 의도적 반경이며, 그 경우 오라클 등식 판정 자체가 흔들려 신호가 남는다.
 *
 * # 우주 안이지만 pin 반경 밖인 대상
 *
 * [AncestorClipSealAssertions] 의 조상 clip 판별식·순회 함수는 이 우주 스캔에 포함되지만
 * 다섯 축 어디에도 매치하지 않는다 — 축 1 은 `localBoundingBoxOf(…clipBounds…)` 를 요구하는데
 * 그 파일은 `LayoutInfo` 조상 순회이고, 축 2 는 `RenderingPipeline` 대역 선언, 축 3·4 는 이
 * 파일이 열거한 이름·메시지, 축 5 는 tolerance 상수뿐이라서다. 신설 심볼(기존 사본이 없던
 * 심볼)이므로 그 판별식의 방어는 이 게이트가 아니라 그 파일 자신의 KDoc과 소비 가드의 양성·
 * 판정불능 대조가 맡는다. 같은 이유로 다음도 pin 반경 밖이다: 세 소비 가드 각자의
 * `MIN_OVERFLOW_PX` 상수 사본(추출 대상 심볼을 소비하지 않는 fixture 전용 상수라 공용화하면
 * 오라클 독립성이라는 설계 의도를 해친다), fit-floor 가드 두 파일의 fixture 층 전체(비공용
 * 잔류가 의도). 값을 바꾼 로컬 tolerance 재도입도 같은 부류이며 위 "남는 사각" 절이 소유한다.
 * 값이 같은(1.5) 로컬 tolerance 는 반경 밖이 아니다 — 축 5 가 정당 소유자
 * [CLEARANCE_GUARD_FILE_NAME] 하나를 pin 하고 그 밖의 재도입을 잡는다(소유 근거는 위 축 5
 * 항목).
 *
 * # 이 파일이 패키지 성격에 남기는 부수 효과
 *
 * `testing.compose` 는 그동안 실행형 `@Test` 가 하나도 없는 순수 유틸 패키지였다 — 이 게이트가
 * 그 패키지에 들어오는 첫 실행형 테스트이고, 패키지 성격이 "유틸" 에서 "유틸 + 그 유틸의 집행"
 * 으로 확장된다. 그럼에도 여기 두는 이유는 이 게이트가 수호하는 대상(공용 SSoT 정의처)이 바로
 * 이 패키지에 있고, 소유자 pin 이 지목하는 파일과 함께 옮겨지는 응집이 pin 표류를 막기 때문이다.
 *
 * # 환경 전제
 *
 * 이 게이트는 git checkout 위에서 실행됨을 전제한다 — git 저장소가 아닌 트리(아카이브 등)에서
 * 실행하면 `git` 명령이 실패해 즉시 RED 가 된다.
 *
 * # 우주에 포함되는 것
 *
 * 스캔 우주는 `git ls-files`(추적 + 무시 대상이 아닌 미추적)로 잡히는 저장소 전역 `.kt` 파일
 * 전부다. 텍스트 게이트라 컴파일 여부와 무관하게 재사본 잔재를 본다.
 *
 * # pin 갱신 규율
 *
 * 소유자 정확 hit pin([EXPECTED_AXIS_1_HITS_IN_ASSERTIONS] 등)은 추출이 끝난 상태와 정확히
 * 일치해야 한다. 소유자 파일이 옮겨지거나 심볼이 늘면 그 시점 실측으로 이 pin 을 갱신한다 —
 * 이 마찰은 우주 축소나 소유자 분산이 조용히 통과하지 않게 하려는 의도된 설계다(저장소의
 * `preview` 잔재 게이트가 같은 규율을 쓴다).
 */
class ViewportClipGuardResidueGateTest {

    private val repoRoot: File by lazy { findRepoRoot() }

    private val scannedFiles: List<File> by lazy {
        gitTrackedKotlinPaths()
            .filter { File(it).name != SELF_FILE_NAME }
            .map { File(repoRoot, it) }
            .filter { it.isFile }
            .sortedBy { it.path }
    }

    private fun findRepoRoot(): File {
        val process = ProcessBuilder("git", "rev-parse", "--show-toplevel")
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
        val exitCode = process.waitFor()
        check(exitCode == 0) { "git rev-parse --show-toplevel 실행 실패(exit=$exitCode): $output" }
        return File(output)
    }

    /** 저장소 전역 `.kt` 경로(저장소 루트 상대) — 추적 파일과 무시 대상이 아닌 미추적 파일의 합집합. */
    private fun gitTrackedKotlinPaths(): List<String> {
        val process = ProcessBuilder(
            "git", "ls-files", "--cached", "--others", "--exclude-standard",
            "--full-name", "-z", "--", ":(top)*.kt"
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        val exitCode = process.waitFor()
        check(exitCode == 0) { "git ls-files 실행 실패(exit=$exitCode): $output" }
        val paths = output.split(Char(0)).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        check(paths.isNotEmpty()) { "git ls-files 산출이 비었다 — 스캔 우주 정의가 성립하지 않는다" }
        return paths
    }

    private fun relativePath(file: File): String =
        file.absolutePath.removePrefix(repoRoot.absolutePath).trimStart('/')

    private fun isInTestSourceSet(file: File): Boolean {
        val relative = relativePath(file)
        return TEST_SOURCE_SET_PREFIXES.any { relative.startsWith(it) }
    }

    private fun regexHitsIn(file: File, regex: Regex): List<Hit> {
        val text = file.readText(Charsets.UTF_8)
        return regex.findAll(text).map { match -> Hit(file, lineOf(text, match.range.first), match.value) }.toList()
    }

    private fun literalHitsIn(file: File, literal: String): List<Hit> {
        val text = file.readText(Charsets.UTF_8)
        val hits = mutableListOf<Hit>()
        var index = text.indexOf(literal)
        while (index >= 0) {
            hits += Hit(file, lineOf(text, index), literal)
            index = text.indexOf(literal, index + 1)
        }
        return hits
    }

    private fun lineOf(text: String, offset: Int): Int = text.take(offset).count { it == '\n' } + 1

    private fun Hit.describe(): String = "${relativePath(file)}:$line — $text"

    private fun residueMessage(axisLabel: String, strayHits: List<Hit>): String =
        "$axisLabel 축이 소유자 밖에서 잔존을 검출했다 — $DISPOSITION_GUIDANCE\n" +
            strayHits.joinToString("\n") { it.describe() }

    private fun ownerMismatchMessage(axisLabel: String, ownerFileName: String, hits: List<Hit>): String =
        "$axisLabel 축의 소유자($ownerFileName) hit 수가 기대와 다르다 — $DISPOSITION_GUIDANCE\n" +
            (if (hits.isEmpty()) "(소유자 파일에서 hit 을 찾지 못했다 — 파일이 옮겨졌거나 삭제됐을 수 있다)" else "") +
            hits.joinToString("\n") { it.describe() }

    @Test
    fun `게이트 우주가 vacuous-green 방지 하한 이상이다`() {
        assertWithMessage(
            "스캔 우주가 하한(${MIN_SCANNED_KT_FILES}) 미만이다 — git ls-files 경로 정의가 실제" +
                " 트리와 어긋났을 수 있다(vacuous green 방지)"
        ).that(scannedFiles.size).isAtLeast(MIN_SCANNED_KT_FILES)
    }

    @Test
    fun `축1 측정 경로 구조 축 — 소유자 정확 2 그 밖 0`() {
        val hits = scannedFiles.flatMap { regexHitsIn(it, AXIS_1_MEASUREMENT_PATH_REGEX) }
        val ownerHits = hits.filter { it.file.name == ASSERTIONS_FILE_NAME }
        val strayHits = hits.filter { it.file.name != ASSERTIONS_FILE_NAME }

        assertWithMessage(ownerMismatchMessage("축 1 측정 경로 구조", ASSERTIONS_FILE_NAME, ownerHits))
            .that(ownerHits).hasSize(EXPECTED_AXIS_1_HITS_IN_ASSERTIONS)
        assertWithMessage(residueMessage("축 1 측정 경로 구조", strayHits)).that(strayHits).isEmpty()
    }

    @Test
    fun `축2 RenderingPipeline 대역 선언 축 — 소유자 3파일 각 1 test 잔여 0`() {
        val testSourceSetFiles = scannedFiles.filter { isInTestSourceSet(it) }
        val hits = testSourceSetFiles.flatMap { regexHitsIn(it, AXIS_2_RENDERING_PIPELINE_DECLARATION_REGEX) }
        val noopHits = hits.filter { it.file.name == NOOP_FILE_NAME }
        val fixturesHits = hits.filter { it.file.name == FIXTURES_FILE_NAME }
        val releaseGateHits = hits.filter { it.file.name == RELEASE_GATE_FILE_NAME }
        val strayHits = hits.filter {
            it.file.name != NOOP_FILE_NAME && it.file.name != FIXTURES_FILE_NAME && it.file.name != RELEASE_GATE_FILE_NAME
        }

        assertWithMessage(ownerMismatchMessage("축 2 대역 선언", NOOP_FILE_NAME, noopHits))
            .that(noopHits).hasSize(EXPECTED_AXIS_2_HITS_PER_OWNER)
        assertWithMessage(ownerMismatchMessage("축 2 대역 선언", FIXTURES_FILE_NAME, fixturesHits))
            .that(fixturesHits).hasSize(EXPECTED_AXIS_2_HITS_PER_OWNER)
        assertWithMessage(ownerMismatchMessage("축 2 대역 선언", RELEASE_GATE_FILE_NAME, releaseGateHits))
            .that(releaseGateHits).hasSize(EXPECTED_AXIS_2_HITS_PER_OWNER)
        assertWithMessage(residueMessage("축 2 대역 선언(test 소스셋 한정)", strayHits)).that(strayHits).isEmpty()
    }

    @Test
    fun `축3 이름 축 — 소유자 오라클7 NoOp1 그 밖 0`() {
        val hits = scannedFiles.flatMap { regexHitsIn(it, AXIS_3_NAME_REGEX) }
        val assertionsHits = hits.filter { it.file.name == ASSERTIONS_FILE_NAME }
        val noopHits = hits.filter { it.file.name == NOOP_FILE_NAME }
        val strayHits = hits.filter { it.file.name != ASSERTIONS_FILE_NAME && it.file.name != NOOP_FILE_NAME }

        assertWithMessage(ownerMismatchMessage("축 3 이름", ASSERTIONS_FILE_NAME, assertionsHits))
            .that(assertionsHits).hasSize(EXPECTED_AXIS_3_HITS_IN_ASSERTIONS)
        assertWithMessage(ownerMismatchMessage("축 3 이름", NOOP_FILE_NAME, noopHits))
            .that(noopHits).hasSize(EXPECTED_AXIS_3_HITS_IN_NOOP)
        assertWithMessage(residueMessage("축 3 이름(무음 shadow)", strayHits)).that(strayHits).isEmpty()
    }

    @Test
    fun `축4 실패 메시지 리터럴 축 — 소유자 각 1 그 밖 0`() {
        val collapseHits = scannedFiles.flatMap { literalHitsIn(it, AXIS_4_LITERAL_PRECONDITION_COLLAPSE) }
        val mismatchHits = scannedFiles.flatMap { literalHitsIn(it, AXIS_4_LITERAL_VIEWPORT_BOX_MISMATCH) }

        val collapseOwnerHits = collapseHits.filter { it.file.name == ASSERTIONS_FILE_NAME }
        val collapseStrayHits = collapseHits.filter { it.file.name != ASSERTIONS_FILE_NAME }
        val mismatchOwnerHits = mismatchHits.filter { it.file.name == ASSERTIONS_FILE_NAME }
        val mismatchStrayHits = mismatchHits.filter { it.file.name != ASSERTIONS_FILE_NAME }

        assertWithMessage(ownerMismatchMessage("축 4 전제 붕괴 리터럴", ASSERTIONS_FILE_NAME, collapseOwnerHits))
            .that(collapseOwnerHits).hasSize(EXPECTED_AXIS_4_HITS_PER_LITERAL)
        assertWithMessage(residueMessage("축 4 전제 붕괴 리터럴(인라인 재복제)", collapseStrayHits))
            .that(collapseStrayHits).isEmpty()
        assertWithMessage(ownerMismatchMessage("축 4 VIEWPORT_BOX 불일치 리터럴", ASSERTIONS_FILE_NAME, mismatchOwnerHits))
            .that(mismatchOwnerHits).hasSize(EXPECTED_AXIS_4_HITS_PER_LITERAL)
        assertWithMessage(residueMessage("축 4 VIEWPORT_BOX 불일치 리터럴(인라인 재복제)", mismatchStrayHits))
            .that(mismatchStrayHits).isEmpty()
    }

    @Test
    fun `축5 로컬 tolerance 재도입 차단 — 소유자 1 그 밖 0`() {
        val hits = scannedFiles.flatMap { regexHitsIn(it, AXIS_5_LOCAL_TOLERANCE_REGEX) }
        val ownerHits = hits.filter { it.file.name == CLEARANCE_GUARD_FILE_NAME }
        val strayHits = hits.filter { it.file.name != CLEARANCE_GUARD_FILE_NAME }

        assertWithMessage(ownerMismatchMessage("축 5 로컬 tolerance 재도입", CLEARANCE_GUARD_FILE_NAME, ownerHits))
            .that(ownerHits).hasSize(EXPECTED_AXIS_5_HITS_IN_CLEARANCE_GUARD)
        assertWithMessage(residueMessage("축 5 로컬 tolerance 재도입", strayHits)).that(strayHits).isEmpty()
    }

    /**
     * 위장 주입 양성 대조 — 다섯 축 정규식·리터럴이 실제로 검출력을 가지는지, 그리고 과매치
     * 하지 않는지를 실제 판별자([AXIS_1_MEASUREMENT_PATH_REGEX] 등, 위 5개 테스트가 쓰는 바로
     * 그 인스턴스)로 직접 검증한다. 판별식이 리팩터링으로 무력화되면(항상 미매치가 되면) 위
     * 다섯 테스트는 소유자 hit 이 0 이 되어 즉시 실패하므로 이 대조가 없어도 완전히 죽은 채로
     * 영구 GREEN 이 되지는 않지만, 이 대조는 그 실패가 "정말 정규식이 죽어서" 인지 별도로
     * 확증하고 과매치(다른 대상까지 걸리는 것) 는 다섯 테스트만으로는 못 잡는다는 것도 함께
     * 방어한다.
     */
    @Test
    fun `5축 판별식이 위조 양성 샘플을 매치하고 과매치 음성 샘플은 미매치한다`() {
        assertThat(
            AXIS_1_MEASUREMENT_PATH_REGEX.containsMatchIn(
                "coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = true)"
            )
        ).isTrue()
        assertThat(
            AXIS_1_MEASUREMENT_PATH_REGEX.containsMatchIn("findRootCoordinates().localBoundingBoxOf(node)")
        ).isFalse()

        assertThat(
            AXIS_2_RENDERING_PIPELINE_DECLARATION_REGEX.containsMatchIn(
                "private class ForkRenderingPipeline(private val log: MutableList<String>) : RenderingPipeline {"
            )
        ).isTrue()
        assertThat(
            AXIS_2_RENDERING_PIPELINE_DECLARATION_REGEX.containsMatchIn("pipeline: RenderingPipeline,")
        ).isFalse()

        assertThat(AXIS_3_NAME_REGEX.containsMatchIn("fun rectsWithinTolerance(a: Rect, b: Rect): Boolean {")).isTrue()
        assertThat(AXIS_3_NAME_REGEX.containsMatchIn("class NoOpRenderingPipeline : RenderingPipeline {")).isTrue()
        assertThat(AXIS_3_NAME_REGEX.containsMatchIn("fun clippedBoundsInRootOfSomething(node: SemanticsNode) {")).isFalse()

        assertThat(
            "\"전제 붕괴(측정 경로) — clipped 면적이 0 이다\"".contains(AXIS_4_LITERAL_PRECONDITION_COLLAPSE)
        ).isTrue()
        assertThat("\"전제 붕괴 — 별개 형태 서술\"".contains(AXIS_4_LITERAL_PRECONDITION_COLLAPSE)).isFalse()
        assertThat(
            "\"전제 — VIEWPORT_BOX 실측 rect 가 다르다\"".contains(AXIS_4_LITERAL_VIEWPORT_BOX_MISMATCH)
        ).isTrue()
        assertThat("\"전제 — VIEWPORT_BOX 다른 서술\"".contains(AXIS_4_LITERAL_VIEWPORT_BOX_MISMATCH)).isFalse()

        assertThat(AXIS_5_LOCAL_TOLERANCE_REGEX.containsMatchIn("private const val TOLERANCE_PX = 1.5")).isTrue()
        assertThat(AXIS_5_LOCAL_TOLERANCE_REGEX.containsMatchIn("private const val TOLERANCE_PX = 2.0")).isFalse()
    }

    private data class Hit(val file: File, val line: Int, val text: String)

    private companion object {

        /**
         * 이 게이트 자신은 우주에서 제외한다 — 판별 정규식·리터럴과 위장 주입 샘플이 검출 대상
         * 형태를 그대로 담고 있어, 포함하면 게이트가 자기 자신만 보고 상시 RED 가 된다.
         */
        private const val SELF_FILE_NAME = "ViewportClipGuardResidueGateTest.kt"

        /**
         * 스캔 우주가 이 수 미만이면 `git ls-files` 경로 정의가 실제 트리와 어긋난 것으로 보는
         * vacuous-green 하한 — 저장소 전역 `.kt` 수보다 크게 낮은 고정값이라 평상의 파일 증감으로는
         * 걸리지 않는다.
         */
        private const val MIN_SCANNED_KT_FILES = 350

        private const val ASSERTIONS_FILE_NAME = "ViewportClipGuardAssertions.kt"
        private const val NOOP_FILE_NAME = "NoOpRenderingPipeline.kt"
        private const val FIXTURES_FILE_NAME = "RenderingFixtures.kt"

        /**
         * 축 2 의 세 번째 소유자 — `app/src/androidTest` 의 draw 경계 기록형 가드. `app/src/test`
         * 소스셋의 no-op 대역을 컴파일 의존으로 재사용할 수 없는 소스셋이라 별도 정의가
         * 정당하고, 대역 자체도 no-op 이 아니라 호출 인자를 기록하는 별개 오라클이라 사본이
         * 아니다.
         */
        private const val RELEASE_GATE_FILE_NAME = "EditorCanvasReleaseGateInstrumentedTest.kt"

        /** 축 5 의 정당한 두 번째 정의처 — 텍스트 컨텍스트 메뉴 핸들 여유 가드의 로컬 tolerance. */
        private const val CLEARANCE_GUARD_FILE_NAME = "TextContextMenuHandleClearanceGuardTest.kt"

        private const val EXPECTED_AXIS_1_HITS_IN_ASSERTIONS = 2
        private const val EXPECTED_AXIS_2_HITS_PER_OWNER = 1
        private const val EXPECTED_AXIS_3_HITS_IN_ASSERTIONS = 7
        private const val EXPECTED_AXIS_3_HITS_IN_NOOP = 1
        private const val EXPECTED_AXIS_4_HITS_PER_LITERAL = 1
        private const val EXPECTED_AXIS_5_HITS_IN_CLEARANCE_GUARD = 1

        /** 두 test 소스셋 — 축 2 는 이 경로 접두에만 적용한다. */
        private val TEST_SOURCE_SET_PREFIXES = listOf(
            "app/src/test/",
            "app/src/androidTest/"
        )

        /** 측정 경로 구조 — 같은 행에서 `localBoundingBoxOf(` 뒤 어딘가에 `clipBounds` 인자가 나오는 호출. */
        private val AXIS_1_MEASUREMENT_PATH_REGEX =
            Regex("""findRootCoordinates\(\)\.localBoundingBoxOf\(.*clipBounds""")

        /**
         * `RenderingPipeline` 대역 선언 — 상위 타입 선언의 꼬리(`: RenderingPipeline {`)에
         * 앵커를 둔다. 심볼명 직후에 앵커를 두면 생성자 파라미터 목록이나 개행으로 나뉜 선언을
         * 놓친다(실 구현 클래스 선언이 바로 그 형태다) — 꼬리 앵커라야 그 형태도 잡는다.
         */
        private val AXIS_2_RENDERING_PIPELINE_DECLARATION_REGEX = Regex(""": *RenderingPipeline *\{""")

        /** 이름 축 — 공용 함수 6종·상수 1종·NoOp 클래스명의 선언형(무음 shadow 성립 조건). */
        private val AXIS_3_NAME_REGEX = Regex(
            """\bfun +(unclippedBoundsInRoot|clippedBoundsInRoot|rectsWithinTolerance|""" +
                """assertClipIntersectionEquation|assertClippedAreaIsPositive|assertViewportBoxMatchesRect)\b""" +
                """|\bval +CLIP_EQUATION_TOLERANCE_PX\b|\bclass +NoOpRenderingPipeline\b"""
        )

        /** 실패 메시지 리터럴 — 측정 전제(clipped 면적) 붕괴 메시지 선두. */
        private const val AXIS_4_LITERAL_PRECONDITION_COLLAPSE = "전제 붕괴(측정 경로)"

        /** 실패 메시지 리터럴 — VIEWPORT_BOX 실측 rect 불일치 메시지 선두. */
        private const val AXIS_4_LITERAL_VIEWPORT_BOX_MISMATCH = "전제 — VIEWPORT_BOX 실측 rect"

        /** 로컬 tolerance 재도입 차단 — 공용 상수와 값이 같은(1.5) 가드 로컬 재도입만 잡는다. */
        private val AXIS_5_LOCAL_TOLERANCE_REGEX = Regex("""const val +TOLERANCE_PX *= *1\.5""")

        /** 다섯 축 전부의 실패 메시지에 싣는 공통 처분 안내. */
        private const val DISPOSITION_GUIDANCE =
            "정당한 신규 정의처면 소유자 pin 을 갱신하라 — 사본이면 공용 참조로 전환하라."
    }
}
