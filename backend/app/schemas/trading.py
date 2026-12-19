from datetime import datetime
from enum import Enum
from typing import Any, Dict, List, Optional
from pydantic import BaseModel, Field


class MarketType(str, Enum):
    FOREX = "FOREX"
    CRYPTO = "CRYPTO"
    STOCKS = "STOCKS"
    METALS = "METALS"
    INDICES = "INDICES"


class SignalAction(str, Enum):
    BUY = "BUY"
    SELL = "SELL"
    HOLD = "HOLD"


class Timeframe(str, Enum):
    M1 = "1m"
    M5 = "5m"
    M15 = "15m"
    M30 = "30m"
    H1 = "1h"
    H4 = "4h"
    D1 = "1d"
    W1 = "1w"


class AssetSpec(BaseModel):
    symbol: str
    display_name: str
    market_type: MarketType
    exchange_source: str
    trading_session: str
    quote_currency: str = "USD"
    yahoo_ticker: str
    binance_symbol: Optional[str] = None


class Candle(BaseModel):
    timestamp_utc: datetime
    open: float
    high: float
    low: float
    close: float
    volume: float
    is_outlier: bool = False


class DataQualityReport(BaseModel):
    symbol: str
    timeframe: str
    source_feed: str
    total_candles: int
    missing_candles: int
    duplicates_removed: int
    outliers_flagged: int
    staleness_seconds: float
    is_fresh: bool
    session_open: bool
    status: str  # HEALTHY | DEGRADED | STALE | OFFLINE
    warnings: List[str] = Field(default_factory=list)


class OrderBlockZone(BaseModel):
    direction: str  # BULLISH | BEARISH
    low: float
    high: float
    mitigated: bool
    timestamp_utc: datetime


class FairValueGapZone(BaseModel):
    direction: str  # BULLISH | BEARISH
    low: float
    high: float
    filled: bool
    timestamp_utc: datetime


class LiquidityZone(BaseModel):
    side: str  # BSL | SSL
    price: float
    swept: bool
    touches: int


class NoTradingZoneStatus(BaseModel):
    is_active: bool
    reasons: List[str] = Field(default_factory=list)
    zone_low: Optional[float] = None
    zone_high: Optional[float] = None


class TradingSessionInfo(BaseModel):
    name: str  # Asian | London | US
    window_utc: str
    is_open: bool
    overlap_note: Optional[str] = None
    session_high: Optional[float] = None
    session_low: Optional[float] = None


class NewsItem(BaseModel):
    title: str
    link: str
    published: str
    source: str
    impact_level: str  # HIGH | MEDIUM | NORMAL
    sentiment_hint: str  # BULLISH | BEARISH | NEUTRAL


class IndicatorSnapshot(BaseModel):
    rsi_14: float
    macd: float
    macd_signal: float
    macd_hist: float
    ema_9: float
    ema_20: float
    ema_50: float
    ema_100: float
    ema_200: float
    bb_upper: float
    bb_middle: float
    bb_lower: float
    atr_14: float
    adx_14: float
    stoch_rsi_k: float
    stoch_rsi_d: float
    vwap: float
    fib_levels: Dict[str, float]
    support_levels: List[float]
    resistance_levels: List[float]
    candlestick_patterns: List[str]
    breakout_status: str
    volume_ratio: float
    order_blocks: List[OrderBlockZone] = Field(default_factory=list)
    fair_value_gaps: List[FairValueGapZone] = Field(default_factory=list)
    liquidity_zones: List[LiquidityZone] = Field(default_factory=list)
    no_trading_zone: NoTradingZoneStatus = Field(default_factory=lambda: NoTradingZoneStatus(is_active=False))
    sessions: List[TradingSessionInfo] = Field(default_factory=list)


class ModelVote(BaseModel):
    model_name: str
    category: str  # ML | DL
    raw_score: float
    calibrated_probability: float
    direction: SignalAction


class QualityGates(BaseModel):
    indicators_agree: bool
    higher_timeframe_aligned: bool
    volatility_acceptable: bool
    outside_no_trading_zone: bool = True
    risk_reward_met: bool
    data_fresh: bool
    model_validated: bool


class TradingSignal(BaseModel):
    signal_id: str
    asset_name: str
    symbol: str
    market_type: MarketType
    action: SignalAction
    entry_reference_price: float
    stop_loss_reference: float
    take_profit_reference: float
    risk_reward_ratio: float
    signal_timestamp: datetime
    trading_timeframe: str
    trend_direction: str
    supporting_indicators: List[str]
    calibrated_confidence: float
    raw_ensemble_score: float
    signal_expiration_time: datetime
    multi_timeframe_alignment: Dict[str, str]
    model_votes: List[ModelVote]
    quality_gates: QualityGates
    regime: str
    rationale: str
    data_quality: DataQualityReport
    order_blocks: List[OrderBlockZone] = Field(default_factory=list)
    fair_value_gaps: List[FairValueGapZone] = Field(default_factory=list)
    liquidity_zones: List[LiquidityZone] = Field(default_factory=list)
    no_trading_zone: NoTradingZoneStatus = Field(default_factory=lambda: NoTradingZoneStatus(is_active=False))
    sessions: List[TradingSessionInfo] = Field(default_factory=list)
    disclaimer: str = "SIGNAL GENERATION ONLY. Never executes real trades. Calibrated scores are statistical estimates, not guarantees."


class RiskCalculationRequest(BaseModel):
    account_balance: float = Field(..., gt=0)
    risk_per_trade_pct: float = Field(..., gt=0, le=5.0)
    max_daily_risk_pct: float = Field(..., gt=0, le=15.0)
    current_daily_risk_pct: float = Field(0.0, ge=0)
    current_drawdown_pct: float = Field(0.0, ge=0)
    max_drawdown_pct: float = Field(10.0, gt=0)
    entry_price: float = Field(..., gt=0)
    atr_14: float = Field(..., gt=0)
    atr_multiplier: float = Field(1.5, gt=0.5, le=5.0)
    reward_to_risk_ratio: float = Field(2.0, ge=1.0, le=10.0)
    direction: SignalAction = SignalAction.BUY


class RiskCalculationResult(BaseModel):
    risk_amount_usd: float
    stop_loss_price: float
    take_profit_price: float
    stop_distance: float
    recommended_position_units: float
    position_notional_usd: float
    risk_reward_ratio: float
    remaining_daily_risk_pct: float
    drawdown_utilization_pct: float
    warnings: List[str]


class BacktestRequest(BaseModel):
    symbol: str = "BTC-USD"
    timeframe: str = "1h"
    initial_capital: float = 10000.0
    risk_per_trade_pct: float = 1.0
    spread_bps: float = 2.0
    commission_bps: float = 4.0
    slippage_bps: float = 1.5
    atr_stop_mult: float = 1.5
    take_profit_rr: float = 2.0


class BacktestReport(BaseModel):
    symbol: str
    timeframe: str
    test_period_start: datetime
    test_period_end: datetime
    initial_capital: float
    final_capital: float
    total_return_pct: float
    total_trades: int
    win_rate: float
    profit_factor: float
    max_drawdown_pct: float
    sharpe_ratio: float
    sortino_ratio: float
    expectancy_usd: float
    equity_curve: List[Dict[str, Any]]
    out_of_sample_note: str
