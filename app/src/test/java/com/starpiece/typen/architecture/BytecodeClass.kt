package com.starpiece.typen.architecture

import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.signature.SignatureReader
import org.objectweb.asm.signature.SignatureVisitor

/**
 * 클래스 파일 하나에서 읽은 것 — 이름, 소스 파일, 상위 타입, Kotlin 메타데이터, 쓰는 클래스와 멤버.
 *
 * 클래스에 붙은 애너테이션은 Kotlin 메타데이터 말고는 읽지 않고, 메서드에 붙은 것은 Compose 미리보기만 읽는다. Compose 컴파일러가 모든 클래스에 안정성 애너테이션
 * (`androidx.compose.runtime.internal.StabilityInferred`)을 붙여서, 읽으면 모든 층이 androidx 를 쓰는 것으로 나온다. 소스에 쓴
 * 애너테이션은 import 로 보인다.
 *
 * @property name 내부 이름(`com/starpiece/typen/core/document/model/Document`)
 * @property sourceFile 클래스가 나온 소스 파일의 이름. 컴파일러가 적지 않은 클래스는 `null`
 * @property metadata Kotlin 메타데이터 애너테이션의 값. Kotlin 클래스가 아니면 `null`
 * @property uses 쓰는 클래스(내부 이름)와, 메서드 · 필드를 부르면 그 이름. 타입만 쓰면 멤버는 `null`
 * @property exposedTypes `private` 이 아닌 필드 · 메서드와 상위 타입에 나오는 클래스(내부 이름)
 * @property methods 이 클래스가 선언한 메서드의 이름
 */
