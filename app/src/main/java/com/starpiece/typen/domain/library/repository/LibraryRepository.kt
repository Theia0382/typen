package com.starpiece.typen.domain.library.repository

import com.starpiece.typen.core.document.body.BodyStore
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.domain.library.model.LibraryItem
import kotlinx.coroutines.flow.Flow
import java.io.InputStream
import java.io.OutputStream

/**
 * 라이브러리 항목 컬렉션 추상화
 *
 * 다중 문서 패러다임의 핵심 인터페이스. [LibraryItem]의 CRUD를 제공하며,
 * 단일 Document I/O는 [com.starpiece.typen.core.document.repository.DocumentRepository]에 위임한다.
 *
 *
 * 본 interface 는 Android Framework (`android.net.Uri` 등) 에 의존하지 않는다.
 * Import / Export 는 Java 표준 [java.io.InputStream] / [java.io.OutputStream] 만 수신하며,
 * SAF Uri ↔ stream 변환 ([android.content.ContentResolver.openInputStream] /
 * [android.content.ContentResolver.openOutputStream]) 책임은 호출자인 Presentation Layer 의 SAF 결선
 * 컴포넌트(`SafDocumentTransfers`)가 부담한다 — PdfExporter 패턴 일관.
 *
 * 이를 통해 Domain Layer 는 Platform-agnostic 으로 유지되며 (KMP 친화), Android Uri 의존성은
 * Presentation Layer(선택기 결과를 넘기는 화면 · 외부 열기를 받는 Activity · SAF 결선 컴포넌트)에만 한정된다.
 *
 * # Threading
 *
 * 모든 변경 메서드는 `suspend`로 정의되며, 구현체는 [kotlinx.coroutines.sync.Mutex]로 직렬화한다.
 * 단일 사용자 가정.
 *
 * # 취소
 *
 * 연산은 코루틴 취소를 실패 값(`false` · `null`)이나 문서 예외로 바꾸지 않고 `CancellationException`
 * 으로 전파한다. 변경 연산([createDocument] · [delete] · [rename] · [importFromStream])은 첫 영속 쓰기
 * (본문 파일 저장 · 삭제 · 복사)부터 인덱스 저장까지를 취소와 무관하게 끝까지 하고, 취소는 그 뒤에
 * 전파한다 — 본문 파일 · 목록 · 인덱스가 서로 어긋난 채 남지 않는다. 첫 영속 쓰기 전에 요청된 취소는
 * 아무것도 쓰지 않고 전파한다(ADR-0191).
 *
 * # 라이프사이클
 *
 * 구현체는 `library_index.json` 으로 영속화한다 — [kotlinx.coroutines.flow.MutableStateFlow]
 * 는 그 인덱스를 올린 인메모리 캐시이며, 앱 재시작 시 그 파일에서 다시 로드한다.
 *
 * @see LibraryItem
 * @see com.starpiece.typen.core.document.repository.DocumentRepository
 */
interface LibraryRepository {

    /**
     * 라이브러리 항목 목록을 [Flow]로 관찰한다.
     *
     * Compose의 `collectAsState()`로 자연스럽게 구독 가능하다.
     *
     * - `library_index.json` 에서 로드한 [kotlinx.coroutines.flow.MutableStateFlow] 기반
     *
     * @return 항목 목록을 emit하는 hot flow (구독 즉시 현재 값 emit)
     */
    fun observeAll(): Flow<List<LibraryItem>>

    /**
     * 첫 로드(인덱스 로드 · 자가 복구)가 끝날 때까지 기다린다. 이미 끝났으면 바로 돌아온다.
     *
     * [observeAll] 은 첫 로드가 끝나기 전에도 빈 목록을 방출하므로, 화면이 "아직 불러오는 중" 과 "문서가 없음" 을
     * 구분하려면 이 대기가 끝난 뒤의 목록을 본다. 취소는 전파한다.
     */
    suspend fun awaitLoaded()

    /**
     * 단일 항목을 ID로 조회한다.
     *
     * `EditorScreenHost`가 `itemId`로 `sourceUri`를 얻기 위해 사용한다.
     *
     * @param itemId [LibraryItem.id] (UUID)
     * @return 항목이 없으면 `null`
     */
    suspend fun get(itemId: String): LibraryItem?

