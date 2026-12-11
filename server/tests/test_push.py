import base64
import json
import urllib.error

import pytest
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding, rsa

from assistant import push
from assistant.interview import AssistantError

KEY = rsa.generate_private_key(public_exponent=65537, key_size=2048)
PEM = KEY.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption())
ACCOUNT = {"project_id": "orbit-app-dev", "client_email": "push@orbit.iam", "private_key": PEM.decode()}
CHANGE = {"spaceId": "space1", "itemId": "item1", "event": "completed"}


def space_of(*uids):
    return lambda url, headers: {"fields": {"memberIds": {"arrayValue": {"values": [{"stringValue": u} for u in uids]}}}}


def refused(code):
    def get(url, headers):
        raise urllib.error.HTTPError(url, code, "refused", {}, None)

    return get


def sent_by(get, data=CHANGE, uid="ana"):
    sent = []
    notify = push.notifier("orbit-app-dev", lambda: "access", lambda url, body, headers: sent.append((url, body, headers)), get)
    notify(uid, "id-token", data)
    return sent


def test_sends_the_change_to_the_space_topic_with_the_verified_actor():
    [(url, body, headers)] = sent_by(space_of("ana", "ben"))

    assert url == "https://fcm.googleapis.com/v1/projects/orbit-app-dev/messages:send"
    assert headers == {"Authorization": "Bearer access"}
    assert body["message"]["topic"] == "space-space1"
    assert body["message"]["data"] == {"spaceId": "space1", "itemId": "item1", "event": "completed", "actor": "ana"}
    assert body["message"]["android"] == {"priority": "high"}


def test_a_silent_change_goes_as_normal_priority():
    [(_, body, _)] = sent_by(space_of("ana"), {**CHANGE, "event": "changed"})

    assert body["message"]["android"] == {"priority": "normal"}


def test_new_assignees_travel_with_the_completion_in_one_high_priority_message():
    [(_, body, _)] = sent_by(space_of("ana", "ben"), {
        **CHANGE, "changeId": "change-1", "assignedIds": ["ben", "ana", "ben"], "turn": True,
    })
    data = body["message"]["data"]
    assert data == {**CHANGE, "actor": "ana", "changeId": "change-1", "assignedIds": '["ben"]', "turn": "true"}
    assert body["message"]["android"] == {"priority": "high"}


def test_a_direct_assignment_is_high_priority_too():
    [(_, body, _)] = sent_by(space_of("ana", "ben"), {
        **CHANGE, "event": "changed", "changeId": "change-1", "assignedIds": ["ben"],
    })
    assert body["message"]["android"] == {"priority": "high"}
    assert body["message"]["data"]["turn"] == "false"


def test_self_assignment_only_resyncs_and_never_forwards_unrecognised_content():
    [(_, body, _)] = sent_by(space_of("ana"), {
        **CHANGE, "event": "changed", "changeId": "change-1", "assignedIds": ["ana"], "title": "private",
    })
    assert body["message"]["android"] == {"priority": "normal"}
    assert body["message"]["data"] == {**CHANGE, "event": "changed", "actor": "ana", "changeId": "change-1"}


def test_a_decline_is_told_to_who_assigned_the_item_in_a_high_priority_message():
    [(_, body, _)] = sent_by(space_of("ana", "ben"), {
        **CHANGE, "event": "changed", "changeId": "change-1", "declinedTo": "ben",
    })
    assert body["message"]["data"] == {
        **CHANGE, "event": "changed", "actor": "ana", "changeId": "change-1", "declinedTo": "ben",
    }
    assert body["message"]["android"] == {"priority": "high"}


def test_declining_an_item_you_assigned_yourself_tells_nobody():
    [(_, body, _)] = sent_by(space_of("ana"), {
        **CHANGE, "event": "changed", "changeId": "change-1", "declinedTo": "ana",
    })
    assert "declinedTo" not in body["message"]["data"]
    assert body["message"]["android"] == {"priority": "normal"}


@pytest.mark.parametrize("extra", [
    {"changeId": "../bad"}, {"changeId": "c", "declinedTo": 5}, {"changeId": "c", "declinedTo": ""},
    {"changeId": "c", "declinedTo": ["ben"]}, {"changeId": "c", "declinedTo": "x" * 129}, {"declinedTo": "ben"}, {"changeId": 5}, {"assignedIds": "ben"}, {"assignedIds": ["ben"]},
    {"changeId": "c", "assignedIds": [None]}, {"changeId": "c", "assignedIds": [""]},
    {"changeId": "c", "assignedIds": ["x" * 129]}, {"turn": "true"},
    {"changeId": "c", "assignedIds": ["b"] * 101},
    {"changeId": "c", "assignedIds": [str(i).zfill(3) * 40 for i in range(20)]},
])
def test_refuses_malformed_assignment_data_before_sending(extra):
    with pytest.raises(AssistantError) as error:
        sent_by(space_of("ana"), {**CHANGE, **extra})
    assert error.value.status == "INVALID_ARGUMENT"


