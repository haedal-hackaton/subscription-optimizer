package com.example.suboptimizer.recommendation

// [추가] 통신사 혜택 정보
internal data class TelecomBenefit(

    // 혜택 식별자
    val benefitId: String,

    // 통신사 이름
    val carrier: String,

    // 혜택 이름
    val title: String,

    // 혜택을 받을 수 있는 구독 서비스
    val supportedServices: List<String>,

    // 혜택 설명
    val description: String,

    // 월 예상 할인 금액
    // 정확한 금액을 모르면 null
    val monthlyDiscountWon: Long?,

    // 적용 가능한 요금제
    val eligiblePlans: List<String>,

    // 할인 적용 조건
    val conditions: List<String>,

    // 공식 혜택 안내 페이지
    val sourceUrl: String,

    // 마지막 확인 날짜
    val verifiedAt: String
)