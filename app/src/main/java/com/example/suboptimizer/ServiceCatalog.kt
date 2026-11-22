package com.example.suboptimizer

private const val FOREGROUND_USAGE = "연결한 Android 앱의 전면 사용 시간을 표시합니다."
private const val WEEKLY_FOREGROUND_USAGE = "$FOREGROUND_USAGE 주별 전면 사용 추이도 확인할 수 있어요."
private const val SHOPPING_LIMIT = "주문·적립 분석은 아직 지원하지 않습니다."
internal const val YOUTUBE_PACKAGE_NAME = "com.google.android.youtube"

internal data class CatalogApp(val displayName: String, val packageName: String)

internal enum class CatalogService(
    val id: String,
    val displayName: String,
    val usageGuide: String,
    val app: CatalogApp? = null,
    val hasWeeklyUsage: Boolean = false,
    val supportsUsageReview: Boolean = hasWeeklyUsage
) {
    YOUTUBE_PREMIUM(
        "youtube_premium", "YouTube Premium", FOREGROUND_USAGE,
        CatalogApp("YouTube", YOUTUBE_PACKAGE_NAME), hasWeeklyUsage = true
    ),
    NETFLIX(
        "netflix", "Netflix", WEEKLY_FOREGROUND_USAGE,
        CatalogApp("Netflix", "com.netflix.mediaclient"), hasWeeklyUsage = true
    ),
    TVING(
        "tving", "TVING", WEEKLY_FOREGROUND_USAGE,
        CatalogApp("TVING", "net.cj.cjhv.gs.tving"), hasWeeklyUsage = true
    ),
    SPOTIFY(
        "spotify", "Spotify",
        "연결한 Android 앱을 화면에 띄운 시간을 주별로 표시해요. " +
            "화면을 끄거나 다른 앱을 쓰는 동안의 재생은 제외돼요. 청취 시간·공식 계정 연동은 아직 지원하지 않습니다.",
        CatalogApp("Spotify", "com.spotify.music"), hasWeeklyUsage = true, supportsUsageReview = false
    ),
    COUPANG_WOW(
        "coupang_wow", "쿠팡 와우",
        "와우 회원 할인액을 직접 기록할 수 있어요. 주문·적립 내역은 자동으로 가져오지 않습니다."
    ),
    NAVER_PLUS("naver_plus", "네이버플러스", SHOPPING_LIMIT),
    CHATGPT(
        "chatgpt", "ChatGPT", "$WEEKLY_FOREGROUND_USAGE 웹이나 다른 기기에서 쓴 시간은 포함하지 않아요.",
        CatalogApp("ChatGPT", "com.openai.chatgpt"), hasWeeklyUsage = true
    ),
    MICROSOFT_365(
        "microsoft_365", "Microsoft 365", "저장공간·라이선스 이용 분석은 아직 지원하지 않습니다."
    );

    companion object {
        val apps = entries.mapNotNull { it.app }

        fun fromId(id: String?): CatalogService? = entries.firstOrNull { it.id == id }

        fun forPackage(packageName: String): CatalogService? =
            entries.firstOrNull { it.app?.packageName == packageName }
    }
}
