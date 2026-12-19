from datetime import datetime, timezone
from typing import Dict, List, Tuple
import httpx
import numpy as np
import pandas as pd
from app.core.config import settings
from app.core.redis_client import redis_cache
from app.schemas.trading import AssetSpec, Candle, DataQualityReport, MarketType

ASSET_UNIVERSE: Dict[str, AssetSpec] = {
    "EURUSD=X": AssetSpec(
        symbol="EURUSD=X",
        display_name="EUR/USD",
        market_type=MarketType.FOREX,
        exchange_source="FX Interbank",
        trading_session="24/5 Sun 22:00 - Fri 22:00 UTC",
        quote_currency="USD",
        yahoo_ticker="EURUSD=X",
    ),
    "GBPUSD=X": AssetSpec(
        symbol="GBPUSD=X",
        display_name="GBP/USD",
        market_type=MarketType.FOREX,
        exchange_source="FX Interbank",
        trading_session="24/5 Sun 22:00 - Fri 22:00 UTC",
        quote_currency="USD",
        yahoo_ticker="GBPUSD=X",
    ),
    "USDJPY=X": AssetSpec(
        symbol="USDJPY=X",
        display_name="USD/JPY",
        market_type=MarketType.FOREX,
        exchange_source="FX Interbank",
        trading_session="24/5 Sun 22:00 - Fri 22:00 UTC",
        quote_currency="JPY",
        yahoo_ticker="USDJPY=X",
    ),
    "BTC-USD": AssetSpec(
        symbol="BTC-USD",
        display_name="BTC/USDT",
        market_type=MarketType.CRYPTO,
        exchange_source="Binance Spot",
        trading_session="24/7 Continuous UTC",
        quote_currency="USDT",
        yahoo_ticker="BTC-USD",
        binance_symbol="BTCUSDT",
    ),
    "ETH-USD": AssetSpec(
        symbol="ETH-USD",
        display_name="ETH/USDT",
        market_type=MarketType.CRYPTO,
        exchange_source="Binance Spot",
        trading_session="24/7 Continuous UTC",
        quote_currency="USDT",
        yahoo_ticker="ETH-USD",
        binance_symbol="ETHUSDT",
    ),
    "SOL-USD": AssetSpec(
        symbol="SOL-USD",
        display_name="SOL/USDT",
        market_type=MarketType.CRYPTO,
        exchange_source="Binance Spot",
        trading_session="24/7 Continuous UTC",
        quote_currency="USDT",
        yahoo_ticker="SOL-USD",
        binance_symbol="SOLUSDT",
    ),
    "AAPL": AssetSpec(
        symbol="AAPL",
        display_name="Apple Inc.",
        market_type=MarketType.STOCKS,
        exchange_source="NASDAQ",
        trading_session="US Equities 13:30 - 20:00 UTC",
        quote_currency="USD",
        yahoo_ticker="AAPL",
    ),
    "NVDA": AssetSpec(
        symbol="NVDA",
        display_name="NVIDIA Corp.",
        market_type=MarketType.STOCKS,
        exchange_source="NASDAQ",
        trading_session="US Equities 13:30 - 20:00 UTC",
        quote_currency="USD",
        yahoo_ticker="NVDA",
    ),
    "MSFT": AssetSpec(
        symbol="MSFT",
        display_name="Microsoft Corp.",
        market_type=MarketType.STOCKS,
        exchange_source="NASDAQ",
        trading_session="US Equities 13:30 - 20:00 UTC",
        quote_currency="USD",
        yahoo_ticker="MSFT",
    ),
    "GC=F": AssetSpec(
        symbol="GC=F",
        display_name="Gold (XAU/USD)",
        market_type=MarketType.METALS,
        exchange_source="COMEX / Spot",
        trading_session="23/5 Sun 23:00 - Fri 22:00 UTC",
        quote_currency="USD",
        yahoo_ticker="GC=F",
    ),
    "SI=F": AssetSpec(
        symbol="SI=F",
        display_name="Silver (XAG/USD)",
        market_type=MarketType.METALS,
        exchange_source="COMEX / Spot",
        trading_session="23/5 Sun 23:00 - Fri 22:00 UTC",
        quote_currency="USD",
        yahoo_ticker="SI=F",
    ),
    "^GSPC": AssetSpec(
        symbol="^GSPC",
        display_name="S&P 500",
        market_type=MarketType.INDICES,
        exchange_source="NYSE / CME",
        trading_session="US Index 13:30 - 20:00 UTC",
        quote_currency="USD",
        yahoo_ticker="^GSPC",
    ),
    "^NDX": AssetSpec(
        symbol="^NDX",
        display_name="NASDAQ 100",
        market_type=MarketType.INDICES,
        exchange_source="NASDAQ",
        trading_session="US Index 13:30 - 20:00 UTC",
        quote_currency="USD",
        yahoo_ticker="^NDX",
    ),
}

