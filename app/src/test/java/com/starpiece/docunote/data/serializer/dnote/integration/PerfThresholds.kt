package com.starpiece.docunote.data.serializer.dnote.integration

/**
 * .dnote 통합/성능 테스트 임계값 단일 진실 공급원 (SSoT, DOCUNOTE-129).
 *
 * Planning Worklog §4.2 의 임계값 표를 그대로 반영합니다.
 *
 * # CI Multiplier
 *
 * 가상화/CPU 공유 환경(예: GitLab CI Runner) 의 오버헤드를 흡수하기 위해
 * 환경 변수 `DOCUNOTE_PERF_MULTIPLIER` 로 임계값에 정수 배수를 곱합니다.
 * - 미설정 또는 1: 기본값 (로컬 개발 환경 기준)
 * - 2 이상: CI 환경 권장 (예: GitLab CI Shared Runner)
 *
 * 공식:
 * ```
 * effective_threshold_ms = base_threshold_ms * MULTIPLIER
 * ```
 *
 * # 임계값 산정 근거
 *
 * - 1000 단락 직렬화 1500ms : product.md "1000 단락 < 1초" + ZIP/SHA-256 50% 마진
 * - 1000 단락 역직렬화 1500ms : 직렬화 대칭
 * - 10K 스트로크 라운드트립 3000ms : StrokePoint 좌표 + JSON 오버헤드
 * - 5 이미지 (1MB) 라운드트립 2000ms : media STORED I/O 바운드
 * - 통합 라운드트립 8000ms : 합산 + 마진
 * - Heap delta 50MB : Stream API 효과 가설 검증
 *
 * Heap delta 임계값에는 multiplier 를 적용하지 않습니다 (메모리는 환경 차이가 적음).
 *
 * @see DnoteIntegrationFixtures.measureTimeMillisMedian
 * @see DnoteIntegrationFixtures.heapUsedBytes
 */
internal object PerfThresholds {

    /**
     * CI 환경 multiplier.
     *
     * 환경 변수 `DOCUNOTE_PERF_MULTIPLIER` (정수) 로 설정 가능.
     * 파싱 실패 시 1 (기본값) 사용.
     */
    private val MULTIPLIER: Int = System.getenv("DOCUNOTE_PERF_MULTIPLIER")?.toIntOrNull() ?: 1

    /** 1000 단락 (텍스트 전용) 직렬화 임계값 (ms). */
    val LARGE_DOC_SERIALIZE_MS: Long = 1500L * MULTIPLIER

    /** 1000 단락 (텍스트 전용) 역직렬화 임계값 (ms). */
    val LARGE_DOC_DESERIALIZE_MS: Long = 1500L * MULTIPLIER

    /** 10,000 스트로크 라운드트립 임계값 (ms). */
    val STROKES_ROUNDTRIP_MS: Long = 3000L * MULTIPLIER

    /** 5 이미지 (각 1MB) 라운드트립 임계값 (ms). */
    val IMAGES_ROUNDTRIP_MS: Long = 2000L * MULTIPLIER

    /** 통합 (1000 단락 + 10K 스트로크 + 5 이미지) 라운드트립 임계값 (ms). */
    val END_TO_END_MS: Long = 8000L * MULTIPLIER

    /**
     * Heap peak delta 임계값 (bytes).
     *
     * multiplier 미적용 (메모리는 환경 차이가 적고 절대 baseline 추적이 목적).
     */
    val HEAP_DELTA_BYTES: Long = 50L * 1024 * 1024
}
