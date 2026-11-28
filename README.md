```mermaid
%%{init: {"flowchart": {"curve": "stepBefore", "nodeSpacing": 35, "rankSpacing": 70, "wrappingWidth": 400}}}%%
flowchart TB
    SG("🛡️ <b>SubscriptionGuard<br/>스마트 구독 관리 및 절약 시스템</b>")

    SG --> SUB("💳 구독 통합 관리<br/>구독 현황·지출 관리")
    SG --> USAGE("📊 이용량 분석<br/>앱별 사용 기록")
    SG --> ALERT("🔔 결제 예정 알림<br/>자동 갱신 사전 안내")
    SG --> SAVE("💡 맞춤형 절약 추천<br/>결합상품·예상 절감액")

    classDef default fill:#ffffff,stroke:#94a3b8,color:#0f172a,stroke-width:1px;
    classDef main fill:#eff6ff,stroke:#3b82f6,color:#0f172a,stroke-width:2px;
    class SG main;
    linkStyle default stroke:#64748b,stroke-width:1.5px;
```
<div align="center">

**구독 관리 · 앱 이용량 확인 · 결제 예정일 사전 알림 · 맞춤 상품 추천**




</div>

##  데모 영상

> **▶ 시연 영상 예정**  


<!-- 영상 공개 후 아래 예시의 경로와 주소를 실제 값으로 바꾸고 주석을 해제하세요.
[![SubscriptionGuard 시연 영상](assets/readme/demo-thumbnail.png)](DEMO_VIDEO_URL)
최종 썸네일과 영상이 준비되기 전에는 링크를 활성화하지 않습니다.
-->

##  어떤 불편함이 있을까요?

- 흩어져 있는 **구독서비스를 하나하나**을 파악하지 못할 수 있습니다.
- 결제는 계속되지만 **얼마나 이용하는지** 확인하기 어려울 수 있습니다.
- 통신사 결합상품과 멤버십 혜택을 찾아보며 **유리한 혜택**을 비교하는데 불편함이 있을 수 있습니다.

**SubscriptionGuard**는 **지출 → 이용 기록 → 결제 일정 → 절약 대안 → 혜택**을 연결해서 구독을 유지하거나 해지할 수 있도록 돕습니다.

##  주요 기능
<div align="center">
    
| 기능 | 주요 내용 |
| --- | --- |
|  **구독 통합 관리** | 흩어진 구독을 등록하고, 구독료·결제일·월평균 지출을 한눈에 확인합니다. |
|  **이용량 분석** | 앱별 사용 시간과 일별 기록을 확인해 구독을 얼마나 활용하는지 점검합니다. |
|  **결제 예정 알림** | 다음 결제 전에 알림을 받아 구독 유지 여부를 미리 판단합니다. |
|  **절약 추천** | 통신사·요금제·구독 조건에 맞는 결합상품을 비교하고 예상 절감액을 확인합니다. |

</div>

### 1. 구독 통합 관리

사용자가 이용 중인 구독 서비스를 등록하고, 서비스명·결제 금액·결제 주기·다음 결제일 등의 정보를 하나의 앱에서 통합적으로 관리할 수 있도록 합니다. 이를 통해 사용자가 개별 서비스마다 결제 정보를 확인해야 하는 번거로움을 줄이고, 전체 구독 현황과 정기적인 지출 규모를 체계적으로 관리할 수 있도록 지원합니다.

### 2. 이용량 분석

Android에서 제공하는 UsageStatsManager API를 활용하여 앱별 사용 기록을 자동으로 조회하고, 등록된 구독 서비스와 연결합니다. 수집한 앱 사용 이벤트를 기반으로 스크린타임을 날짜별로 누적·집계하여 최근 7일·30일의 이용량과 사용 추이를 SubscriptionGuard 내에서 한눈에 확인할 수 있도록 구현했습니다. 사용자가 이용 시간을 직접 입력하지 않아도 구독 비용과 실제 이용 현황을 함께 비교할 수 있으며, 이를 바탕으로 구독의 활용도를 점검하고 구독 유지·변경·해지에 대한 합리적인 의사결정을 지원합니다.

### 3. 결제 예정 알림

등록한 결제 예정일을 기준으로 **3일 전·1일 전·당일** 안내를 요청합니다. WorkManager가 백그라운드에서 결제 예정 구독을 확인하고, 같은 결제일과 알림 단계의 중복 요청을 줄이도록 처리합니다.


### 4. 맞춤형 절약 추천

사용자가 등록한 구독 조합, 연결된 앱의 최근 이용 기록, 통신사·요금제 조건 등을 고려해 **결합상품 추천 후보**를 정렬합니다. 조건이 충족되는 경우 **현재 개별 구독 비용과 결합 후 예상 월 비용**을 비교할 수 있습니다.

- **서비스 조합 매칭:** 등록한 서비스가 포함된 결합상품을 후보로 선정
- **이용 현황 반영:** 관측된 서비스 수와 이용일 수 등을 반영해 후보 정렬
- **조건부 금액 비교:** 확인 가능한 가격·등급·요금제 정보를 바탕으로 예상 월 차이 표시




##  기술 스택

| 구분 | 기술 | 주요 용도 |
| --- | --- | --- |
| Android / Language | **Kotlin** | Android 애플리케이션 개발 |
| UI | **Jetpack Compose · Material 3** | 화면 및 UI 컴포넌트 |
| Local Storage | **Preferences DataStore** | 구독 및 알림 처리 기록 저장 |
| Async / Reactive | **Kotlin Coroutines · Flow** | 비동기 작업과 데이터 변경 반영 |
| Usage Analytics | **UsageStatsManager · UsageEvents** | 기기 앱 활동 기록 조회 |
| Background Task | **WorkManager** | 결제 예정 알림 확인 |
| Notification | **NotificationCompat · NotificationChannel** | 시스템 알림 표시 |
| Product Information | **Jsoup** (추천 기능 브랜치) | 공식 상품 페이지 정보 확인 |
| Build | **Gradle · Kotlin DSL** | 빌드 및 의존성 관리 |


##  팀원 및 역할
- **김백솔** - 
- **박현우** -
- **이준현** - 
- **윤은식** 
