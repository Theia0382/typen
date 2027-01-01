package com.starpiece.typen.architecture

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

/**
 * 길이 값 타입(`Emu` · `Px` · `Pt`)을 객체로 감싸는 호출(`box-impl`)을 찾는다.
 *
 * 값 타입은 nullable · 제네릭 자리(`Emu?` · `List<Emu>` · 함수 타입 · `Comparable` 경유)에서 객체로 감싸진다. 프레임 · 입력
 * 이벤트마다 도는 코드에서 감싸면 그때마다 할당이 생긴다. kotlinx.serialization 이 만든 직렬화기(`$$serializer` 클래스 ·
 * `write$Self` 메서드)는 값 클래스 필드마다 감싸지만 저장 · 열기에서만 돌아 보지 않는다.
 *
 * @param paths 앱 패키지 아래 경로
 */
internal class LengthBoxing(private val paths: PackagePaths) {

    /** 감싸는 호출 하나 — 소스 파일 · 클래스 · 메서드 · 감싼 타입. */
    data class Site(val file: String, val owner: String, val method: String, val boxed: String) {
        override fun toString() = "$file $owner.$method -> $boxed"
    }

    /**
     * 검사 결과 — 감싸는 호출과 실제로 읽은 소스 파일.
     *
     * @property sites 감싸는 호출(정렬됨)
     * @property scannedFiles 클래스를 하나 이상 읽은 소스 파일 — 빈 범위로 통과하지 않았음을 보이는 데 쓴다
     */
    data class Scan(val sites: List<Site>, val scannedFiles: Set<String>)

    /**
     * [classBytes] 가운데 소스 파일이 [files] 에 들고 [inScope] 가 받는 클래스에서 감싸는 호출을 모은다.
     *
     * @param includeSerializers 생성 직렬화기도 볼지 — 검사는 `false`, 대조(직렬화기가 실제로 감싼다는 확인)만 `true`
     */
    fun scan(
        classBytes: List<ByteArray>,
        files: Set<String>,
        inScope: (String) -> Boolean,
        includeSerializers: Boolean = false,
    ): Scan {
        val parsed = classBytes.map { it to BytecodeClass.parse(it) }
        val sources = ClassSourceFiles(paths, parsed.associate { it.second.name to it.second })
        val sites = ArrayList<Site>()
        val scanned = HashSet<String>()
        for ((bytes, type) in parsed) {
            val file = sources.fileOf(type.name) ?: continue
            if (file !in files || !inScope(file)) continue
            if (!includeSerializers && type.name.endsWith(SERIALIZER_SUFFIX)) continue
            scanned += file
            ClassReader(bytes).accept(object : ClassVisitor(Opcodes.ASM9) {
                override fun visitMethod(
                    access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<String>?,
                ): MethodVisitor? {
                    if (!includeSerializers && name.startsWith(WRITE_SELF)) return null
                    return object : MethodVisitor(Opcodes.ASM9) {
                        override fun visitMethodInsn(opcode: Int, owner: String, member: String, desc: String, isInterface: Boolean) {
                            if (member == BOX && paths.folderOf(owner) + owner.substringAfterLast('/') in LENGTH_TYPES) {
                                sites += Site(file, type.name.substringAfterLast('/'), name, owner.substringAfterLast('/'))
                            }
                        }
                    }
                }
            }, ClassReader.SKIP_FRAMES)
        }
        return Scan(sites.sortedBy { it.toString() }, scanned)
    }

    companion object {
        /** 감싸기를 막는 소스 파일인가 — 프레임 · 입력 이벤트마다 도는 코드가 있는 패키지. 감싸기를 막는 범위의 정본이다. */
        fun isFramePath(file: String): Boolean {
            val folder = file.substringBeforeLast('/', "") + "/"
            return folder == DOCUMENT_ROOT || FRAME_PATH_TREES.any { folder.startsWith(it) }
        }

        /** `document` 는 루트만 — 저장 하위 모듈은 프레임 경로가 아니다. */
        const val DOCUMENT_ROOT = "document/"

        /** 폴더와 그 아래 전부. */
        val FRAME_PATH_TREES = listOf(
            "document/model/",
            "document/layout/",
            "core/rendering/",
            "viewport/",
            "typography/",
            "formula/adapter/canvas/",
            "presentation/compose/screens/",
            "presentation/gesture/",
            "application/viewmodel/",
            "domain/handwriting/",
        )

        /** 길이 값 타입의 앱 패키지 아래 이름(폴더 + 클래스). */
        private val LENGTH_TYPES = setOf("document/Emu", "document/Px", "document/Pt")

        private const val BOX = "box-impl"
        private const val SERIALIZER_SUFFIX = "\$\$serializer"
        private const val WRITE_SELF = "write\$Self"
    }
}
