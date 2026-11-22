package com.example.suboptimizer.ai

import android.content.Context
import org.json.JSONObject
import kotlin.math.pow
import kotlin.math.sqrt

// [추가] K-means 소비 분석 결과
internal data class ConsumptionPrediction(
    val clusterId: Int,
    val consumptionType: String,
    val distance: Double
)

// [추가] 학습된 K-means 모델을 이용한 사용자 소비 유형 분류
internal class KMeansClassifier(
    context: Context
) {

    // [추가] 모델은 최초 한 번만 읽어 메모리에 보관
    private val model by lazy {
        loadModel(context.applicationContext)
    }

    // [추가] 사용자 소비 특징으로 가장 가까운 군집 찾기
    fun predict(
        features: UserConsumptionFeatures
    ): ConsumptionPrediction {

        val vector = features.toModelVector()

        require(vector.size == model.featureNames.size) {
            "입력 특징값 개수가 모델과 일치하지 않습니다."
        }

        // [추가] Python StandardScaler와 동일한 정규화
        val normalized = vector.mapIndexed { index, value ->

            (value - model.scalerMean[index]) /
                    model.scalerScale[index]
        }

        // [추가] 군집 중심점까지의 유클리드 거리 계산
        val distances = model.clusterCenters.mapIndexed { clusterId, center ->

            val squaredDistance = normalized.indices.sumOf { index ->

                (normalized[index] - center[index]).pow(2)
            }

            sqrt(squaredDistance)
        }

        // [추가] 가장 가까운 군집 선택
        val nearestCluster = distances.indices.minByOrNull {
            distances[it]
        } ?: error("군집 데이터를 찾을 수 없습니다.")

        return ConsumptionPrediction(
            clusterId = nearestCluster,
            consumptionType =
                model.clusterLabels[nearestCluster],
            distance = distances[nearestCluster]
        )
    }

    // [추가] JSON 모델 불러오기
    private fun loadModel(context: Context): ModelData {

        val jsonText = context.assets
            .open("cluster_model.json")
            .bufferedReader()
            .use { it.readText() }

        val json = JSONObject(jsonText)

        val featureNamesJson =
            json.getJSONArray("feature_names")

        val featureNames = List(featureNamesJson.length()) {
            featureNamesJson.getString(it)
        }

        // [추가] Python 학습 특징 순서와 비교
        require(featureNames == EXPECTED_FEATURES) {
            "Python 모델과 Android 특징값 순서가 다릅니다."
        }

        val means = readDoubleArray(
            json.getJSONArray("scaler_mean")
        )

        val scales = readDoubleArray(
            json.getJSONArray("scaler_scale")
        )

        val centersJson =
            json.getJSONArray("cluster_centers")

        val centers = List(centersJson.length()) { rowIndex ->

            readDoubleArray(
                centersJson.getJSONArray(rowIndex)
            )
        }

        val labelsJson =
            json.getJSONObject("cluster_labels")

        val labels = List(centers.size) { clusterId ->

            labelsJson.optString(
                clusterId.toString(),
                "소비 유형 ${clusterId + 1}"
            )
        }

        // [추가] 모델 데이터 유효성 검사
        require(
            means.size == featureNames.size &&
                    scales.size == featureNames.size &&
                    scales.all { it > 0.0 } &&
                    centers.all { it.size == featureNames.size }
        ) {
            "모델 데이터 구조가 올바르지 않습니다."
        }

        require(labels.size == centers.size) {
            "군집 이름과 중심점 개수가 일치하지 않습니다."
        }

        return ModelData(
            featureNames = featureNames,
            scalerMean = means,
            scalerScale = scales,
            clusterCenters = centers,
            clusterLabels = labels
        )
    }

    // [추가] JSON 배열을 Double 리스트로 변환
    private fun readDoubleArray(
        array: org.json.JSONArray
    ): List<Double> {

        return List(array.length()) {
            array.getDouble(it)
        }
    }

    // [추가] Python 모델과 동일한 특징값 순서
    private companion object {

        val EXPECTED_FEATURES = listOf(
            "monthly_subscription_cost",
            "monthly_telecom_cost",
            "subscription_count",
            "ott_usage_ratio",
            "music_usage_ratio",
            "other_usage_ratio",
            "avg_daily_usage",
            "active_day_ratio"
        )
    }

    // [추가] 모델 내부 데이터
    private data class ModelData(
        val featureNames: List<String>,
        val scalerMean: List<Double>,
        val scalerScale: List<Double>,
        val clusterCenters: List<List<Double>>,
        val clusterLabels: List<String>
    )
}