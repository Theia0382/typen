package com.starpiece.docunote.domain.preferences

/**
 * 최근 사용 색 목록의 갱신·정규화 규칙을 정의하는 순수 정책이다. Android·코루틴 의존이 없으며,
 * 데이터 계층은 읽기-수정-쓰기 트랜잭션 안에서 이 정책을 호출하기만 한다 — 중복 제거·최신
 * 우선·상한·RGB 정규화 규칙의 유일한 정의처다.
 */
object RecentColorPolicy {

    /** 최근 사용 색 목록의 저장 상한이자 표시 상한. */
    const val CAPACITY: Int = 6

    /**
     * [rgb] 를 목록 맨 앞에 놓고 [current] 에서 같은 RGB 값(정규화 후)을 제거한 뒤 앞에서
     * [CAPACITY] 개까지만 남긴다. [rgb] 는 알파를 포함해 전달돼도 무방하며 RGB 로 정규화된다.
     */
    fun record(current: List<Int>, rgb: Int): List<Int> {
        val normalizedRgb = rgb and RGB_MASK
        val withoutDuplicate = normalize(current).filter { it != normalizedRgb }
        return (listOf(normalizedRgb) + withoutDuplicate).take(CAPACITY)
    }

    /**
     * [stored] 의 각 원소를 RGB 로 정규화하고 첫 등장을 우선해 중복을 제거한 뒤 앞에서
     * [CAPACITY] 개까지만 남긴다.
     */
    fun normalize(stored: List<Int>): List<Int> {
        val deduplicated = LinkedHashSet<Int>()
        for (value in stored) {
            deduplicated.add(value and RGB_MASK)
        }
        return deduplicated.take(CAPACITY)
    }

    private const val RGB_MASK: Int = 0x00FFFFFF
}
