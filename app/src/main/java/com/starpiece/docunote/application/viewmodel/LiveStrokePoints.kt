package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.domain.handwriting.model.StrokePoint

/**
 * 진행 중 획의 점 목록 — 덧붙이기 전용 공유 저장소의 앞 [size] 개를 보는 읽기 전용 목록.
 *
 * 한 획이 그려지는 동안 점은 프레임마다 하나씩 뒤에만 붙는다. 매번 목록 전체를 복사하면 점 n 개짜리 획에
 * 누적 n(n+1)/2 번 복사가 일어나므로, 저장소 배열 하나를 키워 가며 쓰고 각 상태에는 "앞 n 개" 를 보는 목록을
 * 싣는다. 이미 내보낸 목록이 보는 칸은 다시 쓰지 않으므로 그 목록은 불변이다. 저장소의 마지막 칸 다음에만 쓴다.
 * 저장소가 가득 차면 두 배 용량의 새 저장소로 복사하고, 이미 더 긴 목록이 저장소를 이어 쓴 뒤 짧은 목록에
 * [plus] 하면 앞 [size] 칸을 새 저장소로 복사한다(가지치기 — 쓰는 쪽은 입력 어댑터 하나라 생산 경로에서는
 * 일어나지 않는다). 어느 경우든 기존 목록은 자기 저장소 배열을 계속 본다.
 *
 * 같음은 [List] 계약 그대로다 — 크기를 먼저 비교하므로 점이 하나 늘어난 목록과는 O(1) 로 다르다.
 *
 * 스레드: 쓰기([plus])는 한 스레드에서만. 읽기는 내보낸 목록이 보는 칸만 읽고 그 칸과 배열 참조는 내보낸 뒤
 * 바뀌지 않으므로 어느 스레드에서든 안전하다 — 단 목록을 다른 스레드로 넘기는 쪽이 happens-before 를 만든다
 * (StateFlow 가 그 역할).
 */
internal class LiveStrokePoints private constructor(
    private val storage: Storage,
    override val size: Int
) : AbstractList<StrokePoint>(), RandomAccess {

    /** 배열 참조는 바뀌지 않는다 — 용량이 차면 새 [Storage] 를 만든다. [filled] 는 쓰는 스레드만 읽고 쓴다. */
    private class Storage(val array: Array<StrokePoint?>, var filled: Int)

    override fun get(index: Int): StrokePoint {
        if (index < 0 || index >= size) {
            throw IndexOutOfBoundsException("index=$index, size=$size")
        }
        return storage.array[index]!!
    }

    /** [point] 를 뒤에 붙인 새 목록. 이 목록은 바뀌지 않는다. 분할 상환 O(1). */
    operator fun plus(point: StrokePoint): LiveStrokePoints {
        if (size == storage.filled && size < storage.array.size) {
            // 아무 목록도 보지 않는 다음 칸에 쓴다.
            storage.array[size] = point
            storage.filled = size + 1
            return LiveStrokePoints(storage, size + 1)
        }
        // 저장소가 가득 찼거나(두 배 용량) 이 목록보다 긴 목록이 이미 이어 썼다(가지치기) — 앞 size 칸을 새 저장소로.
        val capacity = if (size == storage.filled) storage.array.size * 2 else maxOf(INITIAL_CAPACITY, size * 2)
        val array = storage.array.copyOf(capacity)
        array.fill(null, size, capacity)
        array[size] = point
        return LiveStrokePoints(Storage(array, size + 1), size + 1)
    }

    /** 문서에 넣을 정확한 크기의 새 목록 — 저장소(여분 용량)를 문서가 공유하지 않게 한다. */
    fun toCommittedList(): List<StrokePoint> = ArrayList(this)

    companion object {
        private const val INITIAL_CAPACITY = 64

        /** 첫 점 하나짜리 목록. 초기 용량 [INITIAL_CAPACITY]. */
        fun of(first: StrokePoint): LiveStrokePoints {
            val array = arrayOfNulls<StrokePoint>(INITIAL_CAPACITY)
            array[0] = first
            return LiveStrokePoints(Storage(array, 1), 1)
        }
    }
}
