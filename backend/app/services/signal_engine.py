from datetime import datetime, timedelta, timezone
import uuid
from typing import Dict, List
from app.core.config import settings
from app.schemas.trading import (
    IndicatorSnapshot,
    QualityGates,
    SignalAction,
    TradingSignal,
)
from app.services.features import build_feature_matrix, detect_market_regime
from app.services.indicators import compute_all_indicators
from app.services.market_data import ASSET_UNIVERSE, TIMEFRAME_SECONDS, get_market_candles
from app.services.models import HybridQuantEnsemble
from app.services.training import evaluate_walk_forward


def _score_technical_direction(snap: IndicatorSnapshot, last_close: float) -> tuple[SignalAction, List[str], List[str]]:
    bullish_reasons: List[str] = []
    bearish_reasons: List[str] = []

    if snap.ema_9 > snap.ema_20 > snap.ema_50:
        bullish_reasons.append("EMA 9 > 20 > 50 Bullish Alignment")
    elif snap.ema_9 < snap.ema_20 < snap.ema_50:
        bearish_reasons.append("EMA 9 < 20 < 50 Bearish Alignment")

    if 42.0 <= snap.rsi_14 <= 68.0 and snap.rsi_14 > 52.0:
        bullish_reasons.append(f"RSI(14) Bullish Momentum ({snap.rsi_14})")
    elif 32.0 <= snap.rsi_14 <= 58.0 and snap.rsi_14 < 48.0:
        bearish_reasons.append(f"RSI(14) Bearish Momentum ({snap.rsi_14})")
    elif snap.rsi_14 < 30.0:
        bullish_reasons.append(f"RSI(14) Oversold Reversal ({snap.rsi_14})")
    elif snap.rsi_14 > 70.0:
        bearish_reasons.append(f"RSI(14) Overbought Exhaustion ({snap.rsi_14})")

    if snap.macd_hist > 0 and snap.macd > snap.macd_signal:
        bullish_reasons.append("MACD Histogram Positive Crossover")
    elif snap.macd_hist < 0 and snap.macd < snap.macd_signal:
        bearish_reasons.append("MACD Histogram Negative Crossover")

    if last_close > snap.vwap:
        bullish_reasons.append("Price Above Session VWAP")
    elif last_close < snap.vwap:
        bearish_reasons.append("Price Below Session VWAP")

    if snap.adx_14 >= 20.0:
        if last_close > snap.ema_200:
            bullish_reasons.append(f"ADX({snap.adx_14}) Trend Above EMA200")
        elif last_close < snap.ema_200:
            bearish_reasons.append(f"ADX({snap.adx_14}) Trend Below EMA200")

    if snap.breakout_status == "BULLISH_BREAKOUT":
        bullish_reasons.append("Volume-Confirmed Upside Breakout")
    elif snap.breakout_status == "BEARISH_BREAKDOWN":
        bearish_reasons.append("Volume-Confirmed Downside Breakdown")

    if len(bullish_reasons) >= settings.min_indicator_agreement and len(bullish_reasons) > len(bearish_reasons):
        return SignalAction.BUY, bullish_reasons, bearish_reasons
    if len(bearish_reasons) >= settings.min_indicator_agreement and len(bearish_reasons) > len(bullish_reasons):
        return SignalAction.SELL, bearish_reasons, bullish_reasons
    return SignalAction.HOLD, bullish_reasons, bearish_reasons


