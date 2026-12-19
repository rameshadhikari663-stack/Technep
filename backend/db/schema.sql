-- QuantPulse PostgreSQL Schema
-- Stores tracked assets, normalized UTC OHLCV candles, generated signals,
-- model validation metrics, backtest runs, data health logs, and risk settings.

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

CREATE TABLE IF NOT EXISTS assets (
    symbol VARCHAR(32) PRIMARY KEY,
    display_name VARCHAR(64) NOT NULL,
    market_type VARCHAR(24) NOT NULL CHECK (market_type IN ('FOREX', 'CRYPTO', 'STOCKS', 'METALS', 'INDICES')),
    exchange_source VARCHAR(32) NOT NULL,
    trading_session VARCHAR(32) NOT NULL,
    quote_currency VARCHAR(12) NOT NULL DEFAULT 'USD',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS ohlcv_candles (
    id BIGSERIAL PRIMARY KEY,
    symbol VARCHAR(32) NOT NULL REFERENCES assets(symbol) ON DELETE CASCADE,
    timeframe VARCHAR(8) NOT NULL,
    timestamp_utc TIMESTAMPTZ NOT NULL,
    open_price DOUBLE PRECISION NOT NULL,
    high_price DOUBLE PRECISION NOT NULL,
    low_price DOUBLE PRECISION NOT NULL,
    close_price DOUBLE PRECISION NOT NULL,
    volume DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    is_outlier_flagged BOOLEAN NOT NULL DEFAULT FALSE,
    source_feed VARCHAR(32) NOT NULL,
    UNIQUE (symbol, timeframe, timestamp_utc)
);

CREATE INDEX IF NOT EXISTS idx_candles_lookup
    ON ohlcv_candles(symbol, timeframe, timestamp_utc DESC);

CREATE TABLE IF NOT EXISTS signals (
    signal_id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    symbol VARCHAR(32) NOT NULL REFERENCES assets(symbol) ON DELETE CASCADE,
    market_type VARCHAR(24) NOT NULL,
    action VARCHAR(8) NOT NULL CHECK (action IN ('BUY', 'SELL', 'HOLD')),
    timeframe VARCHAR(8) NOT NULL,
    entry_price DOUBLE PRECISION NOT NULL,
    stop_loss DOUBLE PRECISION NOT NULL,
    take_profit DOUBLE PRECISION NOT NULL,
    risk_reward_ratio DOUBLE PRECISION NOT NULL,
    trend_direction VARCHAR(16) NOT NULL,
    calibrated_confidence DOUBLE PRECISION NOT NULL CHECK (calibrated_confidence >= 0.0 AND calibrated_confidence <= 1.0),
    raw_ensemble_score DOUBLE PRECISION NOT NULL,
    supporting_indicators JSONB NOT NULL DEFAULT '[]'::jsonb,
    quality_gates JSONB NOT NULL DEFAULT '{}'::jsonb,
    rationale TEXT NOT NULL,
    regime VARCHAR(32) NOT NULL,
    is_data_fresh BOOLEAN NOT NULL DEFAULT TRUE,
    generated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL,
    evaluated_outcome VARCHAR(24) DEFAULT 'PENDING'
);

CREATE INDEX IF NOT EXISTS idx_signals_generated
    ON signals(symbol, generated_at DESC);

CREATE TABLE IF NOT EXISTS model_metrics (
    id BIGSERIAL PRIMARY KEY,
    model_name VARCHAR(64) NOT NULL,
    symbol VARCHAR(32) NOT NULL,
    timeframe VARCHAR(8) NOT NULL,
    validation_method VARCHAR(64) NOT NULL,
    out_of_sample_accuracy DOUBLE PRECISION NOT NULL,
    brier_score DOUBLE PRECISION NOT NULL,
    log_loss DOUBLE PRECISION NOT NULL,
    precision_buy DOUBLE PRECISION NOT NULL,
    precision_sell DOUBLE PRECISION NOT NULL,
    drift_psi DOUBLE PRECISION NOT NULL,
    is_drift_detected BOOLEAN NOT NULL DEFAULT FALSE,
    feature_importance JSONB NOT NULL DEFAULT '{}'::jsonb,
    calibration_curve JSONB NOT NULL DEFAULT '[]'::jsonb,
    evaluated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS backtest_runs (
    run_id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    symbol VARCHAR(32) NOT NULL,
    timeframe VARCHAR(8) NOT NULL,
    test_start TIMESTAMPTZ NOT NULL,
    test_end TIMESTAMPTZ NOT NULL,
    initial_capital DOUBLE PRECISION NOT NULL,
    final_capital DOUBLE PRECISION NOT NULL,
    spread_bps DOUBLE PRECISION NOT NULL,
    commission_bps DOUBLE PRECISION NOT NULL,
    slippage_bps DOUBLE PRECISION NOT NULL,
    total_trades INTEGER NOT NULL,
    win_rate DOUBLE PRECISION NOT NULL,
    profit_factor DOUBLE PRECISION NOT NULL,
    max_drawdown_pct DOUBLE PRECISION NOT NULL,
    sharpe_ratio DOUBLE PRECISION NOT NULL,
    sortino_ratio DOUBLE PRECISION NOT NULL,
    expectancy DOUBLE PRECISION NOT NULL,
    equity_curve JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS data_health_logs (
    id BIGSERIAL PRIMARY KEY,
    symbol VARCHAR(32) NOT NULL,
    timeframe VARCHAR(8) NOT NULL,
    source_feed VARCHAR(32) NOT NULL,
    missing_candles INTEGER NOT NULL DEFAULT 0,
    duplicates_removed INTEGER NOT NULL DEFAULT 0,
    outliers_flagged INTEGER NOT NULL DEFAULT 0,
    staleness_seconds DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    status VARCHAR(24) NOT NULL,
    checked_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS risk_settings (
    id INTEGER PRIMARY KEY DEFAULT 1,
    account_balance DOUBLE PRECISION NOT NULL DEFAULT 10000.0,
    risk_per_trade_pct DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    max_daily_risk_pct DOUBLE PRECISION NOT NULL DEFAULT 3.0,
    max_drawdown_pct DOUBLE PRECISION NOT NULL DEFAULT 10.0,
    min_risk_reward_ratio DOUBLE PRECISION NOT NULL DEFAULT 1.5,
    require_mtf_confirmation BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
