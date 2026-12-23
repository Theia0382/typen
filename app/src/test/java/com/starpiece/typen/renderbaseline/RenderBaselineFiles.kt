package com.starpiece.typen.renderbaseline

import java.io.File

/** 이 실행이 기준을 비교하는가, 다시 쓰는가. */
internal enum class RenderBaselineUpdate {
    /** 기준과 비교한다. */
    NONE,

    /** 기준 문서를 다시 쓴다. */
    DOCUMENT,

    /** 기준 그림을 다시 쓴다. */
    IMAGES,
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

    /** 이 실행의 모드. 모르는 값이면 예외 — 오타가 비교 실행으로 넘어가지 않게 한다. */
    val update: RenderBaselineUpdate = when (val value = property("update")) {
        "" -> RenderBaselineUpdate.NONE
        "document" -> RenderBaselineUpdate.DOCUMENT
        "images" -> RenderBaselineUpdate.IMAGES
        else -> throw IllegalArgumentException("typen.renderBaseline.update 는 document · images 중 하나다: $value")
    }

    private fun property(name: String): String =
        requireNotNull(System.getProperty("typen.renderBaseline.$name")) { "시스템 속성이 없다: typen.renderBaseline.$name" }
}
