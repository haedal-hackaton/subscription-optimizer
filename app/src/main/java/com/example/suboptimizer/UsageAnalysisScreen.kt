package com.example.suboptimizer

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip

//그래프 그리기
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// K-means 모델 추론기
import com.example.suboptimizer.ai.KMeansClassifier

// 사용자 소비 특징 추출기
import com.example.suboptimizer.ai.UserConsumptionFeatureExtractor

// 통신사 혜택 추천 엔진
import com.example.suboptimizer.recommendation.TelecomRecommendationEngine

// 공식 혜택 페이지 열기
import androidx.compose.ui.platform.LocalUriHandler

// 월간 절감액 계산기
import com.example.suboptimizer.recommendation.MonthlySavingsCalculator

import androidx.compose.runtime.LaunchedEffect
import android.util.Log

// AI 맞춤 분석 화면
@Composable
internal fun UsageAnalysisScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    // 기존 데이터 저장소 연결
    val subscriptionStore = remember(context) {
        SubscriptionStore(context.applicationContext)
    }

    val mobilePlanStore = remember(context) {
        MobilePlanStore(context.applicationContext)
    }

    val usageReader = remember(context) {
        DeviceUsageReader(context.applicationContext)
    }

    // 학습된 K-means 모델 연결
    val kMeansClassifier = remember(context) {
        KMeansClassifier(context.applicationContext)
    }

    // 데이터 상태
    var subscriptions by remember {
        mutableStateOf<List<Subscription>>(emptyList())
    }

    var mobilePlan by remember {
        mutableStateOf(MobilePlan())
    }

    var usageState by remember {
        mutableStateOf<UsageQueryState>(UsageQueryState.Loading)
    }

    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadCount by remember { mutableStateOf(0) }
    var selectedDays by remember { mutableStateOf(7) }

    // 선택한 구독 서비스 ID
    var selectedSubscriptionId by remember {
        mutableStateOf<String?>(null)
    }
    // 구독 서비스 메뉴 열림 상태
    var serviceMenuExpanded by remember {
        mutableStateOf(false)
    }

    // 화면 진입 시 데이터 자동 조회
    LaunchedEffect(reloadCount, selectedDays) {
        loading = true
        loadError = null

        try {
            subscriptions = withContext(Dispatchers.IO) {
                subscriptionStore.subscriptions.first()
            }

            mobilePlan = withContext(Dispatchers.IO) {
                mobilePlanStore.plan.first()
            }

            usageState = withContext(Dispatchers.IO) {
                usageReader.read(days = selectedDays)
            }

        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            loadError = error.message ?: "데이터를 불러오지 못했습니다."
        } finally {
            loading = false
        }
    }

    BackHandler {
        onBack()
    }

    // 월 환산 구독료 계산
    val monthlyCost = subscriptions.sumOf { subscription ->
        when (subscription.billingCycle) {
            BillingCycle.MONTHLY -> subscription.amountWon
            BillingCycle.YEARLY ->
                (subscription.amountWon + 6L) / 12L
        }
    }
    // AI 분석에 사용할 연결된 구독 목록
    val linkedSubscriptions = subscriptions.filter {
        !it.appPackageName.isNullOrBlank()
    }

// 연결된 앱 패키지 목록
    val linkedPackages = linkedSubscriptions
        .mapNotNull { it.appPackageName }
        .distinct()

// 선택 기간의 날짜별 전체 사용 시간
    val analysisSnapshot =
        (usageState as? UsageQueryState.Available)?.snapshot

    val dailyLinkedUsage = analysisSnapshot?.let { snapshot ->

        snapshot.window.dates.indices.map { dayIndex ->

            linkedPackages.sumOf { packageName ->
                snapshot.dailyByPackage[packageName]
                    ?.getOrNull(dayIndex) ?: 0L
            }
        }

    } ?: emptyList()

