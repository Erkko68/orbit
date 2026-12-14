"""Item changes pushed to the other members' phones through an FCM topic per space (ADR 0019, #102)."""

import base64
import json
import logging
import re
import time
import urllib.error
from collections.abc import Callable, Mapping

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding

from assistant.interview import AssistantError
from assistant.net import Get, Post, get_json, post_form, post_json

TOKEN_URL = "https://oauth2.googleapis.com/token"
SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
SPACE_URL = "https://firestore.googleapis.com/v1/projects/{project}/databases/(default)/documents/spaces/{space}"
SEND_URL = "https://fcm.googleapis.com/v1/projects/{project}/messages:send"

# Firestore's ids, which are also valid in a topic name.
ID = re.compile(r"[A-Za-z0-9]{1,128}")
EVENTS = {"changed", "completed"}
CHANGE_ID = re.compile(r"[A-Za-z0-9-]{1,128}")
MAX_ID_LENGTH = 128
# Most members a space can have, so the most assignees one change can name.
MAX_ASSIGNEES = 100
# The size we allow the whole message, ids from the caller included. 2048 is the topic payload limit we were designed
# against (FCM's v1 docs allow up to 4096 for a data message); staying under the smaller one is always safe.
MAX_PAYLOAD_BYTES = 2048

# Sends a change for the caller (uid, their ID token) described by the call's data. Raises AssistantError.
Notify = Callable[[str, str, object], None]


def from_env(env: Mapping[str, str], post: Post = post_json, get: Get = get_json, form: Post = post_form) -> Notify:
    """Pushes with the service account in FCM_SERVICE_ACCOUNT (its JSON key). Without one, every call is UNAVAILABLE."""
    if not env.get("FCM_SERVICE_ACCOUNT"):
        logging.warning("Push is off: FCM_SERVICE_ACCOUNT is not set")
        return unavailable
    account = json.loads(env["FCM_SERVICE_ACCOUNT"])
    return notifier(account["project_id"], access_tokens(account, form), post, get)


def unavailable(uid: str, id_token: str, data: object) -> None:
    raise AssistantError("UNAVAILABLE", "Push is not configured.", {"reason": "unavailable"})


def notifier(project: str, access_token: Callable[[], str], post: Post, get: Get) -> Notify:
    def notify(uid: str, id_token: str, data: object) -> None:
        space, item, event = change(data)
        if uid not in members(project, space, id_token, get):
            raise AssistantError("PERMISSION_DENIED", "Only a member of the space can push its changes.")
        extra = assignment_data(data, uid)
        message = {
            "topic": f"space-{space}",
            "data": {"spaceId": space, "itemId": item, "event": event, "actor": uid, **extra},
            "android": {"priority": "high" if event == "completed" or "assignedIds" in extra or "declinedTo" in extra else "normal"},
        }
        if len(json.dumps(message).encode()) > MAX_PAYLOAD_BYTES:
            raise AssistantError("INVALID_ARGUMENT", "Change ids exceed the topic payload limit.")
        try:
            post(SEND_URL.format(project=project), {"message": message}, headers={"Authorization": f"Bearer {access_token()}"})
        except Exception as e:
            logging.warning("Could not push a change in space %s: %s", space, e)
            raise AssistantError("UNAVAILABLE", "Could not push the change.", {"reason": "unavailable"}) from e

    return notify


def change(data: object) -> tuple[str, str, str]:
    """The space, item and event of a call's data, or INVALID_ARGUMENT."""
    if isinstance(data, dict):
        space, item, event = data.get("spaceId"), data.get("itemId"), data.get("event")
        if all(isinstance(i, str) and ID.fullmatch(i) for i in (space, item)) and isinstance(event, str) and event in EVENTS:
            return space, item, event
    raise AssistantError("INVALID_ARGUMENT", "Expected spaceId, itemId and an event (changed or completed).")