TIMEFRAME_SECONDS = {
    "1m": 60,
    "5m": 300,
    "15m": 900,
    "30m": 1800,
    "1h": 3600,
    "4h": 14400,
    "1d": 86400,
    "1w": 604800,
}

YAHOO_RANGE_BY_TF = {
    "1m": ("1m", "5d"),
    "5m": ("5m", "1mo"),
    "15m": ("15m", "1mo"),
    "30m": ("30m", "1mo"),
    "1h": ("60m", "3mo"),
    "4h": ("60m", "6mo"),
    "1d": ("1d", "2y"),
    "1w": ("1wk", "5y"),
}


def is_session_open(market_type: MarketType, now_utc: datetime) -> bool:
    if market_type == MarketType.CRYPTO:
        return True
    wd = now_utc.weekday()  # 0=Mon..6=Sun
    hour = now_utc.hour + now_utc.minute / 60.0
    if market_type in (MarketType.FOREX, MarketType.METALS):
        if wd == 5:
            return False
        if wd == 6 and hour < 22.0:
            return False
        if wd == 4 and hour >= 22.0:
            return False
        return True
    # Equities / Indices (US regular session UTC)
    if wd >= 5:
        return False
    return 13.5 <= hour <= 20.0


def normalize_and_clean_candles(
    df: pd.DataFrame, symbol: str, timeframe: str, source_feed: str, market_type: MarketType
) -> Tuple[pd.DataFrame, DataQualityReport]:
    warnings: List[str] = []
    now_utc = datetime.now(timezone.utc)
    session_open = is_session_open(market_type, now_utc)

    if df.empty:
        return df, DataQualityReport(
            symbol=symbol,
            timeframe=timeframe,
            source_feed=source_feed,
            total_candles=0,
            missing_candles=0,
            duplicates_removed=0,
            outliers_flagged=0,
            staleness_seconds=float("inf"),
            is_fresh=False,
            session_open=session_open,
            status="OFFLINE",
            warnings=["No market candles received from upstream provider."],
        )

    df = df.copy()
    df["timestamp_utc"] = pd.to_datetime(df["timestamp_utc"], utc=True)
    raw_len = len(df)
    df = df.drop_duplicates(subset=["timestamp_utc"]).sort_values("timestamp_utc").reset_index(drop=True)
    duplicates_removed = raw_len - len(df)

    # Drop invalid OHLC rows
    valid_mask = (
        (df["high"] >= df["low"])
        & (df["open"] > 0)
        & (df["close"] > 0)
        & df[["open", "high", "low", "close"]].notna().all(axis=1)
    )
    df = df[valid_mask].reset_index(drop=True)

    # Resample 4h cleanly from 1h if source was Yahoo 60m
    if timeframe == "4h" and source_feed == "YahooFinance":
        df = (
            df.set_index("timestamp_utc")
            .resample("4h")
            .agg({"open": "first", "high": "max", "low": "min", "close": "last", "volume": "sum"})
            .dropna()
            .reset_index()
        )

    # Detect missing candle gaps
    tf_sec = TIMEFRAME_SECONDS.get(timeframe, 3600)
    missing_candles = 0
    if len(df) > 2:
        diffs = df["timestamp_utc"].diff().dt.total_seconds().dropna()
        if market_type == MarketType.CRYPTO:
            expected_gaps = (diffs / tf_sec).round() - 1
            missing_candles = int(expected_gaps[expected_gaps > 0].sum())

    # Robust MAD outlier detection on log returns
    df["is_outlier"] = False
    outliers_flagged = 0
    if len(df) > 20:
        log_ret = np.log(df["close"] / df["close"].shift(1)).fillna(0.0)
        med = float(np.median(log_ret))
        mad = float(np.median(np.abs(log_ret - med))) + 1e-9
        robust_z = 0.6745 * np.abs(log_ret - med) / mad
        outlier_mask = robust_z > 8.5
        df.loc[outlier_mask, "is_outlier"] = True
        outliers_flagged = int(outlier_mask.sum())
        if outliers_flagged > 0:
            warnings.append(f"Flagged {outliers_flagged} statistical return outliers (>8.5 MAD).")

    last_ts = df["timestamp_utc"].iloc[-1].to_pydatetime()
    staleness_seconds = max(0.0, (now_utc - last_ts).total_seconds())
    max_allowed_age = max(settings.max_candle_age_seconds, tf_sec * 2)
    is_fresh = staleness_seconds <= max_allowed_age if session_open else staleness_seconds <= max(tf_sec * 6, 259200)

    if not is_fresh:
        warnings.append(f"Market feed is stale ({int(staleness_seconds)}s since last bar).")
    if not session_open:
        warnings.append("Exchange session currently closed; latest close is from prior session.")
    if missing_candles > 5:
        warnings.append(f"Detected {missing_candles} missing bar intervals.")

    status = "HEALTHY"
    if not is_fresh:
        status = "STALE"
    elif outliers_flagged > 2 or missing_candles > 5:
        status = "DEGRADED"

    report = DataQualityReport(
        symbol=symbol,
        timeframe=timeframe,
        source_feed=source_feed,
        total_candles=len(df),
        missing_candles=missing_candles,
        duplicates_removed=duplicates_removed,
        outliers_flagged=outliers_flagged,
        staleness_seconds=round(staleness_seconds, 1),
        is_fresh=is_fresh,
        session_open=session_open,
        status=status,
        warnings=warnings,
    )
    return df, report


