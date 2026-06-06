/**
 * 통합 순수 제스처 엔진 패키지.
 *
 * raw 포인터 의미를 FSM(유한 상태 기계)으로 판정해 `GestureAction` 으로 산출하는
 * **순수 함수** 계층이다. 부작용(consume / timer / dispatch / `TransformState` 변이)을
 * 가지지 않으며, androidx 타입을 import 하지 않는다(좌표 어휘는 도메인
 * `Point2D`(px) / `PointEMU`(EMU) / `PointerKind` 만 사용).
 *
 * 단일 입력 레이어 어댑터(`EditorInputLayer`)가 Compose 입력을 도메인 어휘로 변환해
 * 엔진에 주입하고, 산출된 `GestureAction` 을 application / domain 계층 명령으로 실행한다.
 *
 * 패키지의 유일한 presentation 의존은 동위 계층인 `presentation/input` 의
 * `InputMode` 하나다.
 *
 * 구체 타입은 후속 단계에서 추가된다.
 */
package com.starpiece.docunote.presentation.gesture
