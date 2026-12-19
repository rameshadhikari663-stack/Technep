from typing import Any, Dict, Set
from fastapi import WebSocket


class NotificationBroadcaster:
    def __init__(self) -> None:
        self.active_connections: Set[WebSocket] = set()

    async def connect(self, websocket: WebSocket) -> None:
        await websocket.accept()
        self.active_connections.add(websocket)

    def disconnect(self, websocket: WebSocket) -> None:
        self.active_connections.discard(websocket)

    async def broadcast_json(self, payload: Dict[str, Any]) -> None:
        dead: Set[WebSocket] = set()
        for ws in list(self.active_connections):
            try:
                await ws.send_json(payload)
            except Exception:
                dead.add(ws)
        for ws in dead:
            self.active_connections.discard(ws)


broadcaster = NotificationBroadcaster()
