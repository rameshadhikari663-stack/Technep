# QuantPulse — Quantitative AI Trading & Signal Backend

> **SIGNAL GENERATION ONLY.** QuantPulse never executes real trades, guarantees profits, or fabricates market prices.

## Architecture Overview

```
backend/
├── Dockerfile
├── docker-compose.yml
├── requirements.txt
├── .env.example
├── db/schema.sql                 # PostgreSQL schema (assets, ohlcv_candles, signals, model_metrics, backtest_runs)
├── app/
│   ├── main.py                   # FastAPI application + CORS + Redis lifespan
│   ├── core/                     # Config, async SQLAlchemy PostgreSQL, Redis cache
│   ├── schemas/trading.py        # Pydantic v2 models
│   ├── api/routes.py             # REST + WebSocket endpoints (/api/v1/*)
│   └── services/
│       ├── market_data.py        # Binance + Yahoo Finance ingestion, UTC normalization, outlier/missing/stale checks
│       ├── indicators.py         # RSI 14, MACD, EMA 9/20/50/100/200, BB, ATR, ADX, Stoch RSI, VWAP, Fib, S/R, Candlesticks
│       ├── features.py           # Strictly causal feature engineering + regime detection
│       ├── models.py             # XGBoost, LightGBM, RandomForest, LogisticRegression + PyTorch LSTM/GRU/Transformer + Platt calibration
│       ├── training.py           # Walk-forward purged TimeSeriesSplit CV, Brier/LogLoss, feature importance, PSI drift
│       ├── signal_engine.py      # Multi-timeframe (1m..1w) confirmation + 6-gate Signal Quality Filter -> BUY/SELL/HOLD
│       ├── risk_management.py    # ATR stop-loss, R:R, position sizing, daily risk & drawdown alerts
│       ├── backtesting.py        # Unseen out-of-sample simulation with spread, commission, slippage, Sharpe/Sortino
│       └── notifications.py      # WebSocket live signal broadcast
└── tests/test_pipeline.py        # Pytest verification suite
```

## Quick Start (Local or Docker)

```bash
cd backend
cp .env.example .env
docker compose up --build
```

Or run locally without Docker:

```bash
cd backend
python -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

## Web Terminal & API Documentation

Once the backend is running, open the **QuantPulse Web Terminal** at `http://localhost:8000` (and interactive OpenAPI docs at `http://localhost:8000/docs`).

| Method | Endpoint | Description |
|--------|----------|-------------|
| `GET` | `/` | QuantPulse dark trading website (Charts, SMC/OB/FVG/NTZ, 3 Sessions, Signals, News, Scanner, Risk, Backtester) |
| `GET` | `/api/v1/health` | Service health & signal-only mode verification |
| `GET` | `/api/v1/assets` | Multi-market asset universe (Forex, Crypto, Stocks, Metals, Indices) |
| `GET` | `/api/v1/market/{symbol}/analysis?timeframe=1h` | Cleaned OHLCV candles, data health report, SMC zones, 3 sessions, and all technical indicators |
| `GET` | `/api/v1/signals/{symbol}?timeframe=1h` | Full multi-timeframe calibrated AI signal with 7 quality gates (including No-Trading Zone) |
| `GET` | `/api/v1/news/{symbol}` | Live trading-related Yahoo Finance RSS headlines with impact & sentiment hints |
| `GET` | `/api/v1/signals/history/recent` | Recent generated signal audit log |
| `GET` | `/api/v1/scanner?timeframe=1h` | Multi-market scanner ranked by quality gates & calibrated confidence |
| `GET` | `/api/v1/model/performance/{symbol}` | Walk-forward out-of-sample accuracy, Brier score, calibration curve, PSI drift |
| `POST` | `/api/v1/backtest` | Realistic unseen-period backtest with spread, commission, and slippage |
| `POST` | `/api/v1/risk/calculate` | ATR-based stop-loss, take-profit, and position size calculator |
| `WS` | `/api/v1/ws/signals` | Real-time signal alert stream |

## Running Tests

```bash
# Backend unit & pipeline tests
cd backend && pytest -v

# Android Robolectric & unit tests
./gradlew :app:testDebugUnitTest

# Build Android APK
./gradlew :app:assembleDebug
```
