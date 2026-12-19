from typing import Any, Dict, List
from fastapi import APIRouter, HTTPException, Query, WebSocket, WebSocketDisconnect
from app.schemas.trading import (
    AssetSpec,
    BacktestReport,
    BacktestRequest,
    NewsItem,
    RiskCalculationRequest,
    RiskCalculationResult,
    TradingSignal,
)
from app.services.backtesting import run_realistic_backtest
from app.services.indicators import compute_all_indicators
from app.services.market_data import ASSET_UNIVERSE, dataframe_to_candles, get_market_candles
from app.services.news import fetch_market_news
from app.services.notifications import broadcaster
from app.services.risk_management import calculate_risk_plan
from app.services.signal_engine import generate_trading_signal
from app.services.training import evaluate_walk_forward

router = APIRouter(prefix="/api/v1")

# In-memory recent audit ring buffer (persisted to PostgreSQL in production deployments)
_SIGNAL_HISTORY: List[TradingSignal] = []


@router.get("/health")
async def health_check() -> Dict[str, Any]:
    return {
        "status": "ok",
        "mode": "SIGNAL_GENERATION_ONLY",
        "auto_execution": False,
        "tracked_assets": len(ASSET_UNIVERSE),
    }


@router.get("/assets", response_model=List[AssetSpec])
async def list_assets() -> List[AssetSpec]:
    return list(ASSET_UNIVERSE.values())


@router.get("/market/{symbol}/analysis")
async def get_market_analysis(
    symbol: str,
    timeframe: str = Query("1h", pattern="^(1m|5m|15m|30m|1h|4h|1d|1w)$"),
) -> Dict[str, Any]:
    if symbol not in ASSET_UNIVERSE:
        raise HTTPException(status_code=404, detail=f"Asset {symbol} not supported")
    df, quality = await get_market_candles(symbol, timeframe)
    if df.empty:
        raise HTTPException(status_code=503, detail=f"Market data unavailable for {symbol}")
    df_ind, snapshot = compute_all_indicators(df)
    candles = dataframe_to_candles(df_ind.tail(150))
    return {
        "asset": ASSET_UNIVERSE[symbol].model_dump(),
        "timeframe": timeframe,
        "data_quality": quality.model_dump(),
        "indicators": snapshot.model_dump(),
        "candles": [c.model_dump() for c in candles],
    }


@router.get("/signals/{symbol}", response_model=TradingSignal)
async def get_signal(
    symbol: str,
    timeframe: str = Query("1h", pattern="^(1m|5m|15m|30m|1h|4h|1d|1w)$"),
    min_rr: float = Query(1.5, ge=1.0, le=10.0),
    atr_mult: float = Query(1.5, ge=0.5, le=5.0),
) -> TradingSignal:
    if symbol not in ASSET_UNIVERSE:
        raise HTTPException(status_code=404, detail=f"Asset {symbol} not supported")
    signal = await generate_trading_signal(symbol, timeframe, min_rr_ratio=min_rr, atr_multiplier=atr_mult)
    _SIGNAL_HISTORY.insert(0, signal)
    del _SIGNAL_HISTORY[200:]
    await broadcaster.broadcast_json({"event": "signal", "data": signal.model_dump(mode="json")})
    return signal


@router.get("/signals/history/recent", response_model=List[TradingSignal])
async def get_signal_history(limit: int = Query(50, ge=1, le=200)) -> List[TradingSignal]:
    return _SIGNAL_HISTORY[:limit]


@router.get("/scanner", response_model=List[TradingSignal])
async def scan_markets(timeframe: str = Query("1h")) -> List[TradingSignal]:
    results: List[TradingSignal] = []
    for sym in ASSET_UNIVERSE:
        sig = await generate_trading_signal(sym, timeframe)
        results.append(sig)
    results.sort(key=lambda s: (s.action.value != "HOLD", s.calibrated_confidence), reverse=True)
    return results


@router.get("/model/performance/{symbol}")
async def get_model_performance(symbol: str, timeframe: str = Query("1h")) -> Dict[str, Any]:
    if symbol not in ASSET_UNIVERSE:
        raise HTTPException(status_code=404, detail=f"Asset {symbol} not supported")
    df, quality = await get_market_candles(symbol, timeframe)
    if df.empty:
        raise HTTPException(status_code=503, detail="Market data unavailable for validation")
    df_ind, _ = compute_all_indicators(df)
    metrics = evaluate_walk_forward(df_ind, symbol, timeframe)
    metrics["data_quality"] = quality.model_dump()
    return metrics


@router.post("/backtest", response_model=BacktestReport)
async def run_backtest(req: BacktestRequest) -> BacktestReport:
    if req.symbol not in ASSET_UNIVERSE:
        raise HTTPException(status_code=404, detail=f"Asset {req.symbol} not supported")
    df, _ = await get_market_candles(req.symbol, req.timeframe)
    if df.empty:
        raise HTTPException(status_code=503, detail="Market data unavailable for backtesting")
    return run_realistic_backtest(df, req)


@router.post("/risk/calculate", response_model=RiskCalculationResult)
async def compute_risk(req: RiskCalculationRequest) -> RiskCalculationResult:
    return calculate_risk_plan(req)


@router.get("/news/{symbol}", response_model=List[NewsItem])
async def get_symbol_news(symbol: str, limit: int = Query(12, ge=1, le=30)) -> List[NewsItem]:
    ticker = ASSET_UNIVERSE[symbol].yahoo_ticker if symbol in ASSET_UNIVERSE else symbol
    return await fetch_market_news(ticker, limit=limit)


@router.websocket("/ws/signals")
async def signal_websocket(websocket: WebSocket) -> None:
    await broadcaster.connect(websocket)
    try:
        while True:
            _ = await websocket.receive_text()
    except WebSocketDisconnect:
        broadcaster.disconnect(websocket)
