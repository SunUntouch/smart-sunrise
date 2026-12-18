"""Shared test helpers: a settable clock, ID factories and the paths of the contract examples."""

import json
from pathlib import Path

from sunrise_mcp.commands import CommandQueue
from sunrise_mcp.tools import SunriseService

EXAMPLES = Path(__file__).resolve().parents[2] / "docs" / "remote-protocol" / "examples"
T0 = 1781762400000

SNAPSHOT = {
    "alarms": [{
        "id": 65, "name": "Work", "time": "06:30", "days": [1, 2, 3, 4, 5], "enabled": True, "skippedDate": None,
        "lock": "NONE", "leadMinutes": 30, "light": True, "hasTask": False,
        "nextRun": {"lightStart": 1781843400000, "alarmTime": 1781845200000},
    }],
    "run": None,
    "takenAt": T0,
}


class FakeClock:
    """Clock in epoch milliseconds that only moves when told to."""

    def __init__(self, now=T0):
        self.now = now

    def __call__(self):
        return self.now

    def advance(self, ms):
        self.now += ms


class Ids:
    """ID factory: hands out queued IDs first, then ``c-1``, ``c-2``, ..."""

    def __init__(self):
        self.queued, self.n = [], 0

    def __call__(self):
        if self.queued:
            return self.queued.pop(0)
        self.n += 1
        return f"c-{self.n}"


def make_service(clock=None, poker=None):
    """A service with a fake clock, predictable IDs, no waiting and a synchronous poke."""
    clock = clock or FakeClock()
    ids = Ids()
    queue = CommandQueue(clock=clock, id_factory=ids)
    return SunriseService(queue, poker, wait_s=0, poke_async=False), clock, ids


def result(cid, status="done", reason=None, snapshot=None, outcome=None):
    """A result as the bridge posts it."""
    return {"id": cid, "status": status, "reason": reason, "snapshot": snapshot, "outcome": outcome}


def load(path):
    """Read a JSON file."""
    return json.loads(Path(path).read_text(encoding="utf-8"))
