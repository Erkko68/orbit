"""JSON over HTTP with the standard library."""

import json
import urllib.parse
import urllib.request
from collections.abc import Callable

# An HTTP POST of a JSON body, with extra headers, that returns the JSON reply. Raises on an HTTP error.
Post = Callable[..., dict]
# An HTTP GET, with extra headers, that returns the JSON reply. Raises on an HTTP error.
Get = Callable[..., dict]


def post_json(url: str, body: dict, headers: dict[str, str] | None = None) -> dict:
    """Generous timeout: a small model on a CPU can take a while to answer."""
    request = urllib.request.Request(
        url,
        data=json.dumps(body).encode(),
        headers={"Content-Type": "application/json", **(headers or {})},
        method="POST",
    )
    return _reply(request, timeout=120)


def post_form(url: str, fields: dict[str, str]) -> dict:
    """A form-encoded POST, as OAuth's token endpoints take it."""
    request = urllib.request.Request(url, data=urllib.parse.urlencode(fields).encode(), method="POST")
    return _reply(request, timeout=30)


def get_json(url: str, headers: dict[str, str] | None = None) -> dict:
    return _reply(urllib.request.Request(url, headers=headers or {}), timeout=30)


def _reply(request: urllib.request.Request, timeout: int) -> dict:
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return json.load(response)
