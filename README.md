# HELTO — Be the protagonist.
> Life is not a spectator sport. Your life. Your game.

HELTO는 현실의 스포츠 경험을 데이터, 리플레이, 선택적 AI 피드백, 장기적 성장으로 연결하는 모바일 Physical AI 플랫폼이다. Android 우선, iOS도 목표. 전용 카메라 제조 및 웹앱 중심 개발은 제외한다. 현재 Android에서 촬영, 화면의 한 지점 추적, 수동 슛 검토를 시험할 수 있다. 실제 경기 분석 정확도와 장시간 촬영 성능은 아직 검증하지 않았다.

## Android 프로토타입 실행
- [Android 앱](app/android/README.md)에서 참가자 동의를 확인한 후 후면 카메라로 무음 촬영하거나 갤러리 영상을 가져올 수 있다. 원본과 분석 기록은 기기에만 저장한다.
- 미리보기에서 코트 선의 모서리처럼 구별하기 쉬운 지점을 누르면 표시가 따라간다. 추적이 불확실하면 표시가 사라진다. 원본 영상에 표시나 이동 경로를 저장하지 않는다.
- 영상을 재생하다 슛 장면에서 멈추고 종류와 성공 여부를 확인하면 [슛 검토 기록](contracts/shot-review.md)을 바탕으로 득점과 슈팅 지표를 계산한다. 수정하거나 삭제하면 다시 계산하며, 통계 범위는 직접 확인한 슛에 한정된다.
- [Ball arcs](doc/test/ball-arcs.png)의 **Scan**을 누르면 재생 위치 주변 최대 10초 구간에서 주황색 공이 포물선을 그리는 시점을 제안한다. 시간을 누르면 해당 장면에서 [추정 경로](doc/test/peak-review.png)를 확인하거나 숨길 수 있다. 공이 잘 보이는 장면에서 **Sample ball color**를 선택하고 공을 누른 후 **Use color**로 이번 검토에 사용할 색을 지정할 수 있다. 합성 경로로 학습한 v3 모델은 연속된 다섯 프레임의 실제 표시 시각을 반영하고 프레임당 최대 여섯 개의 후보를 비교한다. 경로가 모호하면 제안을 생략한다. 실제 경기에서의 정확도는 아직 검증하지 않았다.
- 포물선의 꼭대기가 보이지 않는 고정 촬영 영상에서는 **Mark rim**으로 림 중심과 너비를 정하고 **Scan**을 누르면 림 부근의 하향 움직임을 찾는다. **Motion** 시간을 눌러 원본에서 직접 확인한다. 화면이 크게 바뀌면 기존 림 표시를 더 이상 적용하지 않는다. **View changed**를 눌러 새 각도를 확인하고 **Move rim**으로 다시 지정한다.
- [공유 데이터 계약](contracts/README.md)과 [Swift 패키지](app/ios/Package.swift)는 동일한 카메라·갤러리 예제를 사용한다. 현재 모의 분석기는 프레임의 타임스탬프와 크기 등 메타데이터를 기록하고 관측 결과는 `UNKNOWN`으로 남긴다.
- JDK 17과 Android SDK 35 환경에서 저장소 루트의 `./gradlew :core:test :app:android:assembleDebug`로 테스트와 빌드를 실행한다. 디버그 APK는 `app/android/build/outputs/apk/debug/android-debug.apk`에 생성된다.

## 문서
- [에이전트 협업 · 알려진 한계와 다음 작업](doc/development/agent-handoff.md)
- [연속 Codex 프로젝트 실행기](doc/development/codex-auto-run.md)
- [전체 대화 및 결정 이력](doc/vision/conversation.md)
- [브랜드](doc/brand/brand.md)
- [사업성 및 페르소나](doc/business/market.md)
- [경쟁사](doc/business/competitors.md)
- [SW 아키텍처](doc/architecture/software-architecture.md)
- [Native-first ADR](doc/architecture/ADR-0001-native-mobile-capture.md)
- [카메라 품질과 Fusion](doc/architecture/capture-fusion.md)
- [범용 Vision 및 연구](doc/research/vision.md)
- [경기 기록·고급 지표·Rating](doc/algorithm/metrics.md)
- [Replay·Coach·POTG](doc/algorithm/replay.md)
- [데이터 계약·보안](doc/database/contracts.md)
- [모바일 UI](doc/ui-ux/mobile.md)
- [Go/No-Go 및 TDD](doc/test/validation.md)
- [이미지 목록](image/README.md)

## 상세 대화 보존본 (요약 문서와 별도)
- [Android/iOS 내부 구조, HELTO 목표 아키텍처, 카메라 병렬 처리, 다중 카메라 Fusion, FPS 목표 및 구현 순서](doc/architecture/mobile-architecture-original.md)
- [HEROS vs HELTO 전체 비교표, 기업 철학, 브랜드 세계관 및 슬로건](doc/brand/heros-vs-helto-original.md)
- [HELTO 브랜드 세계관 SVG](image/brand/helto-worldview.svg)
