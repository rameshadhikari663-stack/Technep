from datetime import datetime, timezone
from typing import Dict, List, Tuple
import numpy as np
import pandas as pd
from app.schemas.trading import (
    FairValueGapZone,
    IndicatorSnapshot,
    LiquidityZone,
    NoTradingZoneStatus,
    OrderBlockZone,
    TradingSessionInfo,
)


def compute_ema(series: pd.Series, span: int) -> pd.Series:
    return series.ewm(span=span, adjust=False).mean()


def compute_rsi(close: pd.Series, period: int = 14) -> pd.Series:
    delta = close.diff()
    gain = delta.clip(lower=0.0)
    loss = -delta.clip(upper=0.0)
    avg_gain = gain.ewm(alpha=1.0 / period, min_periods=period, adjust=False).mean()
    avg_loss = loss.ewm(alpha=1.0 / period, min_periods=period, adjust=False).mean()
    rs = avg_gain / (avg_loss + 1e-12)
    return 100.0 - (100.0 / (1.0 + rs))


def compute_atr(df: pd.DataFrame, period: int = 14) -> pd.Series:
    high_low = df["high"] - df["low"]
    high_prev_close = (df["high"] - df["close"].shift(1)).abs()
    low_prev_close = (df["low"] - df["close"].shift(1)).abs()
    tr = pd.concat([high_low, high_prev_close, low_prev_close], axis=1).max(axis=1)
    return tr.ewm(alpha=1.0 / period, min_periods=period, adjust=False).mean()


def compute_adx(df: pd.DataFrame, period: int = 14) -> pd.Series:
    up_move = df["high"].diff()
    down_move = -df["low"].diff()
    plus_dm = np.where((up_move > down_move) & (up_move > 0), up_move, 0.0)
    minus_dm = np.where((down_move > up_move) & (down_move > 0), down_move, 0.0)
    atr = compute_atr(df, period) + 1e-12
    plus_di = 100.0 * pd.Series(plus_dm, index=df.index).ewm(alpha=1.0 / period, adjust=False).mean() / atr
    minus_di = 100.0 * pd.Series(minus_dm, index=df.index).ewm(alpha=1.0 / period, adjust=False).mean() / atr
    dx = 100.0 * (plus_di - minus_di).abs() / (plus_di + minus_di + 1e-12)
    return dx.ewm(alpha=1.0 / period, adjust=False).mean()


def detect_support_resistance(df: pd.DataFrame, lookback: int = 120) -> Tuple[List[float], List[float]]:
    window = df.tail(lookback).reset_index(drop=True)
    supports: List[float] = []
    resistances: List[float] = []
    if len(window) < 10:
        return supports, resistances

    for i in range(2, len(window) - 2):
        low = window.loc[i, "low"]
        high = window.loc[i, "high"]
        if low < window.loc[i - 1, "low"] and low < window.loc[i - 2, "low"] and low < window.loc[i + 1, "low"] and low < window.loc[i + 2, "low"]:
            supports.append(float(low))
        if high > window.loc[i - 1, "high"] and high > window.loc[i - 2, "high"] and high > window.loc[i + 1, "high"] and high > window.loc[i + 2, "high"]:
            resistances.append(float(high))

    def cluster_levels(levels: List[float], tol_pct: float = 0.003) -> List[float]:
        if not levels:
            return []
        levels = sorted(levels)
        clustered = [[levels[0]]]
        for lv in levels[1:]:
            if abs(lv - clustered[-1][-1]) / (clustered[-1][-1] + 1e-9) <= tol_pct:
                clustered[-1].append(lv)
            else:
                clustered.append([lv])
        ranked = sorted(clustered, key=len, reverse=True)
        return [round(float(np.mean(c)), 6) for c in ranked[:3]]

    return sorted(cluster_levels(supports)), sorted(cluster_levels(resistances))


def detect_candlestick_patterns(df: pd.DataFrame) -> List[str]:
    if len(df) < 3:
        return []
    curr = df.iloc[-1]
    prev = df.iloc[-2]
    patterns: List[str] = []

    body = abs(curr["close"] - curr["open"])
    full_range = max(curr["high"] - curr["low"], 1e-9)
    upper_wick = curr["high"] - max(curr["open"], curr["close"])
    lower_wick = min(curr["open"], curr["close"]) - curr["low"]

    if body / full_range < 0.12:
        patterns.append("Doji (Indecision)")
    if lower_wick > body * 2.0 and upper_wick < body * 0.5 and curr["close"] > curr["open"]:
        patterns.append("Bullish Hammer")
    if upper_wick > body * 2.0 and lower_wick < body * 0.5 and curr["close"] < curr["open"]:
        patterns.append("Shooting Star")
    if (
        prev["close"] < prev["open"]
        and curr["close"] > curr["open"]
        and curr["open"] <= prev["close"]
        and curr["close"] >= prev["open"]
    ):
        patterns.append("Bullish Engulfing")
    if (
        prev["close"] > prev["open"]
        and curr["close"] < curr["open"]
        and curr["open"] >= prev["close"]
        and curr["close"] <= prev["open"]
    ):
        patterns.append("Bearish Engulfing")
    return patterns


