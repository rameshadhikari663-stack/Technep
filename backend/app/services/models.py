from typing import Dict, List, Tuple
import numpy as np
import torch
import torch.nn as nn
from sklearn.calibration import CalibratedClassifierCV
from sklearn.ensemble import RandomForestClassifier
from sklearn.linear_model import LogisticRegression
from sklearn.preprocessing import StandardScaler
import xgboost as xgb
import lightgbm as lgb
from app.schemas.trading import ModelVote, SignalAction


class LSTMClassifier(nn.Module):
    def __init__(self, input_dim: int, hidden_dim: int = 32):
        super().__init__()
        self.lstm = nn.LSTM(input_dim, hidden_dim, num_layers=1, batch_first=True)
        self.head = nn.Sequential(nn.Linear(hidden_dim, 16), nn.ReLU(), nn.Linear(16, 1))

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        out, _ = self.lstm(x)
        return torch.sigmoid(self.head(out[:, -1, :])).squeeze(-1)


class GRUClassifier(nn.Module):
    def __init__(self, input_dim: int, hidden_dim: int = 32):
        super().__init__()
        self.gru = nn.GRU(input_dim, hidden_dim, num_layers=1, batch_first=True)
        self.head = nn.Sequential(nn.Linear(hidden_dim, 16), nn.ReLU(), nn.Linear(16, 1))

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        out, _ = self.gru(x)
        return torch.sigmoid(self.head(out[:, -1, :])).squeeze(-1)


class TimeSeriesTransformerClassifier(nn.Module):
    def __init__(self, input_dim: int, d_model: int = 32, nhead: int = 4):
        super().__init__()
        self.proj = nn.Linear(input_dim, d_model)
        encoder_layer = nn.TransformerEncoderLayer(
            d_model=d_model, nhead=nhead, dim_feedforward=64, dropout=0.1, batch_first=True
        )
        self.encoder = nn.TransformerEncoder(encoder_layer, num_layers=1)
        self.head = nn.Linear(d_model, 1)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        z = self.proj(x)
        z = self.encoder(z)
        return torch.sigmoid(self.head(z[:, -1, :])).squeeze(-1)


def _train_torch_sequence_model(
    model: nn.Module, x_seq: np.ndarray, y_seq: np.ndarray, epochs: int = 8
) -> nn.Module:
    model.train()
    optimizer = torch.optim.AdamW(model.parameters(), lr=3e-3, weight_decay=1e-4)
    loss_fn = nn.BCELoss()
    x_tensor = torch.tensor(x_seq, dtype=torch.float32)
    y_tensor = torch.tensor(y_seq, dtype=torch.float32)

    for _ in range(epochs):
        optimizer.zero_grad()
        preds = model(x_tensor).clamp(1e-5, 1.0 - 1e-5)
        loss = loss_fn(preds, y_tensor)
        loss.backward()
        optimizer.step()
    model.eval()
    return model


def _build_sequences(x_scaled: np.ndarray, y: np.ndarray, seq_len: int = 16) -> Tuple[np.ndarray, np.ndarray]:
    xs, ys = [], []
    for i in range(seq_len, len(x_scaled)):
        xs.append(x_scaled[i - seq_len : i])
        ys.append(y[i])
    return np.asarray(xs, dtype=np.float32), np.asarray(ys, dtype=np.float32)


def _platt_calibrate(raw_scores: np.ndarray, y_val: np.ndarray, target_score: float) -> float:
    if len(np.unique(y_val)) < 2 or len(raw_scores) < 12:
        return float(np.clip(target_score, 0.05, 0.95))
    calibrator = LogisticRegression(C=1.0)
    calibrator.fit(raw_scores.reshape(-1, 1), y_val)
    prob = float(calibrator.predict_proba(np.array([[target_score]]))[:, 1][0])
    return float(np.clip(prob, 0.05, 0.95))