// 전체 연결 앱 사용 시간
    val totalLinkedUsage = dailyLinkedUsage.sum()

// 실제 사용 기록이 있는 날짜 수
    val activeDayCount = dailyLinkedUsage.count {
        it > 0L
    }

// 필요한 최소 사용일 계산
    val requiredActiveDays = analysisSnapshot?.let {
        maxOf(3, (it.window.dates.size + 4) / 5)
    } ?: 3

// AI 분석 가능 여부 판단
    val analysisDataMessage = when {

        subscriptions.isEmpty() ->
            "구독 서비스를 먼저 등록해 주세요."

        linkedSubscriptions.isEmpty() ->
            "분석할 앱을 구독 서비스와 연결해 주세요."

        mobilePlan.monthlyBillWon == null ->
            "통신사 요금 정보를 입력해 주세요."

        usageState is UsageQueryState.AccessDenied ->
            "사용 기록 접근 권한을 허용해 주세요."

        usageState is UsageQueryState.Failed ->
            "사용 기록을 불러오지 못했습니다."

        analysisSnapshot == null ->
            "사용 기록을 불러온 후 분석할 수 있습니다."

        totalLinkedUsage < 60L * 60L * 1000L ->
            "사용 기록이 부족합니다. 전체 이용 시간이 1시간 이상 필요합니다."

        activeDayCount < requiredActiveDays ->
            "사용 기록이 부족합니다. " +
                    "최소 ${requiredActiveDays}일 이상의 이용 기록이 필요합니다."

        else -> null
    }

    // 사용자 소비 데이터 기반 K-means 추론
    val prediction = remember(
        subscriptions,
        mobilePlan,
        usageState,
        kMeansClassifier
    ) {
        val snapshot =
            (usageState as? UsageQueryState.Available)?.snapshot

        if (analysisDataMessage != null || snapshot == null) {
            null
        } else {
            runCatching {
                // 사용자 전체 소비 특징값 추출
                val features = UserConsumptionFeatureExtractor.extract(
                    subscriptions = subscriptions,
                    mobilePlan = mobilePlan,
                    snapshot = snapshot
                )

                // 가장 가까운 소비 유형 군집 예측
                kMeansClassifier.predict(features)
            }.getOrNull()
        }
    }





    // 통신사 혜택 추천 결과 생성
    val recommendations = remember(
        subscriptions,
        mobilePlan,
        prediction
    ) {
        TelecomRecommendationEngine.recommend(
            subscribedServices = subscriptions.map {
                it.serviceName
            },
            consumptionType = prediction?.consumptionType,
            currentCarrier = mobilePlan.carrier.label,
            currentPlanName = mobilePlan.planName
        )
    }

    // 현재 월 구독료 + 통신비 계산
    val currentMonthlyTotalWon = mobilePlan.monthlyBillWon?.let { telecomBill ->

        val subscriptionTotal = subscriptions.sumOf { subscription ->
            when (subscription.billingCycle) {
                BillingCycle.MONTHLY -> subscription.amountWon
                BillingCycle.YEARLY -> (subscription.amountWon + 6L) / 12L
            }
        }

        subscriptionTotal + telecomBill
    }

// 현재 통신사 및 요금제에 적용되는 확인된 할인만 선택
    val confirmedDiscountWon = recommendations
        .filter {
            it.isCurrentCarrier &&
                    it.matchesEligiblePlanName
        }
        .mapNotNull {
            it.benefit.monthlyDiscountWon
        }
        .maxOrNull()

