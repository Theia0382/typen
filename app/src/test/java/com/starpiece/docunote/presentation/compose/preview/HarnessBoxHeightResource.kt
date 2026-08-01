package com.starpiece.docunote.presentation.compose.preview

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 실기기 계측 하니스 산출 리소스(`app/src/test/resources/chrome-font-scale-line-counts.json`)의
 * **박스 높이 축**(`boxHeightPx`) 단일 판독 경로 — 슬롯 ID → fs 9토큰 순서의 실측 px 곡선.
 *
 * 같은 실측을 게이트마다 리터럴로 옮겨 적으면 리소스가 갱신돼도 전사본이 조용히 낡는다.
 * 이 객체가 리소스를 값 SSoT 로 두고, 실측을 소비하는 축([DesignPreviewLineBoxDeviceAnchorGateTest]
 * 의 sp 축 앵커 등)이 여기를 경유한다.
 */
internal object HarnessBoxHeightResource {

    @Serializable
    private data class Body(val boxHeightPx: Map<String, List<Int>>)

    private const val RESOURCE_NAME = "chrome-font-scale-line-counts.json"

    /** 슬롯 ID → fs 9토큰 순서 실측 박스 높이(px). */
    val boxHeightPx: Map<String, List<Int>> by lazy {
        val stream = HarnessBoxHeightResource::class.java.classLoader?.getResourceAsStream(RESOURCE_NAME)
            ?: error(
                "$RESOURCE_NAME 리소스를 classpath 에서 찾지 못했다 — " +
                    "app/src/test/resources/ 커밋 누락(스킵 금지, fail-loud)"
            )
        val text = stream.bufferedReader(Charsets.UTF_8).readText()
        val body = Json { ignoreUnknownKeys = true }.decodeFromString(Body.serializer(), text)
        check(body.boxHeightPx.isNotEmpty()) { "$RESOURCE_NAME 의 boxHeightPx 가 비었다" }
        body.boxHeightPx
    }
}
