package com.starpiece.typen.renderbaseline

import java.io.File

/** 이 실행이 기준을 비교하는가, 다시 쓰는가. */
internal enum class RenderBaselineUpdate {
    /** 기준과 비교한다. */
    NONE,

    /** 기준 문서를 다시 쓴다. */
    DOCUMENT,

    /** 기준 그림을 다시 쓴다. */
    IMAGES;

    companion object {
        /**
         * 빌드 설정이 넘긴 갱신 옵션 [value] 를 이 실행의 모드로 해석한다. 기준을 다시 쓰는 모드는 표준 개발 환경의 표지 [devEnv] 가
         * `standard` 일 때만 받는다 — 다른 환경은 같은 코드도 화소가 다를 수 있어, 그 환경에서 쓴 기준은 표준 환경의 비교를 깨뜨린다.
         * 표지 값의 정본은 `tools/dev-env/run.sh` 의 머리 주석이다. 비교 모드는 어느 환경에서든 받는다.
         *
         * @throws IllegalArgumentException [value] 가 모르는 값일 때 — 오타가 비교 실행으로 넘어가지 않게 한다
         * @throws IllegalStateException 기준을 다시 쓰는 모드인데 표준 개발 환경(`standard`)이 아닐 때
         */
        fun resolve(value: String, devEnv: String): RenderBaselineUpdate {
            val mode = when (value) {
                "" -> NONE
                "document" -> DOCUMENT
                "images" -> IMAGES
                else -> throw IllegalArgumentException("typen.renderBaseline.update 는 document · images 중 하나다: $value")
            }
            if (mode == NONE || devEnv == "standard") return mode
            throw IllegalStateException(
                if (devEnv == "emulated") {
                    "에뮬레이션으로 도는 표준 환경에서는 렌더 기준을 다시 쓰지 않는다 — 그 환경의 화소는 재지 않았다 (테스트 전략 §13.3)"
                } else {
                    "렌더 기준은 표준 개발 환경에서만 다시 쓴다 — `tools/dev-env/run.sh ./gradlew …` 로 돌린다 (테스트 전략 §13.3)"
                }
            )
        }
    }
}

/**
 * 렌더 기준의 자리와 이 실행의 모드 — 값은 빌드 설정(`app/build.gradle.kts` 의 단위 테스트 설정)이 시스템 속성으로 넘긴다.
 *
 * 기준을 쓰는 실행도 같은 자리를 쓰므로 클래스패스 사본이 아니라 소스 트리의 파일을 읽고 쓴다.
 */
internal object RenderBaselineFiles {
    private val root = File(property("dir"))

    /** 기준 문서. */
    val document = File(root, "document.typen")

    /** 기준 그림 폴더 — `{이름}.png`. */
    val images = File(root, "images")

    /** 기준 문서에 넣는 사진의 원본과 LOD. */
    val source = File(root, "source")

    /** 비교가 실패했을 때 그림을 남기는 폴더. */
    val reports = File(property("reportDir"))

    /** 표준 개발 환경의 표지 — 그 환경 밖에서는 빈 문자열. [update] 가 읽으므로 그보다 먼저 초기화한다(선언 순서). */
    val devEnv: String = System.getProperty("typen.devEnv").orEmpty()

    /** 이 실행의 모드 — [RenderBaselineUpdate.resolve]. 기준을 쓰는 어느 테스트보다 먼저 초기화되므로, 막힌 갱신은 파일을 쓰기 전에 실패한다. */
    val update: RenderBaselineUpdate = RenderBaselineUpdate.resolve(property("update"), devEnv)

    private fun property(name: String): String =
        requireNotNull(System.getProperty("typen.renderBaseline.$name")) { "시스템 속성이 없다: typen.renderBaseline.$name" }
}
