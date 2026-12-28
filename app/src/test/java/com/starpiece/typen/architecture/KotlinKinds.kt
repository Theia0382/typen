package com.starpiece.typen.architecture

import kotlin.metadata.ClassKind
import kotlin.metadata.KmClass
import kotlin.metadata.KmClassifier
import kotlin.metadata.Modality
import kotlin.metadata.Visibility
import kotlin.metadata.isConst
import kotlin.metadata.isData
import kotlin.metadata.isDelegated
import kotlin.metadata.isInline
import kotlin.metadata.isNotDefault
import kotlin.metadata.isValue
import kotlin.metadata.isVar
import kotlin.metadata.jvm.KotlinClassMetadata
import kotlin.metadata.jvm.fieldSignature
import kotlin.metadata.jvm.getterSignature
import kotlin.metadata.jvm.setterSignature
import kotlin.metadata.jvm.signature
import kotlin.metadata.kind
import kotlin.metadata.modality
import kotlin.metadata.visibility
import kotlin.metadata.jvm.Metadata as jvmMetadata

/**
 * Kotlin 메타데이터로 선언의 종류를 가린다.
 *
 * - 클래스 — `data` · `enum` · 값 타입 · `sealed` · 인터페이스 · 애너테이션 · `object` 를 메타데이터가 그대로 알려 준다. 예외는
 *   상위 클래스를 따라가 `Throwable` 에 닿는지로 본다([isThrowable] — 바깥 클래스는 부르는 쪽이 판정한다)
 * - `object` — 함수나 계산하는 속성(기본 접근자가 아니거나 위임한 속성)이 있으면 함수를 가진 것이다. 구현을 위임한 함수도
 *   메타데이터에 함수로 나온다. `kotlinx.serialization.KSerializer` 를 바로 구현하면 직렬화기다
 * - 파일 클래스(`FooKt`)의 최상위 함수 · 속성 · 타입 별칭 — 인자에 `androidx.compose.runtime.Composer` 가 있는 함수는
 *   Composable 이다. 속성은 `const` 와 기본 접근자만 가진 `val` 이 상수이고, 받는 타입이 있거나 접근자가 계산하거나 `var` 이거나
 *   위임한 것은 계산하는 속성이다
 *
 * 최상위 함수 · 속성은 JVM 이름이 Kotlin 이름과 다를 수 있다(속성의 `getX`, 값 타입 인자가 붙이는 `-해시`). JVM 이름에서
 * Kotlin 이름으로 가는 표를 함께 만든다.
 */
internal class KotlinKinds {

    /** [type] 의 Kotlin 모양. Kotlin 클래스가 아니거나 컴파일러가 만든 클래스면 [Shape.None]. */
    fun shapeOf(type: BytecodeClass): Shape {
        val raw = type.metadata ?: return Shape.None
        val metadata = KotlinClassMetadata.readStrict(
            jvmMetadata(raw.kind, raw.version, raw.data1, raw.data2, raw.extraString, raw.packageName, raw.extraInt)
        )
        return when (metadata) {
            is KotlinClassMetadata.Class -> Shape.Type(metadata.kmClass)
            is KotlinClassMetadata.FileFacade -> fileShape(metadata.kmPackage)
            is KotlinClassMetadata.MultiFileClassPart -> fileShape(metadata.kmPackage)
            else -> Shape.None
        }
    }

    /** 클래스 [km] 의 종류. [isThrowable] 은 그 클래스가 `Throwable` 을 상속하는지다. */
    fun kindOf(km: KmClass, isThrowable: Boolean): DeclarationKind {
        val sealed = km.modality == Modality.SEALED
        return when (km.kind) {
            ClassKind.ENUM_CLASS -> DeclarationKind.ENUM
            ClassKind.ANNOTATION_CLASS -> DeclarationKind.ANNOTATION
            ClassKind.INTERFACE -> if (sealed) DeclarationKind.SEALED else DeclarationKind.INTERFACE
            ClassKind.OBJECT, ClassKind.COMPANION_OBJECT -> when {
                km.isData -> DeclarationKind.DATA_OBJECT
                km.supertypes.any { (it.classifier as? KmClassifier.Class)?.name == SERIALIZER } -> DeclarationKind.SERIALIZER_OBJECT
                km.functions.isNotEmpty() || km.properties.any { it.isComputed() } -> DeclarationKind.OBJECT_WITH_FUNCTIONS
                else -> DeclarationKind.CONSTANT_OBJECT
            }
            else -> when {
                km.isValue -> DeclarationKind.VALUE_CLASS
                km.isData -> DeclarationKind.DATA_CLASS
                sealed -> DeclarationKind.SEALED
                isThrowable -> DeclarationKind.EXCEPTION
                else -> DeclarationKind.CLASS
            }
        }
    }

    private fun fileShape(km: kotlin.metadata.KmPackage): Shape.File {
        val members = ArrayList<Member>()
        for (function in km.functions) {
            val jvmName = function.signature?.name ?: function.name
            val composable = function.signature?.descriptor?.contains(COMPOSER) == true
            members += Member(
                function.name,
                if (composable) DeclarationKind.COMPOSABLE else DeclarationKind.FUNCTION,
                function.visibility == Visibility.PRIVATE,
                setOf(jvmName),
                isInline = function.isInline,
            )
        }
        for (property in km.properties) {
            val kind = if (property.isConst || !property.isComputed()) DeclarationKind.CONSTANT else DeclarationKind.COMPUTED_PROPERTY
            val jvmNames = setOfNotNull(property.getterSignature?.name, property.setterSignature?.name, property.fieldSignature?.name)
            members += Member(property.name, kind, property.visibility == Visibility.PRIVATE, jvmNames, isInline = property.getter.isInline)
        }
        for (alias in km.typeAliases) {
            members += Member(alias.name, DeclarationKind.TYPE_ALIAS, alias.visibility == Visibility.PRIVATE, emptySet())
        }
        return Shape.File(members)
    }

    private fun kotlin.metadata.KmProperty.isComputed(): Boolean =
        receiverParameterType != null || getter.isNotDefault || isVar || isDelegated

    /** 클래스 파일의 Kotlin 모양. */
    sealed interface Shape {
        /** 클래스 · 인터페이스 · `object`. */
        class Type(val km: KmClass) : Shape

        /** 파일 클래스 — 그 파일의 최상위 함수 · 속성 · 타입 별칭. */
        class File(val members: List<Member>) : Shape

        /** Kotlin 선언이 아니다 — 람다 · Compose 가 만든 클래스, Java 클래스. */
        data object None : Shape
    }

    /**
     * 파일 클래스의 최상위 선언 하나.
     *
     * @property jvmNames 클래스 파일에서 이 선언을 가리키는 메서드 · 필드의 이름
     * @property isInline 인라인 함수이거나 접근자가 인라인인 속성인가
     */
    class Member(val name: String, val kind: DeclarationKind, val isPrivate: Boolean, val jvmNames: Set<String>, val isInline: Boolean = false)

    private companion object {
        const val COMPOSER = "Landroidx/compose/runtime/Composer;"
        const val SERIALIZER = "kotlinx/serialization/KSerializer"
    }
}
