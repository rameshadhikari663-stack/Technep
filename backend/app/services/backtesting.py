from datetime import datetime, timezone
import numpy as np
import pandas as pd
import xgboost as xgb
from app.schemas.trading import BacktestReport, BacktestRequest
from app.services.features import build_feature_matrix
from app.services.indicators import compute_all_indicators


def run_realistic_backtest(df: pd.DataFrame, req: BacktestRequest) -> BacktestReport:
    """
    Evaluates strategy strictly on the unseen final 30% out-of-sample chronological slice.
    Models spread, commission, slippage, ATR stop-loss, and take-profit intrabar fills.
    """
    df_ind, _ = compute_all_indicators(df)
    features, target = build_feature_matrix(df_ind, horizon_bars=3)

    n = len(df_ind)
    split_idx = int(n * 0.70)
    if n < 120 or split_idx < 60:
        now = datetime.now(timezone.utc)
        return BacktestReport(
            symbol=req.symbol,
            timeframe=req.timeframe,
            test_period_start=now,
            test_period_end=now,
            initial_capital=req.initial_capital,
            final_capital=req.initial_capital,
            total_return_pct=0.0,
            total_trades=0,
            win_rate=0.0,
            profit_factor=0.0,
            max_drawdown_pct=0.0,
            sharpe_ratio=0.0,
            sortino_ratio=0.0,
            expectancy_usd=0.0,
            equity_curve=[],
            out_of_sample_note="Insufficient historical bars to reserve an unseen 30% out-of-sample period.",
        )

    x_train = features.iloc[: split_idx - 3].values
    y_train = target.iloc[: split_idx - 3].values
    if len(np.unique(y_train)) < 2:
        now = datetime.now(timezone.utc)
        return BacktestReport(
            symbol=req.symbol,
            timeframe=req.timeframe,
            test_period_start=now,
            test_period_end=now,
            initial_capital=req.initial_capital,
            final_capital=req.initial_capital,
            total_return_pct=0.0,
            total_trades=0,
            win_rate=0.0,
            profit_factor=0.0,
            max_drawdown_pct=0.0,
            sharpe_ratio=0.0,
            sortino_ratio=0.0,
            expectancy_usd=0.0,
            equity_curve=[],
            out_of_sample_note="Training split contained only a single target class.",
        )

    model = xgb.XGBClassifier(
        n_estimators=70, max_depth=3, learning_rate=0.05, subsample=0.8, eval_metric="logloss", random_state=42
    )
    model.fit(x_train, y_train)

    test_df = df_ind.iloc[split_idx:].reset_index(drop=True)
    test_features = features.iloc[split_idx:].values
    probs = model.predict_proba(test_features)[:, 1]

    cost_rate = (req.spread_bps + req.commission_bps * 2.0 + req.slippage_bps * 2.0) / 10000.0
    capital = req.initial_capital
    peak = capital
    max_dd = 0.0
    trade_pnls: list[float] = []
    equity_curve = []

    i = 0
    while i < len(test_df) - 1:
        row = test_df.iloc[i]
        p = float(probs[i])
        direction = 1 if (p >= 0.58 and row["ema_20"] > row["ema_50"]) else (-1 if (p <= 0.42 and row["ema_20"] < row["ema_50"]) else 0)
        if direction == 0:
            equity_curve.append({"ts": str(row["timestamp_utc"]), "equity": round(capital, 2)})
            i += 1
            continue

        entry = float(test_df.iloc[i + 1]["open"])
        atr = max(float(row["atr_14"]), entry * 0.001)
        stop_dist = atr * req.atr_stop_mult
        risk_usd = capital * (req.risk_per_trade_pct / 100.0)
        units = risk_usd / stop_dist
        sl = entry - stop_dist if direction == 1 else entry + stop_dist
        tp = entry + stop_dist * req.take_profit_rr if direction == 1 else entry - stop_dist * req.take_profit_rr

        exit_price = float(test_df.iloc[min(i + 10, len(test_df) - 1)]["close"])
        exit_idx = min(i + 10, len(test_df) - 1)
        for j in range(i + 1, min(i + 11, len(test_df))):
            bar = test_df.iloc[j]
            if direction == 1:
                if bar["low"] <= sl:
                    exit_price = sl
                    exit_idx = j
                    break
                if bar["high"] >= tp:
                    exit_price = tp
                    exit_idx = j
                    break
            else:
                if bar["high"] >= sl:
                    exit_price = sl
                    exit_idx = j
                    break
                if bar["low"] <= tp:
                    exit_price = tp
                    exit_idx = j
                    break

        gross_pnl = direction * (exit_price - entry) * units
        tx_cost = (entry * units) * cost_rate
        net_pnl = gross_pnl - tx_cost
        capital = max(0.0, capital + net_pnl)
        peak = max(peak, capital)
        dd = ((peak - capital) / (peak + 1e-9)) * 100.0
        max_dd = max(max_dd, dd)
        trade_pnls.append(net_pnl)
        equity_curve.append({"ts": str(test_df.iloc[exit_idx]["timestamp_utc"]), "equity": round(capital, 2)})
        i = exit_idx + 1

    total_trades = len(trade_pnls)
    wins = [x for x in trade_pnls if x > 0]
    losses = [abs(x) for x in trade_pnls if x < 0]
    win_rate = (len(wins) / total_trades) if total_trades > 0 else 0.0
    profit_factor = (sum(wins) / (sum(losses) + 1e-9)) if losses else (float(len(wins)) if wins else 0.0)
    expectancy = float(np.mean(trade_pnls)) if trade_pnls else 0.0

    rets = np.asarray(trade_pnls) / req.initial_capital if trade_pnls else np.array([0.0])
    sharpe = float((np.mean(rets) / (np.std(rets) + 1e-9)) * np.sqrt(max(1, len(rets)))) if len(rets) > 1 else 0.0
    downside = rets[rets < 0]
    sortino = (
        float((np.mean(rets) / (np.std(downside) + 1e-9)) * np.sqrt(max(1, len(rets))))
        if len(downside) > 1
        else sharpe
    )

    return BacktestReport(
        symbol=req.symbol,
        timeframe=req.timeframe,
        test_period_start=pd.to_datetime(test_df["timestamp_utc"].iloc[0], utc=True).to_pydatetime(),
        test_period_end=pd.to_datetime(test_df["timestamp_utc"].iloc[-1], utc=True).to_pydatetime(),
        initial_capital=round(req.initial_capital, 2),
        final_capital=round(capital, 2),
        total_return_pct=round(((capital - req.initial_capital) / req.initial_capital) * 100.0, 2),
        total_trades=total_trades,
        win_rate=round(win_rate, 4),
        profit_factor=round(profit_factor, 2),
        max_drawdown_pct=round(max_dd, 2),
        sharpe_ratio=round(sharpe, 2),
        sortino_ratio=round(sortino, 2),
        expectancy_usd=round(expectancy, 2),
        equity_curve=equity_curve[-80:],
        out_of_sample_note="Evaluated strictly on final 30% unseen historical period after spread, commission, and slippage.",
    )
