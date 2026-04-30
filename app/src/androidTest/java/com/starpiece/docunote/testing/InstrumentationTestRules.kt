package com.starpiece.docunote.testing

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.presentation.view.MainActivity
import java.io.File

/**
 * Tier 3 (Instrumented) 공용 유틸리티 (DOCUNOTE-141 Stage 2, Planning §3.3.3).
 *
 * # 책임
 *
 * - `@LargeTest` 정책 가시화 — 본 ScopeMarker annotation 은 **사용하지 않는다**.
 *   `androidx.test.filters.LargeTest` 를 직접 사용한다 (Planning §3.6.1, D8).
 *   본 파일은 단지 그 정책의 SSoT 문서화 역할.
 * - `MainActivityScenario` 헬퍼 — ACTION_VIEW intent 와 cold start 시뮬레이션을 단일 호출로 캡슐화.
 *
 * # 기존 패턴 인용
 *
 * 본 helper 는 [com.starpiece.docunote.presentation.view.ActionViewE2ETest.createActionViewIntent]
 * (Lines 244~250 인용) + ActivityScenario.launch 패턴을 추출한다.
 *
 * # `@LargeTest` 정책 (Planning §3.6.1, D8)
 *
 * - 모든 instrumented 테스트는 `@androidx.test.filters.LargeTest` 를 명시한다.
 * - DevContainer Tier 1/2 환경에서는 자동 SKIP (instrumented runner 미실행).
 * - 사용자 ADB 환경에서만 실행되며, Jira 가시화 (DOCUNOTE-141 Verification) 시 SKIP 사유를
 *   "Tier 3 환경 의존" 으로 기록.
 *
 * # 빌드 차단 사항
 *
 * 본 파일은 androidTest source set 에 위치하며, Stage 2 시점의 `assembleDebugAndroidTest` 는
 * 8 개 사전 무관 파일의 컴파일 에러로 빌드 불가 (Stage 1 §4.3 명단 참조). Stage 7 진입 직전 사용자
 * 결정 (옵션 A — `.disabled` 격리) 후 컴파일 검증 수행.
 */
object InstrumentationTestRules {

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    /**
     * 인스트루멘테이션 [UiDevice] (cold start / pressHome / pressBack 등 — Stage 7~9 공용).
     */
    val device: UiDevice get() = UiDevice.getInstance(instrumentation)

    /**
     * 임시 파일을 file:// URI 로 ACTION_VIEW intent 에 첨부하여 [MainActivity] cold start 를 시뮬레이션한다.
     *
     * ActionViewE2ETest.createActionViewIntent (Lines 244~250) 와 동일한 패턴.
     *
     * @param file file:// URI 로 노출할 .dnote 파일 (cacheDir 등 instrumentation 프로세스 내부)
     * @param mimeType ACTION_VIEW intent 의 type — 기본값은 `application/vnd.docunote.document+zip`
     * @return ACTION_VIEW + FLAG_ACTIVITY_NEW_TASK Intent
     */
    fun createActionViewIntent(
        file: File,
        mimeType: String = DnoteFormat.MIME_TYPE,
    ): Intent {
        val uri: Uri = Uri.fromFile(file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * `MainActivity` 를 [intent] 와 함께 cold start 한다 ([ActivityScenario.launch] 래퍼).
     *
     * @param intent 실행할 Intent. null 이면 기본 launcher intent 로 cold start.
     */
    fun launchMainActivity(intent: Intent? = null): ActivityScenario<MainActivity> =
        if (intent != null) {
            ActivityScenario.launch(intent)
        } else {
            ActivityScenario.launch(MainActivity::class.java)
        }
}
