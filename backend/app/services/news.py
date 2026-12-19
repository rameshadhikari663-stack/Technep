from typing import List
import xml.etree.ElementTree as ET
import httpx
from app.schemas.trading import NewsItem

HIGH_IMPACT_KEYWORDS = (
    "fomc", "fed", "interest rate", "cpi", "inflation", "nfp", "payroll",
    "ecb", "boe", "boj", "gdp", "earnings", "sec", "etf", "tariff", "treasury",
)
BULLISH_KEYWORDS = ("rally", "surge", "jump", "gain", "breakout", "inflow", "beat", "bull")
BEARISH_KEYWORDS = ("drop", "fall", "plunge", "selloff", "crash", "outflow", "miss", "bear", "slump")


async def fetch_market_news(symbol: str = "^GSPC", limit: int = 12) -> List[NewsItem]:
    url = f"https://feeds.finance.yahoo.com/rss/2.0/headline?s={symbol}&region=US&lang=en-US"
    items: List[NewsItem] = []
    try:
        async with httpx.AsyncClient(timeout=10.0, headers={"User-Agent": "QuantPulse/1.0"}) as client:
            resp = await client.get(url)
            resp.raise_for_status()
            root = ET.fromstring(resp.text)
        for el in root.findall(".//item")[:limit]:
            title = (el.findtext("title") or "").strip()
            link = (el.findtext("link") or "").strip()
            pub_date = (el.findtext("pubDate") or "").strip()
            lower = title.lower()
            impact = "HIGH" if any(k in lower for k in HIGH_IMPACT_KEYWORDS) else "MEDIUM"
            if any(k in lower for k in BULLISH_KEYWORDS):
                sentiment = "BULLISH"
            elif any(k in lower for k in BEARISH_KEYWORDS):
                sentiment = "BEARISH"
            else:
                sentiment = "NEUTRAL"
            if title:
                items.append(
                    NewsItem(
                        title=title,
                        link=link,
                        published=pub_date,
                        source="Yahoo Finance RSS",
                        impact_level=impact,
                        sentiment_hint=sentiment,
                    )
                )
    except Exception:
        return []
    return items
