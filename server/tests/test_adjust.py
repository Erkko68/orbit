import json

import pytest
from jsonschema import Draft202012Validator

from assistant.adjust import ADJUSTMENT_SCHEMA, MAX_REPLY, adjust_plan, checked_adjustment, parse_adjustment
from assistant.interview import MAX_ITEMS, MAX_MESSAGES, MAX_TEXT, AssistantError
from assistant.proposals import item_errors, with_handles

SIGNED_IN = "ana"
BINS = {"title": "Take out the bins", "modules": {"assignment": {"mode": "member", "assignees": ["m1"]}}}
BATHROOM = {"title": "Clean the bathroom", "modules": {"effort": {"minutes": 45}}}


def request(text="Ben does the bins, and forget the bathroom", **changes):
    data = {
        "text": text,
        "language": "en",
        "today": "2026-11-16",
        "members": [{"name": "Ana"}, {"name": "Ben"}],
        "items": [],
        "space": "Flat",
        "proposals": [BINS, BATHROOM],
    }
    return {**data, **changes}


class Model:
    """A fake model: answers every prompt with [items] and records the prompts."""

    def __init__(self, *items):
        self.answer = {"version": 1, "items": list(items)}
        self.prompts = []

    def __call__(self, prompt, schema):
        self.prompts.append((prompt, schema))
        return self.answer


def bins_for(name):
    return {**BINS, "modules": {"assignment": {"mode": "member", "assignees": [name]}}}


def test_the_schema_is_whole_and_valid():
    assert "$ref" not in json.dumps(ADJUSTMENT_SCHEMA)
    Draft202012Validator.check_schema(ADJUSTMENT_SCHEMA)


def test_a_changed_proposal_comes_back_with_its_members_as_handles_and_a_left_out_one_is_removed():
    result = adjust_plan(SIGNED_IN, request(), Model({"from": "p1", "item": bins_for("Ben")}))

    assert result == {"version": 1, "items": [{"from": "p1", "item": bins_for("m2")}]}


def test_a_kept_proposal_comes_back_as_the_app_sent_it_and_a_new_item_is_added():
    groceries = {"title": "Groceries", "modules": {"checklist": {"entries": [{"text": "Milk"}]}}}

    result = adjust_plan(SIGNED_IN, request(), Model({"from": "p2"}, {"item": groceries}))

    assert result["items"] == [{"from": "p2", "item": BATHROOM}, {"item": groceries}]


def test_the_model_sees_proposals_by_handle_and_members_by_name():
    model = Model()

    adjust_plan(SIGNED_IN, request(), model)

    prompt, schema = model.prompts[0]
    assert 'p1: {"title": "Take out the bins", "modules": {"assignment": {"mode": "member", "assignees": ["Ana"]}}}' in prompt
    assert "p2: " in prompt
    assert "Ben does the bins, and forget the bathroom" in prompt
    assert "m1" not in prompt
    assert schema["properties"]["items"]["items"]["properties"]["from"]["enum"] == ["p1", "p2"]
    Draft202012Validator.check_schema(schema)


def test_a_new_space_assigns_only_to_the_user():
    model = Model()

    adjust_plan(SIGNED_IN, request(newSpace=True, members=[{"name": "Ana"}]), model)

    assert "they are its only member, Ana" in model.prompts[0][0]


def test_a_change_that_breaks_a_rule_keeps_the_proposal_as_it_was():
    result = adjust_plan(SIGNED_IN, request(), Model({"from": "p1", "item": bins_for("Zoe")}))

    assert result["items"] == [{"from": "p1", "item": BINS}]


def test_a_handle_named_twice_counts_once_and_a_bad_new_item_is_dropped():
    blank = {"title": " ", "modules": {}}

    result = adjust_plan(SIGNED_IN, request(), Model({"from": "p1"}, {"from": "p1"}, {"item": blank}, {}, "nonsense"))

    assert result["items"] == [{"from": "p1", "item": BINS}]


def test_every_example_in_the_prompt_is_a_valid_answer():
    model = Model()
    adjust_plan(SIGNED_IN, request(), model)

    examples = [json.loads(line) for line in model.prompts[0][0].splitlines() if line.startswith('{"version"')]

    assert len(examples) == 1
    handles = {"ana": "m1", "ben": "m2"}
    items = [with_handles(entry["item"], handles) for entry in examples[0]["items"] if "item" in entry]
    assert all(item_errors(item, {"m1", "m2"}) == [] for item in items)


def test_the_model_sees_the_conversation_and_its_reply_goes_back():
    model = Model({"from": "p1"}, {"from": "p2"})
    model.answer["reply"] = "  Nothing to change.  "
    said = [{"mine": True, "text": "The cleaning"}, {"mine": False, "text": "Which rooms?"}]

    result = adjust_plan(SIGNED_IN, request(conversation=said), model)

    assert "User: The cleaning\nYou: Which rooms?" in model.prompts[0][0]
    assert result["reply"] == "Nothing to change."


def test_an_older_app_sends_no_conversation_and_a_reply_is_optional_and_never_too_long():
    silent, long = Model({"from": "p1"}), Model({"from": "p1"})
    long.answer["reply"] = "x" * (MAX_REPLY + 1)

    assert "reply" not in adjust_plan(SIGNED_IN, request(), silent)
    assert "(nothing before this)" in silent.prompts[0][0]
    assert len(adjust_plan(SIGNED_IN, request(), long)["reply"]) == MAX_REPLY


@pytest.mark.parametrize(
    "data",
    [
        "not an object",
        request(text=" "),
        request(text="x" * (MAX_TEXT + 1)),
        request(proposals=[]),
        request(proposals=[BINS] * (MAX_ITEMS + 1)),
        request(proposals=["not an item"]),
        request(conversation="hello"),
        request(conversation=["hello"]),
        request(conversation=[{"mine": True, "text": " "}]),
        request(conversation=[{"mine": True, "text": "hello"}] * (MAX_MESSAGES + 1)),
    ],
)
def test_rejects_what_is_not_an_adjustment_before_the_model(data):
    model = Model()

    with pytest.raises(AssistantError) as e:
        adjust_plan(SIGNED_IN, data, model)

    assert e.value.status == "INVALID_ARGUMENT"
    assert model.prompts == []


def test_a_signed_out_caller_never_reaches_the_model():
    model = Model()

    with pytest.raises(AssistantError) as e:
        adjust_plan(None, request(), model)

    assert e.value.status == "UNAUTHENTICATED"
    assert model.prompts == []


@pytest.mark.parametrize("answer", ["not an object", {"version": 2, "items": []}, {"version": 1}])
def test_an_answer_that_is_not_an_adjustment_is_unavailable(answer):
    with pytest.raises(AssistantError) as e:
        adjust_plan(SIGNED_IN, request(), lambda prompt, schema: answer)

    assert e.value.status == "UNAVAILABLE"


def test_checked_adjustment_rejects_another_version():
    with pytest.raises(ValueError):
        checked_adjustment({"version": 2, "items": []}, parse_adjustment(request()))
