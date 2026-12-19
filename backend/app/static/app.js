const state = {
  assets: [],
  symbol: "BTC-USD",
  timeframe: "1h",
  analysis: null,
  signal: null,
  news: [],
  overlays: {
    ema: true,
    vwap: true,
    ob: true,
    fvg: true,
    ntz: true,
  },
};

function fmtPrice(value, decimals = 2) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return "--";
  return Number(value).toFixed(decimals);
}

function activeDecimals() {
  const asset = state.assets.find((a) => a.symbol === state.symbol);
  return asset ? asset.decimals : 2;
}

function clearNode(node) {
  while (node.firstChild) node.removeChild(node.firstChild);
}

function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined && text !== null) node.textContent = String(text);
  return node;
}

function makeKpi(label, value, colorClass = "") {
  const box = el("div", "kpi");
  box.appendChild(el("div", "kpi-label", label));
  const val = el("div", `kpi-value ${colorClass}`.trim(), value);
  box.appendChild(val);
  return box;
}

function safeHref(url) {
  try {
    const parsed = new URL(url, window.location.origin);
    if (parsed.protocol === "http:" || parsed.protocol === "https:") {
      return parsed.href;
    }
  } catch {
    return null;
  }
  return null;
}

async function apiGet(path) {
  const res = await fetch(path);
  if (!res.ok) {
    const errText = await res.text();
    throw new Error(errText || `HTTP ${res.status}`);
  }
  return res.json();
}