def compute_all_indicators(df: pd.DataFrame) -> Tuple[pd.DataFrame, IndicatorSnapshot]:
    out = df.copy()
    close = out["close"]

    out["ema_9"] = compute_ema(close, 9)
    out["ema_20"] = compute_ema(close, 20)
    out["ema_50"] = compute_ema(close, 50)
    out["ema_100"] = compute_ema(close, 100)
    out["ema_200"] = compute_ema(close, 200)

    out["rsi_14"] = compute_rsi(close, 14)

    ema_12 = compute_ema(close, 12)
    ema_26 = compute_ema(close, 26)
    out["macd"] = ema_12 - ema_26
    out["macd_signal"] = compute_ema(out["macd"], 9)
    out["macd_hist"] = out["macd"] - out["macd_signal"]

    out["bb_middle"] = close.rolling(20, min_periods=1).mean()
    bb_std = close.rolling(20, min_periods=1).std().fillna(0.0)
    out["bb_upper"] = out["bb_middle"] + 2.0 * bb_std
    out["bb_lower"] = out["bb_middle"] - 2.0 * bb_std

    out["atr_14"] = compute_atr(out, 14)
    out["adx_14"] = compute_adx(out, 14)

    # Stochastic RSI
    rsi = out["rsi_14"]
    rsi_min = rsi.rolling(14, min_periods=1).min()
    rsi_max = rsi.rolling(14, min_periods=1).max()
    stoch_rsi = 100.0 * (rsi - rsi_min) / ((rsi_max - rsi_min) + 1e-12)
    out["stoch_rsi_k"] = stoch_rsi.rolling(3, min_periods=1).mean()
    out["stoch_rsi_d"] = out["stoch_rsi_k"].rolling(3, min_periods=1).mean()

    # Rolling VWAP (24-bar session proxy)
    typical_price = (out["high"] + out["low"] + out["close"]) / 3.0
    vol = out["volume"].replace(0.0, 1.0)
    out["vwap"] = (typical_price * vol).rolling(24, min_periods=1).sum() / vol.rolling(24, min_periods=1).sum()

    # Volume ratio
    vol_ma = out["volume"].rolling(20, min_periods=1).mean()
    out["volume_ratio"] = np.where(vol_ma > 0, out["volume"] / (vol_ma + 1e-9), 1.0)

    # Fibonacci levels from last 100 bars
    swing_window = out.tail(100)
    swing_high = float(swing_window["high"].max())
    swing_low = float(swing_window["low"].min())
    diff = swing_high - swing_low
    fib_levels: Dict[str, float] = {
        "0.0": round(swing_high, 6),
        "0.236": round(swing_high - 0.236 * diff, 6),
        "0.382": round(swing_high - 0.382 * diff, 6),
        "0.5": round(swing_high - 0.5 * diff, 6),
        "0.618": round(swing_high - 0.618 * diff, 6),
        "0.786": round(swing_high - 0.786 * diff, 6),
        "1.0": round(swing_low, 6),
    }

    supports, resistances = detect_support_resistance(out)
    patterns = detect_candlestick_patterns(out)

    last = out.iloc[-1]
    prev_high = float(out["high"].iloc[-21:-1].max()) if len(out) > 21 else float(last["high"])
    prev_low = float(out["low"].iloc[-21:-1].min()) if len(out) > 21 else float(last["low"])
    if last["close"] > prev_high and last["volume_ratio"] >= 1.1:
        breakout_status = "BULLISH_BREAKOUT"
    elif last["close"] < prev_low and last["volume_ratio"] >= 1.1:
        breakout_status = "BEARISH_BREAKDOWN"
    else:
        breakout_status = "RANGE_BOUND"

    order_blocks, fvgs, liquidity = detect_smc_structures(out)
    no_trade = detect_no_trading_zone(out)
    sessions = compute_trading_sessions(out)

    snapshot = IndicatorSnapshot(
        rsi_14=round(float(last["rsi_14"]), 2),
        macd=round(float(last["macd"]), 6),
        macd_signal=round(float(last["macd_signal"]), 6),
        macd_hist=round(float(last["macd_hist"]), 6),
        ema_9=round(float(last["ema_9"]), 6),
        ema_20=round(float(last["ema_20"]), 6),
        ema_50=round(float(last["ema_50"]), 6),
        ema_100=round(float(last["ema_100"]), 6),
        ema_200=round(float(last["ema_200"]), 6),
        bb_upper=round(float(last["bb_upper"]), 6),
        bb_middle=round(float(last["bb_middle"]), 6),
        bb_lower=round(float(last["bb_lower"]), 6),
        atr_14=round(float(last["atr_14"]), 6),
        adx_14=round(float(last["adx_14"]), 2),
        stoch_rsi_k=round(float(last["stoch_rsi_k"]), 2),
        stoch_rsi_d=round(float(last["stoch_rsi_d"]), 2),
        vwap=round(float(last["vwap"]), 6),
        fib_levels=fib_levels,
        support_levels=supports,
        resistance_levels=resistances,
        candlestick_patterns=patterns,
        breakout_status=breakout_status,
        volume_ratio=round(float(last["volume_ratio"]), 2),
        order_blocks=order_blocks,
        fair_value_gaps=fvgs,
        liquidity_zones=liquidity,
        no_trading_zone=no_trade,
        sessions=sessions,
    )
    return out, snapshot


