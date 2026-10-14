package com.starpiece.docunote.application.residency

/**
 * 원본 상주의 바이트 예산 — 보이는 페이지 밖에 미리 올려 두는 원본(고정 원본 포함)의 상한이다. 보이는 페이지의 원본은
 * 예산과 무관하게 언제나 올린다.
 *
 * 예산은 앱 힙 상한에 비례한다 — 힙이 작은 기기에서는 함께 줄어 힙에서 차지하는 비율이 같다. 정지 화면은 언제나
 * 원본이라 기기마다 다른 것은 빠르게 넘길 때 LOD 가 보이는 빈도뿐이다.
 *
 * 앱 힙 상한은 `Runtime.maxMemory()` 다. 매니페스트가 `largeHeap` 을 선언하므로 그 값은 기기의 큰 힙 상한
 * (`dalvik.vm.heapsize`)이다 — 기본 상한(`dalvik.vm.heapgrowthlimit`)이 그보다 작은 기기에서는 선언이 없을 때보다 예산이
 * 크다.
 */
object ResidencyBudget {

    /** 힙 상한의 이 분의 일이 예산이다 — 앱 힙 512 MiB 기기에서 32 MiB. */
    const val HEAP_DIVISOR: Long = 16

    /** 힙 상한 [maxHeapBytes](`Runtime.maxMemory()`)의 예산(바이트). */
    fun bytesFor(maxHeapBytes: Long): Long = maxHeapBytes / HEAP_DIVISOR
}
