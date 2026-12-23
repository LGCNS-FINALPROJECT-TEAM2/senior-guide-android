# ADR-004 공통 안내 코드의 JSON 처리

2026년 12월 20일 · 통합 브랜치 검토안 · [3.3.1.2](https://team-workspace-phi.vercel.app/issues/TEAM-825)

## 배경

[ADR-003](ADR-003-guide-json.md)에서 정한 Gson은 P1 시험 앱에서만 사용합니다. [#12](https://github.com/LGCNS-FINALPROJECT-TEAM2/senior-guide-android/pull/12)의 응답 해석기와 일반 앱의 전송 전 검사는 두 빌드 모두에서 동작해야 합니다.

## 선택과 근거

#12에 포함된 Kotlin 직렬화 플러그인과 kotlinx-serialization-json 1.9.0을 재사용합니다. 응답 자료형에 선언한 기본값과 선택 항목을 해석할 수 있고 Android 기기 없이 같은 코드를 시험할 수 있습니다. 수신 응답은 해석 규칙에 맞춰 확장 필드를 처리합니다. 송신 화면은 고정 문구와 허용 필드로 다시 만든 JSON과 비교하므로 임의 필드가 하나라도 추가되면 거절합니다.

## 영향과 제약

일반 앱에 Gson을 추가하거나 P1 통신부 전체를 교체하지 않습니다. 시험 앱 경계에서만 Gson 객체와 공통 JSON 사이에 변환 비용이 생깁니다. 공통 규격 변경 시 PayloadValidator와 응답 자료형, 시험 표본을 함께 대조합니다. 기존 P1의 WAIT 반복문과 공통 WaitRetry를 동일한 요청에 동시에 등록하지 않습니다.
