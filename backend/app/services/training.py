from datetime import datetime, timezone
from typing import Any, Dict, List
import numpy as np
import pandas as pd
from sklearn.metrics import accuracy_score, brier_score_loss, log_loss
from sklearn.model_selection import TimeSeriesSplit
import xgboost as xgb
from app.services.features import FEATURE_COLUMNS, build_feature_matrix, detect_market_regime


def compute_psi(expected: np.ndarray, actual: np.ndarray, bins: int = 8) -> float:
    """Population Stability Index for feature/prediction drift detection."""
    if len(expected) < 20 or len(actual) < 10:
        return 0.0
    quantiles = np.linspace(0, 100, bins + 1)
    breaks = np.unique(np.percentile(expected, quantiles))
    if len(breaks) < 3:
        return 0.0
    exp_counts, _ = np.histogram(expected, bins=breaks)
    act_counts, _ = np.histogram(actual, bins=breaks)
    exp_pct = np.clip(exp_counts / (len(expected) + 1e-9), 1e-4, 1.0)
    act_pct = np.clip(act_counts / (len(actual) + 1e-9), 1e-4, 1.0)
    return float(np.sum((act_pct - exp_pct) * np.log(act_pct / exp_pct)))


def evaluate_walk_forward(df_ind: pd.DataFrame, symbol: str, timeframe: str) -> Dict[str, Any]:
    """
    Walk-forward & Purged Time-Series Cross-Validation on strictly non-overlapping
    chronological folds with a 3-bar purge gap to eliminate label leakage.
    """
    features, target = build_feature_matrix(df_ind, horizon_bars=3)
    # Exclude last 3 bars whose forward labels are unobservable
    valid_len = max(0, len(features) - 3)
    x_all = features.iloc[:valid_len].values
    y_all = target.iloc[:valid_len].values

    if len(x_all) < 90 or len(np.unique(y_all)) < 2:
        return {
            "symbol": symbol,
            "timeframe": timeframe,
            "validation_method": "Walk-Forward Purged TimeSeriesSplit",
            "model_passed_validation": False,
            "out_of_sample_accuracy": 0.5,
            "brier_score": 0.25,
            "log_loss": 0.693,
            "drift_psi": 0.0,
            "is_drift_detected": False,
            "regime": detect_market_regime(df_ind),
            "feature_importance": {},
            "calibration_curve": [],
            "note": "Insufficient historical samples for walk-forward validation.",
        }

    tscv = TimeSeriesSplit(n_splits=4, gap=3)
    oos_probs: List[float] = []
    oos_targets: List[int] = []
    fold_importances: List[np.ndarray] = []

    for train_idx, test_idx in tscv.split(x_all):
        x_tr, y_tr = x_all[train_idx], y_all[train_idx]
        x_te, y_te = x_all[test_idx], y_all[test_idx]
        if len(np.unique(y_tr)) < 2:
            continue
        clf = xgb.XGBClassifier(
            n_estimators=60, max_depth=3, learning_rate=0.05, subsample=0.8, eval_metric="logloss", random_state=42
        )
        clf.fit(x_tr, y_tr)
        probs = clf.predict_proba(x_te)[:, 1]
        oos_probs.extend(probs.tolist())
        oos_targets.extend(y_te.tolist())
        fold_importances.append(clf.feature_importances_)

    if len(oos_targets) < 20 or len(np.unique(oos_targets)) < 2:
        return {
            "symbol": symbol,
            "timeframe": timeframe,
            "validation_method": "Walk-Forward Purged TimeSeriesSplit",
            "model_passed_validation": False,
            "out_of_sample_accuracy": 0.5,
            "brier_score": 0.25,
            "log_loss": 0.693,
            "drift_psi": 0.0,
            "is_drift_detected": False,
            "regime": detect_market_regime(df_ind),
            "feature_importance": {},
            "calibration_curve": [],
            "note": "Walk-forward folds lacked class diversity.",
        }

    probs_arr = np.clip(np.asarray(oos_probs), 1e-4, 1.0 - 1e-4)
    targets_arr = np.asarray(oos_targets)
    preds_arr = (probs_arr >= 0.5).astype(int)

    acc = float(accuracy_score(targets_arr, preds_arr))
    brier = float(brier_score_loss(targets_arr, probs_arr))
    ll = float(log_loss(targets_arr, probs_arr))

    # Calibration curve (5 bins)
    cal_curve = []
    bins = np.linspace(0.0, 1.0, 6)
    for i in range(5):
        mask = (probs_arr >= bins[i]) & (probs_arr <= bins[i + 1])
        if mask.sum() > 0:
            cal_curve.append(
                {
                    "bin_midpoint": round(float((bins[i] + bins[i + 1]) / 2.0), 2),
                    "predicted_mean": round(float(probs_arr[mask].mean()), 3),
                    "observed_freq": round(float(targets_arr[mask].mean()), 3),
                    "count": int(mask.sum()),
                }
            )

    mean_imp = np.mean(fold_importances, axis=0)
    imp_dict = {
        FEATURE_COLUMNS[i]: round(float(mean_imp[i]), 4)
        for i in np.argsort(mean_imp)[::-1][:8]
    }

    # Feature drift PSI on top feature (atr_pct) between early 70% and latest 30%
    split_pt = int(len(x_all) * 0.7)
    atr_col_idx = FEATURE_COLUMNS.index("atr_pct")
    psi = compute_psi(x_all[:split_pt, atr_col_idx], x_all[split_pt:, atr_col_idx])
    drift_detected = psi > 0.25

    passed = (brier < 0.26) and (not drift_detected)

    return {
        "symbol": symbol,
        "timeframe": timeframe,
        "validation_method": "Walk-Forward Purged TimeSeriesSplit (4 folds, gap=3)",
        "model_passed_validation": passed,
        "out_of_sample_accuracy": round(acc, 4),
        "brier_score": round(brier, 4),
        "log_loss": round(ll, 4),
        "drift_psi": round(psi, 4),
        "is_drift_detected": drift_detected,
        "regime": detect_market_regime(df_ind),
        "feature_importance": imp_dict,
        "calibration_curve": cal_curve,
        "evaluated_at": datetime.now(timezone.utc).isoformat(),
    }
