# Android 개발 환경 설정

[저장소 소개](../../README.md) · [협업 규칙](collaboration.md) · [기술 선택 근거](../adr/ADR-001-android-bootstrap.md)

목표는 새 개발 PC에서 소스 수정 없이 도토리 첫 화면을 여는 것이다. Android 저장소 하나만 받으면 된다. 다른 서비스나 PoC의 로컬 경로를 참조하지 않는다.

## 1. 프로젝트 받기

GitHub 읽기 권한이 있는 계정으로 작업할 상위 폴더에서 실행한다. 이미 내려받았다면 기존 저장소를 연다.

```bash
git clone https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android.git
cd senior-guide-android
git status -sb
```

첫 PR 병합 전에 검토할 때는 PR에 올라온 작업 브랜치를 선택한다. 예를 들어 원격에 첫 PR 브랜치가 올라온 뒤에는 `git switch feat/3.7.1-android-bootstrap`으로 전환한다. 저장소 루트에 `settings.gradle.kts`와 `gradlew`가 있는지 확인한다.

## 2. JDK와 SDK 맞추기

> **터미널에서 처음 빌드한다면** Android Studio로 프로젝트를 열기 전에는 `local.properties`가 없을 수 있다. `ANDROID_HOME` 등으로 Gradle이 SDK를 찾으면 파일을 만들 필요가 없다. SDK를 찾지 못하면 첫 빌드 전에 아래 안내대로 저장소 루트에 파일을 만든다.

| 항목 | 설정과 확인 방법 |
|---|---|
| JDK | 17을 설치한다. 터미널에서 `java -version`과 `javac -version`을 확인하고 `JAVA_HOME`을 JDK 루트로 지정한다. |
| Android Studio | AGP 9.2를 지원하는 버전에서 저장소 루트를 연다. Settings → Build, Execution, Deployment → Build Tools → Gradle에서 Gradle JDK를 17로 고른다. IDE 실행용 런타임은 그대로 둬도 된다. |
| SDK Manager | SDK Platforms에서 Android API 37.0, SDK Tools에서 Build Tools 36.0.0과 Platform-Tools를 설치한다. 세부 버전이 숨겨져 있으면 Show Package Details를 켠다. |
| 가상 기기 | 필요하면 Emulator와 시스템 이미지를 설치한다. 최소 지원 버전을 확인할 때는 API 30 기기를 사용한다. |
| Gradle | 저장소 Wrapper가 9.7.1을 사용한다. 별도 전역 Gradle 설치는 필요 없다. 첫 실행에는 배포 파일과 의존성을 받을 네트워크가 필요하다. |

### SDK 경로 확인과 local.properties 설정

SDK Manager의 **Android SDK Location** 또는 터미널에서 확인한 SDK 설치 경로를 사용한다. Windows PowerShell에서는 `$env:ANDROID_HOME`, macOS와 Linux에서는 `echo "$ANDROID_HOME"`으로 환경 변수 값을 확인할 수 있다.

`settings.gradle.kts` 옆에 `local.properties`가 있으면 기존 `sdk.dir`을 확인한다. 직접 생성할 때는 확장자가 `.txt`로 끝나지 않도록 주의한다. 아래 예시 중 자기 운영체제에 맞는 한 줄을 골라 사용자 이름과 경로를 실제 설치 위치로 바꾼다.

```properties
# Windows
sdk.dir=C\:/Users/USERNAME/AppData/Local/Android/Sdk
```

```properties
# macOS
sdk.dir=/Users/USERNAME/Library/Android/sdk
```

```properties
# Linux
sdk.dir=/home/USERNAME/Android/Sdk
```

Windows에서는 드라이브 문자 뒤의 콜론을 `\:`로 적고 경로 구분에 `/`를 쓴다. `local.properties`는 [Git 제외 목록](../../.gitignore)에 있다. 개인 경로를 공유 Gradle 설정에 적지 않는다.

Android Studio를 사용하면 **Sync Project with Gradle Files**를 실행한다. 터미널에서는 아래 명령으로 Gradle 9.7.1, JDK 17, 루트 `Dotori`와 `:app`을 확인한다. macOS와 Linux에서는 `.\gradlew.bat` 대신 `./gradlew`를 쓴다.

