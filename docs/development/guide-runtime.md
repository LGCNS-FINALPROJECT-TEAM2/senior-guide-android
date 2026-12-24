# 일반 앱과 P1에서 안내를 한 번 시작하기

[3.5.2.4 공통 실행 기반](https://team-workspace-phi.vercel.app/issues/TEAM-867) · [공통 설계](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android/blob/3fea7e565062693d1a92c07c0db0f912ef4ce5fd/docs/architecture/android-overview.md)

일반 앱에서 접근성 설정을 열어 **도토리 안내**를 켜고 돌아온 다음 **안내 시작**을 누릅니다. ‘안내 요청을 받았어요.’가 표시됩니다. **안내 닫기**를 누르면 다음 요청을 받을 수 있습니다. 안내 중에는 [코레일톡 화면 전환](guide-integration.md#화면-전환과-권한-해제)을 감지합니다. 실제 서버 전송은 3.5.2.3에서 연결합니다. 음성 안내 요청에서 마이크를 거부해도 일반 시작은 사용할 수 있습니다.

## 한 번만 전달하는 방법

- 석주가 관리하는 `DotoriApplication`은 프로세스 안에서 `GuideRuntime` 하나를 유지합니다. 화면 생성과 서비스 연결 자체는 시작 이벤트를 보내지 않습니다.
- 선아의 [3.2.1.1](https://team-workspace-phi.vercel.app/issues/TEAM-828)에서 토리 버튼을 누른 사실을 받으면 대기 중에는 `app.startGuide(GuideSource.TORI)`를 호출합니다. 이미 안내 중인 경우에는 기존 안내를 유지하고 306 메뉴를 여는 이벤트를 보냅니다. 화면과 서비스에서 동시에 시작하지 않습니다.
- 수경의 [3.5.1.1](https://team-workspace-phi.vercel.app/issues/TEAM-827)에서는 `DotoriApplication.startGuide`의 수신부에서 시작 출처를 엔진 이벤트로 한 번 변환합니다. 엔진이 목표와 현재 상태를 보고 동작을 결정합니다. 커넥톰이나 로그인 판단은 실행 기반에 추가하지 않습니다.

다음은 호출 규칙을 확인하는 순수 Kotlin 예시입니다. 실제 앱에서는 이미 만들어진 runtime을 사용합니다.

```kotlin
val runtime = GuideRuntime()
val received = mutableListOf<GuideSource>()
lateinit var complete: () -> Unit
val accepted = runtime.dispatch(GuideSource.HOME) { source, finish ->
    received += source
    complete = finish
}
check(accepted && received.size == 1)
check(!runtime.dispatch(GuideSource.TORI) { _, _ -> error("중복 호출") })
complete()
```

같은 요청을 처리하는 동안 두 번째 호출은 false입니다. 종료·취소 시 해당 호출의 완료 함수를 실행합니다. 이전 완료 함수가 늦게 실행돼도 다음 호출을 해제하지 않습니다. 전달 중 예외가 나면 호출을 해제하고 예외를 호출자에게 돌려줍니다. 완료 함수는 서버 종료 요청을 보내지 않습니다.

## 빌드별 범위

| 구분 | 연결과 제한 |
| --- | --- |
| 일반 앱 | MainActivity와 접근성 서비스가 같은 애플리케이션을 사용합니다. 연결이 끊기면 진행 상태를 해제합니다. [3.3.1.2 통합본](guide-integration.md)은 안내를 시작하고 화면을 명시적으로 요청할 때만 보호 검사를 거쳐 읽습니다. |
| Debug | 개발용 공급자가 실행 중인 DebugGuideConfig.configure(base, token)에 보안 주소와 시험 인증을 함께 전달합니다. 유효하지 않으면 기존 값도 해제합니다. clear() 또는 프로세스 종료로 폐기합니다. 코드는 인증값을 파일이나 로그에 쓰지 않습니다. |
| Probe | 별도 GuideActivity와 RailService만 등록합니다. 최초 발화와 목표 직접 전송은 공통 진입점에서 시작합니다. 기존 세션의 답변·재조회·종료는 새 시작이 아닙니다. 합성 입력과 진단은 이 빌드에만 둡니다. |
| Release | 개발용 공급자와 P1 화면을 포함하지 않습니다. 정식 연결 정보가 없으면 GuideTransport.newCall은 null을 반환합니다. |

일반 앱의 `GuideTransport.newCall`은 연결 정보가 있을 때 발화(`intent`)와 종료(`end`) 요청을 준비합니다. 직접 전송하거나 재조회하지 않습니다. 화면(`next`)은 연결 정보가 있어도 이 경로에서 항상 거절합니다. [3.5.2.3](https://team-workspace-phi.vercel.app/issues/TEAM-832)에서 현재 화면과 버튼을 검사한 뒤 전용 경로로 보냅니다. P1은 기존 연결 객체를 이용합니다. [3.3.1.2](https://team-workspace-phi.vercel.app/issues/TEAM-825)에서 화면 보호와 취소, 강조선을 통합합니다.

## P1 없는 휴대폰에서 확인하기

1. P1이 설치되지 않은 별도 휴대폰에 일반 개발 앱만 설치합니다. 시작 화면에 시험용 서버 설정이나 고정 목표 전송 버튼이 없는지 확인합니다.
2. 접근성 설정에서 도토리 안내를 켜고 돌아옵니다. 안내 시작을 누르기 전에는 접수 문구가 없어야 합니다.
3. 개발 도구에서 `DotoriApplication.startGuide`의 `activeSource = event` 줄에 중단점을 둡니다. 안내 시작을 한 번 누르고 실행을 재개합니다. 화면을 회전해도 이 줄에 다시 멈추지 않아야 합니다.
4. 안내 닫기를 누르고 다시 시작합니다. 새 요청에서 한 번만 멈춰야 합니다. 접근성 서비스를 끄면 안내가 종료되고 연결 안내로 돌아와야 합니다.
5. 마이크를 거부해도 일반 안내가 시작되는지 확인합니다. 기기와 앱 버전, 동작별 접수 횟수만 기록합니다. 사용자 발화와 인증 정보는 남기지 않습니다.

## 접근성 피드백 중단과 안내 종료 구분하기

Android의 [onInterrupt()](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#onInterrupt())는 음성이나 진동 같은 피드백을 멈추라는 요청입니다. 현재 일반 앱의 접근성 서비스는 직접 내보내는 피드백이 없어 안내 상태를 그대로 둡니다. 음성이나 진동을 추가할 때도 이 요청에서는 재생 중인 출력만 멈춥니다.

1. 다른 접근성 서비스에 영향을 주지 않도록 도토리 안내만 켠 가상 기기에서 일반 Debug 앱을 실행합니다. 안내를 시작하고 접수 문구를 확인합니다.
2. 별도 시험 앱에서 [AccessibilityManager.interrupt()](https://developer.android.com/reference/android/view/accessibility/AccessibilityManager#interrupt())를 한 번 호출합니다. 도토리의 접근성 연결과 접수 문구가 유지돼야 합니다. 같은 안내 중에 다시 시작을 요청하면 `startGuide`가 `false`를 반환해야 합니다.
3. 안내 닫기를 누릅니다. 연결은 유지되고 다시 시작할 수 있어야 합니다.
4. 다시 안내를 시작한 뒤 설정에서 도토리 안내를 끕니다. 이번에는 진행 상태가 해제되고 연결 안내가 표시돼야 합니다.

별도 앱이 없으면 Android Studio에서 일반 앱을 디버깅합니다. 안내 시작 후 `MainActivity.onCreate`의 `setContent` 줄에 중단점을 설정하고 화면을 회전합니다. 중단점에서 식 평가로 아래 첫 줄을 실행하고 앱을 재개합니다. 중단 요청이 처리된 뒤 화면을 다시 회전해 같은 줄에서 나머지 세 식을 확인합니다. 이 방법은 같은 앱에서 중단을 요청합니다.

```kotlin
getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.interrupt()

app.connected // true
app.activeSource // HOME
app.startGuide(GuideSource.TORI) // false
```
