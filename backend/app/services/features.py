from typing import List, Tuple
import numpy as np
import pandas as pd

FEATURE_COLUMNS: List[str] = [
    "ret_1",
    "ret_3",
    "ret_6",
    "ret_12",
    "rsi_14_norm",
    "macd_hist_norm",
    "ema_9_20_spread",
    "ema_20_50_spread",
    "ema_50_200_spread",
    "bb_pct_b",
    "bb_bandwidth",
    "atr_pct",
    "adx_14_norm",
    "stoch_rsi_diff",
    "vwap_dist",
    "volume_ratio",
    "body_ratio",
    "upper_wick_ratio",
    "lower_wick_ratio",
]


def build_feature_matrix(df_ind: pd.DataFrame, horizon_bars: int = 3) -> Tuple[pd.DataFrame, pd.Series]:
    """
    Construct strictly causal (backward-looking) features and forward-looking labels
    for training/evaluation. Never leaks future bars into feature columns.
    """
    df = df_ind.copy()
    close = df["close"].replace(0.0, np.nan)

    df["ret_1"] = close.pct_change(1)
    df["ret_3"] = close.pct_change(3)
    df["ret_6"] = close.pct_change(6)
    df["ret_12"] = close.pct_change(12)
    df["rsi_14_norm"] = (df["rsi_14"] - 50.0) / 50.0
    df["macd_hist_norm"] = df["macd_hist"] / (close + 1e-9)
    df["ema_9_20_spread"] = (df["ema_9"] - df["ema_20"]) / (close + 1e-9)
    df["ema_20_50_spread"] = (df["ema_20"] - df["ema_50"]) / (close + 1e-9)
    df["ema_50_200_spread"] = (df["ema_50"] - df["ema_200"]) / (close + 1e-9)

    bb_width = (df["bb_upper"] - df["bb_lower"]).replace(0.0, np.nan)
    df["bb_pct_b"] = (close - df["bb_lower"]) / (bb_width + 1e-9)
    df["bb_bandwidth"] = bb_width / (df["bb_middle"] + 1e-9)
    df["atr_pct"] = df["atr_14"] / (close + 1e-9)
    df["adx_14_norm"] = df["adx_14"] / 100.0
    df["stoch_rsi_diff"] = (df["stoch_rsi_k"] - df["stoch_rsi_d"]) / 100.0
    df["vwap_dist"] = (close - df["vwap"]) / (close + 1e-9)

    bar_range = (df["high"] - df["low"]).replace(0.0, np.nan)
    df["body_ratio"] = (df["close"] - df["open"]) / (bar_range + 1e-9)
    df["upper_wick_ratio"] = (df["high"] - df[["open", "close"]].max(axis=1)) / (bar_range + 1e-9)
    df["lower_wick_ratio"] = (df[["open", "close"]].min(axis=1) - df["low"]) / (bar_range + 1e-9)

    # Forward target: 1 if future return > +0.35*ATR, 0 otherwise (binary directional edge)
    future_ret = close.shift(-horizon_bars) / close - 1.0
    atr_threshold = 0.35 * (df["atr_14"] / (close + 1e-9))
    target = (future_ret > atr_threshold).astype(int)

    features = df[FEATURE_COLUMNS].replace([np.inf, -np.inf], np.nan).fillna(0.0)
    return features, target


def detect_market_regime(df_ind: pd.DataFrame) -> str:
    if df_ind.empty:
        return "UNKNOWN"
    last = df_ind.iloc[-1]
    adx = float(last["adx_14"])
    atr_pct = float(last["atr_14"] / (last["close"] + 1e-9))
    median_atr_pct = float((df_ind["atr_14"] / (df_ind["close"] + 1e-9)).tail(100).median())

    if atr_pct > median_atr_pct * 1.9:
        return "HIGH_VOLATILITY"
    if adx >= 25.0:
        if last["ema_20"] > last["ema_50"]:
            return "TRENDING_BULLISH"
        return "TRENDING_BEARISH"
    return "RANGING_MEAN_REVERSION"
