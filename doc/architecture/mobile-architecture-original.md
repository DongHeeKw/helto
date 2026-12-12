# HELTO 모바일 아키텍처 — 대화 상세 보존본

> 2026-12-13. 기존 대화의 설명, 순서, 수치와 도식의 정보를 보존한다. 깨진 표는 Markdown 표로 복원했고, 채팅에서 렌더링되었던 도식은 Mermaid로 옮겼다. 원본 설명의 설계 목표는 실제 측정 결과가 아니다. 기존 [SW 아키텍처](software-architecture.md)와 [ADR](ADR-0001-native-mobile-capture.md)을 대체하지 않는다.

# 1. Web App vs Native App

HELTO는 웹앱이 아니라 모바일 네이티브 앱을 중심으로 설계하는 게 적합해. 다만 Android만 가능한 것은 아니고, iOS에서도 OS가 제공하는 카메라 API를 직접 사용할 수 있어.

스마트폰의 기본 카메라 앱을 제어하는 것이 아니라, **HELTO 자체가 카메라 애플리케이션이 되는 것**이야.

웹에서도 `getUserMedia()`를 통해 카메라 영상에 접근할 수 있어. 하지만 HELTO의 최종적인 요구사항을 고려하면 브라우저라는 중간 계층이 제약이 될 수 있어.

| 요구사항 | Web App | Android Native | iOS Native |
|---|---|---|---|
| 카메라 접근 | 가능 | 가능 | 가능 |
| 실시간 객체 추적 | 조건부 가능 | 유리 | 유리 |
| 카메라 프레임 직접 처리 | 제한적 제어 | 가능 | 가능 |
| 노출·초점·렌즈 제어 | 제한적 | 유리 | 유리 |
| GPU/NPU 추론 | 브라우저 의존 | 가능 | 가능 |
| 장시간 경기 촬영 | 제약 있음 | 유리 | 유리 |
| AR 오버레이 | 조건부 가능 | 가능 | 가능 |
| 공간 인식 | 제한적 | ARCore | ARKit |
| 고성능 영상 편집 | 조건부 가능 | 유리 | 유리 |
| 기기 간 영상 융합 | 가능 | 가능 | 가능 |
| 하드웨어 센서 활용 | 제한적 | 유리 | 유리 |
| 앱스토어 출시 | 별도 패키징 필요 | Google Play | App Store |

HELTO의 카메라는 단순한 입력 장치가 아니야. **현실을 데이터로 변환하는 가장 중요한 인터페이스**야. 따라서 이 부분의 기술적 제어권을 최대한 확보하는 것이 맞아.

# 2. Android와 iOS의 내부 구조

