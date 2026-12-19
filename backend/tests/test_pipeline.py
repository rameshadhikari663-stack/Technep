from datetime import datetime, timedelta, timezone
import numpy as np
import pandas as pd
from app.schemas.trading import BacktestRequest, MarketType, RiskCalculationRequest, SignalAction
from app.services.backtesting import run_realistic_backtest
from app.services.features import build_feature_matrix
from app.services.indicators import compute_all_indicators
from app.services.market_data import normalize_and_clean_candles
from app.services.risk_management import calculate_risk_plan
from app.services.training import evaluate_walk_forward


def _make_sample_ohlcv(rows: int = 240) -> pd.DataFrame:
    rng = np.random.default_rng(7)
    now = datetime.now(timezone.utc)
    timestamps = [now - timedelta(hours=rows - i) for i in range(rows)]
    close = 100.0 + np.cumsum(rng.normal(0.05, 0.8, size=rows))
    close = np.maximum(close, 10.0)
    open_p = np.roll(close, 1)
    open_p[0] = close[0]
    high = np.maximum(open_p, close) + rng.uniform(0.1, 0.9, size=rows)
    low = np.minimum(open_p, close) - rng.uniform(0.1, 0.9, size=rows)
    vol = rng.uniform(500.0, 3000.0, size=rows)
    return pd.DataFrame(
        {
            "timestamp_utc": timestamps,
            "open": open_p,
            "high": high,
            "low": low,
            "close": close,
            "volume": vol,
        }
    )


def test_data_quality_deduplication_and_freshness():
    df = _make_sample_ohlcv(80)
    # Inject duplicate row
    df_dup = pd.concat([df, df.iloc[-3:]], ignore_index=True)
    cleaned, report = normalize_and_clean_candles(df_dup, "BTC-USD", "1h", "TestFeed", MarketType.CRYPTO)
    assert report.duplicates_removed == 3
    assert len(cleaned) == 80
    assert report.is_fresh is True


def test_indicators_and_no_future_leakage():
    df = _make_sample_ohlcv(160)
    df_ind, snap = compute_all_indicators(df)
    assert 0.0 <= snap.rsi_14 <= 100.0
    assert snap.atr_14 > 0.0
    assert snap.bb_upper >= snap.bb_middle >= snap.bb_lower

    features_full, _ = build_feature_matrix(df_ind)
    # Verify modifying future bar does not change past causal feature row
    df_mod = df.copy()
    df_mod.loc[len(df_mod) - 1, "close"] *= 1.25
    df_ind_mod, _ = compute_all_indicators(df_mod)
    features_mod, _ = build_feature_matrix(df_ind_mod)
    assert np.allclose(features_full.iloc[100].values, features_mod.iloc[100].values)


def test_walk_forward_and_backtest_pipeline():
    df = _make_sample_ohlcv(260)
    df_ind, _ = compute_all_indicators(df)
    wf = evaluate_walk_forward(df_ind, "BTC-USD", "1h")
    assert "brier_score" in wf
    assert "drift_psi" in wf

    bt = run_realistic_backtest(df, BacktestRequest(symbol="BTC-USD", timeframe="1h"))
    assert bt.initial_capital == 10000.0
    assert bt.max_drawdown_pct >= 0.0


def test_risk_calculator():
    res = calculate_risk_plan(
        RiskCalculationRequest(
            account_balance=10000.0,
            risk_per_trade_pct=1.0,
            max_daily_risk_pct=3.0,
            entry_price=50000.0,
            atr_14=500.0,
            atr_multiplier=1.5,
            reward_to_risk_ratio=2.0,
            direction=SignalAction.BUY,
        )
    )
    assert res.risk_amount_usd == 100.0
    assert res.stop_loss_price == 49250.0
    assert res.take_profit_price == 51500.0
    assert res.risk_reward_ratio == 2.0


def test_smc_no_trading_zone_and_sessions():
    df = _make_sample_ohlcv(120)
    _, snap = compute_all_indicators(df)
    assert len(snap.sessions) == 3
    session_names = {s.name for s in snap.sessions}
    assert session_names == {"Asian", "London", "US (New York)"}
    assert isinstance(snap.no_trading_zone.is_active, bool)
    assert isinstance(snap.order_blocks, list)
    assert isinstance(snap.fair_value_gaps, list)
    assert isinstance(snap.liquidity_zones, list)