async function apiPost(path, body) {
  const res = await fetch(path, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (!res.ok) {
    const errText = await res.text();
    throw new Error(errText || `HTTP ${res.status}`);
  }
  return res.json();
}

function updateUtcClock() {
  const clock = document.getElementById("utcClock");
  if (!clock) return;
  const now = new Date();
  const hh = String(now.getUTCHours()).padStart(2, "0");
  const mm = String(now.getUTCMinutes()).padStart(2, "0");
  clock.textContent = `${hh}:${mm} UTC`;
}

async function loadAssets() {
  state.assets = await apiGet("/api/v1/assets");
  const select = document.getElementById("assetSelect");
  clearNode(select);
  for (const a of state.assets) {
    const opt = document.createElement("option");
    opt.value = a.symbol;
    opt.textContent = `${a.display_name} (${a.market_type.toUpperCase()})`;
    if (a.symbol === state.symbol) opt.selected = true;
    select.appendChild(opt);
  }
}

async function loadTerminalData() {
  const dec = activeDecimals();
  const chartTitle = document.getElementById("chartTitle");
  const asset = state.assets.find((a) => a.symbol === state.symbol);
  chartTitle.textContent = `${asset ? asset.display_name : state.symbol} (${state.timeframe.toUpperCase()}) • Price & Institutional Overlays`;

  try {
    const [analysis, signal, news] = await Promise.all([
      apiGet(`/api/v1/market/${encodeURIComponent(state.symbol)}/analysis?timeframe=${state.timeframe}`),
      apiGet(`/api/v1/signals/${encodeURIComponent(state.symbol)}?timeframe=${state.timeframe}`),
      apiGet(`/api/v1/news/${encodeURIComponent(state.symbol)}?limit=8`).catch(() => []),
    ]);

    state.analysis = analysis;
    state.signal = signal;
    state.news = news;

    // Pre-fill Risk Calculator with real live price & ATR
    const candles = analysis.candles || [];
    const lastPrice = candles.length ? candles[candles.length - 1].close : 0;
    document.getElementById("rkEntry").value = fmtPrice(lastPrice, dec);
    document.getElementById("rkAtr").value = fmtPrice(analysis.indicators.atr_14, Math.max(dec, 4));
    document.getElementById("rkDir").value = signal.action === "SELL" ? "SELL" : "BUY";

    renderNoTradingBanner(analysis.indicators.no_trading_zone);
    renderSummaryKpis(analysis, signal, dec);
    renderSignalCard(signal, dec);
    renderSmcSummary(analysis.indicators, dec);
    renderSessions(analysis.indicators.sessions || [], dec);
    renderIndicatorsAndMtf(analysis.indicators, signal.multi_timeframe_alignment || {}, dec);
    renderNews(news);
    drawChart();
  } catch (err) {
    document.getElementById("signalRationale").textContent = `Feed error: ${err.message}`;
  }
}

function renderNoTradingBanner(ntz) {
  const banner = document.getElementById("ntzBanner");
  clearNode(banner);
  if (ntz && ntz.is_active) {
    banner.classList.add("active");
    const strong = el("strong", null, "NO-TRADING ZONE ACTIVE — Signal Forced to HOLD: ");
    banner.appendChild(strong);
    banner.appendChild(document.createTextNode((ntz.reasons || []).join(" • ")));
  } else {
    banner.classList.remove("active");
  }
}

function renderSummaryKpis(analysis, signal, dec) {
  const row = document.getElementById("summaryKpis");
  clearNode(row);
  const candles = analysis.candles || [];
  const last = candles.length ? candles[candles.length - 1] : null;
  const dq = analysis.data_quality || {};
  const ind = analysis.indicators || {};

  document.getElementById("feedBadge").textContent = `Feed: ${dq.source_feed || "--"} (${dq.status || "--"})`;

  row.appendChild(makeKpi("Last Price", last ? fmtPrice(last.close, dec) : "--"));
  row.appendChild(makeKpi("Signal", signal.action, signal.action === "BUY" ? "buy" : signal.action === "SELL" ? "sell" : "hold"));
  row.appendChild(makeKpi("Calibrated Conf.", `${(signal.calibrated_confidence * 100).toFixed(1)}%`));
  row.appendChild(makeKpi("Market Regime", (signal.regime || "--").replaceAll("_", " ")));
  row.appendChild(makeKpi("RSI (14) / ADX", `${ind.rsi_14.toFixed(1)} / ${ind.adx_14.toFixed(1)}`));
  row.appendChild(makeKpi("Candle Health", `${dq.total_candles || 0} bars • ${dq.outliers_flagged || 0} outliers`));
}

function renderSignalCard(signal, dec) {
  const badge = document.getElementById("signalBadge");
  badge.textContent = signal.action;
  badge.className = `badge ${signal.action.toLowerCase()}`;

  const levels = document.getElementById("signalLevels");
  clearNode(levels);
  levels.appendChild(makeKpi("Entry Ref", fmtPrice(signal.entry_reference_price, dec)));
  levels.appendChild(makeKpi("Stop-Loss", fmtPrice(signal.stop_loss_reference, dec)));
  levels.appendChild(makeKpi("Take-Profit", fmtPrice(signal.take_profit_reference, dec)));
  levels.appendChild(makeKpi("R:R Ratio", `1:${signal.risk_reward_ratio.toFixed(2)}`));

  document.getElementById("signalRationale").textContent = signal.rationale;

  const gatesBox = document.getElementById("qualityGates");
  clearNode(gatesBox);
  const g = signal.quality_gates || {};
  const gateEntries = [
    ["Independent Indicators Agree", g.indicators_agree],
    ["Higher Timeframe Alignment", g.higher_timeframe_aligned],
    ["Acceptable Volatility", g.volatility_acceptable],
    ["Outside No-Trading Zone", g.outside_no_trading_zone],
    ["Minimum Risk/Reward Met", g.risk_reward_met],
    ["Data Fresh & Healthy", g.data_fresh],
    ["Walk-Forward Validation Passed", g.model_validated],
  ];
  for (const [label, passed] of gateEntries) {
    const item = el("div", "gate-item");
    item.appendChild(el("span", null, label));
    item.appendChild(el("span", `badge ${passed ? "buy" : "sell"}`, passed ? "PASS" : "BLOCKED"));
    gatesBox.appendChild(item);
  }

  const votesBox = document.getElementById("modelVotes");
  clearNode(votesBox);
  for (const v of signal.model_votes || []) {
    const item = el("div", "gate-item");
    item.appendChild(el("span", null, `${v.model_name} (${v.family})`));
    const right = el(
      "span",
      `badge ${v.action.toLowerCase()}`,
      `${v.action} • Cal ${(v.calibrated_probability * 100).toFixed(0)}%`
    );
    item.appendChild(right);
    votesBox.appendChild(item);
  }
}

function renderSmcSummary(ind, dec) {
  const box = document.getElementById("smcSummary");
  clearNode(box);

  const obs = (ind.order_blocks || []).slice(-3).reverse();
  const fvgs = (ind.fair_value_gaps || []).slice(-3).reverse();
  const liqs = (ind.liquidity_zones || []).slice(0, 4);

  const obItem = el("div", "gate-item");
  obItem.appendChild(el("span", null, "Order Blocks (OB)"));
  obItem.appendChild(
    el(
      "span",
      "mono muted",
      obs.length
        ? obs.map((o) => `${o.direction === "BULLISH" ? "Bull" : "Bear"} ${fmtPrice(o.low, dec)}-${fmtPrice(o.high, dec)}`).join(" | ")
        : "None recent"
    )
  );
  box.appendChild(obItem);

  const fvgItem = el("div", "gate-item");
  fvgItem.appendChild(el("span", null, "Fair Value Gaps (FVG)"));
  fvgItem.appendChild(
    el(
      "span",
      "mono muted",
      fvgs.length
        ? fvgs.map((f) => `${f.direction === "BULLISH" ? "Bull" : "Bear"} ${fmtPrice(f.low, dec)}-${fmtPrice(f.high, dec)}${f.filled ? " (Filled)" : ""}`).join(" | ")
        : "None open"
    )
  );
  box.appendChild(fvgItem);

  const liqItem = el("div", "gate-item");
  liqItem.appendChild(el("span", null, "Liquidity Pools (BSL / SSL)"));
  liqItem.appendChild(
    el(
      "span",
      "mono muted",
      liqs.length
        ? liqs.map((l) => `${l.side} ${fmtPrice(l.price, dec)}${l.swept ? " (Swept)" : ""}`).join(" | ")
        : "No major pools"
    )
  );
  box.appendChild(liqItem);
}

function renderSessions(sessions, dec) {
  const grid = document.getElementById("sessionsGrid");
  clearNode(grid);
  for (const s of sessions) {
    const card = el("div", `session-card ${s.is_open ? "open" : ""}`);
    const top = el("div", "card-header");
    top.style.marginBottom = "6px";
    top.appendChild(el("strong", null, s.name));
    top.appendChild(el("span", `badge ${s.is_open ? "buy" : "hold"}`, s.is_open ? "OPEN" : "CLOSED"));
    card.appendChild(top);
    card.appendChild(el("div", "muted mono", s.window_utc));
    const rangeText =
      s.session_high !== null && s.session_low !== null
        ? `H: ${fmtPrice(s.session_high, dec)}  L: ${fmtPrice(s.session_low, dec)}`
        : "H/L: --";
    card.appendChild(el("div", "mono", rangeText));
    if (s.overlap_note) {
      const note = el("div", "badge info", s.overlap_note);
      note.style.marginTop = "6px";
      card.appendChild(note);
    }
    grid.appendChild(card);
  }
}

function renderIndicatorsAndMtf(ind, mtf, dec) {
  const mtfBox = document.getElementById("mtfGrid");
  clearNode(mtfBox);
  for (const [tf, trend] of Object.entries(mtf)) {
    const cls = trend === "BULLISH" ? "buy" : trend === "BEARISH" ? "sell" : "hold";
    mtfBox.appendChild(el("span", `badge ${cls}`, `${tf.toUpperCase()}: ${trend}`));
  }

  const indBox = document.getElementById("indicatorGrid");
  clearNode(indBox);
  indBox.appendChild(makeKpi("EMA 20 / 50 / 200", `${fmtPrice(ind.ema_20, dec)} / ${fmtPrice(ind.ema_50, dec)}`));
  indBox.appendChild(makeKpi("MACD / Signal", `${ind.macd.toFixed(3)} / ${ind.macd_signal.toFixed(3)}`));
  indBox.appendChild(makeKpi("VWAP", fmtPrice(ind.vwap, dec)));
  indBox.appendChild(makeKpi("Stoch RSI K/D", `${ind.stoch_rsi_k.toFixed(1)} / ${ind.stoch_rsi_d.toFixed(1)}`));
  indBox.appendChild(makeKpi("Support / Resistance", `${fmtPrice(ind.support_level, dec)} / ${fmtPrice(ind.resistance_level, dec)}`));
  indBox.appendChild(makeKpi("Candlestick / Break", `${ind.candlestick_pattern} • ${ind.breakout_status}`));
}

function renderNewsList(container, items) {
  clearNode(container);
  if (!items || !items.length) {
    container.appendChild(el("p", "muted", "No live headlines available from feed right now."));
    return;
  }
  for (const n of items) {
    const href = safeHref(n.link);
    const card = document.createElement(href ? "a" : "div");
    card.className = "news-item";
    if (href) {
      card.href = href;
      card.target = "_blank";
      card.rel = "noopener noreferrer";
    }
    const meta = el("div", "chip-bar");
    meta.style.marginBottom = "6px";
    meta.appendChild(el("span", `badge ${n.impact_level === "HIGH" ? "sell" : "info"}`, `${n.impact_level} IMPACT`));
    const sentCls = n.sentiment_hint === "BULLISH" ? "buy" : n.sentiment_hint === "BEARISH" ? "sell" : "hold";
    meta.appendChild(el("span", `badge ${sentCls}`, n.sentiment_hint));
    meta.appendChild(el("span", "muted", `${n.source} • ${n.published || ""}`));
    card.appendChild(meta);
    card.appendChild(el("div", null, n.title));
    container.appendChild(card);
  }
}

function renderNews(items) {
  document.getElementById("newsTickerLabel").textContent = `Ticker: ${state.symbol}`;
  renderNewsList(document.getElementById("newsFeedDashboard"), items.slice(0, 5));
  renderNewsList(document.getElementById("newsFeedFull"), items);
}

function drawChart() {
  const canvas = document.getElementById("priceChart");
  if (!canvas || !state.analysis) return;
  const candles = (state.analysis.candles || []).slice(-90);
  if (!candles.length) return;

  const rect = canvas.parentElement.getBoundingClientRect();
  const dpr = window.devicePixelRatio || 1;
  canvas.width = Math.max(300, Math.floor(rect.width * dpr));
  canvas.height = Math.max(260, Math.floor(rect.height * dpr));
  const ctx = canvas.getContext("2d");
  ctx.scale(dpr, dpr);

  const W = rect.width;
  const H = rect.height;
  const padL = 12;
  const padR = 68;
  const padT = 18;
  const padB = 26;
  const chartW = W - padL - padR;
  const chartH = H - padT - padB;

  ctx.fillStyle = "#080d16";
  ctx.fillRect(0, 0, W, H);

  let minP = Math.min(...candles.map((c) => c.low));
  let maxP = Math.max(...candles.map((c) => c.high));
  const ind = state.analysis.indicators || {};
  if (state.overlays.vwap && ind.bb_lower && ind.bb_upper) {
    minP = Math.min(minP, ind.bb_lower);
    maxP = Math.max(maxP, ind.bb_upper);
  }
  const pad = Math.max((maxP - minP) * 0.08, 1e-6);
  minP -= pad;
  maxP += pad;

  const yOf = (price) => padT + ((maxP - price) / (maxP - minP)) * chartH;
  const stepX = chartW / candles.length;
  const dec = activeDecimals();

  // Grid lines & price labels
  ctx.strokeStyle = "rgba(139, 155, 181, 0.12)";
  ctx.fillStyle = "#8b9bb5";
  ctx.font = "11px monospace";
  for (let i = 0; i <= 4; i++) {
    const p = minP + ((maxP - minP) * i) / 4;
    const y = yOf(p);
    ctx.beginPath();
    ctx.moveTo(padL, y);
    ctx.lineTo(W - padR, y);
    ctx.stroke();
    ctx.fillText(fmtPrice(p, dec), W - padR + 6, y + 4);
  }

  // No-Trading Zone shaded band
  const ntz = ind.no_trading_zone;
  if (state.overlays.ntz && ntz && ntz.is_active && ntz.zone_low !== null && ntz.zone_high !== null) {
    const yTop = yOf(ntz.zone_high);
    const yBot = yOf(ntz.zone_low);
    ctx.fillStyle = "rgba(255, 84, 112, 0.14)";
    ctx.fillRect(padL, yTop, chartW, Math.max(4, yBot - yTop));
    ctx.fillStyle = "#ff5470";
    ctx.fillText("NO-TRADING ZONE", padL + 8, yTop + 13);
  }

  // Order Blocks
  if (state.overlays.ob) {
    for (const ob of ind.order_blocks || []) {
      const yTop = yOf(ob.high);
      const yBot = yOf(ob.low);
      ctx.fillStyle = ob.direction === "BULLISH" ? "rgba(0, 208, 156, 0.15)" : "rgba(255, 84, 112, 0.15)";
      ctx.strokeStyle = ob.direction === "BULLISH" ? "rgba(0, 208, 156, 0.6)" : "rgba(255, 84, 112, 0.6)";
      ctx.fillRect(padL + chartW * 0.25, yTop, chartW * 0.75, Math.max(3, yBot - yTop));
      ctx.strokeRect(padL + chartW * 0.25, yTop, chartW * 0.75, Math.max(3, yBot - yTop));
    }
  }

  // Fair Value Gaps & Liquidity
  if (state.overlays.fvg) {
    for (const fvg of ind.fair_value_gaps || []) {
      if (fvg.filled) continue;
      const yTop = yOf(fvg.high);
      const yBot = yOf(fvg.low);
      ctx.fillStyle = fvg.direction === "BULLISH" ? "rgba(76, 141, 255, 0.18)" : "rgba(167, 139, 250, 0.18)";
      ctx.fillRect(padL + chartW * 0.45, yTop, chartW * 0.55, Math.max(3, yBot - yTop));
    }
    ctx.setLineDash([5, 4]);
    for (const liq of ind.liquidity_zones || []) {
      const y = yOf(liq.price);
      ctx.strokeStyle = liq.side === "BSL" ? "#ffb020" : "#38bdf8";
      ctx.beginPath();
      ctx.moveTo(padL, y);
      ctx.lineTo(W - padR, y);
      ctx.stroke();
      ctx.fillStyle = ctx.strokeStyle;
      ctx.fillText(`${liq.side}${liq.swept ? " SWEPT" : ""}`, padL + 6, y - 3);
    }
    ctx.setLineDash([]);
  }

  // VWAP & Bollinger Band reference levels
  if (state.overlays.vwap && ind.vwap) {
    ctx.setLineDash([3, 3]);
    ctx.strokeStyle = "#a78bfa";
    const yv = yOf(ind.vwap);
    ctx.beginPath();
    ctx.moveTo(padL, yv);
    ctx.lineTo(W - padR, yv);
    ctx.stroke();
    ctx.fillStyle = "#a78bfa";
    ctx.fillText("VWAP", padL + 6, yv - 4);
    ctx.setLineDash([]);
  }

  // Candles
  const bodyW = Math.max(2, stepX * 0.62);
  candles.forEach((c, idx) => {
    const cx = padL + idx * stepX + stepX / 2;
    const isBull = c.close >= c.open;
    const color = isBull ? "#00d09c" : "#ff5470";
    ctx.strokeStyle = color;
    ctx.fillStyle = color;

    ctx.beginPath();
    ctx.moveTo(cx, yOf(c.high));
    ctx.lineTo(cx, yOf(c.low));
    ctx.stroke();

    const yO = yOf(c.open);
    const yC = yOf(c.close);
    const top = Math.min(yO, yC);
    const h = Math.max(1.5, Math.abs(yC - yO));
    ctx.fillRect(cx - bodyW / 2, top, bodyW, h);
  });

  // EMA 20 / 50 simple overlay computed directly on displayed bars
  if (state.overlays.ema) {
    const drawEma = (period, color) => {
      const k = 2 / (period + 1);
      let ema = candles[0].close;
      ctx.strokeStyle = color;
      ctx.lineWidth = 1.4;
      ctx.beginPath();
      candles.forEach((c, idx) => {
        ema = idx === 0 ? c.close : c.close * k + ema * (1 - k);
        const cx = padL + idx * stepX + stepX / 2;
        const cy = yOf(ema);
        if (idx === 0) ctx.moveTo(cx, cy);
        else ctx.lineTo(cx, cy);
      });
      ctx.stroke();
      ctx.lineWidth = 1;
    };
    drawEma(20, "#4c8dff");
    drawEma(50, "#ffb020");
  }
}

async function runScanner() {
  const tbody = document.getElementById("scannerBody");
  clearNode(tbody);
  const loadingRow = document.createElement("tr");
  const td = el("td", "muted", "Scanning multi-market feeds...");
  td.colSpan = 8;
  loadingRow.appendChild(td);
  tbody.appendChild(loadingRow);

  const items = await apiGet(`/api/v1/scanner?timeframe=${state.timeframe}`);
  clearNode(tbody);
  for (const s of items) {
    const tr = document.createElement("tr");
    tr.appendChild(el("td", null, `${s.asset_name} (${s.symbol})`));
    tr.appendChild(el("td", "muted", s.market_type.toUpperCase()));
    const actCell = document.createElement("td");
    actCell.appendChild(el("span", `badge ${s.action.toLowerCase()}`, s.action));
    tr.appendChild(actCell);
    tr.appendChild(el("td", "mono", fmtPrice(s.entry_reference_price, 4)));
    tr.appendChild(el("td", "mono", fmtPrice(s.stop_loss_reference, 4)));
    tr.appendChild(el("td", "mono", fmtPrice(s.take_profit_reference, 4)));
    tr.appendChild(el("td", "mono", `${(s.calibrated_confidence * 100).toFixed(1)}%`));
    const ntzNote = s.no_trading_zone && s.no_trading_zone.is_active ? " • NO-TRADE ZONE" : "";
    tr.appendChild(el("td", "muted", `${s.regime}${ntzNote}`));
    tbody.appendChild(tr);
  }
}

async function runModelPerformance() {
  const perf = await apiGet(`/api/v1/model/performance/${encodeURIComponent(state.symbol)}?timeframe=${state.timeframe}`);
  const kpis = document.getElementById("perfKpis");
  clearNode(kpis);
  kpis.appendChild(makeKpi("Validation", perf.model_passed_validation ? "PASSED" : "FAILED"));
  kpis.appendChild(makeKpi("OOS Accuracy", `${(perf.out_of_sample_accuracy * 100).toFixed(1)}%`));
  kpis.appendChild(makeKpi("Brier Score", perf.brier_score.toFixed(4)));
  kpis.appendChild(makeKpi("Log Loss", perf.log_loss.toFixed(4)));
  kpis.appendChild(makeKpi("PSI Drift", `${perf.drift_psi.toFixed(3)} ${perf.is_drift_detected ? "(DRIFT)" : "(OK)"}`));
  kpis.appendChild(makeKpi("Regime", perf.regime));

  const feat = document.getElementById("featureImportance");
  clearNode(feat);
  for (const [k, v] of Object.entries(perf.feature_importance || {}).slice(0, 8)) {
    const item = el("div", "gate-item");
    item.appendChild(el("span", null, k));
    item.appendChild(el("span", "mono", `${(Number(v) * 100).toFixed(1)}%`));
    feat.appendChild(item);
  }

  const cal = document.getElementById("calibrationBins");
  clearNode(cal);
  for (const b of perf.calibration_curve || []) {
    const item = el("div", "gate-item");
    item.appendChild(el("span", "mono", `Bin ${(b.bin_midpoint * 100).toFixed(0)}% (n=${b.count})`));
    item.appendChild(el("span", "mono", `Pred ${(b.predicted_mean * 100).toFixed(1)}% vs Obs ${(b.observed_freq * 100).toFixed(1)}%`));
    cal.appendChild(item);
  }
}

async function runBacktest() {
  const req = {
    symbol: state.symbol,
    timeframe: state.timeframe,
    initial_capital: Number(document.getElementById("btCapital").value),
    risk_per_trade_pct: Number(document.getElementById("btRisk").value),
    spread_bps: Number(document.getElementById("btSpread").value),
    commission_bps: Number(document.getElementById("btComm").value),
    slippage_bps: Number(document.getElementById("btSlip").value),
    take_profit_rr: Number(document.getElementById("btRr").value),
  };
  const bt = await apiPost("/api/v1/backtest", req);
  const box = document.getElementById("btKpis");
  clearNode(box);
  box.appendChild(makeKpi("Final Capital", `$${bt.final_capital.toFixed(2)}`));
  box.appendChild(makeKpi("Return", `${bt.total_return_pct.toFixed(2)}%`));
  box.appendChild(makeKpi("Trades / Win Rate", `${bt.total_trades} / ${(bt.win_rate * 100).toFixed(1)}%`));
  box.appendChild(makeKpi("Profit Factor", bt.profit_factor.toFixed(2)));
  box.appendChild(makeKpi("Max Drawdown", `${bt.max_drawdown_pct.toFixed(2)}%`));
  box.appendChild(makeKpi("Sharpe / Sortino", `${bt.sharpe_ratio.toFixed(2)} / ${bt.sortino_ratio.toFixed(2)}`));
  document.getElementById("btNote").textContent = bt.out_of_sample_note;
}

async function calculateRisk() {
  const req = {
    account_balance: Number(document.getElementById("rkBalance").value),
    risk_per_trade_pct: Number(document.getElementById("rkPct").value),
    max_daily_risk_pct: Number(document.getElementById("rkMaxDaily").value),
    max_drawdown_pct: Number(document.getElementById("rkMaxDd").value),
    entry_price: Number(document.getElementById("rkEntry").value),
    atr_14: Number(document.getElementById("rkAtr").value),
    reward_to_risk_ratio: Number(document.getElementById("rkRr").value),
    direction: document.getElementById("rkDir").value,
  };
  const res = await apiPost("/api/v1/risk/calculate", req);
  const kpis = document.getElementById("rkKpis");
  clearNode(kpis);
  kpis.appendChild(makeKpi("Risk Amount", `$${res.risk_amount_usd.toFixed(2)}`));
  kpis.appendChild(makeKpi("Stop-Loss", fmtPrice(res.stop_loss_price, 4)));
  kpis.appendChild(makeKpi("Take-Profit", fmtPrice(res.take_profit_price, 4)));
  kpis.appendChild(makeKpi("Position Units", res.recommended_position_units.toFixed(4)));
  kpis.appendChild(makeKpi("Notional ($)", `$${res.position_notional_usd.toFixed(2)}`));
  kpis.appendChild(makeKpi("Remaining Daily Risk", `${res.remaining_daily_risk_pct.toFixed(2)}%`));

  const warnBox = document.getElementById("rkWarnings");
  clearNode(warnBox);
  for (const w of res.warnings || []) {
    warnBox.appendChild(el("div", "gate-item", w));
  }
}

async function loadHistory() {
  const list = await apiGet("/api/v1/signals/history/recent?limit=25");
  const box = document.getElementById("historyList");
  clearNode(box);
  if (!list.length) {
    box.appendChild(el("p", "muted", "No signals recorded in this session yet."));
    return;
  }
  for (const s of list) {
    const item = el("div", "gate-item");
    item.appendChild(el("span", null, `${s.asset_name} (${s.trading_timeframe}) • ${new Date(s.signal_timestamp).toUTCString()}`));
    item.appendChild(el("span", `badge ${s.action.toLowerCase()}`, `${s.action} @ ${fmtPrice(s.entry_reference_price, 4)}`));
    box.appendChild(item);
  }
}

function connectWebSocket() {
  const wsBadge = document.getElementById("wsStatus");
  const proto = window.location.protocol === "https:" ? "wss:" : "ws:";
  try {
    const ws = new WebSocket(`${proto}//${window.location.host}/api/v1/ws/signals`);
    ws.onopen = () => {
      wsBadge.textContent = "WS: Live";
      wsBadge.className = "pill live";
    };
    ws.onclose = () => {
      wsBadge.textContent = "WS: Reconnecting";
      wsBadge.className = "pill";
      setTimeout(connectWebSocket, 5000);
    };
    ws.onmessage = () => {
      loadHistory().catch(() => {});
    };
  } catch {
    wsBadge.textContent = "WS: Unavailable";
  }
}

function setupUiListeners() {
  document.querySelectorAll(".nav-tab").forEach((btn) => {
    btn.addEventListener("click", () => {
      document.querySelectorAll(".nav-tab").forEach((b) => b.classList.remove("active"));
      document.querySelectorAll(".tab-panel").forEach((p) => p.classList.remove("active"));
      btn.classList.add("active");
      const panel = document.getElementById(`tab-${btn.dataset.tab}`);
      if (panel) panel.classList.add("active");
      if (btn.dataset.tab === "terminal") drawChart();
      if (btn.dataset.tab === "history") loadHistory().catch(() => {});
    });
  });

  document.querySelectorAll("#overlayChips .chip").forEach((chip) => {
    chip.addEventListener("click", () => {
      const key = chip.dataset.overlay;
      state.overlays[key] = !state.overlays[key];
      chip.classList.toggle("on", state.overlays[key]);
      drawChart();
    });
  });

  document.getElementById("assetSelect").addEventListener("change", (e) => {
    state.symbol = e.target.value;
    loadTerminalData();
  });

  document.getElementById("tfSelect").addEventListener("change", (e) => {
    state.timeframe = e.target.value;
    loadTerminalData();
  });

  document.getElementById("refreshBtn").addEventListener("click", loadTerminalData);
  document.getElementById("runScannerBtn").addEventListener("click", runScanner);
  document.getElementById("runPerfBtn").addEventListener("click", runModelPerformance);
  document.getElementById("runBacktestBtn").addEventListener("click", runBacktest);
  document.getElementById("calcRiskBtn").addEventListener("click", calculateRisk);
  document.getElementById("refreshHistoryBtn").addEventListener("click", loadHistory);
  window.addEventListener("resize", drawChart);
}

(async function init() {
  setupUiListeners();
  updateUtcClock();
  setInterval(updateUtcClock, 15000);
  await loadAssets();
  await loadTerminalData();
  await calculateRisk().catch(() => {});
  connectWebSocket();
})();
