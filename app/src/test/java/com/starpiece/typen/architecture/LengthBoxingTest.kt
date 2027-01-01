package com.starpiece.typen.architecture

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 프레임 · 입력 경로의 제품 코드는 길이 값 타입을 객체로 감싸지 않는다([LengthBoxing]). 예외 목록이 없다 — 감싸는 코드를 고친다.
 */
class LengthBoxingTest {

    private val paths = PackagePaths(TypenModuleLayout.BASE)
    private val classBytes: List<ByteArray> by lazy { ClassFiles.ofTestClasspath(TypenModuleLayout.BASE).read() }

    @Test
    fun `frame path product code does not box length values`() {
        val roots = checkNotNull(System.getProperty("typen.architecture.sourceRoots")).split(',').map(::File)
        val productFiles = ProductSources(TypenModuleLayout.BASE, roots).files().mapTo(HashSet()) { it.path }
        assertWithMessage("제품 소스를 읽지 못했다").that(productFiles).isNotEmpty()

        val scan = LengthBoxing(paths).scan(classBytes, productFiles, LengthBoxing::isFramePath)

        // 범위의 폴더마다 읽은 제품 파일이 있다 — 클래스와 소스의 경로 열쇠가 어긋나거나 목록의 폴더 이름이 틀리면 빈 범위로 통과한다
        val unread = LengthBoxing.FRAME_PATH_TREES.filter { tree -> scan.scannedFiles.none { it.startsWith(tree) } }
        assertWithMessage("읽은 제품 파일이 없는 범위 폴더").that(unread).isEmpty()
        assertWithMessage("document 루트").that(scan.scannedFiles).contains(LENGTH_FILE)

        assertWithMessage("감싸는 호출 — nullable · 제네릭 · 함수 타입 · Comparable 경유를 걷어 낸다")
            .that(scan.sites.map { it.toString() }).isEmpty()
    }

    @Test
    fun `the scan finds boxing in the fixture and skips only the generated serializer`() {
        val fixture = setOf(FIXTURE)

        val checked = LengthBoxing(paths).scan(classBytes, fixture, { true })
        val withSerializers = LengthBoxing(paths).scan(classBytes, fixture, { true }, includeSerializers = true)

        // 감싸는 자리는 찾고, 감싸지 않는 자리(plain)는 찾지 않는다
        assertThat(checked.sites.map { "${it.owner}.${it.method}" }).containsExactly("BoxingSamples.generic", "BoxingSamples.passNullable")
        // 직렬화 코드는 실제로 감싼다(값 클래스 필드를 쓰는 write$Self) — 빼는 것이 빈 결과를 만드는 것이 아니다
        assertThat(withSerializers.sites.size).isGreaterThan(checked.sites.size)
        assertThat(withSerializers.sites.filter { it.owner == "SerializedLength" }.map { it.method.substringBefore("\$app") })
            .contains("write\$Self")
    }

    @Test
    fun `the scan skips the generated serializer of the length types themselves`() {
        val lengthFile = setOf(LENGTH_FILE)

        val checked = LengthBoxing(paths).scan(classBytes, lengthFile, { true })
        val withSerializers = LengthBoxing(paths).scan(classBytes, lengthFile, { true }, includeSerializers = true)

        // 값 타입 자신의 직렬화기(`Emu$$serializer` 등)는 읽은 값을 감싸 돌려준다 — 이 클래스를 빼는 것이 제품 검사의 0 을 만든다
        assertThat(checked.scannedFiles).containsExactly(LENGTH_FILE)
        assertThat(checked.sites).isEmpty()
        assertThat(withSerializers.sites.map { it.owner }.toSet())
            .containsExactly("Emu\$\$serializer", "Px\$\$serializer", "Pt\$\$serializer")
    }

    @Test
    fun `frame path scope covers the listed packages and leaves storage out`() {
        assertThat(LengthBoxing.isFramePath("document/Length.kt")).isTrue()
        assertThat(LengthBoxing.isFramePath("document/model/StrokeElement.kt")).isTrue()
        assertThat(LengthBoxing.isFramePath("core/rendering/util/HandleRenderer.kt")).isTrue()
        assertThat(LengthBoxing.isFramePath("presentation/compose/screens/layers/InkPreviewLayer.kt")).isTrue()
        assertThat(LengthBoxing.isFramePath("document/storage/adapter/typen/session/ContainerSession.kt")).isFalse()
        assertThat(LengthBoxing.isFramePath("presentation/compose/toolbar/LayoutTab.kt")).isFalse()
        assertThat(LengthBoxing.isFramePath("data/library/SidecarViewportAnchorStore.kt")).isFalse()
    }

    private companion object {
        const val FIXTURE = "architecture/fixture/LengthBoxingFixture.kt"
        const val LENGTH_FILE = "document/Length.kt"
    }
}