internal class BytecodeClass private constructor(
    val name: String,
    val sourceFile: String?,
    val superName: String?,
    val interfaces: List<String>,
    val metadata: RawMetadata?,
    val uses: Set<Use>,
    val exposedTypes: Set<String>,
    val methods: Set<String>,
) {

    /** 클래스나 멤버 하나를 쓰는 것. */
    data class Use(val owner: String, val member: String?)

    /** `kotlin.Metadata` 애너테이션의 값 그대로. */
    class RawMetadata(
        val kind: Int?,
        val version: IntArray?,
        val data1: Array<String>,
        val data2: Array<String>,
        val extraString: String?,
        val packageName: String?,
        val extraInt: Int?,
    )

    companion object {
        /** 클래스 파일 [bytes] 를 읽는다. */
        fun parse(bytes: ByteArray): BytecodeClass = Collector().apply { ClassReader(bytes).accept(this, ClassReader.SKIP_FRAMES) }.build()
    }

    private class Collector : ClassVisitor(Opcodes.ASM9) {
        private var name = ""
        private var sourceFile: String? = null
        private var superName: String? = null
        private var interfaces = emptyList<String>()
        private var metadata: RawMetadata? = null
        private val uses = LinkedHashSet<Use>()
        private val exposed = LinkedHashSet<String>()
        private val methods = LinkedHashSet<String>()

        fun build() = BytecodeClass(name, sourceFile, superName, interfaces, metadata, uses, exposed, methods)

        override fun visit(version: Int, access: Int, name: String, signature: String?, superName: String?, interfaces: Array<String>?) {
            this.name = name
            this.superName = superName
            this.interfaces = interfaces?.toList().orEmpty()
            superName?.let { type(it); exposed += it }
            this.interfaces.forEach { type(it); exposed += it }
            signature(signature, exposedToo = true)
        }

        override fun visitSource(source: String?, debug: String?) {
            sourceFile = source
        }

        override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? =
            if (descriptor == KOTLIN_METADATA) MetadataCollector { metadata = it } else null

        override fun visitField(access: Int, name: String, descriptor: String, signature: String?, value: Any?): FieldVisitor? {
            val isExposed = access and Opcodes.ACC_PRIVATE == 0 && access and Opcodes.ACC_SYNTHETIC == 0
            descriptor(descriptor, isExposed)
            signature(signature, isExposed)
            return null
        }

        override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<String>?): MethodVisitor {
            methods += name
            val isExposed = access and Opcodes.ACC_PRIVATE == 0 && access and Opcodes.ACC_SYNTHETIC == 0
            descriptor(descriptor, isExposed)
            signature(signature, isExposed)
            exceptions?.forEach { type(it) }
            return BodyCollector()
        }

        private inner class BodyCollector : MethodVisitor(Opcodes.ASM9) {
            // 메서드의 애너테이션은 미리보기만 본다 — Compose 컴파일러가 Composable 에 붙이는 애너테이션은 규칙과 관계가 없다
            override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
                if (descriptor.startsWith(PREVIEW_ANNOTATIONS)) descriptor(descriptor, exposedToo = false)
                return null
            }

            override fun visitTypeInsn(opcode: Int, type: String) = type(type)

            override fun visitFieldInsn(opcode: Int, owner: String, name: String, descriptor: String) {
                member(owner, name)
                descriptor(descriptor, exposedToo = false)
            }

            override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
                member(owner, name)
                descriptor(descriptor, exposedToo = false)
            }

            override fun visitInvokeDynamicInsn(name: String, descriptor: String, bootstrap: Handle, vararg arguments: Any?) {
                descriptor(descriptor, exposedToo = false)
                for (argument in arguments) {
                    when (argument) {
                        is Handle -> {
                            member(argument.owner, argument.name)
                            descriptor(argument.desc, exposedToo = false)
                        }
                        is Type -> descriptor(argument.descriptor, exposedToo = false)
                    }
                }
            }

            override fun visitLdcInsn(value: Any?) {
                if (value is Type) descriptor(value.descriptor, exposedToo = false)
            }

            override fun visitMultiANewArrayInsn(descriptor: String, numDimensions: Int) = descriptor(descriptor, exposedToo = false)

            override fun visitTryCatchBlock(start: Label?, end: Label?, handler: Label?, type: String?) {
                type?.let { type(it) }
            }

            override fun visitLocalVariable(name: String, descriptor: String, signature: String?, start: Label?, end: Label?, index: Int) {
                descriptor(descriptor, exposedToo = false)
                signature(signature, exposedToo = false)
            }
        }

        private fun type(internalName: String) {
            if (internalName.startsWith("[")) descriptor(internalName, exposedToo = false) else uses += Use(internalName, null)
        }

        private fun member(owner: String, name: String) {
            if (owner.startsWith("[")) descriptor(owner, exposedToo = false) else uses += Use(owner, name)
        }

        private fun descriptor(descriptor: String, exposedToo: Boolean) {
            val type = Type.getType(descriptor)
            val types = if (type.sort == Type.METHOD) type.argumentTypes.toList() + type.returnType else listOf(type)
            for (each in types) {
                val element = if (each.sort == Type.ARRAY) each.elementType else each
                if (element.sort == Type.OBJECT) {
                    uses += Use(element.internalName, null)
                    if (exposedToo) exposed += element.internalName
                }
            }
        }

        private fun signature(signature: String?, exposedToo: Boolean) {
            if (signature == null) return
            SignatureReader(signature).accept(object : SignatureVisitor(Opcodes.ASM9) {
                override fun visitClassType(name: String) {
                    uses += Use(name, null)
                    if (exposedToo) exposed += name
                }
            })
        }
    }

    private class MetadataCollector(private val done: (RawMetadata) -> Unit) : AnnotationVisitor(Opcodes.ASM9) {
        private val values = HashMap<String, Any?>()

        override fun visit(name: String, value: Any?) {
            values[name] = value
        }

        override fun visitArray(name: String): AnnotationVisitor {
            val items = ArrayList<String>()
            values[name] = items
            return object : AnnotationVisitor(Opcodes.ASM9) {
                override fun visit(name: String?, value: Any?) {
                    items += value as String
                }
            }
        }

        @Suppress("UNCHECKED_CAST")
        override fun visitEnd() = done(
            RawMetadata(
                kind = values["k"] as Int?,
                version = values["mv"] as IntArray?,
                data1 = (values["d1"] as List<String>?).orEmpty().toTypedArray(),
                data2 = (values["d2"] as List<String>?).orEmpty().toTypedArray(),
                extraString = values["xs"] as String?,
                packageName = values["pn"] as String?,
                extraInt = values["xi"] as Int?,
            )
        )
    }
}

private const val KOTLIN_METADATA = "Lkotlin/Metadata;"

/** Compose 미리보기 애너테이션의 패키지(`androidx.compose.ui.tooling.preview`). */
private const val PREVIEW_ANNOTATIONS = "Landroidx/compose/ui/tooling/preview/"
