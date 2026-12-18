"""The "Stups": a Home Assistant notification that wakes the bridge so it fetches its commands at once.

The payload format is kept in :func:`build_poke_payload` alone, so it can change once the Doze trial confirmed it.
The notification carries no command, only "POLL".
"""

import json
import logging
import urllib.error
import urllib.request

log = logging.getLogger(__name__)

BRIDGE_PACKAGE = "de.sununtouch.smartsunrise.bridge"
POLL_ACTION = "de.sununtouch.smartsunrise.bridge.action.POLL"


def build_poke_payload():
    """Return the body for ``notify.mobile_app_<phone>``: a high-priority broadcast intent to the bridge."""
    return {
        "message": "command_broadcast_intent",
        "title": "POLL",
        "data": {
            "intent_package_name": BRIDGE_PACKAGE,
            "intent_action": POLL_ACTION,
            "priority": "high",
            "ttl": 0,
        },
    }


class HaPoker:
    """Calls the Home Assistant REST API ``POST /api/services/notify/mobile_app_<phone>``.

    :param base_url: Home Assistant URL such as ``http://homeassistant:8123``.
    :param token: long-lived access token of a Home Assistant user (never logged).
    :param phone: device name of the companion app, the ``<phone>`` in ``mobile_app_<phone>``.
    """

    def __init__(self, base_url, token, phone, timeout_s=5.0):
        self.url = f"{base_url.rstrip('/')}/api/services/notify/mobile_app_{phone}"
        self._token = token
        self.timeout_s = timeout_s
        # Home Assistant runs in the home network: never go through an HTTP proxy from the environment.
        self._opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def poke(self):
        """Send the poke; return ``True`` on a 2xx answer. Errors are logged without the token, never raised."""
        body = json.dumps(build_poke_payload()).encode()
        request = urllib.request.Request(self.url, data=body, method="POST", headers={
            "Authorization": f"Bearer {self._token}",
            "Content-Type": "application/json",
        })
        try:
            with self._opener.open(request, timeout=self.timeout_s) as response:
                ok = 200 <= response.status < 300
        except urllib.error.HTTPError as exc:
            log.warning("poke failed: Home Assistant answered HTTP %s", exc.code)
            return False
        except (OSError, ValueError) as exc:
            log.warning("poke failed: %s", type(exc).__name__)
            return False
        if not ok:
            log.warning("poke failed: unexpected HTTP status")
        return ok
