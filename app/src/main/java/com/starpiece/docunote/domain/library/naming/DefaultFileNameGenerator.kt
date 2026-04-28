package com.starpiece.docunote.domain.library.naming

/**
 * 라이브러리 항목의 기본 표시명 생성 인터페이스 (DOCUNOTE-137, D5).
 *
 * # 책임 (SRP)
 *
 * - displayName 미지정 시 사용자에게 노출할 자연스러운 기본명 생성
 * - 이미 존재하는 displayName 들과의 충돌 회피 (disambiguation)
 *
 * # 본 이슈 도입 배경
 *
 * DOCUNOTE-127 deferred #3 — 당시 EditorActivity 와 LocalFileManager 에 분산되어 있던
 * 표시명 정책을 도메인 레이어로 통합. DOCUNOTE-134 의
 * [com.starpiece.docunote.data.library.LocalLibraryRepository] 의 private 헬퍼
 * `deriveDefaultDisplayName` (`"Untitled-${id.take(8)}"`) 를 본 인터페이스에 위임하여
 * 사용자 친화적 표시 (`"새 문서"`, `"새 문서 (2)"`) 로 개선.
 *
 * # YAGNI
 *
 * 다국어 / 사용자 지정 prefix 지원은 미도입. 향후 사용자 설정 (Phase 3+) 도입 시 확장.
 *
 * # DI
 *
 * Koin `dataModule` 에서 [DefaultFileNameGeneratorImpl] 로 바인딩됩니다 (A5).
 * 도메인 인터페이스이지만 데이터 영속화 흐름의 보조 헬퍼로
 * [com.starpiece.docunote.data.library.LocalLibraryRepository] 와 함께 묶어 등록합니다.
 *
 * @see DefaultFileNameGeneratorImpl
 * @see com.starpiece.docunote.data.library.LocalLibraryRepository.createDocument
 */
interface DefaultFileNameGenerator {
    /**
     * 기본 표시명을 생성한다.
     *
     * @param existingNames 현재 라이브러리에 존재하는 displayName 컬렉션 (충돌 회피용 스냅샷)
     * @return 충돌하지 않는 기본 표시명
     */
    fun generateDefault(existingNames: Collection<String>): String
}

/**
 * [DefaultFileNameGenerator] 의 기본 구현.
 *
 * # 정책
 *
 * 1. base = `"새 문서"` 가 미사용 시 base 반환
 * 2. 충돌 시 `"새 문서 (2)"`, `"새 문서 (3)"` ... 순차 증가
 *
 * # 동시성
 *
 * 본 구현은 stateless 이며 호출자 ([com.starpiece.docunote.data.library.LocalLibraryRepository])
 * 가 mutex 내부에서 호출하므로 race 가드 불필요 (단일 사용자 가정).
 *
 * # 테스트 시나리오 (DOCUNOTE-137, DFG-1~5)
 *
 * - DFG-1: 빈 컬렉션 → "새 문서"
 * - DFG-2: "새 문서" 만 존재 → "새 문서 (2)"
 * - DFG-3: "새 문서", "새 문서 (2)" 존재 → "새 문서 (3)"
 * - DFG-4: "새 문서 (2)" 만 존재 (gap) → "새 문서" (base 가 비었으므로)
 * - DFG-5: 전혀 다른 이름 ("Untitled") 만 존재 → "새 문서"
 */
class DefaultFileNameGeneratorImpl : DefaultFileNameGenerator {

    override fun generateDefault(existingNames: Collection<String>): String {
        val nameSet = existingNames.toHashSet()
        if (BASE !in nameSet) return BASE
        var i = 2
        while ("$BASE ($i)" in nameSet) i++
        return "$BASE ($i)"
    }

    companion object {
        /** 기본 표시명 base. 한국어 사용자를 위한 자연스러운 prefix. */
        private const val BASE: String = "새 문서"
    }
}
