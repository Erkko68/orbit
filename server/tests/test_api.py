import json
import threading
import urllib.error
import urllib.request

import pytest

from assistant import api

QUESTION = {"text": "Who lives there?", "options": ["Roommates", "Family"], "multiSelect": False, "freeText": True}
# The first question is asked without the model: these calls answer it, so the model asks the next.
GOAL = {"questionId": "q1", "question": "What do you want to organise?", "selected": [], "text": "A trip"}
INTERVIEW = {"answers": [GOAL]}


def verify(token):
    if token != "valid":
        raise ValueError("not a Firebase ID token")
    return "ana"


def ask(
    path="/interview",
    method="POST",
    authorization="Bearer valid",
    generate=lambda prompt, schema: QUESTION,
    body=json.dumps({"data": INTERVIEW}).encode(),
    enabled=True,
):
    return api.respond(method, path, authorization, verify, generate, body, enabled)


def test_answers_a_signed_in_caller_with_the_next_question():
    status, body = ask()

    assert status == 200
    assert body["result"]["text"] == "Who lives there?"
    assert body["result"]["id"] == "q2"


@pytest.mark.parametrize("authorization", ["", "Bearer forged", "Basic valid"])
def test_rejects_a_caller_without_a_valid_token_before_the_model(authorization):
    calls = []

    status, body = ask(authorization=authorization, generate=lambda *args: calls.append(args))

    assert status == 401
    assert body["error"]["status"] == "UNAUTHENTICATED"
    assert calls == []


def test_a_switched_off_assistant_refuses_everyone_before_the_model():
    calls = []

    status, body = ask(enabled=False, generate=lambda *args: calls.append(args))

    assert status == 412
    assert body["error"] == {
        "status": "FAILED_PRECONDITION",
        "message": "The assistant is switched off.",
        "details": {"reason": "disabled"},
    }
    assert calls == []


def test_a_switched_off_assistant_still_says_it_is_up():
    assert ask("/health", "GET", enabled=False) == (200, {"ok": True})


@pytest.mark.parametrize("value", ["false", "False", " 0 ", "no", "OFF"])
def test_the_environment_switches_the_assistant_off(value):
    assert not api.assistant_enabled({"ASSISTANT_ENABLED": value})


@pytest.mark.parametrize("env", [{}, {"ASSISTANT_ENABLED": "true"}, {"ASSISTANT_ENABLED": ""}, {"ASSISTANT_ENABLED": "1"}])
def test_the_assistant_is_on_unless_the_environment_says_otherwise(env):
    assert api.assistant_enabled(env)


def test_a_model_that_fails_is_unavailable():
    def down(prompt, schema):
        raise OSError("connection refused")

    status, body = ask(generate=down)

    assert status == 503
    assert body["error"] == {
        "status": "UNAVAILABLE",
        "message": "The assistant could not answer.",
        "details": {"reason": "unavailable"},
    }


@pytest.mark.parametrize("body", [b"", b"not json", b"[]", b'{"data": "answers"}'])
def test_a_body_that_is_not_an_interview_is_an_invalid_argument(body):
    status, response = ask(body=body)

    assert status == 400
    assert response["error"]["status"] == "INVALID_ARGUMENT"


def test_answers_with_the_plan_once_the_model_is_ready():
    answer = {"questionId": "q1", "question": "Who lives there?", "selected": ["Family"], "text": ""}
    body = json.dumps({"data": {"answers": [answer]}}).encode()

    def model(prompt, schema):
        return {"version": 1, "items": [{"title": "Groceries", "modules": {}}]} if "items" in schema["properties"] else {**QUESTION, "ready": True}

    status, response = ask(generate=model, body=body)

    assert status == 200
    assert response["result"] == {"plan": {"version": 1, "items": [{"title": "Groceries", "modules": {}}]}}


def test_says_it_is_up_and_knows_no_other_endpoint():
    assert ask("/health", "GET") == (200, {"ok": True})
    assert ask("/other")[0] == 404


@pytest.fixture
def running(monkeypatch):
    """The real server on a free local port, with fake token checks and a fake model."""
    monkeypatch.setattr(api.auth, "firebase_tokens", lambda env: verify)
    monkeypatch.setattr(api.providers, "from_env", lambda env: lambda prompt, schema: QUESTION)
    server = api.server({"HOST": "127.0.0.1", "PORT": "0", "QUOTA_DB": ":memory:"})
    threading.Thread(target=server.serve_forever, daemon=True).start()
    yield f"http://127.0.0.1:{server.server_address[1]}"
    server.shutdown()
    server.server_close()


def call(url, method, authorization=None, body=None):
    headers = {"Content-Type": "application/json", **({"Authorization": authorization} if authorization else {})}
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=5) as response:
            return response.status, json.load(response)
    except urllib.error.HTTPError as error:
        return error.code, json.load(error)


def test_serves_the_interview_over_http(running):
    status, body = call(f"{running}/interview", "POST", "Bearer valid", {"data": INTERVIEW})

    assert status == 200
    assert body["result"]["text"] == "Who lives there?"


def test_refuses_over_http_when_switched_off(monkeypatch):
    monkeypatch.setattr(api.auth, "firebase_tokens", lambda env: verify)
    monkeypatch.setattr(api.providers, "from_env", lambda env: lambda prompt, schema: QUESTION)
    server = api.server({"HOST": "127.0.0.1", "PORT": "0", "QUOTA_DB": ":memory:", "ASSISTANT_ENABLED": "false"})
    threading.Thread(target=server.serve_forever, daemon=True).start()
    try:
        url = f"http://127.0.0.1:{server.server_address[1]}"
        status, body = call(f"{url}/interview", "POST", "Bearer valid", {"data": {}})
    finally:
        server.shutdown()
        server.server_close()

    assert status == 412
    assert body["error"]["status"] == "FAILED_PRECONDITION"


