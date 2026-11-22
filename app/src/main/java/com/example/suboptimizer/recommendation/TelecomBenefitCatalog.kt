package com.example.suboptimizer.recommendation

// [추가] 공식 통신사 혜택 데이터베이스
internal object TelecomBenefitCatalog {

    // [추가] 통신사별 OTT 및 구독 혜택 목록
    val benefits = listOf(

        // =====================================
        // SKT
        // =====================================

        TelecomBenefit(
            benefitId = "SKT_BEST_PRO_NETFLIX",
            carrier = "SKT",
            title = "베스트 Max/Pro 넷플릭스 혜택",

            supportedServices = listOf(
                "넷플릭스",
                "유튜브 프리미엄",
                "티빙",
                "디즈니+",
                "웨이브"
            ),

            description =
                "넷플릭스 기본 혜택과 추가 OTT 1종 선택 할인",

            monthlyDiscountWon = null,

            eligiblePlans = listOf(
                "베스트 Max(넷플릭스)",
                "베스트 Pro(넷플릭스)"
            ),

            conditions = listOf(
                "넷플릭스와 추가 OTT 1종 선택",
                "T 우주 구독 상품 가입 필요",
                "T 우주 구독료는 휴대폰 요금과 별도 청구",
                "2026년 12월 31일까지 가입 시 월 최소 0원부터 이용 가능",
                "최대 할인액과 실제 추가 요금은 요금제 및 선택 상품에 따라 다름"
            ),

            sourceUrl =
                "https://m.tworld.co.kr/product/callplan?prod_id=NA00009808",

            verifiedAt = "2026-11-22"
        ),


        // =====================================
        // KT
        // =====================================

        TelecomBenefit(
            benefitId = "KT_TVING_CHOICE",
            carrier = "KT",
            title = "5G 티빙/지니/밀리 초이스",

            supportedServices = listOf(
                "티빙",
                "지니뮤직",
                "밀리의 서재"
            ),

            description =
                "티빙, 지니 스마트 음악감상, 밀리의 서재 선택 혜택",

            monthlyDiscountWon = null,

            eligiblePlans = listOf(
                "5G 초이스 베이직",
                "5G 초이스 스페셜",
                "5G 초이스 프리미엄"
            ),

            conditions = listOf(
                "요금제별 제공 혜택 확인 필요",
                "공식 페이지에 신규 가입 제한 표시"
            ),

            sourceUrl =
                "https://m.product.kt.com/static/prodetail/1485/mobile/m_htmlUploadType_20260729131705.html",

            verifiedAt = "2026-11-22"
        ),

        TelecomBenefit(
            benefitId = "KT_NETFLIX_CHOICE",
            carrier = "KT",
            title = "5G 넷플릭스 초이스",

            supportedServices = listOf(
                "넷플릭스"
            ),

            description =
                "넷플릭스 콘텐츠 이용 혜택이 포함된 요금제",

            monthlyDiscountWon = null,

            eligiblePlans = listOf(
                "5G 초이스 베이직",
                "5G 초이스 스페셜",
                "5G 초이스 프리미엄"
            ),

            conditions = listOf(
                "요금제별 제공 조건 확인 필요",
                "공식 페이지에 신규 가입 제한 표시"
            ),

            sourceUrl =
                "https://m.product.kt.com/static/prodetail/1485/mobile/m_htmlUploadType_20260729131705.html",

            verifiedAt = "2026-11-22"
        ),

        TelecomBenefit(
            benefitId = "KT_YOUTUBE_CHOICE",
            carrier = "KT",
            title = "5G 유튜브 프리미엄 초이스",

            supportedServices = listOf(
                "유튜브 프리미엄"
            ),

            description =
                "유튜브 프리미엄 라이트 기본 제공",

            monthlyDiscountWon = null,

            eligiblePlans = listOf(
                "5G 초이스 베이직",
                "5G 초이스 스페셜",
                "5G 초이스 프리미엄"
            ),

            conditions = listOf(
                "Premium Lite 기본 제공",
                "일반 Premium 업그레이드 시 월 4,450원 추가",
                "공식 페이지에 신규 가입 제한 표시"
            ),

            sourceUrl =
                "https://m.product.kt.com/static/prodetail/1485/mobile/m_htmlUploadType_20260729131705.html",

            verifiedAt = "2026-11-22"
        ),

        TelecomBenefit(
            benefitId = "KT_DISNEY_CHOICE",
            carrier = "KT",
            title = "5G 디즈니+ 초이스",

            supportedServices = listOf(
                "디즈니+"
            ),

            description =
                "디즈니+ 콘텐츠 이용 혜택이 포함된 요금제",

            monthlyDiscountWon = null,

            eligiblePlans = listOf(
                "5G 초이스 베이직",
                "5G 초이스 스페셜",
                "5G 초이스 프리미엄"
            ),

            conditions = listOf(
                "요금제별 제공 조건 확인 필요",
                "공식 페이지에 신규 가입 제한 표시"
            ),

            sourceUrl =
                "https://m.product.kt.com/static/prodetail/1485/mobile/m_htmlUploadType_20260729131705.html",

            verifiedAt = "2026-11-22"
        ),


        // =====================================
        // LG U+
        // =====================================

        TelecomBenefit(
            benefitId = "UPLUS_NETFLIX_PLUS",
            carrier = "LG U+",
            title = "넷플릭스 플러스플랜",

            supportedServices = listOf(
                "넷플릭스"
            ),

            description =
                "플러스플랜 전용 넷플릭스 이용권 할인. " +
                        "130 요금제 기준 최대 월 13,500원 할인",

            monthlyDiscountWon = null,

            eligiblePlans = listOf(
                "넷플릭스 플러스플랜130",
                "넷플릭스 플러스플랜115",
                "넷플릭스 플러스플랜105"
            ),

            conditions = listOf(
                "유독의 U+ 요금제 전용 이용권 가입 필요",
                "넷플릭스 계정 등록 필요",
                "요금제별 최대 할인액 상이",
                "기존 넷플릭스 중복 결제 여부 확인 필요"
            ),

            sourceUrl =
                "https://www.lguplus.com/mobile/plan/mplan/5g-all/5g-category/LPZ1007250/",

            verifiedAt = "2026-11-22"
        ),

        TelecomBenefit(
            benefitId = "UPLUS_TVING_PLUS",
            carrier = "LG U+",
            title = "티빙 플러스플랜",

            supportedServices = listOf(
                "티빙"
            ),

            description =
                "티빙 요금제 전용 상품 최대 월 9,500원 할인",

            monthlyDiscountWon = null,

            eligiblePlans = listOf(
                "티빙 플러스플랜130",
                "티빙 플러스플랜115",
                "티빙 플러스플랜105"
            ),

            conditions = listOf(
                "유독의 티빙 U+ 요금제 전용 상품 가입 필요",
                "티빙 계정 연결 필요",
                "베이직 9,500원 상품은 할인 후 0원",
                "스탠다드와 프리미엄은 추가 요금 발생",
                "광고형 스탠다드는 선택 불가"
            ),

            sourceUrl =
                "https://www.lguplus.com/mobile/plan/mplan/5g-all/5g-category/LPZ1005054/",

            verifiedAt = "2026-11-22"
        ),

        TelecomBenefit(
            benefitId = "UPLUS_YOUTUBE_PLUS",
            carrier = "LG U+",
            title = "유튜브 프리미엄 플러스플랜",

            supportedServices = listOf(
                "유튜브 프리미엄"
            ),

            description =
                "유튜브 프리미엄 전용 이용권 할인",

            // [TEST] 임시 할인 금액
            monthlyDiscountWon = null,

            eligiblePlans = listOf(
                "유튜브 프리미엄 플러스플랜130",
                "유튜브 프리미엄 플러스플랜115",
                "유튜브 프리미엄 플러스플랜105"
            ),

            conditions = listOf(
                "유독의 U+ 요금제 전용 상품 가입 필요",
                "유튜브 계정 등록 필요",
                "130 및 115 요금제 최대 월 10,900원 할인",
                "105 요금제 최대 월 8,500원 할인",
                "Premium Lite와 일반 Premium의 추가 요금 상이"
            ),

            sourceUrl =
                "https://www.lguplus.com/mobile/plan/mplan/5g-all/5g-category/LPZ1008097",

            verifiedAt = "2026-11-22"
        )
    )
}