async def generate_trading_signal(
    symbol: str,
    timeframe: str = "1h",
    min_rr_ratio: float = settings.min_risk_reward_ratio,
    atr_multiplier: float = 1.5,
) -> TradingSignal:
    spec = ASSET_UNIVERSE[symbol]
    df, quality_report = await get_market_candles(symbol, timeframe)
    now_utc = datetime.now(timezone.utc)
    tf_seconds = TIMEFRAME_SECONDS.get(timeframe, 3600)
    expires_at = now_utc + timedelta(seconds=tf_seconds * 4)

    if df.empty or len(df) < 60:
        return TradingSignal(
            signal_id=str(uuid.uuid4()),
            asset_name=spec.display_name,
            symbol=symbol,
            market_type=spec.market_type,
            action=SignalAction.HOLD,
            entry_reference_price=0.0,
            stop_loss_reference=0.0,
            take_profit_reference=0.0,
            risk_reward_ratio=0.0,
            signal_timestamp=now_utc,
            trading_timeframe=timeframe,
            trend_direction="UNKNOWN",
            supporting_indicators=[],
            calibrated_confidence=0.5,
            raw_ensemble_score=0.5,
            signal_expiration_time=expires_at,
            multi_timeframe_alignment={},
            model_votes=[],
            quality_gates=QualityGates(
                indicators_agree=False,
                higher_timeframe_aligned=False,
                volatility_acceptable=False,
                risk_reward_met=False,
                data_fresh=False,
                model_validated=False,
            ),
            regime="UNKNOWN",
            rationale="HOLD: Insufficient or unavailable historical candles. Quality filter prevented signal issuance.",
            data_quality=quality_report,
        )

    df_ind, snap = compute_all_indicators(df)
    last_close = float(df_ind["close"].iloc[-1])
    regime = detect_market_regime(df_ind)

    # Multi-timeframe alignment (current + higher timeframe confirmation)
    mtf_frames = ["15m", "1h", "4h", "1d"] if timeframe in ("1m", "5m", "15m", "30m", "1h") else ["1h", "4h", "1d", "1w"]
    mtf_alignment: Dict[str, str] = {}
    for tf in mtf_frames:
        if tf == timeframe:
            mtf_alignment[tf] = "BULLISH" if snap.ema_20 > snap.ema_50 else "BEARISH"
        else:
            try:
                tf_df, _ = await get_market_candles(symbol, tf)
                if len(tf_df) >= 50:
                    _, tf_snap = compute_all_indicators(tf_df)
                    mtf_alignment[tf] = "BULLISH" if tf_snap.ema_20 > tf_snap.ema_50 else "BEARISH"
                else:
                    mtf_alignment[tf] = "NEUTRAL"
            except Exception:
                mtf_alignment[tf] = "NEUTRAL"

    higher_tf = mtf_frames[-1]
    dominant_trend = mtf_alignment.get(higher_tf, "NEUTRAL")

    # Hybrid ML + DL Ensemble
    features, target = build_feature_matrix(df_ind, horizon_bars=3)
    usable = max(0, len(features) - 3)
    split_train = int(usable * 0.72)
    split_cal = usable
    ensemble = HybridQuantEnsemble(seq_len=16)
    votes, cal_prob, raw_score, _ = ensemble.fit_and_predict_latest(
        features.iloc[:split_train].values,
        target.iloc[:split_train].values,
        features.iloc[split_train:split_cal].values,
        target.iloc[split_train:split_cal].values,
        features.iloc[-1:].values,
    )

    walk_forward = evaluate_walk_forward(df_ind, symbol, timeframe)
    tech_dir, bull_reasons, bear_reasons = _score_technical_direction(snap, last_close)

    # Determine proposed direction
    if tech_dir == SignalAction.BUY and cal_prob >= settings.min_calibrated_confidence:
        proposed = SignalAction.BUY
        supporting = bull_reasons
        calibrated_conf = cal_prob
    elif tech_dir == SignalAction.SELL and (1.0 - cal_prob) >= settings.min_calibrated_confidence:
        proposed = SignalAction.SELL
        supporting = bear_reasons
        calibrated_conf = round(1.0 - cal_prob, 4)
    else:
        proposed = SignalAction.HOLD
        supporting = bull_reasons if len(bull_reasons) >= len(bear_reasons) else bear_reasons
        calibrated_conf = round(max(cal_prob, 1.0 - cal_prob), 4)

    # Stop-loss and Take-profit via ATR
    stop_dist = max(snap.atr_14 * atr_multiplier, last_close * 0.001)
    if proposed == SignalAction.SELL:
        sl_price = round(last_close + stop_dist, 6)
        tp_price = round(last_close - stop_dist * min_rr_ratio, 6)
    else:
        sl_price = round(last_close - stop_dist, 6)
        tp_price = round(last_close + stop_dist * min_rr_ratio, 6)
    rr_ratio = round(abs(tp_price - last_close) / (abs(last_close - sl_price) + 1e-9), 2)

    # Signal Quality Filter (Section 6 + No-Trading Zone Gate)
    indicators_agree = proposed != SignalAction.HOLD and len(supporting) >= settings.min_indicator_agreement
    higher_tf_aligned = (
        (proposed == SignalAction.BUY and dominant_trend == "BULLISH")
        or (proposed == SignalAction.SELL and dominant_trend == "BEARISH")
    )
    volatility_acceptable = regime != "HIGH_VOLATILITY"
    outside_ntz = not snap.no_trading_zone.is_active
    risk_reward_met = rr_ratio >= min_rr_ratio
    data_fresh = quality_report.is_fresh and quality_report.status != "OFFLINE"
    model_validated = bool(walk_forward.get("model_passed_validation", False))

    gates = QualityGates(
        indicators_agree=indicators_agree,
        higher_timeframe_aligned=higher_tf_aligned,
        volatility_acceptable=volatility_acceptable,
        outside_no_trading_zone=outside_ntz,
        risk_reward_met=risk_reward_met,
        data_fresh=data_fresh,
        model_validated=model_validated,
    )

    all_passed = (
        indicators_agree
        and higher_tf_aligned
        and volatility_acceptable
        and outside_ntz
        and risk_reward_met
        and data_fresh
        and model_validated
    )

    final_action = proposed if all_passed else SignalAction.HOLD
    failed_gates = []
    if not indicators_agree:
        failed_gates.append("insufficient multi-indicator/model consensus")
    if not higher_tf_aligned:
        failed_gates.append(f"higher timeframe ({higher_tf}) is {dominant_trend}")
    if not volatility_acceptable:
        failed_gates.append("abnormal volatility spike detected")
    if not outside_ntz:
        failed_gates.append("inside No-Trading Zone (" + ", ".join(snap.no_trading_zone.reasons) + ")")
    if not risk_reward_met:
        failed_gates.append("risk/reward below minimum threshold")
    if not data_fresh:
        failed_gates.append("market data is stale or degraded")
    if not model_validated:
        failed_gates.append("walk-forward validation/drift check did not pass")

    if final_action == SignalAction.HOLD:
        rationale = (
            "HOLD returned by Signal Quality Filter: "
            + (", ".join(failed_gates) if failed_gates else "neutral directional probability.")
        )
    else:
        rationale = (
            f"{final_action.value} signal generated on {spec.display_name} ({timeframe}). "
            f"Higher timeframe ({higher_tf}) confirms {dominant_trend} trend. "
            f"Supporting evidence: {', '.join(supporting[:4])}. "
            f"Calibrated ensemble confidence: {round(calibrated_conf * 100, 1)}%."
        )

    return TradingSignal(
        signal_id=str(uuid.uuid4()),
        asset_name=spec.display_name,
        symbol=symbol,
        market_type=spec.market_type,
        action=final_action,
        entry_reference_price=round(last_close, 6),
        stop_loss_reference=sl_price,
        take_profit_reference=tp_price,
        risk_reward_ratio=rr_ratio,
        signal_timestamp=now_utc,
        trading_timeframe=timeframe,
        trend_direction=dominant_trend,
        supporting_indicators=supporting,
        calibrated_confidence=calibrated_conf,
        raw_ensemble_score=raw_score,
        signal_expiration_time=expires_at,
        multi_timeframe_alignment=mtf_alignment,
        model_votes=votes,
        quality_gates=gates,
        regime=regime,
        rationale=rationale,
        data_quality=quality_report,
        order_blocks=snap.order_blocks,
        fair_value_gaps=snap.fair_value_gaps,
        liquidity_zones=snap.liquidity_zones,
        no_trading_zone=snap.no_trading_zone,
        sessions=snap.sessions,
    )
