package com.example.suboptimizer

private const val FOREGROUND_USAGE = "연결한 Android 앱의 전면 사용 시간을 표시합니다."
private const val WEEKLY_FOREGROUND_USAGE = "$FOREGROUND_USAGE 주별 전면 사용 추이도 확인할 수 있어요."
internal const val YOUTUBE_PACKAGE_NAME = "com.google.android.youtube"

internal data class CatalogApp(val displayName: String, val packageName: String)

private val spotifyApp = CatalogApp("Spotify", "com.spotify.music")
private val millieApp = CatalogApp("밀리의서재", "kr.co.millie.millieshelf")

internal enum class CatalogService(
    val id: String,
    val displayName: String,
    val usageGuide: String,
    val app: CatalogApp? = null,
    val hasWeeklyUsage: Boolean = false,
    val supportsUsageReview: Boolean = hasWeeklyUsage,
    val availableForRegistration: Boolean = true,
    val playbackApp: CatalogApp? = null
) {
    YOUTUBE_PREMIUM(
        "youtube_premium", "YouTube Premium",
        "$FOREGROUND_USAGE YouTube Music 앱의 재생 시간은 재생 감지를 켜면 따로 확인할 수 있어요.",
        CatalogApp("YouTube", YOUTUBE_PACKAGE_NAME), hasWeeklyUsage = true,
        playbackApp = CatalogApp("YouTube Music", "com.google.android.apps.youtube.music")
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
        "Spotify 앱의 전면 사용 시간과 재생 감지로 관측한 시간을 따로 표시해요. " +
            "공식 계정 연동은 아직 지원하지 않아요.",
        spotifyApp,
        hasWeeklyUsage = true, supportsUsageReview = false, playbackApp = spotifyApp
    ),
    COUPANG_WOW(
        "coupang_wow", "쿠팡 와우",
        "와우 회원 할인액을 직접 기록할 수 있어요. 주문·적립 내역은 자동으로 가져오지 않습니다."
    ),
    NAVER_PLUS(
        "naver_plus", "네이버플러스",
        "네이버·Npay에서 확인 가능한 적립 알림을 관측해요. 공식 내역의 확정 멤버십 추가 적립 합계를 이용 기간별로 입력할 수 있어요."
    ),
    CHATGPT(
        "chatgpt", "ChatGPT", "$WEEKLY_FOREGROUND_USAGE 웹이나 다른 기기에서 쓴 시간은 포함하지 않아요.",
        CatalogApp("ChatGPT", "com.openai.chatgpt"), hasWeeklyUsage = true
    ),
    MICROSOFT_365(
        "microsoft_365", "Microsoft 365", "이전에 등록한 구독이에요. 저장공간·라이선스 이용 분석은 지원하지 않아요.",
        availableForRegistration = false
    ),
    MILLIE(
        "millie", "밀리의서재",
        "$WEEKLY_FOREGROUND_USAGE 재생 감지를 켜면 이 기기에서 관측된 재생 시간을 따로 볼 수 있어요.",
        millieApp,
        hasWeeklyUsage = true, supportsUsageReview = false, playbackApp = millieApp
    ),
    NAVER_MYBOX(
        "naver_mybox", "네이버 MYBOX+", "공식 MYBOX API에서 사용량과 전체 용량을 조회하거나 직접 기록할 수 있어요."
    );

    companion object {
        val apps = entries.mapNotNull { it.app }
        val playbackServices = entries.filter { it.playbackApp != null }

        fun fromId(id: String?): CatalogService? = entries.firstOrNull { it.id == id }

        fun forPackage(packageName: String): CatalogService? =
            entries.firstOrNull { it.app?.packageName == packageName }
    }
}

internal fun Subscription.playbackObservationService(): CatalogService? {
    val service = CatalogService.fromId(catalogServiceId) ?: return null
    val player = service.playbackApp ?: return null
    // Music playback belongs to YouTube Premium independently of the app chosen for foreground usage.
    return service.takeIf { it == CatalogService.YOUTUBE_PREMIUM || player.packageName == appPackageName }
}
