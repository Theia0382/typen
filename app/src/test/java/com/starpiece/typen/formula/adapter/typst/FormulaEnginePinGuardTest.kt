package com.starpiece.typen.formula.adapter.typst

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.typography.adapter.android.FontResolver
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * 수식 엔진 판 · 수식 폰트 고정 가드.
 *
 * 엔진 판과 수식 폰트 바이트가 바뀌면 같은 소스의 그림이 바뀔 수 있다 — 엔진 판을 올리는 것은 그 자체로 결정이고(ADR-0279),
 * 폰트 바이트가 바뀌면 저장된 조판 결과의 글리프 ID 가 무효가 된다(ADR-0280). 이 가드는 그 둘이 조용히 바뀌는 길을 막는다:
 *
 * - **P-1**: 크레이트 `Cargo.toml` 이 `typst` · `typst-layout` 을 정확 판 `=0.15.1` 로 지정한다
 * - **P-2**: `Cargo.lock` 의 `typst` · `typst-*` 패키지가 모두 `0.15.1` 이다(하나 이상)
 * - **P-3**: Rust `ENGINE_VERSION` 이 `"typst 0.15.1"` 이다 — 결과 키의 엔진 판 문면
 * - **P-4**: [FontResolver.ASSET_FORMULA_MATH] 가 가리키는 자산의 SHA-256 이 typst-assets 0.15.1 의 `NewCMMath-Book.otf` 와 같다
 *
 * 경로는 단위 테스트 작업 디렉터리(`app/`) 기준이다.
 */
class FormulaEnginePinGuardTest {

    private val crate = File("src/main/rust/typen-formula")

    @Test
    fun `P-1 - Cargo toml pins typst to an exact version`() {
        val manifest = File(crate, "Cargo.toml").readText()
        assertThat(manifest).containsMatch("""(?m)^typst = "=0\.15\.1"$""")
        assertThat(manifest).containsMatch("""(?m)^typst-layout = "=0\.15\.1"$""")
    }

    @Test
    fun `P-2 - every typst package in Cargo lock is 0_15_1`() {
        val packages = Regex("""(?m)^\[\[package\]\]\r?\nname = "(typst(?:-[a-z]+)?)"\r?\nversion = "([^"]+)"""")
            .findAll(File(crate, "Cargo.lock").readText())
            .map { it.groupValues[1] to it.groupValues[2] }
            .toList()
        assertWithMessage("Cargo.lock 에서 typst 패키지를 찾지 못했다").that(packages.map { it.first }).contains("typst")
        assertWithMessage("typst 패키지 판이 0.15.1 이 아니다").that(packages.filter { it.second != "0.15.1" }).isEmpty()
    }

    @Test
    fun `P-3 - the engine version text matches the pinned version`() {
        assertThat(File(crate, "src/lib.rs").readText())
            .containsMatch("""(?m)^pub const ENGINE_VERSION: &str = "typst 0\.15\.1";$""")
    }

    @Test
    fun `P-4 - the bundled math font is the typst-assets 0_15_1 file`() {
        val bytes = File(File(System.getProperty("typen.fontDir")!!).parentFile, FontResolver.ASSET_FORMULA_MATH).readBytes()
        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        assertThat(sha256).isEqualTo("2ea09ebc9167b1e1a66f31390dc917f2d4004ecfca72d51b28010e4ad6becd95")
        assertThat(bytes.size).isEqualTo(1_432_068)
    }
}