    /**
     * 새 문서를 생성한다.
     *
     * 빈 `.typen` 파일을 즉시 디스크에 작성하고 [LibraryItem]을 발급한다.
     * 호출 측은 반환된 `item.id`로 즉시 `editor/{itemId}`에 navigate할 수 있다.
     *
     * @param displayName 사용자 표시 이름. `null`이면 기존 표시명과 겹치지 않는 기본 표시명
     *   (`새 문서`, 겹치면 `새 문서 (2)` · `새 문서 (3)` …)을
     *   [com.starpiece.typen.domain.library.naming.DefaultFileNameGenerator] 가 만든다.
     * @return 생성된 [LibraryItem] (id 발급 완료, sourceUri에 빈 파일 존재 보장)
     * @throws com.starpiece.typen.core.document.exception.DocumentException 파일 쓰기 실패 등
     */
    suspend fun createDocument(displayName: String? = null): LibraryItem

    /**
     * 항목을 삭제한다.
     *
     * - `.typen` 파일 + 인덱스 항목을 제거하고, 이어서 디스크·메모리 썸네일과 저장 실패
     *   마커·복구 스냅샷 사이드카도 함께 정리한다
     *
     * 멱등성: 파일이 이미 디스크에서 사라진 경우에도 인덱스만 정리하고 `true`를 반환한다.
     * 인덱스에서도 항목을 찾지 못한 경우에만 `false`를 반환한다.
     *
     * @param itemId 삭제할 항목 ID
     * @return 삭제 성공 시 `true`, 항목이 인덱스에 없으면 `false`
     */
    suspend fun delete(itemId: String): Boolean

    /**
     * 항목 표시 이름을 변경한다.
     *
     * 파일명/`sourceUri`는 불변이며, `displayName` + `modifiedAt`만 갱신한다.
     *
     * @param itemId 변경할 항목 ID
     * @param newName 새 표시 이름 (공백 허용 X)
     * @return 변경 성공 시 `true`, 항목이 없거나 본문 로드 · 재기록이 실패하면 `false`. 취소는
     *   `false` 가 아니라 `CancellationException` 으로 전파한다(클래스 KDoc "취소")
     */
    suspend fun rename(itemId: String, newName: String): Boolean