def detect_smc_structures(df: pd.DataFrame, lookback: int = 90) -> Tuple[List[OrderBlockZone], List[FairValueGapZone], List[LiquidityZone]]:
    window = df.tail(lookback).reset_index(drop=True)
    order_blocks: List[OrderBlockZone] = []
    fvgs: List[FairValueGapZone] = []
    liquidity: List[LiquidityZone] = []
    n = len(window)
    if n < 10:
        return order_blocks, fvgs, liquidity

    latest_close = float(window.iloc[-1]["close"])
    atr_series = window["atr_14"]

    # 1. Order Blocks (last opposite-color candle before >= 1.6x ATR displacement)
    for i in range(1, n - 2):
        curr = window.iloc[i]
        nxt = window.iloc[i + 1]
        atr = max(float(atr_series.iloc[i]), 1e-9)
        nxt_body = abs(float(nxt["close"]) - float(nxt["open"]))
        # Bullish OB
        if curr["close"] < curr["open"] and nxt["close"] > nxt["open"] and nxt_body >= 1.5 * atr and nxt["close"] > curr["high"]:
            ob_low, ob_high = float(curr["low"]), float(curr["high"])
            mitigated = bool((window.iloc[i + 2 :]["low"] <= ob_high).any())
            order_blocks.append(
                OrderBlockZone(
                    direction="BULLISH",
                    low=round(ob_low, 6),
                    high=round(ob_high, 6),
                    mitigated=mitigated,
                    timestamp_utc=pd.to_datetime(curr["timestamp_utc"], utc=True).to_pydatetime(),
                )
            )
        # Bearish OB
        elif curr["close"] > curr["open"] and nxt["close"] < nxt["open"] and nxt_body >= 1.5 * atr and nxt["close"] < curr["low"]:
            ob_low, ob_high = float(curr["low"]), float(curr["high"])
            mitigated = bool((window.iloc[i + 2 :]["high"] >= ob_low).any())
            order_blocks.append(
                OrderBlockZone(
                    direction="BEARISH",
                    low=round(ob_low, 6),
                    high=round(ob_high, 6),
                    mitigated=mitigated,
                    timestamp_utc=pd.to_datetime(curr["timestamp_utc"], utc=True).to_pydatetime(),
                )
            )

    # 2. Fair Value Gaps (3-candle imbalance)
    for i in range(2, n):
        c0 = window.iloc[i - 2]
        c2 = window.iloc[i]
        if float(c2["low"]) > float(c0["high"]):
            gap_low, gap_high = float(c0["high"]), float(c2["low"])
            filled = bool((window.iloc[i + 1 :]["low"] <= gap_low).any()) if i + 1 < n else False
            fvgs.append(
                FairValueGapZone(
                    direction="BULLISH",
                    low=round(gap_low, 6),
                    high=round(gap_high, 6),
                    filled=filled,
                    timestamp_utc=pd.to_datetime(c2["timestamp_utc"], utc=True).to_pydatetime(),
                )
            )
        elif float(c2["high"]) < float(c0["low"]):
            gap_low, gap_high = float(c2["high"]), float(c0["low"])
            filled = bool((window.iloc[i + 1 :]["high"] >= gap_high).any()) if i + 1 < n else False
            fvgs.append(
                FairValueGapZone(
                    direction="BEARISH",
                    low=round(gap_low, 6),
                    high=round(gap_high, 6),
                    filled=filled,
                    timestamp_utc=pd.to_datetime(c2["timestamp_utc"], utc=True).to_pydatetime(),
                )
            )

    # 3. Liquidity Pools (BSL above swing highs / SSL below swing lows)
    swing_highs = [float(window.loc[i, "high"]) for i in range(2, n - 2)
                   if window.loc[i, "high"] > window.loc[i - 1, "high"] and window.loc[i, "high"] > window.loc[i + 1, "high"]]
    swing_lows = [float(window.loc[i, "low"]) for i in range(2, n - 2)
                  if window.loc[i, "low"] < window.loc[i - 1, "low"] and window.loc[i, "low"] < window.loc[i + 1, "low"]]
    recent_high = float(window["high"].tail(5).max())
    recent_low = float(window["low"].tail(5).min())

    for sh in sorted(swing_highs)[-3:]:
        liquidity.append(LiquidityZone(side="BSL", price=round(sh, 6), swept=(recent_high > sh and latest_close < sh), touches=1))
    for sl in sorted(swing_lows)[:3]:
        liquidity.append(LiquidityZone(side="SSL", price=round(sl, 6), swept=(recent_low < sl and latest_close > sl), touches=1))

    return order_blocks[-6:], fvgs[-6:], liquidity


