# 도토리 Android

도토리는 시니어가 스마트폰에서 다음에 누를 곳을 찾도록 돕는 Android 앱입니다. 사용자가 직접 조작할 수 있도록 화면을 강조하고 글자와 음성으로 안내하는 것이 목표입니다.

[개발 환경 설정](docs/development/android-setup.md) · [브랜치와 PR 협업 규칙](docs/development/collaboration.md) · [앱 구조](docs/architecture/android-overview.md) · [M01~M16 책임과 입출력](docs/architecture/module-responsibilities.md) · [기술 선택 근거](docs/adr/ADR-001-android-bootstrap.md)

## 지금 실행할 수 있는 범위

[첫 개발 작업](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android/issues/3)에서는 앱을 실행하면 도토리 그림과 안내 문구가 나옵니다. Debug 빌드는 버전도 표시합니다. [공통 디자인 수치](https://team-workspace-phi.vercel.app/issues/TEAM-752)에 맞춰 제목 28sp, 소개 20sp, 개발용 버전 18sp를 씁니다. 서비스 홈(109)의 요청 버튼과 이어 하기는 후속 작업입니다. 서버, 계정, API 키, 접근성 권한 없이 첫 화면을 확인할 수 있습니다. 외부 앱 화면 인식, 오버레이, 음성 안내와 서버 연동은 후속 작업입니다.

[홈 화면 검증 기록](docs/development/android-setup.md#홈-화면-검증)과 [서비스 홈 명세 비교](docs/architecture/android-overview.md#개발용-홈과-서비스-홈)를 구분해 확인하세요. [P0·P1 시험 결과와 후속 검증](docs/architecture/module-responsibilities.md#계약-병합-전-대조표)은 통신과 실제 화면 안내를 담당할 팀원이 참고할 자료입니다.

## 처음 빌드하기

[PR #4](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android/pull/4) 검증은 `feat/3.7.1-android-bootstrap`에서 진행합니다. 병합 후에는 최신 `main`에서 시작합니다. [검증 작업 3.7.1.3](https://team-workspace-phi.vercel.app/issues/TEAM-542)에서 기기별 결과와 남은 확인을 볼 수 있습니다.

1. [개발 환경 가이드](docs/development/android-setup.md)에 따라 JDK 17, Android SDK Platform 37.0, Build Tools 36.0.0을 준비합니다.
2. Android Studio에서 `settings.gradle.kts`가 있는 저장소 루트를 열고 Gradle Sync를 실행합니다.
3. 아래 명령으로 Debug APK를 만들거나 Android 11 이상 기기를 선택해 `app`을 실행합니다.

**Windows PowerShell**

```powershell
.\gradlew.bat :app:assembleDebug
```

**macOS · Linux**

```bash
./gradlew :app:assembleDebug
```

APK는 `app/build/outputs/apk/debug/app-debug.apk`에 생성됩니다. Debug 앱 ID는 `kr.co.lgcns.dotori.debug`입니다.

## 코드를 찾을 때

| 작업 | 시작 위치 |
|---|---|
| 앱 진입과 첫 화면 | [MainActivity](app/src/main/kotlin/kr/co/lgcns/dotori/MainActivity.kt) → [DotoriApp](app/src/main/kotlin/kr/co/lgcns/dotori/DotoriApp.kt) → [HomeScreen](app/src/main/kotlin/kr/co/lgcns/dotori/ui/home/HomeScreen.kt) |
| 초기 상태와 테스트 | [HomeUiState](app/src/main/kotlin/kr/co/lgcns/dotori/ui/home/HomeUiState.kt) · [HomeUiStateTest](app/src/test/kotlin/kr/co/lgcns/dotori/ui/home/HomeUiStateTest.kt) |
| 화면 문구와 디자인 | [문자열](app/src/main/res/values/strings.xml) · [Compose 테마](app/src/main/kotlin/kr/co/lgcns/dotori/ui/theme/) |
| SDK와 라이브러리 버전 | [앱 빌드 설정](app/build.gradle.kts) · [버전 목록](gradle/libs.versions.toml) · [Gradle Wrapper](gradle/wrapper/gradle-wrapper.properties) |
| 기능별 작업 영역 | [패키지와 검토 분담안](docs/architecture/android-overview.md) · [모듈별 검증 사례](docs/architecture/module-responsibilities.md) |

## PR을 열기 전에

작업별 브랜치에서 아래 검사를 실행하고 결과를 PR에 남깁니다. 기본 병합 대상은 `main`입니다. [협업 규칙](docs/development/collaboration.md)에서 커밋·PR 예시와 리뷰 절차를 확인하세요.

```powershell
.\gradlew.bat --no-daemon --continue --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

macOS와 Linux에서는 명령 앞의 `.\gradlew.bat`을 `./gradlew`로 바꿉니다. [Android CI](.github/workflows/android-ci.yml)는 빌드·테스트·Lint를 실행하고 [공통 Harness](.github/workflows/harness.yml)는 보안과 브랜치·PR 형식을 검사합니다.

## 관련 자료

[워크스페이스 분석 산출물](https://team-workspace-phi.vercel.app/outputs/analysis) · [팀 공통 규칙](https://github.com/LGCNS-FINALPROJECT-TEAM2/.github/blob/main/AGENTS.md) · [백엔드](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-backend) · [AI](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-ai) · [Android PoC](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android-poc)