이전 대화의 이미지 참조(외부 로고/사진 링크이며 HELTO 자체 생성 이미지가 아님):
- [File:Android logo 2019 (stacked).svg - Wikimedia Commons](https://images.openai.com/static-rsc-4/yc4vP5k5OhX3bdGlHpxBUJGUZekEKUxRa7M4iQ8P2hDsvc1RZ5H-U6gmuzp5EieKmxDFoxdKVq0byaIBjFY1ldWzsUMe-BV2Ahf4thBf8AlpWpi-Ze3viqXEYgeK6r60EWKJVqHJhTVMjpoU60NZaXMrUsZQMR5AQ7JYK4SmqCE?purpose=inline)
- [ICONSIAM : Shopping — iOS 옆에 사용된 이미지](https://images.openai.com/static-rsc-4/s4RDqF0kL6VC0nhemzMS3O0yN0a7Kqv3rf078ActcqbMgvqkdEvxsEW8C5eSWsqmPQreg4K9O0HhHmnNLpSKsM5AxvAZ1tAHJ9dWRL4YVsPNqA3ZlqjMHEkS7cymhcP2ZbywUn5zFeqdjX9ONHfeyhxtt6wnY0vRQwGIvM0nufc?purpose=inline)

```mermaid
flowchart TD
  subgraph Android
    A1["Application<br/>Kotlin · Jetpack Compose"] --> A2["Camera Framework<br/>CameraX / Camera2"]
    A2 --> A3["AI Runtime<br/>LiteRT / ONNX Runtime"]
    A3 --> A4["Graphics<br/>OpenGL ES / Vulkan"]
    A4 --> A5["Operating System<br/>Android"]
    A5 --> A6["Hardware<br/>Camera · GPU · NPU · IMU"]
  end
  subgraph iOS
    I1["Application<br/>Swift · SwiftUI"] --> I2["Camera Framework<br/>AVFoundation"]
    I2 --> I3["AI Runtime<br/>Core ML / ONNX Runtime"]
    I3 --> I4["Graphics<br/>Metal"]
    I4 --> I5["Operating System<br/>iOS"]
    I5 --> I6["Hardware<br/>Camera · GPU · Neural Engine · IMU"]
  end
```

| 계층 | Android | iOS |
|---|---|---|
| Application | Kotlin · Jetpack Compose | Swift · SwiftUI |
| Camera Framework | CameraX / Camera2 | AVFoundation |
| AI Runtime | LiteRT / ONNX Runtime | Core ML / ONNX Runtime |
| Graphics | OpenGL ES / Vulkan | Metal |
| Operating System | Android | iOS |
| Hardware | Camera · GPU · NPU · IMU | Camera · GPU · Neural Engine · IMU |

Android의 CameraX는 카메라 미리보기, 영상 촬영, 프레임 분석을 동일한 카메라 세션에서 수행하도록 지원해. Camera2는 보다 세밀한 제어가 필요한 경우 사용할 수 있고.

Apple도 AVFoundation의 `AVCaptureVideoDataOutput`을 통해 영상 프레임을 직접 전달받아 처리할 수 있어.

따라서 스마트폰을 루팅하거나 OS 자체를 수정할 필요는 없어. 정상적인 OS 권한과 공식 SDK를 사용하면 돼.

참고: [CameraX architecture](https://developer.android.com/media/camera/camerax/architecture), [CameraX image analysis](https://developer.android.com/media/camera/camerax/analyze), [AVCaptureVideoDataOutput](https://developer.apple.com/documentation/avfoundation/avcapturevideodataoutput). 이 계층도는 개념적 분류이며 모든 호출이 순차적으로 각 계층을 거친다는 뜻은 아니다.

# 3. 그러면 Flutter, React Native는 어떨까?

| 개발 방식 | 개발 효율 | 카메라 제어 | 유지보수 | HELTO 적합성 |
|---|---|---|---|---|
| React Native | 높음 | 네이티브 모듈 필요 | 유리 | 중간 |
| Flutter | 높음 | 네이티브 확장 가능 | 유리 | 높음 |
| Kotlin Multiplatform | 높음 | 플랫폼별 구현 | 유리 | 높음 |
| Kotlin + Swift | 보통 | 매우 유리 | 개발 공수 증가 | 매우 높음 |
| Web / PWA | 높음 | 브라우저 의존 | 유리 | 낮음 |

Flutter도 플랫폼별 네이티브 코드를 호출할 수 있으므로 기술적으로 충분히 고려할 수 있어.

하지만 HELTO는 일반적인 쇼핑몰이나 커뮤니티 앱이 아니야. 카메라, 영상 처리, 실시간 렌더링이 제품의 핵심이라는 점에서 일반적인 앱과 다른 선택을 해야 해.

**Android Native First, Cross-Platform Ready.**

Android에서 먼저 검증하되 iOS로 확장할 수 있도록 내부 모듈과 데이터 인터페이스를 설계하는 방식이야.

# 4. HELTO의 목표 아키텍처

## HELTO Architecture

```mermaid
flowchart TD
  subgraph Mobile["Native mobile"]
    A["Android<br/>Kotlin · Compose<br/>CameraX / Camera2<br/>LiteRT<br/>Vulkan / OpenGL"]
    I["iOS<br/>Swift · SwiftUI<br/>AVFoundation<br/>Core ML<br/>Metal"]
  end
  A --> C
  I --> C
  C["HELTO Core<br/>플랫폼 독립적인 공통 데이터 및 연산 규약<br/>Geometry · Coordinate System · Tracking<br/>Event Processing · Camera Calibration<br/>Multi-view Fusion · Sports Rules · Statistics"]
  C --> AI["HELTO Intelligence<br/>Python · PyTorch · 교체 가능한 AI 모델<br/>Vision AI · Multimodal AI · World Model<br/>Replay Simulation · Personal Memory · Conversational Agent"]
  AI --> Cloud["HELTO Cloud<br/>API · 경기 데이터 · 영상 저장 · 사용자 관리"]
```

| HELTO Core | HELTO Intelligence |
|---|---|
| Geometry | Vision AI |
| Coordinate System | Multimodal AI |
| Tracking | World Model |
| Event Processing | Replay Simulation |
| Camera Calibration | Personal Memory |
| Multi-view Fusion | Conversational Agent |
| Sports Rules | |
| Statistics | |

C/C++를 활용해 공통 연산 엔진을 만드는 방향도 고려할 수 있어. 다만 처음부터 모든 것을 C++로 구현하기보다는 Python에서 AI 모델을 검증하고, 병목이 확인된 연산을 C++로 이전하는 것이 효율적이야.

# 5. 카메라 모듈의 설계가 가장 중요하다

일반적인 카메라 애플리케이션과 달리 HELTO는 하나의 카메라 입력에서 여러 작업을 병렬로 수행해야 해.

```mermaid
flowchart TD
  S["Camera Sensor<br/>스마트폰 카메라 원본 입력"] --> N["Native Frame Pipeline<br/>Timestamp · Frame Buffer · Metadata"]
  N --> P["Preview<br/>실시간 화면"]
  N --> I["Inference<br/>객체·행동 인식"]
  N --> R["Recording<br/>원본 영상 저장"]
  P --> AR["AR 화면"]
  I --> AR
  I --> D["경기 데이터"]
  R --> REP["Replay"]
```

예를 들어 카메라가 60FPS로 촬영한다고 해서 AI 역시 60FPS로 추론해야 하는 것은 아니야.

| 모듈 | 초기 설계 목표 |
|---|---|
| 영상 촬영 | 30~60 FPS |
| 화면 렌더링 | 최대 60 FPS |
| 객체 탐지 | 5~15 FPS |
| 객체 추적 | 15~30 FPS |
| 통계 갱신 | 이벤트 발생 시 |
| 대화형 AI | 사용자 요청 시 |
| 고정밀 분석 | 경기 종료 후 |

위 수치는 개발 목표의 예시이며 실제 스마트폰에서 벤치마크해야 해.

특히 **AI 추론이 느려져도 원본 영상의 촬영은 유지되어야 한다**는 설계 원칙이 필요해.

AI가 오류를 일으켜서 1시간 동안 촬영한 경기 영상까지 날아간다면 치명적인 고객 불만으로 이어질 테니까.

# 6. 여러 스마트폰을 하나의 카메라 시스템으로

이 기능은 HELTO의 장기적인 기술 경쟁력이 될 수 있어.

```mermaid
flowchart TD
  A["Android A<br/>좌측 시점"] --> F
  B["iPhone B<br/>우측 시점"] --> F
  C["Android C<br/>반대편 시점"] --> F
  F["HELTO Fusion<br/>시간 동기화 · 공간 좌표 정합 · 객체 ID 통합"] --> U["Unified World State<br/>하나의 경기, 하나의 공간, 여러 관측 시점"]
```

다중 카메라 융합은 단순히 영상을 합치는 기능이 아니야.

- **Temporal Synchronization:** 서로 다른 스마트폰의 시간 오차 및 드리프트 보정.
- **Spatial Calibration:** 각 카메라의 위치, 방향, 렌즈 왜곡 추정.
- **Coordinate Transformation:** 각 영상 좌표를 공통 코트 좌표로 변환.
- **Cross-camera Tracking:** 서로 다른 영상 속 동일 선수 연결.
- **Sensor Fusion:** 여러 관측 결과를 신뢰도에 따라 통합.
- **Virtual Camera:** 확보된 시점을 이용해 최적의 리플레이 화면 구성.

초기에는 각각의 스마트폰이 영상을 로컬에 저장하고 경기 종료 후 융합하는 것이 좋아. 이후 실시간 Fusion으로 확장하는 거야.

Android와 iPhone이 혼재하더라도 공통 데이터 규약을 사용하면 가능한 구조야.

# 7. GitHub Repository 구조 변경

```text
HELTO/
├── README.md
├── AGENTS.md
├── doc/
│   ├── brand/
│   ├── vision/
│   ├── business/
│   ├── requirements/
│   ├── research/
│   ├── architecture/
│   ├── algorithm/
│   ├── database/
│   ├── security/
│   ├── ui-ux/
│   └── test/
├── image/
│   ├── brand/
│   ├── concept/
│   ├── mobile/
│   └── architecture/
├── app/
│   ├── android/
│   └── ios/
├── core/
│   ├── geometry/
│   ├── tracking/
│   ├── calibration/
│   ├── fusion/
│   ├── simulation/
│   └── statistics/
├── ai/
│   ├── vision/
│   ├── perception/
│   ├── reasoning/
│   ├── world_model/
│   ├── coach/
│   └── evaluation/
├── backend/
│   ├── api/
│   ├── session/
│   ├── media/
│   ├── player/
│   └── event/
├── contracts/
│   ├── frame/
│   ├── observation/
│   ├── event/
│   └── world_state/
├── benchmark/
├── dataset/
└── test/
```

특히 `contracts/`가 중요해. Android, iOS, AI 엔진, 서버가 동일한 데이터의 의미와 규격을 공유해야 하니까.

이렇게 하면 AI 모델이 바뀌더라도 모바일 앱 전체를 재작성할 필요가 없고, Android의 카메라 구현을 변경하더라도 통계 엔진에는 영향을 최소화할 수 있어.

# 8. 첫 번째 개발 목표

| 단계 | 구현 및 검증 |
|---|---|
| 1 | Android Native Hello World |
| 2 | 실시간 카메라 접근 및 영상 촬영 |
| 3 | 프레임 단위 데이터 추출 |
| 4 | 기존 범용 AI 모델 연동 |
| 5 | 화면에서 특정 인물 선택 및 추적 |
| 6 | 실시간 AR 데이터 오버레이 |
| 7 | 영상 저장 및 Replay |
| 8 | Replay 기반 대화형 AI |
| 9 | 다중 스마트폰 Vision Fusion |
| 10 | iOS 포팅 및 플랫폼 호환성 검증 |

1~8단계까지는 회원가입, 결제, 랭킹, 커뮤니티가 없어도 돼. 우선 현실 세계를 얼마나 잘 인식하고 사용자에게 유용한 정보를 제공할 수 있는지부터 확인해야 해.

결론적으로 HELTO는 일반적인 모바일 서비스가 아니라 **카메라 기반의 Physical AI 애플리케이션**으로 설계해야 해. 웹은 향후 랜딩 페이지나 관리자 도구로 사용하고, 핵심 제품은 Kotlin과 Swift를 기반으로 하는 모바일 애플리케이션으로 가져가는 방향에 동의해.

---

보존 범위: 대화 본문의 기술 설명, 표, 도식의 정보, 파일 트리 및 개발 목표. 채팅의 원본 UI 컴포넌트 자체가 아닌 GitHub Markdown에서 렌더링 가능한 도식으로 복원. 위 기술 선택 및 성능 수치는 아직 검증하지 않은 설계안이다.
