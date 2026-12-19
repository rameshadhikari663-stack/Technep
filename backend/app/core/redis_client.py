import json
from typing import Any, Optional
import redis.asyncio as aioredis
from app.core.config import settings


class RedisCache:
    def __init__(self, url: str = settings.redis_url):
        self.url = url
        self._client: Optional[aioredis.Redis] = None
        self._fallback: dict[str, str] = {}

    async def connect(self) -> None:
        try:
            self._client = aioredis.from_url(self.url, decode_responses=True)
            await self._client.ping()
        except Exception:
            self._client = None

    async def get_json(self, key: str) -> Optional[Any]:
        if self._client is not None:
            try:
                raw = await self._client.get(key)
                return json.loads(raw) if raw else None
            except Exception:
                pass
        raw = self._fallback.get(key)
        return json.loads(raw) if raw else None

    async def set_json(self, key: str, value: Any, ttl_seconds: int = 60) -> None:
        serialized = json.dumps(value, default=str)
        if self._client is not None:
            try:
                await self._client.set(key, serialized, ex=ttl_seconds)
                return
            except Exception:
                pass
        self._fallback[key] = serialized


redis_cache = RedisCache()
