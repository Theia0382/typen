# ADR-0318: Compose 를 쓰지 않는 모듈의 불변 클래스는 목록으로 알린다

| 항목 | 내용 |
|---|---|
| 상태 | Superseded by [ADR-0323](ADR-0323-Compose안정성은컴파일러의판정만쓴다.md) |
| 결정일 | 2026-12-24 |
| 이슈 | #46 |
| 관련 모듈 | UI 조립, 문서 모듈(`core/document`) |
| 대체 | — |

## Context

Compose 컴파일러는 composable 의 인자 타입이 바뀌지 않는 값인지(안정한지) 판정한다. 안정한 인자는 값으로 비교해 같으면 다시 그리지 않고, 불안정한 인자는 인스턴스로 비교한다. 그래서 값이 같은 새 인스턴스가 올 때 다시 그리는지가 갈린다.

이 판정은 Compose 컴파일러로 컴파일한 클래스에만 된다. 문서 모델을 순수 Kotlin 모듈로 나누자 그 안의 값 클래스(`PageSettings` · `RectEMU` 등)가 모두 불안정이 됐다. `app` 의 composable 인자 가운데 안정한 것이 6,269개에서 6,238개로 줄었다. 컴파일도 테스트도 통과하므로 드러나지 않는 변화다.

## Decision Drivers

- 모듈을 나누는 것만으로 다시 그리는 조건이 바뀌면 안 된다
- 문서 모듈은 AndroidX 에 의존하지 않는다
- 알려 줄 것이 낡으면 드러나야 한다. 바뀔 수 있는 클래스를 안정하다고 알리면 값이 바뀌어도 화면이 갱신되지 않는다

## Considered Options

- A: 불변 클래스를 하나씩 적은 목록을 Compose 컴파일러에 준다
- B: 문서 모듈에도 Compose 컴파일러를 적용한다. 목록이 필요 없지만 순수 Kotlin 모듈이 Compose 런타임에 의존하게 된다
- C: 패키지 단위(와일드카드)로 안정하다고 알린다. 새 클래스를 적지 않아도 되지만 `Document` 같은 큰 값까지 들어, 비교할 때마다 문서 전체를 견준다

## Decision Outcome

채택: **A**.

1. 목록은 `config/compose-stability.conf` 하나다. Compose 를 쓰는 모듈은 이 파일을 Compose 컴파일러에 주고, Kotlin 컴파일의 입력으로도 선언한다. 입력으로 선언하지 않으면 목록만 바뀌었을 때 다시 컴파일되지 않는다
2. 드는 것은 상태가 있고 모든 필드가 바뀌지 않는 값인 공개 클래스다. 바뀌지 않는 값은 `final` 이면서 기본형 · `String` · enum · 같은 조건을 만족하는 클래스인 것이다. 추상 클래스 · 인터페이스 · enum · 예외 · `object` · `value class` 는 뺀다. 컬렉션이나 인터페이스를 쥔 클래스는 들지 않는다
3. 목록과 규칙이 어긋나면 그 클래스가 있는 모듈의 테스트가 실패한다(`core/document` 의 `ComposeStabilityListTest`)

## Consequences

- (+) 안정한 인자의 수가 나누기 전과 같다(6,269개)
- (−) 불변 값 클래스를 더하거나 고칠 때 목록도 고쳐야 한다. 테스트가 빠진 것과 잘못 든 것을 알려 준다
- (−) 판정을 실행 시점으로 미루던 인자 11개는 불안정이 됐다. 이 타입들은 전에도 실행 시점에 인스턴스로 비교했거나 비교 결과가 같아, 다시 그리는 조건은 그대로다
- (−) 테스트는 목록과 규칙의 일치만 본다. 컴파일러가 실제로 안정하다고 판정했는지는 컴파일러 보고서로만 확인된다. Compose 를 쓰지 않는 모듈을 새로 나눌 때 보고서를 전후로 비교한다

## 근거 기록

- 이슈: [#46](https://github.com/Theia0382/typen/issues/46) / commit: 012f30041
- 실측: `app` debug 의 Compose 컴파일러 보고서. 안정 · 불안정 · 미정 인자가 나누기 전 6,269 · 309 · 71, 목록 없이 나눈 뒤 6,238 · 353 · 58, 목록을 준 뒤 6,269 · 320 · 60. 건너뛸 수 있는 composable 은 셋 모두 351
- 후속 기록 (2026-12-27): 목록과 규칙의 대조를 `core/layout` · `core/typography` · `core/storage` · `core/formula` 로 넓혔다. 규칙은 `core/document` 의 test fixtures(`ComposeStabilityCheck`)에 있고 모듈마다 `ComposeStabilityListTest` 가 자기 클래스를 대조한다. 목록에 적힌 클래스가 실제로 어느 모듈의 것인지는 `source-gate` 의 `ComposeStabilityListOwnerSourceGateTest` 가 본다. Compose 컴파일러를 쓰는 `core/rendering` · `core/ui` 는 컴파일러가 직접 판정하므로 목록에 올리지 않는다. 컴파일러 보고서로 견준 안정 인자의 수와 건너뛸 수 있는 composable 의 수는 나누기 전과 같다. 다른 모듈로 간 인터페이스를 받는 인자 30개는 미정에서 불안정으로, 7개는 불안정에서 미정으로 판정이 바뀌었다([#47](https://github.com/Theia0382/typen/issues/47), commit: dd47bb003 · d5a67f70c)