def test_every_answer_carries_the_security_headers(running):
    for path, method, body in (("/health", "GET", None), ("/interview", "POST", {"data": {}}), ("/nope", "GET", None)):
        request = urllib.request.Request(f"{running}{path}", method=method, data=body and json.dumps(body).encode())
        try:
            headers = urllib.request.urlopen(request, timeout=5).headers
        except urllib.error.HTTPError as error:
            headers = error.headers
        assert {name: headers[name] for name in api.SECURITY_HEADERS} == api.SECURITY_HEADERS, path


def test_answers_errors_over_http_as_json(running):
    assert call(f"{running}/interview", "POST", body={"data": {}})[0] == 401
    assert call(f"{running}/health", "GET") == (200, {"ok": True})


CHANGE = {"spaceId": "space1", "itemId": "item1", "event": "changed"}


def push_change(authorization="Bearer valid", notify=lambda uid, token, data: None, enabled=True):
    body = json.dumps({"data": CHANGE}).encode()
    return api.respond("POST", "/changes", authorization, verify, lambda *a: None, body, enabled, notify=notify)


def test_pushes_a_change_as_the_verified_caller_even_with_the_assistant_off():
    calls = []

    status, body = push_change(notify=lambda *args: calls.append(args), enabled=False)

    assert (status, body) == (200, {"result": {}})
    assert calls == [("ana", "valid", CHANGE)]


@pytest.mark.parametrize("authorization", ["", "Bearer forged"])
def test_refuses_to_push_for_a_caller_without_a_valid_token(authorization):
    calls = []

    status, body = push_change(authorization, notify=lambda *args: calls.append(args))

    assert status == 401
    assert body["error"]["status"] == "UNAUTHENTICATED"
    assert calls == []


def test_answers_a_refused_push_with_its_status():
    def notify(uid, token, data):
        raise api.AssistantError("PERMISSION_DENIED", "Not a member.")

    status, body = push_change(notify=notify)

    assert status == 403
    assert body["error"]["status"] == "PERMISSION_DENIED"


QUICK_ADD = {"text": "buy milk and eggs", "language": "en", "members": [{"name": "Ana"}]}
GROCERIES = {"item": {"title": "Groceries", "modules": {"checklist": {"entries": [{"text": "Milk"}, {"text": "Eggs"}]}}}}


def quick_add(generate=lambda prompt, schema: {"version": 1, "items": [GROCERIES]}, **changes):
    return ask("/quick-add", generate=generate, **{"body": json.dumps({"data": QUICK_ADD}).encode(), **changes})


def test_quick_add_answers_with_the_items():
    status, body = quick_add()

    assert (status, body) == (200, {"result": {"version": 1, "items": [GROCERIES]}})


@pytest.mark.parametrize(
    ("changes", "status"),
    [({"authorization": "Bearer forged"}, 401), ({"enabled": False}, 412), ({"body": b"{}"}, 400)],
)
def test_quick_add_refuses_before_the_model(changes, status):
    calls = []

    got, _ = quick_add(generate=lambda *args: calls.append(args), **changes)

    assert got == status
    assert calls == []


def test_quick_add_with_a_model_that_fails_is_unavailable():
    def down(prompt, schema):
        raise OSError("connection refused")

    status, body = quick_add(generate=down)

    assert status == 503
    assert body["error"]["details"] == {"reason": "unavailable"}


def test_quick_add_counts_against_the_quota():
    counted = []
    body = json.dumps({"data": QUICK_ADD}).encode()

    api.respond("POST", "/quick-add", "Bearer valid", verify, lambda *a: {"version": 1, "items": []}, body,
                meter=counted.append)

    assert counted == ["ana"]


def test_quick_add_past_the_quota_never_reaches_the_model():
    calls = []

    def exhausted(uid):
        raise api.AssistantError("RESOURCE_EXHAUSTED", "Quota used.", {"reason": "quota"})

    status, body = api.respond("POST", "/quick-add", "Bearer valid", verify, lambda *a: calls.append(a),
                               json.dumps({"data": QUICK_ADD}).encode(), meter=exhausted)

    assert status == 429
    assert body["error"]["details"] == {"reason": "quota"}
    assert calls == []


def test_serves_quick_add_over_http(running):
    status, body = call(f"{running}/quick-add", "POST", "Bearer valid", {"data": QUICK_ADD})

    assert status == 503  # the fixture's model answers a question, which is not a quick add
    assert body["error"]["status"] == "UNAVAILABLE"


ADJUST = {"text": "forget the groceries", "language": "en", "members": [{"name": "Ana"}], "proposals": [GROCERIES["item"]]}


def test_adjust_plan_answers_with_the_adjusted_plan_and_counts_against_the_quota():
    counted = []
    body = json.dumps({"data": ADJUST}).encode()

    status, answer = api.respond("POST", "/adjust-plan", "Bearer valid", verify,
                                 lambda *a: {"version": 1, "items": []}, body, meter=counted.append)

    assert (status, answer) == (200, {"result": {"version": 1, "items": []}})
    assert counted == ["ana"]


@pytest.mark.parametrize(
    ("changes", "status"),
    [({"authorization": "Bearer forged"}, 401), ({"enabled": False}, 412), ({"body": b"{}"}, 400)],
)
def test_adjust_plan_refuses_before_the_model(changes, status):
    calls = []

    got, _ = ask("/adjust-plan", generate=lambda *args: calls.append(args),
                 **{"body": json.dumps({"data": ADJUST}).encode(), **changes})

    assert got == status
    assert calls == []