def detect_no_trading_zone(df_ind: pd.DataFrame) -> NoTradingZoneStatus:
    if len(df_ind) < 25:
        return NoTradingZoneStatus(is_active=True, reasons=["Insufficient candle history (<25 bars)"])
    last = df_ind.iloc[-1]
    reasons: List[str] = []
    adx = float(last["adx_14"])
    bb_width = float(last["bb_upper"] - last["bb_lower"])
    bb_mid = max(float(last["bb_middle"]), 1e-9)
    bb_bw_pct = (bb_width / bb_mid) * 100.0
    atr_pct = float(last["atr_14"] / (last["close"] + 1e-9))
    med_atr = float((df_ind["atr_14"] / (df_ind["close"] + 1e-9)).tail(80).median())

    if adx < 18.0:
        reasons.append(f"Low-Trend Chop Zone (ADX {adx:.1f} < 18)")
    if bb_bw_pct < 0.8 and float(last["volume_ratio"]) < 0.85:
        reasons.append("Tight Liquidity Compression / Low Volume")
    if atr_pct > med_atr * 1.9:
        reasons.append("Extreme Volatility Spike Dislocation")

    zone_low = round(float(df_ind["low"].tail(12).min()), 6)
    zone_high = round(float(df_ind["high"].tail(12).max()), 6)
    return NoTradingZoneStatus(
        is_active=len(reasons) > 0,
        reasons=reasons,
        zone_low=zone_low if reasons else None,
        zone_high=zone_high if reasons else None,
    )


def compute_trading_sessions(df: pd.DataFrame) -> List[TradingSessionInfo]:
    now_utc = datetime.now(timezone.utc)
    hour = now_utc.hour + now_utc.minute / 60.0
    ts_series = pd.to_datetime(df["timestamp_utc"], utc=True)

    def _range(start_h: int, end_h: int) -> Tuple[float | None, float | None]:
        mask = (ts_series.dt.hour >= start_h) & (ts_series.dt.hour < end_h)
        sub = df[mask].tail(24)
        if sub.empty:
            return None, None
        return round(float(sub["high"].max()), 6), round(float(sub["low"].min()), 6)

    asian_open = 0.0 <= hour < 9.0
    london_open = 7.0 <= hour < 16.0
    us_open = 13.0 <= hour < 22.0

    ah, al = _range(0, 9)
    lh, ll = _range(7, 16)
    uh, ul = _range(13, 22)

    return [
        TradingSessionInfo(
            name="Asian",
            window_utc="00:00 - 09:00 UTC",
            is_open=asian_open,
            overlap_note="Tokyo/London Overlap" if (asian_open and london_open) else None,
            session_high=ah,
            session_low=al,
        ),
        TradingSessionInfo(
            name="London",
            window_utc="07:00 - 16:00 UTC",
            is_open=london_open,
            overlap_note="London/NY Overlap (Peak Liquidity)" if (london_open and us_open) else ("Tokyo/London Overlap" if (asian_open and london_open) else None),
            session_high=lh,
            session_low=ll,
        ),
        TradingSessionInfo(
            name="US (New York)",
            window_utc="13:00 - 22:00 UTC",
            is_open=us_open,
            overlap_note="London/NY Overlap (Peak Liquidity)" if (london_open and us_open) else None,
            session_high=uh,
            session_low=ul,
        ),
    ]
