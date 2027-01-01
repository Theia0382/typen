package com.starpiece.typen.files.adapter.local

import android.content.Context
import android.system.ErrnoException
import android.system.OsConstants
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.files.FileOperationException
import com.starpiece.typen.core.testing.BaseTest
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import com.starpiece.typen.testing.testFileManager

/**
 * LocalFileManager 단위 테스트
 *
 * # 검증 범위
 * 1. writeAtomic(path) — 정상 + 예외 흐름 (5)
 * 2. readFile(path) — 정상 + 예외 흐름 (4)
 * 3. 회귀 — cacheDir 디렉토리 자동 생성 (1)
 * 4. LFM-AT-7 — 원자 쓰기 중 동시 읽기는 구값 전체 또는 신값 전체만 본다 (1)
 * 6. T-D7-1 — fsync 내구성 소스 게이트 (1 — fsync 의 실제 효과는 JVM 에서 관측할 수 없어
 *    실기기가 1차 근거, 내구성 계약은 ADR-0047)
 * 7. 쓰기 · 동기화 단계 실패의 분류 — errno 상수 전제 + 공간 부족 · 그 밖 입출력 실패 · 이동 실패 (6)
 * 8. moveReplacing — 목적지 원자 교체 · 이동 실패 분류 (2)
 *
 * # Mock 전략
 * - Robolectric: 실제 cacheDir / external dir 가 임시 디렉토리에 매핑됨
 *
 * 자원 close 검증:
 * - writeAtomic 의 OutputStream 은 콜백 종료 후 close되어야 함 → use 블록 자동 close 의존 (readFile 은 스트림을 열지 않고 파일을 넘긴다)
 *
 * @see LocalFileManager
 * @see com.starpiece.typen.files.FileManager
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LocalFileManagerTest : BaseTest() {

 private lateinit var realContext: Context
 private lateinit var realFileManager: LocalFileManager
 private lateinit var workDir: File

 /**
 * `filesDir` 하위 격리 작업 디렉터리 — 생산 경로의 이동 쌍(tmp = `cacheDir/typen-tmp`,
 * target = `filesDir/library`)을 그대로 재현해야 하는 가드가 사용한다.
 */
 private lateinit var filesWorkDir: File

 @Before
 fun setup() {
 // TypenApplication.onCreate가 자동 startKoin을 호출 → 본 테스트는 DI 미사용이므로 즉시 정리
 try {
 stopKoin()
 } catch (e: Exception) {
 // Koin이 시작되지 않은 경우 무시
 }

 realContext = ApplicationProvider.getApplicationContext()
 realFileManager = testFileManager(realContext)

 // 매 테스트마다 격리된 작업 디렉토리
 workDir = File(realContext.cacheDir, "test-work-${System.nanoTime()}").apply {
 mkdirs()
 }

 // 생산 이동 쌍(tmp=cacheDir → target=filesDir) 재현용 격리 디렉터리
 filesWorkDir = File(realContext.filesDir, "test-work-${System.nanoTime()}").apply {
 mkdirs()
 }

 // 이전 테스트의 typen-tmp 잔존 파일 정리
 File(realContext.cacheDir, "typen-tmp").deleteRecursively()
 }

 @After
 fun tearDown() {
 workDir.deleteRecursively()
 if (::filesWorkDir.isInitialized) filesWorkDir.deleteRecursively()
 File(realContext.cacheDir, "typen-tmp").deleteRecursively()
 }

 // -----------------------------------------------------------------
 // T1~T5: writeAtomic(path)
 // -----------------------------------------------------------------

 /** T1: 정상 atomic write — 파일 내용 일치 및 tmp 삭제 */
 @Test
 fun writeAtomic_path_writesContentCorrectlyAndCleansTmp() = runTest {
 val target = File(workDir, "doc.typen")
 val payload = "Hello, Typen!".toByteArray(Charsets.UTF_8)

 realFileManager.writeAtomic(target.absolutePath) { os ->
 os.write(payload)
 }

 assertThat(target.exists()).isTrue()
 assertThat(target.readBytes()).isEqualTo(payload)

 val tmpDir = File(realContext.cacheDir, "typen-tmp")
 val remaining = tmpDir.listFiles()?.toList().orEmpty()
 assertThat(remaining).isEmpty()
 }

 /** T2: writer 콜백 예외 — target 미생성, tmp best-effort 삭제 (실패한 tmp 는 복구용으로 보존하지 않는다) */
 @Test
 fun writeAtomic_path_writerThrows_deletesTmpAndDoesNotCreateTarget() = runTest {
 val target = File(workDir, "doc.typen")
 val expectedMessage = "simulated writer failure"

 var thrown: Throwable? = null
 try {
 realFileManager.writeAtomic(target.absolutePath) { os ->
 os.write("partial".toByteArray(Charsets.UTF_8))
 throw RuntimeException(expectedMessage)
 }
 } catch (e: Throwable) {
 thrown = e
 }

 // 코루틴이 예외를 재포장할 수 있으므로 cause chain을 따라 메시지 검증
 assertThat(thrown).isNotNull()
 assertThat(findRootCauseMessage(thrown!!)).isEqualTo(expectedMessage)
 assertThat(target.exists()).isFalse()

 val tmpDir = File(realContext.cacheDir, "typen-tmp")
 val remaining = tmpDir.listFiles()?.filter { it.extension == "tmp" }.orEmpty()
 assertThat(remaining).isEmpty()
 }

 /** T3: parent 디렉토리 자동 생성 */
 @Test
 fun writeAtomic_path_createsParentDirectoryAutomatically() = runTest {
 val target = File(workDir, "nested/deep/path/doc.typen")
 val payload = "auto-mkdirs".toByteArray(Charsets.UTF_8)

 // sanity check
 assertThat(target.parentFile!!.exists()).isFalse()

 realFileManager.writeAtomic(target.absolutePath) { os ->
 os.write(payload)
 }

 assertThat(target.parentFile!!.exists()).isTrue()
 assertThat(target.exists()).isTrue()
 assertThat(target.readBytes()).isEqualTo(payload)
 }

 /** T4: 큰 데이터 (1MB) — 정상 작성 */
 @Test
 fun writeAtomic_path_largeData_writesCorrectly() = runTest {
 val target = File(workDir, "large.bin")
 val payload = ByteArray(1024 * 1024) { (it and 0xFF).toByte() }

 realFileManager.writeAtomic(target.absolutePath) { os ->
 os.write(payload)
 }

 assertThat(target.exists()).isTrue()
 assertThat(target.length()).isEqualTo(payload.size.toLong())
 assertThat(target.readBytes()).isEqualTo(payload)
 }

 /** T5: writer 정상 종료 후 OutputStream이 자동 close되었는지 — 추가 write 시도 시 실패 */
 @Test
 fun writeAtomic_path_outputStreamIsClosedAfterCallback() = runTest {
 val target = File(workDir, "doc.typen")
 var capturedStream: OutputStream? = null

 realFileManager.writeAtomic(target.absolutePath) { os ->
 capturedStream = os
 os.write("data".toByteArray(Charsets.UTF_8))
 }

 // OutputStream이 close된 후에는 write 시도가 실패해야 함
 // (FileOutputStream은 close 후 IOException 발생)
 var didThrow = false
 try {
 capturedStream?.write(0x42)
 // 일부 OutputStream 구현은 close 후 write가 IOException을 던지지 않을 수 있음.
 // FileOutputStream의 표준 동작 검증 — 실제로 throw되는지 확인
 } catch (e: java.io.IOException) {
 didThrow = true
 } catch (e: Throwable) {
 didThrow = true
 }

 assertThat(didThrow).isTrue()
 }

 // -----------------------------------------------------------------
 // T6~T9: readFile(path)
 // -----------------------------------------------------------------

 /** T9: 정상 read — reader 결과 일치 */
 @Test
 fun readFile_path_returnsReaderResult() = runTest {
 val target = File(workDir, "read.bin")
 val payload = "to be read".toByteArray(Charsets.UTF_8)
 target.writeBytes(payload)

 val result = realFileManager.readFile(target.absolutePath) { file ->
 file.readBytes()
 }

 assertThat(result).isEqualTo(payload)
 }

 /** T10: 파일 없음 — FileOperationException.NotFound */
 @Test
 fun readFile_path_fileNotExists_throwsNotFound() = runTest {
 val missing = File(workDir, "missing.bin").absolutePath

 var thrown: Throwable? = null
 try {
 realFileManager.readFile<Unit>(missing) { _ -> }
 } catch (e: Throwable) {
 thrown = e
 }

 assertThat(thrown).isInstanceOf(FileOperationException.NotFound::class.java)
 }

 /** T11: reader 콜백 예외 — 그대로 전파 */
 @Test
 fun readFile_path_readerThrows_propagatesException() = runTest {
 val target = File(workDir, "read.bin")
 target.writeBytes("data".toByteArray(Charsets.UTF_8))

 val expectedMessage = "simulated reader failure"
 var thrown: Throwable? = null
 try {
 realFileManager.readFile<Unit>(target.absolutePath) { _ -> throw RuntimeException(expectedMessage) }
 } catch (e: Throwable) {
 thrown = e
 }

 assertThat(thrown).isNotNull()
 assertThat(findRootCauseMessage(thrown!!)).isEqualTo(expectedMessage)
 }

 /** T12: 빈 파일 정상 처리 */
 @Test
 fun readFile_path_emptyFile_returnsEmptyResult() = runTest {
 val target = File(workDir, "empty.bin")
 target.createNewFile()

 val result = realFileManager.readFile(target.absolutePath) { file ->
 file.readBytes()
 }

 assertThat(result).isEqualTo(ByteArray(0))
 }

 // -----------------------------------------------------------------
 // T10: 회귀 — cacheDir 자동 디렉토리 생성
 // -----------------------------------------------------------------

 /** T15: cacheDir에 typen-tmp 디렉토리가 없어도 자동 생성됨 */
 @Test
 fun writeAtomic_path_createsTypenTmpDirectoryWhenMissing() = runTest {
 // 사전: typen-tmp 디렉토리 삭제
 val tmpRoot = File(realContext.cacheDir, "typen-tmp")
 tmpRoot.deleteRecursively()
 assertThat(tmpRoot.exists()).isFalse()

 val target = File(workDir, "doc.typen")
 realFileManager.writeAtomic(target.absolutePath) { os ->
 os.write("hello".toByteArray(Charsets.UTF_8))
 }

 // 작성 후 typen-tmp 디렉토리가 존재해야 함 (정상 시 tmp 파일은 삭제되었어도 디렉토리는 남음)
 assertThat(tmpRoot.exists()).isTrue()
 assertThat(target.exists()).isTrue()
 }

 // -----------------------------------------------------------------
 // LFM-AT-7: 동시 reader 관측 — 목적지 원자 교체 (교체 전후 관측은 결정적, 교체 순간 포착은 확률적)
 // -----------------------------------------------------------------

 /**
 * LFM-AT-7: writeAtomic 진행 중(대용량 payload 재기록) 동시 read 는
 * 항상 "완전한 구값" 또는 "완전한 신값" 만 관측한다 — 빈 파일이나
 * 부분적으로 쓰인 내용은 0회 관측되어야 한다.
 *
 * # 결정적인 것
 *
 * 두 래치 대기가 관측 하한이다. writer 콜백은 진입 직후(payload 기록 전) reader 가
 * 목적지를 한 번 이상 읽을 때까지 기다리고, `writeAtomic` 이 돌아온 뒤에는 reader 가
 * 신값을 한 번 이상 읽을 때까지 기다린다. 그래서 reader 가 교체 전(쓰기 진행 중)과
 * 교체 뒤 양쪽에서 실제로 읽었음이 매 실행 보장된다 — reader 스레드의 첫 스케줄이
 * 늦어져도(전체 실행 부하) 쓰기가 먼저 끝나 "한 번도 읽지 못한 실행" 이 되지 않는다.
 *
 * - 쓰기 진행 중 표지는 **읽기 전에** 표본한다 — 래치를 여는 읽기는 writer 진입 뒤에
 *   시작한 읽기다. 읽은 뒤 표본하면 writer 진입 전에 끝난 읽기가 세어질 수 있다
 * - 쓰기 진행 중 관측은 **내용과 무관하게** 센다 — 정상 구현에서는 이동 전 목적지가
 *   구값뿐이라 같은 뜻이고, `writeAtomic` 이 임시 파일 대신 목적지에 직접 쓰는 결함에서는
 *   writer 가 길이 0 으로 잘린 목적지를 열어 둔 채 기다리므로 reader 가 그 빈 목적지를
 *   읽어 위반(`size=0`)이 반드시 기록된다. 구값만 세면 그 결함이 위반이 아니라 관측
 *   하한 시간 초과로 보고된다
 * - 래치 대기 제한 시간은 [OBSERVE_AWAIT_MS] 다. 정상 경로에서는 즉시 열리고, 두 대기의
 *   합은 `runTest` 기본 제한 시간(60초) 안이다. 시간 초과 메시지는 "관측 하한" 이며
 *   원자성 판정이 아니다
 *
 * # 확률적인 것
 *
 * reader 의 읽기가 rename 순간을 정확히 가로지르는지는 보장하지 않는다.
 * `Files.move(..., ATOMIC_MOVE)` 는 목적지 디렉터리 엔트리를 단일 syscall 로
 * 교체하므로, 그 순간을 포착하더라도 위반(부분/빈 내용)은 관측되지 않아야 한다 —
 * 이 시나리오의 **결정적 근거는 rename 의 원자성 자체**이며, 이 부분은 반복 관측으로
 * 보강하는 회귀 가드다. 대용량(4MB) payload + 무-sleep busy read 루프로 포착 확률을
 * 높인다. target 은 `filesDir` 하위에 두어 생산 이동 쌍(tmp = `cacheDir`, target =
 * `filesDir`)을 그대로 재현한다.
 *
 * # 미가드 분기
 *
 * `ATOMIC_MOVE` 미지원 폴백(`REPLACE_EXISTING` 단독 move)은 본 가드가 태우지 않는다 —
 * Robolectric 임시 파일시스템이 `ATOMIC_MOVE` 를 지원해 항상 정상 경로만 실행된다.
 * 그 분기는 원자성 보장 대상이 아니다(방어적 안전망).
 */
 @Test
 fun writeAtomic_path_concurrentReads_neverObserveEmptyOrPartialContent() = runTest {
 // target 을 filesDir 하위에 두어 생산 이동 쌍(cacheDir tmp → filesDir target)을 재현한다.
 val target = File(filesWorkDir, "concurrent.bin")
 val oldPayload = ByteArray(256 * 1024) { 0x11 }
 target.writeBytes(oldPayload)

 val newPayload = ByteArray(4 * 1024 * 1024) { 0x22 }

 val stop = AtomicBoolean(false)
 val violations = CopyOnWriteArrayList<String>()
 // 관측 장치 — 두 래치 대기가 관측 하한 두 축이다: "writer 진입 뒤 · 교체 전 구간에서
 // 1회 이상 읽었다" 와 "교체 뒤 신값을 1회 이상 읽었다".
 val writeInProgress = AtomicBoolean(false)
 val seenDuringWrite = CountDownLatch(1)
 val seenNew = CountDownLatch(1)

 val reader = Thread {
 while (!stop.get()) {
 // 읽기 전에 표본한다 — 래치를 여는 읽기는 writer 진입 뒤에 시작한 읽기다.
 val writing = writeInProgress.get()
 if (target.exists()) {
 val bytes = try {
 target.readBytes()
 } catch (e: Exception) {
 null
 }
 if (bytes != null) {
 val isOld = bytes.size == oldPayload.size && bytes.all { it == 0x11.toByte() }
 val isNew = bytes.size == newPayload.size && bytes.all { it == 0x22.toByte() }
 if (!isOld && !isNew) {
 violations.add("size=${bytes.size}")
 }
 // 쓰기 진행 중 관측은 내용과 무관하게 센다 — 목적지 직접 쓰기 결함이 관측
 // 하한 시간 초과가 아니라 위반으로 드러나게 한다.
 if (writing) seenDuringWrite.countDown()
 if (isNew) seenNew.countDown()
 }
 }
 }
 }
 reader.start()

 try {
 realFileManager.writeAtomic(target.absolutePath) { os ->
 writeInProgress.set(true)
 // 관측 하한(교체 전) — 이동 전이라 정상 구현에서 목적지는 구값이다. payload 를
 // 쓰기 전에 기다려야 목적지 직접 쓰기 결함에서 잘린 빈 목적지가 관측된다.
 assertWithMessage(
 "관측 하한(교체 전) — reader 가 ${OBSERVE_AWAIT_MS}ms 안에 쓰기 진행 중 목적지를 읽지 못함 (원자성 판정 아님)"
 ).that(seenDuringWrite.await(OBSERVE_AWAIT_MS, TimeUnit.MILLISECONDS)).isTrue()
 os.write(newPayload)
 }
 writeInProgress.set(false)
 // 관측 하한(교체 뒤) — 신값 관측
 assertWithMessage(
 "관측 하한(교체 뒤) — reader 가 ${OBSERVE_AWAIT_MS}ms 안에 신값을 읽지 못함 (원자성 판정 아님)"
 ).that(seenNew.await(OBSERVE_AWAIT_MS, TimeUnit.MILLISECONDS)).isTrue()
 } finally {
 stop.set(true)
 reader.join(10_000)
 }

 assertThat(violations).isEmpty()
 assertThat(target.readBytes()).isEqualTo(newPayload)
 }

 // -----------------------------------------------------------------
 // T-D7-1: fsync 내구성 소스 게이트 (내구성 계약 ADR-0047)
 // -----------------------------------------------------------------

 /**
 * T-D7-1: `writeAtomic` 의 tmp write `use` 블록 안에서 `os.fd.sync()` 가
 * `writer(os)` 뒤·move(`replaceAtomically`) 앞에 존재하는지를 소스 텍스트로 검사한다.
 *
 * # 왜 소스 텍스트 게이트인가 (JVM 자동 검증 불가)
 *
 * fsync 의 실제 효과(디스크 내구성 확정)와 `SyncFailedException` 전파 거동은 JVM
 * 단위 테스트로 관측할 수 없다 — Robolectric 임시 파일시스템은 물리 디스크 flush
 * 를 재현하지 않고, 실패 주입을 하려면 `FileOutputStream(tmp)` 생성 자체에 seam 이
 * 필요한데 그 seam 은 atomic write SSoT 클래스의 표면을 테스트 목적으로만 넓히는
 * 대가를 치른다(도입하지 않는다). 이 게이트가 재는 것은 "그 호출이
 * 올바른 위치에 존재하는가" 라는 **약한 증거**뿐이다. 1차 근거는 실기기 확인
 * (저장 예산 측정, 저장 파티션 쓰기 차단 상태의 실패 문면 · 크래시 부재)이다.
 */
 @Test
 fun writeAtomic_fdSyncIsCalledAfterWriterInsideUseBlockBeforeMove() {
 val source = File(LOCAL_FILE_MANAGER_SOURCE_PATH).readText()

 // 라인 선두(공백만 선행) 기준 구조적 정규식 — KDoc 이 같은 호출 표현을 `백틱`
 // 인용문·주석으로도 서술하므로, 문자열 substring 탐색은 그 인용문에도 매치되고
 // "// os.fd.sync()" 로 주석 처리된 코드에도 매치되어(indexOf 는 위치만 재고 접두사를
 // 보지 않음) 무음으로 통과한다. 라인 선두 정규식은 실제 호출(주석·인용문이 아닌)만
 // 찾는다.
 val useBlockStart = source.indexOf("FileOutputStream(tmp).use { os ->")
 assertWithMessage("FileOutputStream(tmp).use { 블록을 찾지 못했다")
 .that(useBlockStart).isGreaterThan(-1)

 val writerMatch = Regex("(?m)^[ \\t]*writer\\(os\\)")
 .find(source, useBlockStart)
 assertWithMessage(
 "writer(os) 의 실제 호출(라인 선두, 주석·인용문 제외)을 찾지 못했다"
 ).that(writerMatch).isNotNull()
 val writerCall = writerMatch!!.range.first

 val fdSyncMatch = Regex("(?m)^[ \\t]*os\\.fd\\.sync\\(\\)")
 .find(source, writerCall)
 assertWithMessage(
 "os.fd.sync() 의 실제 호출(라인 선두, 주석·인용문 제외)을 찾지 못했다 — rename 전" +
 " 내용 내구성 확정이 구현되지 않았거나 주석 처리되었다"
 ).that(fdSyncMatch).isNotNull()
 val fdSync = fdSyncMatch!!.range.first

 // use 블록의 실제 닫는 위치를 fdSync 와 독립적으로(중괄호 균형) 산출한다 —
 // fdSync 로부터 "}" 를 재탐색하면 fdSync 가 어디에 있든 그 뒤의 첫 "}" 를 항상
 // 찾아내므로 "블록이 닫히기 전" 봉쇄를 검사하지 못한다(테스트명의 InsideUseBlock
 // 주장을 실측으로 뒷받침하지 못함).
 val braceStart = source.indexOf('{', useBlockStart)
 assertWithMessage("use 블록의 여는 중괄호를 찾지 못했다").that(braceStart).isGreaterThan(-1)
 var depth = 0
 var i = braceStart
 var useBlockEnd = -1
 while (i < source.length) {
 when (source[i]) {
 '{' -> depth++
 '}' -> {
 depth--
 if (depth == 0) {
 useBlockEnd = i
 break
 }
 }
 }
 i++
 }
 assertWithMessage("use 블록의 닫는 중괄호를 찾지 못했다(중괄호 불균형)")
 .that(useBlockEnd).isGreaterThan(-1)

 val moveMatch = Regex("(?m)^[ \\t]*replaceAtomically\\(tmp, targetFile\\)")
 .find(source, useBlockEnd)
 assertWithMessage(
 "replaceAtomically(tmp, targetFile) 의 실제 호출(라인 선두, 주석·인용문 제외)을" +
 " 찾지 못했다"
 ).that(moveMatch).isNotNull()
 val moveCall = moveMatch!!.range.first

 assertWithMessage("os.fd.sync() 가 use 블록 시작보다 앞에 있다 — 블록 밖에서는 FD 가 열려있지 않다")
 .that(fdSync).isGreaterThan(useBlockStart)
 assertWithMessage("os.fd.sync() 가 writer(os) 호출보다 앞에 있다 — writer 가 바이트를 전량 내려보내기 전에 sync 되면 무의미하다")
 .that(fdSync).isGreaterThan(writerCall)
 assertWithMessage("os.fd.sync() 가 use 블록이 닫히기 전(자동 close 전)에 없다 — 블록 밖 sync 는 이미 close 된 FD 에 대한 호출이라 무의미하다")
 .that(fdSync).isLessThan(useBlockEnd)
 assertWithMessage("os.fd.sync() 가 replaceAtomically 호출보다 뒤에 있다 — rename 전 내용 내구성 확정이라는 순서 계약(ADR-0047) 위반")
 .that(moveCall).isGreaterThan(fdSync)
 }

 // -----------------------------------------------------------------
 // 쓰기 · 동기화 단계 실패의 분류 (ADR-0190)
 //   writer 가 던진 표준 입출력 예외는 원형으로 새지 않고, 공간 부족이면
 //   FileOperationException.NoSpace, 그 밖이면 FileOperationException.Failed 으로 분류된다.
 // -----------------------------------------------------------------

 /**
 * 전제 — Robolectric 의 errno 상수는 실기기 값(ENOSPC = 28)과 다르지만 0 이 아니고 서로 다르다.
 * 아래 errno 갈래 가드는 이 상수를 그대로 써서 만든 [ErrnoException] 으로 판별력을 얻는다
 * (상수가 0 이거나 같으면 ENOSPC · EIO 대조가 무의미해진다).
 */
 @Test
 fun osConstants_errnoValues_nonZeroAndDistinct() {
 println("OsConstants ENOSPC=${OsConstants.ENOSPC} EDQUOT=${OsConstants.EDQUOT} EIO=${OsConstants.EIO}")
 assertThat(OsConstants.ENOSPC).isNotEqualTo(0)
 assertThat(OsConstants.EDQUOT).isNotEqualTo(0)
 assertThat(OsConstants.EIO).isNotEqualTo(0)
 assertThat(setOf(OsConstants.ENOSPC, OsConstants.EDQUOT, OsConstants.EIO)).hasSize(3)
 }

 /** G-W1: errno 가 ENOSPC 인 쓰기 실패 → FileOperationException.NoSpace, 목적지 미생성 · tmp 정리 */
 @Test
 fun writeAtomic_writerThrowsErrnoNoSpace_classifiedAsNoSpace() = runTest {
 val target = File(filesWorkDir, "nospace.typen")
 val original = java.io.IOException("write failed", ErrnoException("write", OsConstants.ENOSPC))

 val thrown = captureWriteFailure(target) { throw original }

 assertThat(thrown).isInstanceOf(FileOperationException.NoSpace::class.java)
 assertThat(causeChain(thrown).map { it.message }).contains("write failed")
 assertThat(target.exists()).isFalse()
 assertThat(remainingTmpFiles()).isEmpty()
 }

 /** G-W1 대조 leg: errno 가 EIO 인 쓰기 실패 → FileOperationException.Failed (errno 갈래의 판별력) */
 @Test
 fun writeAtomic_writerThrowsErrnoIo_classifiedAsFailed() = runTest {
 val target = File(filesWorkDir, "eio.typen")

 val thrown = captureWriteFailure(target) {
 throw java.io.IOException("write failed", ErrnoException("write", OsConstants.EIO))
 }

 assertThat(thrown).isInstanceOf(FileOperationException.Failed::class.java)
 assertThat(target.exists()).isFalse()
 }

 /** G-W2: errno 원인 없이 메시지 토큰만 있는 공간 부족 → FileOperationException.NoSpace */
 @Test
 fun writeAtomic_writerThrowsNoSpaceMessageToken_classifiedAsNoSpace() = runTest {
 val target = File(filesWorkDir, "token.typen")

 val thrown = captureWriteFailure(target) {
 throw java.io.IOException("write failed: ENOSPC (No space left on device)")
 }

 assertThat(thrown).isInstanceOf(FileOperationException.NoSpace::class.java)
 assertThat(target.exists()).isFalse()
 }

 /** G-W3: 공간 부족이 아닌 쓰기 실패 → FileOperationException.Failed, 원인 보존 */
 @Test
 fun writeAtomic_writerThrowsPlainIoException_classifiedAsFailedPreservingCause() = runTest {
 val target = File(filesWorkDir, "plain.typen")

 val thrown = captureWriteFailure(target) { throw java.io.IOException("disk error") }

 assertThat(thrown).isInstanceOf(FileOperationException.Failed::class.java)
 assertThat(causeChain(thrown).map { it.message }).contains("disk error")
 assertThat(target.exists()).isFalse()
 assertThat(remainingTmpFiles()).isEmpty()
 }

 /** G-W3 대조 leg: 이동 단계 실패(목적지가 비어 있지 않은 디렉터리) → FileOperationException.Failed */
 @Test
 fun writeAtomic_moveFails_classifiedAsFailed() = runTest {
 val target = File(filesWorkDir, "occupied").apply { mkdirs() }
 File(target, "child").writeText("x")

 val thrown = captureWriteFailure(target) { os -> os.write("content".toByteArray(Charsets.UTF_8)) }

 assertThat(thrown).isInstanceOf(FileOperationException.Failed::class.java)
 assertThat(remainingTmpFiles()).isEmpty()
 }

 // -----------------------------------------------------------------
 // M1 · M2: moveReplacing — 목적지 원자 교체
 // -----------------------------------------------------------------

 /** M1: 기존 목적지를 원본 내용으로 교체하고 원본 자리는 비운다 */
 @Test
 fun moveReplacing_replacesExistingTargetAndConsumesSource() = runTest {
 val src = File(workDir, "thumb.tmp").apply { writeText("new") }
 val dst = File(workDir, "thumb.webp").apply { writeText("old") }

 realFileManager.moveReplacing(src, dst)

 assertThat(dst.readText()).isEqualTo("new")
 assertThat(src.exists()).isFalse()
 }

 /** M2 (M1 의 대조): 목적지가 비어 있지 않은 디렉터리면 이동 실패 → FileOperationException.Failed, 원인 보존 · 원본 유지 */
 @Test
 fun moveReplacing_targetIsNonEmptyDirectory_failedPreservingCause() = runTest {
 val src = File(workDir, "thumb.tmp").apply { writeText("new") }
 val dst = File(workDir, "occupied").apply { mkdirs() }
 File(dst, "child").writeText("x")

 var thrown: Throwable? = null
 try {
 realFileManager.moveReplacing(src, dst)
 } catch (e: Throwable) {
 thrown = e
 }

 assertThat(thrown).isInstanceOf(FileOperationException.Failed::class.java)
 assertThat(causeChain(thrown!!).drop(1).any { it is java.io.IOException }).isTrue()
 assertThat(src.readText()).isEqualTo("new")
 }

 private suspend fun captureWriteFailure(target: File, writer: (OutputStream) -> Unit): Throwable {
 var thrown: Throwable? = null
 try {
 realFileManager.writeAtomic(target.absolutePath, writer)
 } catch (e: Throwable) {
 thrown = e
 }
 assertWithMessage("writeAtomic 이 실패하지 않았다").that(thrown).isNotNull()
 return thrown!!
 }

 private fun causeChain(throwable: Throwable): List<Throwable> =
 generateSequence(throwable) { it.cause?.takeIf { cause -> cause !== it } }.take(8).toList()

 private fun remainingTmpFiles(): List<File> =
 File(realContext.cacheDir, "typen-tmp").listFiles()?.filter { it.extension == "tmp" }.orEmpty()

 // -----------------------------------------------------------------
 // 헬퍼
 // -----------------------------------------------------------------

 /**
 * 코루틴이 예외를 재포장할 수 있으므로 cause chain의 가장 깊은 메시지를 추출합니다.
 *
 * 예: throw RuntimeException("foo")가 코루틴 머신에 의해 새 RuntimeException("foo")로 다시 던져질 때,
 * 인스턴스는 다르지만 메시지는 동일하므로 메시지 기반 검증이 안전합니다.
 */
 private fun findRootCauseMessage(throwable: Throwable): String? {
 var current: Throwable? = throwable
 var message: String? = throwable.message
 while (current?.cause != null && current.cause !== current) {
 current = current.cause
 current?.message?.let { message = it }
 }
 return message
 }

 private companion object {
 /**
 * LFM-AT-7 의 관측 하한 래치 대기 제한 시간. 정상 경로에서는 즉시 열리고 시간 초과는
 * reader 스레드 스케줄 지연에서만 나므로 넉넉히 잡는다 — 두 대기의 합(10초)이
 * `runTest` 기본 제한 시간(60초) 안에 있어야 래치 메시지가 `runTest` 시간 초과에 가려지지 않는다.
 */
 private const val OBSERVE_AWAIT_MS = 5_000L

 private const val LOCAL_FILE_MANAGER_SOURCE_PATH =
 "src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt"
 }
}