async def fetch_binance_klines(binance_symbol: str, timeframe: str, limit: int = 350) -> pd.DataFrame:
    interval_map = {"1m": "1m", "5m": "5m", "15m": "15m", "30m": "30m", "1h": "1h", "4h": "4h", "1d": "1d", "1w": "1w"}
    interval = interval_map.get(timeframe, "1h")
    url = "https://api.binance.com/api/v3/klines"
    async with httpx.AsyncClient(timeout=12.0) as client:
        resp = await client.get(url, params={"symbol": binance_symbol, "interval": interval, "limit": limit})
        resp.raise_for_status()
        rows = resp.json()
    records = [
        {
            "timestamp_utc": datetime.fromtimestamp(r[0] / 1000.0, tz=timezone.utc),
            "open": float(r[1]),
            "high": float(r[2]),
            "low": float(r[3]),
            "close": float(r[4]),
            "volume": float(r[5]),
        }
        for r in rows
    ]
    return pd.DataFrame(records)


async def fetch_yahoo_chart(yahoo_ticker: str, timeframe: str) -> pd.DataFrame:
    interval, range_str = YAHOO_RANGE_BY_TF.get(timeframe, ("60m", "3mo"))
    url = f"https://query1.finance.yahoo.com/v8/finance/chart/{yahoo_ticker}"
    headers = {"User-Agent": "QuantPulse/1.0"}
    async with httpx.AsyncClient(timeout=12.0, headers=headers) as client:
        resp = await client.get(url, params={"interval": interval, "range": range_str})
        resp.raise_for_status()
        payload = resp.json()
    result = payload["chart"]["result"][0]
    timestamps = result.get("timestamp", [])
    quote = result["indicators"]["quote"][0]
    opens = quote.get("open", [])
    highs = quote.get("high", [])
    lows = quote.get("low", [])
    closes = quote.get("close", [])
    volumes = quote.get("volume", [])
    records = []
    for i, ts in enumerate(timestamps):
        o, h, l, c = opens[i], highs[i], lows[i], closes[i]
        v = volumes[i] if i < len(volumes) and volumes[i] is not None else 0.0
        if None in (o, h, l, c):
            continue
        records.append(
            {
                "timestamp_utc": datetime.fromtimestamp(ts, tz=timezone.utc),
                "open": float(o),
                "high": float(h),
                "low": float(l),
                "close": float(c),
                "volume": float(v),
            }
        )
    return pd.DataFrame(records)


async def get_market_candles(symbol: str, timeframe: str = "1h") -> Tuple[pd.DataFrame, DataQualityReport]:
    spec = ASSET_UNIVERSE.get(symbol)
    if spec is None:
        raise ValueError(f"Unsupported symbol: {symbol}")

    cache_key = f"candles:{symbol}:{timeframe}"
    cached = await redis_cache.get_json(cache_key)
    if cached:
        df_cached = pd.DataFrame(cached["candles"])
        report = DataQualityReport(**cached["report"])
        return df_cached, report

    df = pd.DataFrame()
    source_feed = "Unavailable"
    try:
        if spec.binance_symbol:
            df = await fetch_binance_klines(spec.binance_symbol, timeframe)
            source_feed = "Binance"
        else:
            df = await fetch_yahoo_chart(spec.yahoo_ticker, timeframe)
            source_feed = "YahooFinance"
    except Exception:
        if spec.binance_symbol:
            try:
                df = await fetch_yahoo_chart(spec.yahoo_ticker, timeframe)
                source_feed = "YahooFinance"
            except Exception:
                df = pd.DataFrame()

    cleaned_df, report = normalize_and_clean_candles(df, symbol, timeframe, source_feed, spec.market_type)
    if not cleaned_df.empty:
        serializable = cleaned_df.copy()
        serializable["timestamp_utc"] = serializable["timestamp_utc"].astype(str)
        await redis_cache.set_json(
            cache_key,
            {"candles": serializable.tail(350).to_dict(orient="records"), "report": report.model_dump()},
            ttl_seconds=30 if timeframe in ("1m", "5m") else 60,
        )
    return cleaned_df, report


def dataframe_to_candles(df: pd.DataFrame) -> List[Candle]:
    return [
        Candle(
            timestamp_utc=pd.to_datetime(row["timestamp_utc"], utc=True).to_pydatetime(),
            open=float(row["open"]),
            high=float(row["high"]),
            low=float(row["low"]),
            close=float(row["close"]),
            volume=float(row["volume"]),
            is_outlier=bool(row.get("is_outlier", False)),
        )
        for _, row in df.iterrows()
    ]
