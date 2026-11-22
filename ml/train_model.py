import json
from pathlib import Path

import pandas as pd
from sklearn.cluster import KMeans
from sklearn.preprocessing import StandardScaler


# [1] 프로젝트 경로 설정
BASE_DIR = Path(__file__).resolve().parent

DATASET_PATH = BASE_DIR / "dataset" / "user_consumption.csv"
MODEL_DIR = BASE_DIR / "model"
MODEL_PATH = MODEL_DIR / "cluster_model.json"


# [2] AI 모델에 입력할 특징값
FEATURE_COLUMNS = [
    "monthly_subscription_cost",
    "monthly_telecom_cost",
    "subscription_count",
    "ott_usage_ratio",
    "music_usage_ratio",
    "other_usage_ratio",
    "avg_daily_usage",
    "active_day_ratio"
]


# [3] 데이터 불러오기
def load_data():
    df = pd.read_csv(DATASET_PATH)

    if df.empty:
        raise ValueError("학습 데이터가 비어 있습니다.")

    missing = set(FEATURE_COLUMNS) - set(df.columns)

    if missing:
        raise ValueError(f"누락된 컬럼: {missing}")

    X = df[FEATURE_COLUMNS].apply(
        pd.to_numeric,
        errors="coerce"
    )

    if X.isnull().any().any():
        raise ValueError("숫자가 아니거나 누락된 데이터가 있습니다.")

    if not (X[[
        "ott_usage_ratio",
        "music_usage_ratio",
        "other_usage_ratio",
        "active_day_ratio"
    ]].ge(0).all().all()
            and X[[
        "ott_usage_ratio",
        "music_usage_ratio",
        "other_usage_ratio",
        "active_day_ratio"
    ]].le(1).all().all()):
        raise ValueError("비율 데이터는 0~1이어야 합니다.")

    if len(X) < 4:
        raise ValueError("K-means 학습 데이터는 최소 4개가 필요합니다.")

    return df, X


# [4] 데이터 정규화
def preprocess_data(X):
    scaler = StandardScaler()

    X_scaled = scaler.fit_transform(X)

    return scaler, X_scaled


# [5] K-means 모델 학습
def train_model(X_scaled):

    model = KMeans(
        n_clusters=4,
        random_state=42,
        n_init=10
    )

    model.fit(X_scaled)

    return model


# [6] 모델 정보 JSON 저장
def save_model(model, scaler, cluster_labels):

    MODEL_DIR.mkdir(parents=True, exist_ok=True)

    model_data = {
        "feature_names": FEATURE_COLUMNS,
        "n_clusters": 4,
        "scaler_mean": scaler.mean_.tolist(),
        "scaler_scale": scaler.scale_.tolist(),
        "cluster_centers": model.cluster_centers_.tolist(),
        "cluster_labels": {
            str(cluster_id): label
            for cluster_id, label in cluster_labels.items()
        }
    }

    with open(MODEL_PATH, "w", encoding="utf-8") as file:
        json.dump(
            model_data,
            file,
            ensure_ascii=False,
            indent=4
        )

    print(f"\n모델 저장 완료: {MODEL_PATH}")

# 군집별 소비 유형 자동 판별
def infer_cluster_label(profile):

    ott = profile["ott_usage_ratio"]
    music = profile["music_usage_ratio"]
    other = profile["other_usage_ratio"]

    monthly_cost = profile["monthly_subscription_cost"]
    avg_usage = profile["avg_daily_usage"]

    # [조건 1] 지출은 높고 사용량은 적은 경우
    if monthly_cost >= 60000 and avg_usage <= 30:
        return "고정 지출 부담형"

    # [조건 2] OTT 사용 비중이 높은 경우
    if ott >= max(music, other) and ott >= 0.5:
        return "OTT 중심 소비형"

    # [조건 3] 음악 사용 비중이 높은 경우
    if music >= max(ott, other) and music >= 0.5:
        return "음악 중심 소비형"

    # [조건 4] 기타 서비스 사용 비중이 높은 경우
    if other >= max(ott, music) and other >= 0.5:
        return "기타 서비스 중심 소비형"

    # [기본] 특정 서비스에 치우치지 않은 경우
    return "균형 소비형"


# [7] 전체 실행
def main():

    print("===== K-means 학습 시작 =====")

    df, X = load_data()

    print(f"학습 데이터 개수: {len(X)}")

    scaler, X_scaled = preprocess_data(X)

    model = train_model(X_scaled)

    print("\n===== 군집 분석 결과 =====")

    labels = model.labels_

    for cluster_id in range(4):

        count = sum(labels == cluster_id)

        print(
            f"Cluster {cluster_id}: "
            f"{count}명"
        )

    # 군집별 평균 소비 특징 분석
    print("\n===== 군집별 소비 유형 분석 =====")

    # 원본 데이터를 기준으로 군집 번호 연결
    profile_data = X.copy()
    profile_data["cluster"] = labels

    # 군집별 평균 계산
    cluster_profiles = profile_data.groupby("cluster").mean()

    # 군집별 소비 유형 이름 생성
    cluster_labels = {
        int(cluster_id): infer_cluster_label(profile)
        for cluster_id, profile in cluster_profiles.iterrows()
    }

    print("\n===== 소비 유형 판별 결과 =====")

    for cluster_id, label in cluster_labels.items():
        print(f"Cluster {cluster_id} → {label}")

    # 군집별 소비 특징 출력
    for cluster_id, profile in cluster_profiles.iterrows():

        print(f"\n[Cluster {cluster_id}]")

        print(
            f"월 구독료: "
            f"{profile['monthly_subscription_cost']:,.0f}원"
        )

        print(
            f"월 통신비: "
            f"{profile['monthly_telecom_cost']:,.0f}원"
        )

        print(
            f"구독 개수: "
            f"{profile['subscription_count']:.1f}개"
        )

        print(
            f"OTT 사용 비중: "
            f"{profile['ott_usage_ratio'] * 100:.1f}%"
        )

        print(
            f"음악 사용 비중: "
            f"{profile['music_usage_ratio'] * 100:.1f}%"
        )

        print(
            f"기타 서비스 사용 비중: "
            f"{profile['other_usage_ratio'] * 100:.1f}%"
        )

        print(
            f"일평균 사용 시간: "
            f"{profile['avg_daily_usage']:.1f}분"
        )

        print(
            f"사용일 비율: "
            f"{profile['active_day_ratio'] * 100:.1f}%"
        )

    print(
        f"\nInertia: {model.inertia_:.4f}"
    )

    save_model(model, scaler, cluster_labels)

    print("\n===== 학습 완료 =====")


if __name__ == "__main__":
    main()