def assignment_data(data: dict, actor: str) -> dict[str, str]:
    """Optional v2 ids (assignees, and who is told of a decline), encoded as strings for FCM. Old callers remain supported; content is never forwarded."""
    result = {}
    change_id = data.get("changeId")
    assigned = data.get("assignedIds", [])
    if change_id is not None:
        if not isinstance(change_id, str) or not CHANGE_ID.fullmatch(change_id):
            raise AssistantError("INVALID_ARGUMENT", "Invalid changeId.")
        result["changeId"] = change_id
    if (
        not isinstance(assigned, list)
        or len(assigned) > MAX_ASSIGNEES
        or not all(_is_uid(uid) for uid in assigned)
        or not isinstance(data.get("turn", False), bool)
        or (assigned and change_id is None)
    ):
        raise AssistantError("INVALID_ARGUMENT", "Expected assignedIds, a boolean turn and a changeId.")
    recipients = sorted(set(assigned) - {actor})
    if recipients:
        result["assignedIds"] = json.dumps(recipients, separators=(",", ":"))
        result["turn"] = "true" if data.get("turn", False) else "false"
    declined_to = _declined_to(data, change_id)
    if declined_to is not None and declined_to != actor:
        result["declinedTo"] = declined_to
    return result


def _declined_to(data: dict, change_id: str | None) -> str | None:
    """Whoever assigned the item, told that its assignee declined it (ADR 0026)."""
    declined_to = data.get("declinedTo")
    if declined_to is not None and (not _is_uid(declined_to) or change_id is None):
        raise AssistantError("INVALID_ARGUMENT", "Expected declinedTo as a uid, with a changeId.")
    return declined_to


def _is_uid(value: object) -> bool:
    return isinstance(value, str) and 0 < len(value) <= MAX_ID_LENGTH


def members(project: str, space: str, id_token: str, get: Get) -> set[str]:
    """The space's memberIds, read as the caller so the rules apply. A space they may not read has none."""
    try:
        document = get(SPACE_URL.format(project=project, space=space), headers={"Authorization": f"Bearer {id_token}"})
    except urllib.error.HTTPError as e:
        if e.code in (403, 404):
            return set()
        raise AssistantError("UNAVAILABLE", "Could not read the space.", {"reason": "unavailable"}) from e
    except Exception as e:
        raise AssistantError("UNAVAILABLE", "Could not read the space.", {"reason": "unavailable"}) from e
    values = document.get("fields", {}).get("memberIds", {}).get("arrayValue", {}).get("values", [])
    return {v.get("stringValue") for v in values}


def access_tokens(account: dict, form: Post, clock: Callable[[], float] = time.time) -> Callable[[], str]:
    """An OAuth access token for FCM, minted from the service account and kept until a minute before it expires."""
    key = serialization.load_pem_private_key(account["private_key"].encode(), password=None)
    cached = {"token": "", "until": 0.0}

    def token() -> str:
        now = clock()
        if now >= cached["until"]:
            claims = {"iss": account["client_email"], "scope": SCOPE, "aud": TOKEN_URL, "iat": int(now), "exp": int(now) + 3600}
            reply = form(TOKEN_URL, {"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": jwt(claims, key)})
            cached.update(token=reply["access_token"], until=now + int(reply.get("expires_in", 3600)) - 60)
        return cached["token"]

    return token


def jwt(claims: dict, key) -> str:
    """A JWT signed with RS256."""
    signing_input = f"{b64(json.dumps({'alg': 'RS256', 'typ': 'JWT'}))}.{b64(json.dumps(claims))}"
    signature = key.sign(signing_input.encode(), padding.PKCS1v15(), hashes.SHA256())
    return f"{signing_input}.{b64(signature)}"


def b64(data: str | bytes) -> str:
    raw = data.encode() if isinstance(data, str) else data
    return base64.urlsafe_b64encode(raw).rstrip(b"=").decode()