class HybridQuantEnsemble:
    """
    Combines 4 Tabular ML models (XGBoost, LightGBM, RandomForest, LogisticRegression)
    with 3 PyTorch Sequence Deep Learning models (LSTM, GRU, TimeSeriesTransformer)
    and calibrates raw model outputs against held-out validation labels.
    """

    def __init__(self, seq_len: int = 16):
        self.seq_len = seq_len
        self.scaler = StandardScaler()

    def fit_and_predict_latest(
        self, x_train: np.ndarray, y_train: np.ndarray, x_cal: np.ndarray, y_cal: np.ndarray, x_latest: np.ndarray
    ) -> Tuple[List[ModelVote], float, float, Dict[str, float]]:
        x_train_s = self.scaler.fit_transform(x_train)
        x_cal_s = self.scaler.transform(x_cal)
        x_latest_s = self.scaler.transform(x_latest)

        votes: List[ModelVote] = []
        feature_importances: np.ndarray = np.zeros(x_train.shape[1], dtype=float)

        # Ensure class balance guard
        if len(np.unique(y_train)) < 2:
            neutral_votes = [
                ModelVote(model_name=name, category=cat, raw_score=0.5, calibrated_probability=0.5, direction=SignalAction.HOLD)
                for name, cat in [
                    ("XGBoost", "ML"),
                    ("LightGBM", "ML"),
                    ("RandomForest", "ML"),
                    ("LogisticRegression", "ML"),
                    ("LSTM", "DL"),
                    ("GRU", "DL"),
                    ("TimeSeriesTransformer", "DL"),
                ]
            ]
            return neutral_votes, 0.5, 0.5, {}

        # A. Tabular ML Models
        xgb_model = xgb.XGBClassifier(
            n_estimators=80, max_depth=3, learning_rate=0.05, subsample=0.8, eval_metric="logloss", random_state=42
        )
        xgb_model.fit(x_train_s, y_train)
        feature_importances += xgb_model.feature_importances_

        lgb_model = lgb.LGBMClassifier(
            n_estimators=80, max_depth=3, learning_rate=0.05, subsample=0.8, verbose=-1, random_state=42
        )
        lgb_model.fit(x_train_s, y_train)
        feature_importances += lgb_model.feature_importances_ / (lgb_model.feature_importances_.sum() + 1e-9)

        rf_model = RandomForestClassifier(n_estimators=100, max_depth=5, random_state=42)
        rf_model.fit(x_train_s, y_train)
        feature_importances += rf_model.feature_importances_

        lr_base = LogisticRegression(max_iter=500, C=0.5)
        lr_model = CalibratedClassifierCV(lr_base, cv=3, method="sigmoid") if len(y_train) >= 30 else lr_base
        lr_model.fit(x_train_s, y_train)

        ml_specs = [
            ("XGBoost", xgb_model),
            ("LightGBM", lgb_model),
            ("RandomForest", rf_model),
            ("LogisticRegression", lr_model),
        ]
        for name, model in ml_specs:
            raw_cal = model.predict_proba(x_cal_s)[:, 1]
            raw_latest = float(model.predict_proba(x_latest_s[-1:])[:, 1][0])
            cal_prob = _platt_calibrate(raw_cal, y_cal, raw_latest)
            direction = SignalAction.BUY if cal_prob >= 0.56 else (SignalAction.SELL if cal_prob <= 0.44 else SignalAction.HOLD)
            votes.append(
                ModelVote(
                    model_name=name,
                    category="ML",
                    raw_score=round(raw_latest, 4),
                    calibrated_probability=round(cal_prob, 4),
                    direction=direction,
                )
            )

        # B. PyTorch Deep Learning Sequence Models
        x_seq_tr, y_seq_tr = _build_sequences(x_train_s, y_train, self.seq_len)
        x_seq_cal, y_seq_cal = _build_sequences(x_cal_s, y_cal, self.seq_len)
        latest_window = np.vstack([x_cal_s, x_latest_s])[-self.seq_len :]
        latest_seq_t = torch.tensor(latest_window[np.newaxis, :, :], dtype=torch.float32)

        if len(x_seq_tr) >= 16 and len(x_seq_cal) >= 8:
            input_dim = x_train_s.shape[1]
            dl_models = [
                ("LSTM", LSTMClassifier(input_dim)),
                ("GRU", GRUClassifier(input_dim)),
                ("TimeSeriesTransformer", TimeSeriesTransformerClassifier(input_dim)),
            ]
            for name, net in dl_models:
                trained = _train_torch_sequence_model(net, x_seq_tr, y_seq_tr, epochs=8)
                with torch.no_grad():
                    raw_cal_dl = trained(torch.tensor(x_seq_cal, dtype=torch.float32)).numpy()
                    raw_latest_dl = float(trained(latest_seq_t).item())
                cal_prob_dl = _platt_calibrate(raw_cal_dl, y_seq_cal, raw_latest_dl)
                direction_dl = (
                    SignalAction.BUY
                    if cal_prob_dl >= 0.56
                    else (SignalAction.SELL if cal_prob_dl <= 0.44 else SignalAction.HOLD)
                )
                votes.append(
                    ModelVote(
                        model_name=name,
                        category="DL",
                        raw_score=round(raw_latest_dl, 4),
                        calibrated_probability=round(cal_prob_dl, 4),
                        direction=direction_dl,
                    )
                )

        raw_ensemble = float(np.mean([v.raw_score for v in votes]))
        cal_ensemble = float(np.mean([v.calibrated_probability for v in votes]))
        norm_imp = feature_importances / (feature_importances.sum() + 1e-9)
        importance_map = {f"f_{idx}": round(float(val), 4) for idx, val in enumerate(norm_imp)}
        return votes, round(cal_ensemble, 4), round(raw_ensemble, 4), importance_map
