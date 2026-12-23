# ADR-001 도토리 Android 앱의 첫 빌드와 모듈 구성

| 항목 | 내용 |
|---|---|
| 작성일 | 2026-12-16 |
| 상태 | 첫 PR에 적용한 선택을 리뷰하는 단계 |
| 관련 업무 | [WBS 3.7.1](https://team-workspace-phi.vercel.app/issues/TEAM-529) · [Android 이슈 3](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android/issues/3) |
| 범위 | 앱 진입점, 기본 화면, 빌드, 테스트, 자동 검사와 후속 기능의 경계 |

## 배경

앱 개발자 세 명이 같은 저장소에서 화면, 화면 인식, 상태와 서버 연동을 나눠 구현한다. 첫 PR에서는 다른 팀원이 Android 저장소만 내려받아 기본 화면과 검사를 실행할 수 있어야 한다. Android 11 이상 지원(COR-001)과 APK 직접 배포(COR-006)를 기준으로 삼았다. 상세 요구사항과 변경 이력은 [워크스페이스](https://team-workspace-phi.vercel.app/outputs/analysis)에서 관리한다.

## 이번 PR에 적용한 결정

| 결정 | 선택 이유와 검토한 대안 | 비용과 다시 검토할 조건 |
|---|---|---|
| Kotlin과 AGP 내장 Kotlin | 기존 Kotlin PoC의 탐색·상태 로직을 옮기기 쉽다. 별도 Kotlin Android 플러그인을 중복 적용하지 않고 Compose 컴파일러를 내장 Kotlin 버전에 맞췄다. | AGP 변경 시 Kotlin, Compose 컴파일러와 향후 코드 생성 도구를 함께 검증한다. |
| 단일 `:app`과 책임별 패키지 | 담당자별 3개 또는 책임별 16개 Gradle 모듈을 검토했다. 지금은 첫 화면과 한 단계 안내를 연결하는 비용을 줄이려고 패키지 경계를 선택했다. | 컴파일러가 의존 방향을 강제하지 않는다. 순환 참조가 반복되거나 독립 빌드가 필요한 영역부터 분리한다. |
| Compose와 Material 3 | 자체 화면은 기존 DotoriUiPoC의 글자 확대와 테마 시험을 이어 갈 수 있다. XML 레이아웃과 화면별 View 코드를 함께 유지하는 부담을 줄인다. | 시스템 글자 확대, TalkBack, 화면 회전과 표시줄 간섭을 기기에서 다시 확인한다. 공식 디자인 확정 후 임시 테마를 교체한다. |
| Activity Compose와 UI Tooling Preview | `ComponentActivity`에서 Compose 화면을 열고 개발 중 화면 미리보기에 쓸 API를 둔다. 별도 화면 전환 라이브러리는 두 번째 화면에서 검토한다. | 공통 카드의 100%·200% 글자 배율을 기존 Preview로 확인한다. 공통 코드의 미리보기 선언에는 `ui-tooling-preview`를 유지하고, 화면을 그리는 `ui-tooling`은 Debug에만 추가한다. 모든 빌드에 추가하면 Probe와 Release에도 개발 도구가 포함되므로 제외했다. 기존 미리보기를 재사용할 수 있어 별도 시험 화면은 만들지 않는다. |
| Gradle Wrapper와 Version Catalog | 개발 PC와 CI가 같은 Gradle을 사용한다. 각 스크립트에 플러그인·라이브러리 버전을 반복해 적는 대신 한 파일에서 관리한다. Compose 라이브러리는 BOM으로 호환 버전을 묶는다. | 새 버전이 나와도 자동 변경하지 않는다. 보안 수정, 지원 종료, 필수 기능 호환성 문제가 생기면 변경 전후 빌드와 기기 결과를 비교한다. |
| JUnit 4 로컬 단위 테스트 | 초기 상태와 개발 버전 표시 규칙은 Android 기기 없이 검사할 수 있다. 이 범위에 에뮬레이터를 매번 띄우는 비용을 줄인다. | 화면이 실제로 보이는지, 터치가 통과하는지는 단위 테스트로 판단할 수 없다. 기기 검증을 별도로 기록한다. |
| GitHub Actions의 별도 Android CI | 공통 Harness를 유지하고 모든 대상 브랜치의 PR에서 Android 빌드·테스트·Lint 결과를 구분해 본다. 한 Job에서 Gradle을 한 번 실행해 초기화 중복을 줄인다. | 작업별 독립 재실행이 어렵다. 실행 시간이 늘거나 원인 분리가 어려워지면 Job 분리를 검토한다. 필수 검사 등록은 플랫폼 담당과 협의한다. |

## 재현 기준과 한계

| 항목 | 첫 PR 기준 | 근거 |
|---|---|---|
| 빌드 | JDK 17, Gradle 9.7.1, AGP 9.2.0, Kotlin 및 Compose 컴파일러 2.2.10 | [Wrapper](../../gradle/wrapper/gradle-wrapper.properties) · [Version Catalog](../../gradle/libs.versions.toml) |
| Android | minSdk 30, targetSdk 35, compileSdk 37, Build Tools 36.0.0 | [앱 설정](../../app/build.gradle.kts) · [CI](../../.github/workflows/android-ci.yml) |
| UI와 테스트 | Compose BOM 2026.08.00, Activity Compose 1.10.1, JUnit 4.13.2 | [직접 의존성](../../gradle/libs.versions.toml) |
| 앱 식별 | `kr.co.lgcns.dotori`, Debug는 `.debug` 접미사, 초기 버전 `0.1.0` | PoC 및 데모와 동시 설치를 고려했다. 로그인 제공자 등록 전에 정식 식별자와 서명 정보를 확인한다. |

최소 지원 버전은 Android 11로 유지한다. 일부 PoC처럼 API 34를 전체 앱의 최소 버전으로 올리면 Android 11~13 기기를 지원할 수 없다. 상위 버전에서만 제공하는 화면 캡처 API는 기능을 추가할 때 지원 여부를 확인하고 대체 경로를 정한다.

`targetSdk 35`는 기존 PoC와 같은 조건에서 첫 빌드를 비교하기 위한 초기값이다. 접근성·오버레이 기능을 붙이거나 배포 방식이 바뀔 때 대상 SDK에 따른 동작을 재검토한다. 로컬에서 확인한 버전 관련 Lint 경고는 숨기지 않았다. Gradle 10 전환 전에는 사용 중단 예정 기능의 호출 위치를 확인한다.

## 후속 구현에서 검증할 선택

- **외부 앱 강조**. 도토리 자체 화면에는 Compose를 쓴다. 다른 앱 위의 강조는 접근성 서비스와 `WindowManager`, View 조합을 우선 검토한다. 실제 창과 좌표가 맞고 사용자의 터치가 원래 버튼에 도달하는지 확인한 뒤 결정한다.
- **비동기 처리**. 화면 변경과 취소에 맞춰 진행 중인 작업을 정리하도록 Kotlin Coroutines를 검토한다. 상태 갱신과 한 번만 실행할 발화 명령을 분리한다. 직접 의존성은 해당 기능 PR에서 결정한다.
- **PoC 재사용**. [PoC](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android-poc/tree/6ec9e7867e30abfab38fb9589ec5ce6d554232ff/projects)에서 순수 로직과 회귀 시험을 함께 검토한다. 시연용 앱을 통째로 옮기면 고정 목표와 시험용 설정까지 들어온다. 실제 화면·서버·세션 연결부는 본앱 기준으로 다시 시험한다.

[앱 구조](../architecture/android-overview.md) · [모듈 책임과 계약 쟁점](../architecture/module-responsibilities.md) · [검증 절차](../development/android-setup.md) · [협업 규칙](../development/collaboration.md)

## 12/21 추가: Compose 미리보기 도구는 Debug 빌드에만 넣는다

- 결정: `ui-tooling`을 `debugImplementation`으로 추가한다. `ui-tooling-preview`는 그대로 `implementation`으로 둔다.
- 이유: `@Preview` 선언만으로는 Android Studio가 미리보기를 그리지 못한다. 실제로 그리는 `ui-tooling`이 있어야 공통 카드와 글자 배율별 화면을 확인할 수 있다.
- Debug에만 넣는 이유: 미리보기는 개발할 때만 쓰는 도구라 P1 시험 앱(probe)과 배포용(release)에는 넣지 않는다.
- 버전: Compose BOM이 맞춘다. 버전 목록에 따로 적지 않는다.
- 관련: PR #14 리뷰, WBS 3.4.1.1