    /**
     * Editor 흐름의 자동/수동 저장 직후 호출 — 문서 본문을 `.typen` 에 영속화하고 항목 수정 시각 ·
     * 크기를 반영한 뒤, 썸네일 재생성을 시작한다.
     *
     * # 동작
     *
     * 1. [itemId] 로 인덱스 항목 조회 (부재 시 본문 write 생략 — 저장 도중 삭제된 항목, [SaveDocumentOutcome.TARGET_ABSENT] 반환)
     * 2. 쓰는 문서의 표시명을 항목 표시명으로 맞춘 뒤(manifest 표시명 = 항목 표시명) 항목의 `sourceUri` 로
     *    [com.starpiece.typen.core.document.repository.DocumentRepository.saveDocument] 위임
     *    ([com.starpiece.typen.core.document.validation.DocumentValidator] 검증 + atomic write 내부 봉인 — SHA-256/atomic 보존)
     * 3. 항목 `modifiedAt`(그 시각, `createdAt` 이상) · `fileSize` 를 갱신하고 인덱스를 저장
     * 4. 백그라운드 썸네일 재생성 시작 — 완료되면 인덱스 `thumbnailUpdatedAt` 만 갱신
     *
     * 1~3 은 저장소의 다른 변경 연산(생성 · 삭제 · 이름 변경 · Import)과 직렬화된다 — 같은 항목의 본문을
     * 쓰는 연산이 겹치지 않는다. 본문 write (await) 가 썸네일 생성 시작보다 선행 완료되므로, 썸네일 생성
     * 성공/실패와 무관하게 본문은 디스크에 영속화된다.
     *
     * `modifiedAt` 은 [SaveDocumentOutcome.SAVED] 로 끝날 때만 갱신한다 — 예외 · 취소 ·
     * [SaveDocumentOutcome.TARGET_ABSENT] 이면 바꾸지 않는다(ADR-0150 · Library Spec §3.1).
     *
     * Editor save 경로의 단일 진입점이다.
     *
     * 예외 없는 정상 복귀가 곧 본문 write 수행을 뜻하지 않는다 — 반환값
     * [SaveDocumentOutcome] 이 실제로 write 가 이루어졌는지([SaveDocumentOutcome.SAVED])
     * 대상 부재로 건너뛰었는지([SaveDocumentOutcome.TARGET_ABSENT])를 호출자에게 구분해
     * 전달한다.
     *
     * @param itemId 저장 대상 항목 ID
     * @param document 저장할 [Document] 인스턴스 (전체 본문)
     * @param bodies [document] 와 한 쌍인 편집 세션 본문 저장소의 보유 — 원본 출처(메모리 원본은 부호화, 옛 컨테이너 원본은
     *   옮겨 쓰기)다. 쓰기 전에 [document] 가 참조하지 않지만 아직 쥐어진 컨테이너 원본을 메모리에 고정하고(교체되면 다시 읽을
     *   곳이 없다), 교체를 마치면 이 저장소를 새 파일에 다시 묶는다. 썸네일 재생성은 이 저장소의 보유를 하나 더 받아 쓰고 끝나면
     *   놓는다 — [bodies] 자체는 호출자가 닫는다
     * @return 본문 write 수행 여부를 나타내는 [SaveDocumentOutcome]
     */
    suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore): SaveDocumentOutcome

    /**
     * 외부 [InputStream] 의 `.typen` 데이터를 라이브러리에 Import 합니다.
     *
     * 본 메서드는 [java.io.InputStream] 만 수신합니다. SAF Uri →
     * [android.content.ContentResolver.openInputStream] 변환은 호출자 (Presentation Layer
     * SAF 결선 컴포넌트) 의 책임입니다. `displayName` 도 호출자가 SAF 메타데이터
     * (예: [android.provider.OpenableColumns.DISPLAY_NAME]) 에서 추출하여 전달합니다.
     *
     * # 동작
     *
     * 1. [input] 을 cacheDir 의 tmp 파일로 복사 — 앞부분이 `.typen` 이 아니면 나머지를 읽지 않고 거부
     * 2. ZIP 검사 게이트 — 두 ZIP 해석(로컬 헤더 · 중앙 디렉터리)의 대조, 선언 크기 정직성, 같은 이름 항목, 앱이 메모리에
     *    올릴 수 없는 크기(기술 상한)
     * 3. 열기 — manifest · 판(2.x · 3.x) · 구조 · 관계 불변식 검사
     * 4. 본문 선검증 — 전 원본을 읽어 체크섬 대조
     * 5. 새 항목 UUID 발급 (항상 새 ID — 파일 안의 문서 id 와 무관하다)
     * 6. 열린 문서를 내부 baseDir 의 `{newId}.typen` 에 현행 형식으로 다시 써서 등재 — 판과 무관하다(옛 판 문서는 이때 현행 형식이
     *    된다). manifest 표시명은 항목 표시명
     * 7. fileSize 측정 + 인덱스 추가
     * 8. 백그라운드 썸네일 생성 트리거
     *
     * 1~4 단계(거부)는 모두 6 단계(첫 영속 쓰기) 이전에 위치한다 — 거부된 Import 는 내부
     * baseDir 에 아무것도 쓰지 않는다. 가져온 파일과 라이브러리 파일(그리고 그 파일의 `.typen` 내보내기)은 내용이 같고 바이트는
     * 다를 수 있다.
     *
     * # displayName 우선순위
     *
     * - [displayName] 이 non-null 이면 그 값을 사용 (SAF 메타데이터 반영)
     * - null 이면 문서 metadata 의 표시명 사용 (.typen 자체 메타데이터 폴백 — manifest 표시명의 원본) — 그것도 비었거나
     *   공백뿐이면 기존 표시명과 겹치지 않는 기본 표시명
     *
     * # 자원 관리
     *
     * 호출자가 [input] 의 close 책임을 가집니다 (use 블록 권장). 본 메서드는 stream 을
     * 끝까지 read 하지만(앞부분이 `.typen` 이 아니면 거기서 멈춘다) close 는 하지 않습니다 — 호출자의 use 블록에 위임.
     *
     * # 외부 URI 권한
     *
     * `takePersistableUriPermission` 미사용 — 본 메서드는 콘텐츠를 내부로 복사하는 패턴이므로
     * SAF transient 권한 (Activity 결과 시점에서 단발 read) 으로 충분합니다.
     *
     * # 예외 정책
     *
     * - .typen 형식이 아님 (앞부분 · magic 판정) →
     *   [com.starpiece.typen.core.document.exception.InvalidTypenFormatException]
     * - ZIP 손상 · 두 ZIP 해석의 불일치 · 같은 이름 항목 · 본문 항목 손상 →
     *   [com.starpiece.typen.core.document.exception.CorruptedContainerException]
     * - 앱이 메모리에 올릴 수 없는 크기(기술 상한 초과) →
     *   [com.starpiece.typen.core.document.exception.InputTooLargeException]
     * - 열기 실패 → 문서 저장소의 로드 예외 그대로. 현행 로드는 manifest 누락 · 형식 버전 비호환 ·
     *   역직렬화 실패 · 문서 검증 위반을
     *   [com.starpiece.typen.core.document.exception.DeserializationException] 으로 감싸 원인
     *   사슬에 담는다 — [com.starpiece.typen.core.document.exception.UnsupportedFormatVersionException]
     *   · [com.starpiece.typen.core.document.exception.InvalidDocumentException] 이 이 메서드에서
     *   직접 던져지지 않는다
     * - 공간 부족 → [com.starpiece.typen.core.document.exception.InsufficientStorageException] (스테이징 복사 · 본문 읽기 · 등재 쓰기)
     * - I/O 실패 → 입력 읽기는 `java.io.IOException`, 스테이징 쓰기 · 본문 읽기 · 등재 쓰기는
     *   [com.starpiece.typen.core.document.exception.IOException]
     *
     * @param input 외부 .typen 의 [InputStream] (호출자 close 책임)
     * @param displayName SAF 메타데이터에서 추출한 표시 이름 (null 시 위 "# displayName 우선순위")
     * @return Import 된 [LibraryItem] (id 발급 완료, 내부 파일 존재 보장, fileSize 채워짐)
     * @throws com.starpiece.typen.core.document.exception.InvalidTypenFormatException
     *   .typen 형식이 아님 (앞부분 · magic 판정)
     * @throws com.starpiece.typen.core.document.exception.CorruptedContainerException
     *   ZIP 손상 · 두 ZIP 해석의 불일치 · 같은 이름 항목 · 본문 항목 손상
     * @throws com.starpiece.typen.core.document.exception.InputTooLargeException
     *   앱이 메모리에 올릴 수 없는 크기(기술 상한 초과)
     * @throws com.starpiece.typen.core.document.exception.DeserializationException
     *   열기 실패 — manifest 누락, 역직렬화 실패, 형식 버전(manifest `formatVersion`) Major 불일치,
     *   문서 검증 위반을 모두 이 예외의 원인 사슬로 전달한다
     * @throws java.io.IOException 입력 스트림 읽기 실패
     * @throws com.starpiece.typen.core.document.exception.IOException 스테이징 쓰기 · 본문 읽기 · 등재 쓰기의 I/O 실패
     * @throws com.starpiece.typen.core.document.exception.InsufficientStorageException 스테이징 복사 · 본문 읽기 · 등재 쓰기가
     *   저장 공간 부족으로 실패
     */
    suspend fun importFromStream(input: InputStream, displayName: String? = null): LibraryItem

    /**
     * 라이브러리 항목을 외부 [OutputStream] 으로 Export 합니다.
     *
     * 본 메서드는 [java.io.OutputStream] 만 수신합니다. SAF Uri →
     * [android.content.ContentResolver.openOutputStream] 변환은 호출자 (Presentation Layer
     * SAF 결선 컴포넌트) 의 책임입니다.
     *
     * # 동작
     *
     * 내부 .typen 파일을 [output] 으로 byte stream 복사합니다 (이미 ZIP 이므로 추가 인코딩 불필요).
     * 원본 [LibraryItem] 은 변경되지 않으며, sourceUri 는 항상 내부 baseDir 을 유지합니다.
     *
     * # 자원 관리
     *
     * 호출자가 [output] 의 close 책임을 가집니다 (use 블록 권장). 본 메서드는 [java.io.OutputStream.flush]
     * 까지 호출한 뒤 반환합니다 — 호출자의 use 블록이 close 시점에 SAF flush 를 보장합니다.
     *
     * # 비원자 복사
     *
     * 본 메서드는 단순 byte copy 다 — 목적지 [OutputStream] 에 대한 원자적 교체를 제공하지
     * 않는다. 복사 도중 실패하면 SAF 대상 파일에 부분 내용이 남을 수 있고, 본 메서드는 그
     * 대상 파일을 정리하지 않는다.
     *
     * # 예외 정책
     *
     * 본 메서드는 실패를 예외로 전파하지 않습니다. 실패 시 false 를 반환하며 호출자 (SAF 결선 컴포넌트) 가
     * 대상을 처분하고 결과 알림 포트로 안내합니다. 상세 원인은 Logcat 의 stack trace 로 확인 가능합니다. 취소는 실패가 아니라
     * `CancellationException` 으로 전파합니다(클래스 KDoc "취소").
     *
     * @param itemId Export 대상 항목 ID
     * @param output 외부 .typen 의 [OutputStream] (호출자 close 책임)
     * @return 성공 시 `true`, 실패 (항목 부재 / I/O 실패) 시 `false`. 취소는 `false` 가 아니라
     *   `CancellationException` 으로 전파한다
     */
    suspend fun exportToStream(itemId: String, output: OutputStream): Boolean

    /**
     * 라이브러리 항목을 PDF 로 외부 [OutputStream] 에 Export 합니다.
     *
     * 본 메서드는 [java.io.OutputStream] 만 수신합니다. SAF Uri →
     * [android.content.ContentResolver.openOutputStream] 변환은 호출자 (Presentation Layer
     * SAF 결선 컴포넌트) 의 책임입니다 — PdfExporter 패턴 일관.
     *
     * # 동작
     *
     * 1. itemId 로 인덱스 조회 + .typen 열기 — 문서 값과 그 본문 저장소
     *    ([com.starpiece.typen.core.document.repository.DocumentRepository.openDocument])
     * 2. [com.starpiece.typen.domain.export.PdfExporter.export] 위임 (벡터 PDF 출력, 끝나면 열기를 닫는다)
     * 3. 성공 시 `true`, 실패 시 `false` (실패는 예외로 전파하지 않는다 — 취소는 전파)
     *
     * # [exportToStream] (.typen) 와의 차이
     *
     * - [exportToStream]: .typen 바이트 스트림 복사 (zero-cost, ZIP 이미 압축됨)
     * - 본 메서드: .typen → Document → PDF 변환 (벡터 렌더링 비용 발생)
     *
     * # 자원 관리
     *
     * 호출자가 [output] 의 close 책임을 가집니다 (use 블록 권장).
     *
     * # 외부 URI 권한
     *
     * `takePersistableUriPermission` 미사용 — Activity 결과 시점 단발 write SAF transient
     * 권한으로 충분합니다.
     *
     * # 예외 정책
     *
     * 본 메서드는 실패를 예외로 전파하지 않습니다. 실패 (항목 부재 / .typen 손상 / PDF 변환 실패 /
     * I/O 실패) 시 false 반환 — 호출자 (SAF 결선 컴포넌트) 가 대상을 처분하고 결과 알림 포트로 안내합니다. 취소는 실패가 아니라
     * `CancellationException` 으로 전파합니다(클래스 KDoc "취소").
     *
     * @param itemId Export 대상 항목 ID
     * @param output 외부 PDF 의 [OutputStream] (호출자 close 책임)
     * @return 성공 시 `true`, 실패 시 `false`. 취소는 `false` 가 아니라 `CancellationException` 으로
     *   전파한다
     */
    suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean

    /**
     * 문서의 썸네일 파일을 보장한다 — 유효 파일이 있으면 그 절대 경로를, 없으면 생성 후 경로를
     * 반환한다. 생성 실패(문서 로드 실패 / 렌더 실패) 시 `null`. 진행 중인 백그라운드 생성이
     * 있으면 그 완료를 기다린 뒤 판정한다 (단일-flight — 동일 항목에 대한 중복 렌더를 만들지
     * 않는다).
     *
     * # 경로 규약
     *
     * 본 반환값은 **절대 경로**다 — 호출자가 곧바로 `BitmapFactory.decodeFile` 에 넘기는 1회성
     * 소비다. 썸네일 경로는 항목 필드로 영속하지 않으며, 호출자도 반환된 경로를 저장하지 않는다.
     *
     * # stream 이 아니라 경로를 반환하는 근거
     *
     * 본 인터페이스는 Import/Export 를 [java.io.InputStream]/[java.io.OutputStream] 으로만
     * 받아 플랫폼 결합을 밖으로 미는 정책을 KDoc SSoT 로 선언한다. 썸네일은 그 예외로 경로를
     * 반환한다 — 소비처가 `BitmapFactory.decodeFile`(파일 경로 API)이며, stream 반환은 디코드
     * 전 전량 메모리 적재를 강제해 LRU 캐시 정책과 충돌한다.
     *
     * @param itemId 대상 항목 ID
     * @return 유효한 썸네일 파일의 절대 경로, 또는 생성 불가 시 `null`
     */
    suspend fun ensureThumbnail(itemId: String): String?
}
