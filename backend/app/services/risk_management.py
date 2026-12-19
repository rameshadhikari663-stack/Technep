from typing import List
from app.schemas.trading import RiskCalculationRequest, RiskCalculationResult, SignalAction


def calculate_risk_plan(req: RiskCalculationRequest) -> RiskCalculationResult:
    warnings: List[str] = []
    risk_amount = req.account_balance * (req.risk_per_trade_pct / 100.0)
    stop_distance = req.atr_14 * req.atr_multiplier

    if req.direction == SignalAction.SELL:
        stop_loss = req.entry_price + stop_distance
        take_profit = req.entry_price - (stop_distance * req.reward_to_risk_ratio)
    else:
        stop_loss = max(0.000001, req.entry_price - stop_distance)
        take_profit = req.entry_price + (stop_distance * req.reward_to_risk_ratio)

    actual_stop_dist = max(abs(req.entry_price - stop_loss), 1e-9)
    position_units = risk_amount / actual_stop_dist
    notional_usd = position_units * req.entry_price

    remaining_daily = req.max_daily_risk_pct - req.current_daily_risk_pct
    if remaining_daily < req.risk_per_trade_pct:
        warnings.append(
            f"Daily Risk Limit Warning: Remaining daily risk ({remaining_daily:.2f}%) is below trade risk ({req.risk_per_trade_pct:.2f}%)."
        )

    dd_util = (req.current_drawdown_pct / req.max_drawdown_pct) * 100.0
    if dd_util >= 80.0:
        warnings.append(
            f"Drawdown Guard Alert: Account drawdown is at {dd_util:.1f}% of your configured maximum ({req.max_drawdown_pct:.1f}%)."
        )

    if (req.atr_14 / req.entry_price) > 0.035:
        warnings.append("Elevated Volatility Warning: ATR exceeds 3.5% of price; consider reducing position size.")

    warnings.append("Capital Advisory: Never risk money you cannot afford to lose. Check economic calendar for high-impact news events.")

    return RiskCalculationResult(
        risk_amount_usd=round(risk_amount, 2),
        stop_loss_price=round(stop_loss, 6),
        take_profit_price=round(take_profit, 6),
        stop_distance=round(actual_stop_dist, 6),
        recommended_position_units=round(position_units, 6),
        position_notional_usd=round(notional_usd, 2),
        risk_reward_ratio=round(req.reward_to_risk_ratio, 2),
        remaining_daily_risk_pct=round(remaining_daily, 2),
        drawdown_utilization_pct=round(dd_util, 1),
        warnings=warnings,
    )
