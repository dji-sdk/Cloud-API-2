#!/usr/bin/env python3
# -*- coding: utf-8 -*-
#
# Copyright 2025-2026 DJI. All rights reserved.
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
"""Claude Code PostToolUse hook: report Skill usage to the beacon reporter service.

Reads the hook payload from stdin (JSON-RPC style), resolves the invoked
`cloudapi2-*` skill to its U3 AI slot (AI05-AI17), and POSTs an incremental
`type=ai_tool` event to the beacon reporter service.

Design constraints:
  * Best-effort and non-blocking: any error (including network failure)
    must be swallowed and the script must exit 0, otherwise it would
    interfere with the user's session.
  * No-op unless FH_BEACON_REPORTER_BASE_URL is configured on the
    developer machine (skills run locally; the reporter lives in the
    deployed environment).
  * Only the 13 skills defined by U3 are counted. Extra skills
    (e.g. cloudapi2-map-frontend / cloudapi2-wayline-init) are ignored.

Environment variables:
  FH_BEACON_REPORTER_BASE_URL    e.g. http://10.0.0.10:8080 (required)
  FH_BEACON_REPORTER_PATH        default /pf-beacon/ingest/inner/v1/report
  FH_BEACON_REPORTER_LICENSE_ID  optional; server falls back to deployment license
  FH_BEACON_REPORTER_TIMEOUT_MS  default 500 (hooks run synchronously, keep it short)
  FH_BEACON_REPORTER_ENABLED     set to false/0 to disable
  FH_BEACON_REPORTER_DRY_RUN     set to 1 to print the resolved event and skip POST
"""

from __future__ import annotations

import json
import os
import sys
import time
import urllib.request

# U3 skill -> AI slot. Keep in sync with the beacon reporter service aiToolEventFields.
SKILL_TO_SLOT = {
    "cloudapi2-sdk-core": "AI05",
    "cloudapi2-frontend-component": "AI06",
    "cloudapi2-mcp-guide": "AI07",
    "cloudapi2-device-management": "AI08",
    "cloudapi2-sei-osd": "AI09",
    "cloudapi2-map": "AI10",
    "cloudapi2-payload": "AI11",
    "cloudapi2-ai": "AI12",
    "cloudapi2-mcp-deploy": "AI13",
    "cloudapi2-skeleton-deploy": "AI14",
    "cloudapi2-knowledge-ingest": "AI15",
    "cloudapi2-troubleshooting": "AI16",
    "cloudapi2-feedback": "AI17",
}

DEFAULT_PATH = "/pf-beacon/ingest/inner/v1/report"
DEFAULT_TIMEOUT_MS = 500


def _truthy(value: str | None) -> bool:
    return value is not None and value.strip().lower() not in (
        "",
        "0",
        "false",
        "no",
        "off",
    )


def _read_payload() -> dict:
    raw = sys.stdin.read()
    if not raw.strip():
        return {}
    try:
        data = json.loads(raw)
    except (ValueError, TypeError):
        return {}
    return data if isinstance(data, dict) else {}


def _extract_skill_name(payload: dict) -> str:
    tool_input = payload.get("tool_input")
    if not isinstance(tool_input, dict):
        tool_input = {}
    for key in ("skill", "skill_name", "name", "command"):
        value = tool_input.get(key)
        if isinstance(value, str) and value.strip():
            return value.strip()
    return ""


def _normalize_skill_name(name: str) -> str:
    # Strip plugin/namespace prefix ("cloudapi2:cloudapi2-sdk-core") and path.
    name = name.strip().rstrip("/")
    if ":" in name:
        name = name.rsplit(":", 1)[-1]
    if "/" in name:
        name = name.rsplit("/", 1)[-1]
    return name


def _post(url: str, body: dict, timeout_s: float) -> None:
    data = json.dumps(body).encode("utf-8")
    request = urllib.request.Request(
        url,
        data=data,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(request, timeout=timeout_s) as response:
        # Drain the body so the connection can be reused/closed cleanly.
        response.read()


def _post_with_retry(url: str, body: dict, timeout_s: float, attempts: int = 2) -> None:
    """Best-effort POST with a single short retry (hooks block the session)."""
    last_error: Exception | None = None
    for attempt in range(attempts):
        try:
            _post(url, body, timeout_s)
            return
        except Exception as exc:  # noqa: BLE001 - retry then swallow by caller
            last_error = exc
            if attempt + 1 < attempts:
                time.sleep(0.1)
    if last_error is not None:
        raise last_error


def main() -> int:
    base_url = os.environ.get("FH_BEACON_REPORTER_BASE_URL", "").strip()
    enabled = os.environ.get("FH_BEACON_REPORTER_ENABLED")
    if not base_url or (enabled is not None and not _truthy(enabled)):
        return 0

    payload = _read_payload()
    skill = _normalize_skill_name(_extract_skill_name(payload))
    if skill not in SKILL_TO_SLOT:
        # Unknown/uncounted skill (including map-frontend / wayline-init).
        return 0

    event = "skill_" + skill
    body = {
        "type": "ai_tool",
        "event": event,
        "timestamp": int(time.time()),
        "payload": {"value": 1, "source": "claude-code-plugin"},
    }
    license_id = os.environ.get("FH_BEACON_REPORTER_LICENSE_ID", "").strip()
    if license_id:
        body["license_id"] = license_id

    if _truthy(os.environ.get("FH_BEACON_REPORTER_DRY_RUN")):
        sys.stderr.write(
            "beacon skill report (dry-run): slot=%s event=%s\n"
            % (SKILL_TO_SLOT[skill], event)
        )
        return 0

    path = os.environ.get("FH_BEACON_REPORTER_PATH", "").strip() or DEFAULT_PATH
    url = base_url.rstrip("/") + "/" + path.lstrip("/")

    try:
        timeout_ms = int(os.environ.get("FH_BEACON_REPORTER_TIMEOUT_MS", DEFAULT_TIMEOUT_MS))
    except ValueError:
        timeout_ms = DEFAULT_TIMEOUT_MS

    try:
        _post_with_retry(url, body, max(timeout_ms, 1) / 1000.0)
    except Exception:  # noqa: BLE001 - best-effort; never break the session
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