// 월간 예상 절감액 계산
    val savingsEstimate =
        if (currentMonthlyTotalWon != null &&
            confirmedDiscountWon != null
        ) {
            MonthlySavingsCalculator.calculate(
                currentMonthlyTotalWon = currentMonthlyTotalWon,
                recommendedMonthlyTotalWon =
                    (currentMonthlyTotalWon - confirmedDiscountWon)
                        .coerceAtLeast(0L)
            )
        } else {
            null
        }

    Scaffold { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),

            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {

            // 홈으로 돌아가기
            TextButton(onClick = onBack) {
                Text("← 홈")
            }

            Text(
                text = "AI 맞춤 분석",
                style = MaterialTheme.typography.headlineMedium
            )

            Text(
                text = "나의 소비 패턴을 분석하고 " +
                        "최적의 구독 및 통신 요금제를 찾아보세요."
            )

            if (loading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )

                Text("사용자 데이터를 불러오고 있습니다.")
            }

            loadError?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (!loading) {

                //  구독 데이터 표시
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "구독 소비 현황",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Text("등록된 구독: ${subscriptions.size}개")

                        Text(
                            "월 환산 구독료: " +
                                    formatWon(monthlyCost)
                        )
                    }
                }

                // 통신사 데이터 표시
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "통신사 정보",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Text("통신사: ${mobilePlan.carrier.label}")

                        Text(
                            "요금제: ${mobilePlan.planName ?: "미입력"}"
                        )

                        Text(
                            "월 통신요금: " +
                                    (mobilePlan.monthlyBillWon?.let(::formatWon)
                                        ?: "미입력")
                        )
                    }
                }
                // 분석 기간 선택 UI
                Text(
                    text = "분석 기간",
                    style = MaterialTheme.typography.titleMedium
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedDays == 7,
                        onClick = {
                            selectedDays = 7
                        },
                        label = {
                            Text("최근 7일")
                        }
                    )

                    FilterChip(
                        selected = selectedDays == 30,
                        onClick = {
                            selectedDays = 30
                        },
                        label = {
                            Text("최근 30일")
                        }
                    )
                }

                // 앱 사용 기록 표시
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "앱 사용 현황",
                            style = MaterialTheme.typography.titleLarge
                        )

                        when (val state = usageState) {

                            UsageQueryState.Loading -> {
                                Text("사용 기록 조회 중...")
                            }

                            UsageQueryState.AccessDenied -> {
                                Text(
                                    "사용 기록 접근 권한이 필요합니다."
                                )

                                Button(
                                    onClick = {
                                        context.startActivity(
                                            Intent(
                                                Settings.ACTION_USAGE_ACCESS_SETTINGS
                                            )
                                        )
                                    }
                                ) {
                                    Text("사용 기록 권한 설정")
                                }
                            }

                            is UsageQueryState.Failed -> {
                                Text(
                                    "조회 실패: ${state.message}",
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            is UsageQueryState.Available -> {
                                val snapshot = state.snapshot

                                val totalUsage =
                                    snapshot.dailyByPackage.values.sumOf {
                                        it.sum()
                                    }

                                Text(
                                    "조회 기간: 최근 " +
                                            "${snapshot.window.dates.size}일"
                                )

                                Text(
                                    "기록된 앱: " +
                                            "${snapshot.dailyByPackage.size}개"
                                )

                                Text(
                                    "전체 전면 사용 시간: " +
                                            formatUsageDuration(totalUsage)
                                )
                            }
                        }
                    }
                }
                // 일별 사용 패턴 그래프 전용 섹션
                val availableSnapshot =
                    (usageState as? UsageQueryState.Available)?.snapshot

                if (availableSnapshot != null) {

                    val dailyTotals =
                        availableSnapshot.window.dates.indices.map { dayIndex ->
                            availableSnapshot.dailyByPackage.values.sumOf { appDays ->
                                appDays.getOrElse(dayIndex) { 0L }
                            }
                        }

                    // 서비스별 사용 패턴 그래프
                    Card(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {

                            Text(
                                text = "서비스별 사용 패턴",
                                style = MaterialTheme.typography.titleLarge
                            )

                            // 앱이 연결된 구독만 선택 대상으로 사용
                            val linkedSubscriptions = subscriptions.filter {
                                !it.appPackageName.isNullOrBlank()
                            }

                            // 선택된 구독 정보
                            val selectedSubscription =
                                linkedSubscriptions.firstOrNull {
                                    it.id == selectedSubscriptionId
                                } ?: linkedSubscriptions.firstOrNull()

                            // 선택된 서비스의 패키지 사용량
                            val selectedDailyUsage =
                                selectedSubscription?.appPackageName?.let {
                                    availableSnapshot.dailyByPackage[it]
                                }

                            // 구독 서비스 선택 드롭다운
                            Box {
                                OutlinedButton(
                                    onClick = {
                                        serviceMenuExpanded = true
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        selectedSubscription?.serviceName
                                            ?: "연결된 구독 없음"
                                    )
                                }

                                DropdownMenu(
                                    expanded = serviceMenuExpanded,
                                    onDismissRequest = {
                                        serviceMenuExpanded = false
                                    }
                                ) {
                                    linkedSubscriptions.forEach { subscription ->

                                        DropdownMenuItem(
                                            text = {
                                                Text(subscription.serviceName)
                                            },
                                            onClick = {
                                                selectedSubscriptionId = subscription.id
                                                serviceMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            // 연결된 서비스가 없을 때
                            if (selectedSubscription == null) {

                                Text(
                                    text = "구독 관리에서 분석할 앱을 연결해 주세요.",
                                    color = MaterialTheme.colorScheme.secondary
                                )

                            } else if (
                                selectedDailyUsage == null ||
                                selectedDailyUsage.none { it > 0L }
                            ) {

                                Text(
                                    text = "${selectedSubscription.serviceName}의 " +
                                            "사용 기록이 없습니다."
                                )

                            } else {

                                // 선택한 서비스의 월 환산 구독료
                                val monthlyAmount = when (
                                    selectedSubscription.billingCycle
                                ) {
                                    BillingCycle.MONTHLY ->
                                        selectedSubscription.amountWon

                                    BillingCycle.YEARLY ->
                                        (selectedSubscription.amountWon + 6L) / 12L
                                }

                                Text(
                                    text = "월 구독료: ${formatWon(monthlyAmount)}"
                                )

                                Text(
                                    text = "기간 내 사용 시간: " +
                                            formatUsageDuration(selectedDailyUsage.sum())
                                )

                                // 선택한 서비스만 그래프에 표시
                                DailyUsageChart(
                                    dates = availableSnapshot.window.dates,
                                    dailyUsageMillis = selectedDailyUsage
                                )
                                // 구독료 대비 이용 효율 분석
                                val periodUsageMillis = selectedDailyUsage.sum()

                                // 선택 기간의 평균 사용량을 30일 기준으로 환산
                                val estimatedMonthlyUsageMillis =
                                    periodUsageMillis * 30L / selectedDays

                                // 시간당 비용 계산을 위한 최소 사용량
                                val minimumUsageMillis = 60L * 60L * 1000L

                                // 사용량이 1시간 이상일 때만 계산
                                val costPerHour =
                                    if (estimatedMonthlyUsageMillis >= minimumUsageMillis) {
                                        (
                                                monthlyAmount.toDouble() * 3_600_000.0 /
                                                        estimatedMonthlyUsageMillis
                                                ).toLong()
                                    } else {
                                        null
                                    }

                                // 구독 효율 분석 화면
                                Card(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "구독 효율 분석",
                                            style = MaterialTheme.typography.titleMedium
                                        )

                                        Text(
                                            "선택 기간 사용량: " +
                                                    formatUsageDuration(periodUsageMillis)
                                        )

                                        Text(
                                            "예상 월간 사용량: " +
                                                    formatUsageDuration(estimatedMonthlyUsageMillis)
                                        )

                                        Text(
                                            text = if (costPerHour != null) {
                                                "예상 시간당 이용 비용: ${formatWon(costPerHour)}"
                                            } else {
                                                "사용 기록이 부족합니다. 더 많은 이용 기록이 쌓이면 분석할 수 있습니다."
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // AI 소비 유형 분석 결과
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {

                        Text(
                            text = "AI 소비 유형 분석",
                            style = MaterialTheme.typography.titleLarge
                        )
                        // 분석 가능 여부에 따라 결과 표시
                        if (analysisDataMessage != null) {

                            Text(
                                text = analysisDataMessage,
                                color = MaterialTheme.colorScheme.secondary
                            )

                        } else if (prediction != null) {

                            // [수정] AI 소비 유형 표시
                            Text(
                                text = prediction.consumptionType,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary
                            )

                            //  소비 유형별 맞춤 코멘트
                            val consumptionComment = when (prediction.consumptionType) {

                                "OTT 중심 소비형" ->
                                    "영상 콘텐츠 이용 비중이 높습니다. OTT 제휴 혜택을 우선적으로 비교해 보세요."

                                "음악 중심 소비형" ->
                                    "음악 스트리밍 이용 비중이 높습니다. 음악 구독 할인과 결합 혜택을 확인해 보세요."

                                "고정 지출 부담형" ->
                                    "구독 지출에 비해 이용량이 적습니다. 사용 빈도가 낮은 구독 서비스를 점검해 보세요."

                                "균형 소비형" ->
                                    "여러 종류의 구독 서비스를 고르게 이용하고 있습니다. 복합 구독 및 결합 혜택을 비교해 보세요."

                                else ->
                                    "현재 소비 패턴을 분석했습니다. 구독 서비스별 이용량과 할인 혜택을 확인해 보세요."
                            }

                            // 사용자에게 이해하기 쉬운 분석 결과 제공
                            Text(
                                text = consumptionComment,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                        } else {

                            Text(
                                text = "분석 결과를 생성하지 못했습니다. " +
                                        "모델 데이터를 확인해 주세요."
                            )
                        }


                    }
                }

                // [추가] AI 맞춤 통신사 혜택 추천 섹션
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {

                        Text(
                            text = "맞춤형 통신사 혜택 추천",
                            style = MaterialTheme.typography.titleLarge
                        )

                        if (subscriptions.isEmpty()) {

                            Text("구독 서비스를 등록하면 혜택을 추천합니다.")

                        } else if (recommendations.isEmpty()) {

                            Text(
                                "현재 등록된 구독 서비스와 일치하는 혜택을 찾지 못했습니다."
                            )

                        } else {

                            recommendations.take(3).forEach { recommendation ->

                                HorizontalDivider()

                                Text(
                                    text = recommendation.benefit.carrier,
                                    style = MaterialTheme.typography.titleMedium
                                )

                                Text(
                                    text = recommendation.benefit.title,
                                    style = MaterialTheme.typography.titleSmall
                                )

                                Text(
                                    text = "관련 서비스: " +
                                            recommendation.matchedServices.joinToString(", ")
                                )

                                Text(
                                    text = recommendation.personalizedMessage
                                )

                                Text(
                                    text = recommendation.eligibilityMessage,
                                    color = MaterialTheme.colorScheme.secondary
                                )

                                // [추가] 할인 금액이 확인된 경우에만 표시
                                recommendation.benefit.monthlyDiscountWon?.let {
                                    Text("월 할인액: ${formatWon(it)}")
                                } ?: Text(
                                    "정확한 할인액은 요금제 및 이용 조건 확인이 필요합니다."
                                )

                                TextButton(
                                    onClick = {
                                        uriHandler.openUri(
                                            recommendation.benefit.sourceUrl
                                        )
                                    }
                                ) {
                                    Text("공식 혜택 확인")
                                }
                            }
                        }
                    }
                }

                // 월간 예상 절감액 표시
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {

                        Text(
                            text = "월간 예상 절감액",
                            style = MaterialTheme.typography.titleLarge
                        )

                        when {

                            currentMonthlyTotalWon == null -> {
                                Text(
                                    "통신비를 입력해야 전체 월 지출을 계산할 수 있습니다."
                                )
                            }

                            confirmedDiscountWon == null -> {
                                Text(
                                    "현재 요금제에 적용 가능한 확정 할인액이 없어 " +
                                            "절감액을 계산할 수 없습니다."
                                )
                            }

                            savingsEstimate == null -> {
                                Text("절감액을 계산할 수 없습니다.")
                            }

                            savingsEstimate.monthlySavingsWon > 0L -> {

                                Text(
                                    text = "월 ${formatWon(savingsEstimate.monthlySavingsWon)} 절감 가능",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )

                                Text(
                                    "절감률: ${"%.1f".format(savingsEstimate.savingsRatePercent)}%"
                                )
                            }

                            savingsEstimate.monthlySavingsWon < 0L -> {

                                Text(
                                    "추천 조합 적용 시 월 지출이 " +
                                            "${formatWon(-savingsEstimate.monthlySavingsWon)} 증가합니다."
                                )
                            }

                            else -> {
                                Text("현재 조합 대비 추가 절감액이 없습니다.")
                            }
                        }


                        Divider()

                        Text(
                            text = "할인 조건과 적용 요금제를 확인한 금액만 " +
                                    "절감액 계산에 반영합니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }





                // 데이터 재조회
                OutlinedButton(
                    onClick = {
                        reloadCount++
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("데이터 새로고침")
                }
            }
        }
    }
}

// 원화 표시 형식
private fun formatWon(amount: Long): String {
    return NumberFormat
        .getNumberInstance(Locale.KOREA)
        .format(amount) + "원"
}
// 일별 앱 사용량 막대그래프
@Composable
private fun DailyUsageChart(
    dates: List<LocalDate>,
    dailyUsageMillis: List<Long>
) {
    val maxUsage = dailyUsageMillis.maxOrNull() ?: 0L

    val barColor = MaterialTheme.colorScheme.primary
    val axisColor = MaterialTheme.colorScheme.outlineVariant

    val formatter = DateTimeFormatter.ofPattern("M/d")

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {

        Text(
            text = "일별 앱 사용 시간",
            style = MaterialTheme.typography.titleMedium
        )

        // 사용량에 비례하는 막대그래프
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {

            if (dailyUsageMillis.isNotEmpty()) {

                val slotWidth =
                    size.width / dailyUsageMillis.size

                val barWidth = slotWidth * 0.62f

                val bottom = size.height - 4.dp.toPx()
                val availableHeight = bottom - 8.dp.toPx()

                // 그래프 하단 기준선
                drawLine(
                    color = axisColor,
                    start = Offset(0f, bottom),
                    end = Offset(size.width, bottom),
                    strokeWidth = 1.dp.toPx()
                )

                dailyUsageMillis.forEachIndexed { index, usage ->

                    if (usage > 0L && maxUsage > 0L) {

                        val ratio =
                            usage.toFloat() / maxUsage.toFloat()

                        val barHeight =
                            availableHeight * ratio

                        val x =
                            slotWidth * index +
                                    (slotWidth - barWidth) / 2f

                        // 날짜별 사용량 막대
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(
                                x,
                                bottom - barHeight
                            ),
                            size = Size(
                                barWidth,
                                barHeight
                            ),
                            cornerRadius = CornerRadius(
                                5.dp.toPx(),
                                5.dp.toPx()
                            )
                        )
                    }
                }
            }
        }

        // 시작일 / 중간일 / 마지막 날짜 표시
        if (dates.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    dates.first().format(formatter),
                    style = MaterialTheme.typography.labelSmall
                )

                Text(
                    dates[dates.size / 2].format(formatter),
                    style = MaterialTheme.typography.labelSmall
                )

                Text(
                    dates.last().format(formatter),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}