```powershell
.\gradlew.bat --version
.\gradlew.bat projects
```

## 3. Python과 pre-commit 설치

빌드와 앱 실행만 확인할 때는 4절로 이동한다. 커밋할 개발자는 각 저장소를 처음 복제한 뒤 Git 훅을 한 번 등록한다. [팀 설정](../../.pre-commit-config.yaml)에 따라 커밋 직전에 비밀값·개인 키·대용량 파일과 `main` 직접 커밋을 검사한다.

1. [Python 3](https://www.python.org/downloads/)와 pip를 설치하고 새 터미널을 연다. 이미 설치했다면 아래 첫 두 명령으로 버전을 확인한다.
2. `.pre-commit-config.yaml`이 있는 저장소 루트에서 아래 명령을 순서대로 실행한다. Windows에서는 `py`를 사용한다. 실제 Python이 `python` 또는 `python3`으로 실행되는 환경에서는 모든 줄의 `py`를 같은 명령으로 바꾼다. 가상환경을 쓴다면 훅이 참조하는 환경을 설치 후에도 유지한다.

```powershell
py --version
py -m pip --version
py -m pip install pre-commit
py -m pre_commit install
py -m pre_commit validate-config
```

3. 설치 출력에서 `.git/hooks/pre-commit` 등록을 확인한다. `validate-config`는 설정 문법만 확인하며 성공하면 출력 없이 끝날 수 있다. 작업 브랜치에서 아래 명령으로 커밋 없이 훅을 실행한다. 최초 실행에는 검사 도구를 내려받을 네트워크가 필요하다.

```powershell
py -m pre_commit run --all-files
```

`--all-files`는 Git이 추적하는 파일을 훅에 전달한다. 이 저장소의 Gitleaks는 스테이징된 변경만, 대용량 파일 검사는 새로 추가된 파일만 검사한다. 실제 커밋 전에는 `git add`로 커밋할 변경을 선택한 뒤 `py -m pre_commit run`으로 해당 변경을 확인한다.

실패하면 출력된 검사 이름과 파일을 확인하고 원인을 해결한 뒤 다시 실행한다. 검증 전용 브랜치에서는 소스를 수정하지 않고 실패한 검사와 오류를 워크스페이스에 기록한다. 비밀값은 기록에서 제외한다.

## 4. 로컬에서 CI와 같은 검사 실행

저장소 루트에서 운영체제에 맞는 한 줄을 실행한다. `--continue`는 한 작업이 실패해도 실행 가능한 다른 검사를 계속한다. 종료 코드와 개별 결과를 모두 확인한다.

**Windows PowerShell**

```powershell
.\gradlew.bat --no-daemon --continue --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

**macOS · Linux**

```bash
./gradlew --no-daemon --continue --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

| 작업 | 성공 기준 | 생성 파일 |
|---|---|---|
| `:app:assembleDebug` | Debug APK 생성 | `app/build/outputs/apk/debug/app-debug.apk` |
| `:app:testDebugUnitTest` | 실제 실행한 테스트가 있고 실패·오류 0건 | `app/build/reports/tests/testDebugUnitTest/index.html` |
| `:app:lintDebug` | Lint 오류 0건. 경고는 원인과 영향 확인 | `app/build/reports/lint-results-debug.html` |

한 작업만 다시 검사하려면 Wrapper 뒤에 표의 작업명 하나만 넣는다. 기존 결과를 재사용하지 않고 단위 테스트를 실행할 때는 `:app:testDebugUnitTest --rerun-tasks`를 쓴다. 이는 새 PC에서 의존성을 처음 내려받는 시험과 구분한다.

### Lint 경고 판단 기준

첫 PR 검증 당시 오류는 0건, 경고는 6건이었다. 새 버전이 공개되면 같은 코드에서도 경고 수가 달라질 수 있다. 개수만으로 통과 여부를 판단하지 말고 HTML 보고서에서 경고 ID와 영향 범위를 확인한다.

| 구분 | 처리 방법 |
|---|---|
| 오류(`Error`·`Fatal`) | 원인을 해결하고 병합 전에 다시 검사한다. |
| 도구·라이브러리 업데이트 안내 5건 | Gradle, Android Gradle Plugin, Compose BOM, Activity Compose, Kotlin Compose 플러그인은 [초기 설계 기준](../adr/ADR-001-android-bootstrap.md)을 유지한다. 버전 변경은 별도 작업에서 호환성과 빌드·테스트 결과를 확인한다. |
| `OldTargetApi` 1건 | 첫 빌드를 PoC와 비교하기 위해 `targetSdk 35`를 유지한다. 접근성·오버레이 기능을 추가하거나 배포 방식이 바뀔 때 Android 호환성 동작을 다시 검토한다. |
| 새 경고 | 경고 ID, 발생 위치, 원인과 영향을 확인해 팀에 공유한다. 근거 없이 경고를 숨기거나 버전을 일괄 변경하지 않는다. |

## 5. 앱 실행과 확인

Android Studio에서 `app` 구성과 기기를 선택하고 Run을 누른다. 실기기는 개발자 옵션에서 USB 디버깅을 켜고 연결한 PC를 승인한다. 터미널을 쓸 때는 SDK의 `platform-tools`를 PATH에 추가한 뒤 아래 명령을 실행한다.

```bash
adb devices -l
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n kr.co.lgcns.dotori.debug/kr.co.lgcns.dotori.MainActivity
```

대상이 여러 대면 각 명령의 `adb` 뒤에 `-s 기기번호`를 붙인다. `device` 상태의 기기를 선택한다. Debug 패키지에는 `.debug`가 붙고 Activity 클래스에는 붙지 않는다.

- 첫 화면에서 도토리 제목, 한국어 소개 문구와 개발용 버전을 확인한다.
- 글자 크기를 키우고 화면을 회전한다. 스크롤로 모든 문구를 읽을 수 있고 시스템 표시줄에 가리지 않는지 확인한다.
- TalkBack이 제목과 문구를 읽는지 확인한다. 종료 후 재실행해 중복 안내나 비정상 종료가 없는지 본다.
- 실기기와 에뮬레이터 결과를 구분해 기기 모델, API 수준, 검증한 커밋, 관찰 결과를 PR에 남긴다. 이 단계의 기본 화면에는 외부 앱 접근 권한이 필요 없다.

### 홈 화면 검증

12월 19일 변경본은 [공통 디자인 수치 2절](https://team-workspace-phi.vercel.app/issues/TEAM-752)과 [APP-NF-03](https://team-workspace-phi.vercel.app/outputs/manage?doc=A-03&item=APP-NF-03)의 기본 배율을 적용한다. sp는 기기 글자 배율을 따르는 단위다.

| 첫 화면에서 확인할 문구 | 테마 역할 | 12월 17일 | 변경 후 |
|---|---|---|---|
| 도토리 | 화면 제목 `headlineMedium` | 40sp | 28sp |
| 스마트폰 사용을 한 단계씩 도와드려요. | 본문 `bodyLarge` | 22sp | 20sp |
| 개발용 빌드 0.1.0 | 보조 `bodySmall` | 18sp | 18sp |

[가독성 테스트](../../app/src/test/kotlin/kr/co/lgcns/dotori/ui/home/HomeReadabilityTest.kt)는 기본 크기 세 값과 제목 대비 4.5:1 이상, 본문·보조 대비 7:1 이상을 검사한다. 색상과 서체는 임시값이다. 기기에서는 다음을 따로 확인한다.

1. 앱을 열고 제목, 소개, 개발용 버전을 확인한다. 앱을 종료하고 다시 열어도 이전 안내가 없어야 한다.
2. 에뮬레이터에서 글자와 표시 크기를 키운 뒤 가로로 돌린다. 아래 문구가 보이지 않으면 위로 밀어 마지막 줄까지 읽을 수 있는지 확인한다.
3. 시스템 야간 모드에서 제목과 본문이 보이는지 확인한다. 현재 앱은 밝은 색상만 정의한다.
4. TalkBack을 켜고 제목, 소개, 버전 순으로 초점을 옮긴다. 장식 그림을 따로 읽거나 소개를 두 번 읽지 않는지 듣는다. 시험 뒤 설정을 원래대로 돌린다.

**12월 19일 변경본**. API 37 에뮬레이터에 Debug APK를 설치했다. 시스템 글자 배율을 100%, 200%로 각각 설정하고 앱을 완전히 종료한 뒤 다시 열었다. 두 경우 모두 세로 화면에서 제목, 소개 전체와 버전이 겹치거나 잘리지 않았다. 배율을 원래의 100%로 복원했다.

[12월 19일 실기기 검증 기록](https://team-workspace-phi.vercel.app/issues/TEAM-542)에 따르면 `f12f4ba` 빌드를 Android 17 실기기 SM-S948N에 설치했다. 첫 실행과 강제 종료 뒤 재실행을 확인했다. 세로 화면에서 글자 배율 100%와 200% 모두 제목·소개·버전이 겹치거나 잘리지 않았다. 시험 뒤 100%로 복원했다. 이 변경본의 가로 회전과 TalkBack 낭독은 미확인이다.

**12월 17일 시험 기록** (제목 40sp, 소개 22sp, 버전 18sp). 아래 결과는 변경 후 기기 검증과 분리한다.

| 기기와 조건 | 관찰한 결과 |
|---|---|
| Android 17 실기기 SM-S948N | 설치 직후와 강제 종료 뒤 다시 실행했을 때 제목·소개·버전의 표시 영역이 분리됐다. |
| Android 17 에뮬레이터 1080×2400 | 기본 420dpi에서 글자 배율 1.0과 2.0, 540dpi에서 2.0으로 세 문구가 모두 표시됐다. |
| 540dpi, 글자 배율 2.0, 가로, 야간 모드 | 세로 스크롤로 소개와 하단 버전까지 확인했다. 재실행 뒤 첫 부분으로 돌아왔다. 기기 설정을 복원하고 기본 배치를 재확인했다. |
| TalkBack | 서비스 연결, 터치 탐색과 접근성 오디오 재생을 확인했다. 한국어 낭독 내용과 순서, 중복 여부는 직접 청취가 필요하다. |

[HomeReadabilityTest](../../app/src/test/kotlin/kr/co/lgcns/dotori/ui/home/HomeReadabilityTest.kt)는 테마의 글자 크기와 명암비를 검사한다. 화면에 실제 배치된 결과와 낭독은 위 절차로 확인한다.

## 6. 문제 해결

| 증상 | 먼저 확인할 항목 |
|---|---|
| Windows에서 `python` 실행 시 Microsoft Store가 열리거나 명령을 찾지 못함 | PowerShell에서 `Get-Command python`으로 경로를 확인한다. `py --version`이 동작하면 3절의 명령을 그대로 사용한다. 둘 다 실행되지 않으면 Python 설치 여부, PATH와 Windows 설정의 앱 실행 별칭을 확인하고 터미널을 다시 연다. |
| `pip` 또는 `pre-commit` 명령을 찾지 못함 | 3절에서 사용한 Python으로 `py -m pip --version`과 `py -m pre_commit --version`을 확인한다. 가상환경을 사용했다면 같은 환경을 활성화하고 누락된 도구를 설치한다. |
| `SDK location not found` 또는 `PropertyEscape` | SDK Location과 `sdk.dir`을 비교한다. Windows 예시의 `C\:/` 표기를 확인한다. |
| `android-37.0` 또는 Build Tools를 찾지 못함 | SDK Manager에서 정확한 버전이 설치됐는지 확인한다. CI의 패키지명은 `platforms;android-37.0`과 `build-tools;36.0.0`이다. |
| IDE와 터미널의 빌드 결과가 다름 | Gradle JDK, `JAVA_HOME`, Wrapper의 `--version` 결과를 비교한다. |
| 의존성을 내려받지 못함 | Gradle 오프라인 모드, 프록시, Google Maven과 Maven Central 접속 여부를 확인한다. |
| Linux에서 `Permission denied` 또는 `^M` | `git ls-files --stage gradlew`의 모드가 `100755`인지, `git ls-files --eol gradlew`가 LF인지 확인한다. 실행 권한은 `chmod +x gradlew`로 복구한다. |
| `adb`가 `unauthorized`이거나 목록이 비어 있음 | 기기 잠금을 풀고 USB 디버깅 승인, 데이터 케이블, 선택한 기기를 확인한다. |
| 설치 시 서명 충돌 | 같은 앱 ID의 기존 설치본이 다른 키로 서명됐는지 확인한다. 데이터가 필요한 경우 삭제 전에 보존 방법을 먼저 정한다. |