def test_checks_the_full_topic_message_size_including_its_space_item_and_actor_ids():
    actor = "a" * 128
    data = {
        "spaceId": "s" * 128, "itemId": "i" * 128, "event": "changed", "changeId": "c" * 128,
        "assignedIds": [str(i).zfill(3) * 42 for i in range(10)],
    }
    # Individually valid metadata can still exceed FCM's topic limit with the other identifiers.
    push.assignment_data(data, actor)
    with pytest.raises(AssistantError) as error:
        sent_by(space_of(actor), data, uid=actor)
    assert error.value.status == "INVALID_ARGUMENT"


def test_reads_the_space_as_the_caller():
    reads = []

    def get(url, headers):
        reads.append((url, headers))
        return space_of("ana")(url, headers)

    sent_by(get)

    assert reads == [
        (
            "https://firestore.googleapis.com/v1/projects/orbit-app-dev/databases/(default)/documents/spaces/space1",
            {"Authorization": "Bearer id-token"},
        )
    ]


@pytest.mark.parametrize("get", [space_of("ben"), refused(403), refused(404)])
def test_refuses_a_caller_who_is_not_a_member_and_sends_nothing(get):
    with pytest.raises(AssistantError) as e:
        sent_by(get)

    assert e.value.status == "PERMISSION_DENIED"


@pytest.mark.parametrize("get", [refused(500), lambda url, headers: (_ for _ in ()).throw(OSError("offline"))])
def test_a_space_that_cannot_be_read_is_unavailable(get):
    with pytest.raises(AssistantError) as e:
        sent_by(get)

    assert e.value.status == "UNAVAILABLE"


def test_a_failed_send_is_unavailable():
    def post(url, body, headers):
        raise OSError("FCM is down")

    notify = push.notifier("orbit-app-dev", lambda: "access", post, space_of("ana"))

    with pytest.raises(AssistantError) as e:
        notify("ana", "id-token", CHANGE)

    assert e.value.status == "UNAVAILABLE"


@pytest.mark.parametrize(
    "data",
    [
        None,
        [],
        {"spaceId": "space1", "itemId": "item1"},
        {**CHANGE, "event": "deleted"},
        {**CHANGE, "spaceId": "../users"},
        {**CHANGE, "itemId": 7},
        {**CHANGE, "event": []},
    ],
)
def test_refuses_data_that_is_not_a_change(data):
    with pytest.raises(AssistantError) as e:
        push.change(data)

    assert e.value.status == "INVALID_ARGUMENT"


def test_mints_a_signed_token_and_keeps_it_until_a_minute_before_it_expires():
    forms = []
    now = [1000.0]

    def form(url, fields):
        forms.append((url, fields))
        return {"access_token": f"token{len(forms)}", "expires_in": 3600}

    token = push.access_tokens(ACCOUNT, form, clock=lambda: now[0])

    assert token() == "token1"
    now[0] += 3500
    assert token() == "token1"
    now[0] += 100
    assert token() == "token2"

    url, fields = forms[0]
    assert url == "https://oauth2.googleapis.com/token"
    assert fields["grant_type"] == "urn:ietf:params:oauth:grant-type:jwt-bearer"
    header, claims, signature = fields["assertion"].split(".")
    assert json.loads(unpadded(header)) == {"alg": "RS256", "typ": "JWT"}
    assert json.loads(unpadded(claims)) == {
        "iss": "push@orbit.iam",
        "scope": "https://www.googleapis.com/auth/firebase.messaging",
        "aud": "https://oauth2.googleapis.com/token",
        "iat": 1000,
        "exp": 4600,
    }
    # Raises if the signature is not RS256 over the header and claims.
    KEY.public_key().verify(unpadded(signature), f"{header}.{claims}".encode(), padding.PKCS1v15(), hashes.SHA256())


def test_without_a_service_account_every_push_is_unavailable():
    notify = push.from_env({})

    with pytest.raises(AssistantError) as e:
        notify("ana", "id-token", CHANGE)

    assert e.value.status == "UNAVAILABLE"


def test_with_a_service_account_it_pushes_to_its_project():
    sent = []
    notify = push.from_env(
        {"FCM_SERVICE_ACCOUNT": json.dumps(ACCOUNT)},
        post=lambda url, body, headers: sent.append(url),
        get=space_of("ana"),
        form=lambda url, fields: {"access_token": "access"},
    )

    notify("ana", "id-token", CHANGE)

    assert sent == ["https://fcm.googleapis.com/v1/projects/orbit-app-dev/messages:send"]


def unpadded(part):
    return base64.urlsafe_b64decode(part + "=" * (-len(part) % 4))
