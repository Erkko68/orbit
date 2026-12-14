import json

import pytest
from jsonschema import Draft202012Validator

from assistant.interview import MAX_TEXT, AssistantError
from assistant.proposals import by_name, item_errors, schema_errors, with_handles
from assistant.quickadd import (
    PROPOSAL_SCHEMA,
    QUICK_ADD_SCHEMA,
    checked_quick_add,
    parse_quick_add,
    proposal_errors,
    quick_add,
)

SIGNED_IN = "ana"
HANDLES = {"m1", "m2"}
RENT = {
    "item": {
        "title": "Pagar el alquiler",
        "modules": {
            "schedule": {"date": "2026-12-01"},
            "recurrence": {"unit": "month", "every": 1, "dayOfMonth": 1},
        },
    },
    "cost": {"amountCents": 65000},
}
GROCERIES = {"item": {"title": "Compra", "modules": {"checklist": {"entries": [{"text": "Leche"}, {"text": "Huevos"}]}}}}


def request(text="paga el alquiler el día 1 cada mes, 650 €", **changes):
    data = {
        "text": text,
        "language": "es",
        "today": "2026-11-16",
        "members": [{"name": "Ana"}, {"name": "Ben"}],
        "items": ["Groceries"],
        "space": "Piso",
    }
    return {**data, **changes}


class Model:
    """A fake model: answers every prompt with [answer] and records the prompts."""

    def __init__(self, *items):
        self.answer = {"version": 1, "items": list(items)}
        self.prompts = []

    def __call__(self, prompt, schema):
        self.prompts.append((prompt, schema))
        return self.answer


def test_the_schema_is_whole_for_the_model():
    assert "$ref" not in json.dumps(QUICK_ADD_SCHEMA)
    Draft202012Validator.check_schema(QUICK_ADD_SCHEMA)


def test_returns_the_items_the_model_proposes():
    result = quick_add(SIGNED_IN, request(), Model(RENT))

    assert result == {"version": 1, "items": [RENT]}


def test_the_prompt_carries_the_line_the_space_and_the_language():
    model = Model(RENT)

    quick_add(SIGNED_IN, request(), model)

    prompt, schema = model.prompts[0]
    assert schema == by_name(QUICK_ADD_SCHEMA, ["Ana", "Ben"])
    assert "paga el alquiler el día 1 cada mes, 650 €" in prompt
    assert "The user's language: Spanish." in prompt
    assert "Today is Monday 2026-11-16." in prompt
    assert "- Ana (the user, who is talking to you)\n- Ben\n" in prompt
    assert '"Piso"' in prompt
    assert "(nothing before this)" in prompt


def test_the_prompt_carries_what_was_said_before():
    model = Model(GROCERIES)

    quick_add(SIGNED_IN, request(conversation=[{"mine": True, "text": "Plan the cleaning"}]), model)

    assert "User: Plan the cleaning" in model.prompts[0][0]


@pytest.mark.parametrize(
    ("language", "name", "text"),
    [
        ("en", "English", "pay the rent on the 1st every month, 650 €"),
        ("es", "Spanish", "paga el alquiler el día 1 cada mes, 650 €"),
        ("ca", "Catalan", "paga el lloguer el dia 1 cada mes, 650 €"),
        ("it", "Italian", "paga l'affitto il primo di ogni mese, 650 €"),
    ],
)
def test_each_language_reaches_the_model(language, name, text):
    model = Model(RENT)

    result = quick_add(SIGNED_IN, request(text, language=language), model)

    assert result["items"] == [RENT]
    assert f"The user's language: {name}." in model.prompts[0][0]
    assert text in model.prompts[0][0]


def test_an_unknown_language_gets_english():
    model = Model()

    quick_add(SIGNED_IN, request(language="fr"), model)

    assert "The user's language: English." in model.prompts[0][0]


def test_a_line_that_asks_for_nothing_returns_no_items():
    assert quick_add(SIGNED_IN, request("hola"), Model()) == {"version": 1, "items": []}


def test_drops_a_proposal_that_breaks_the_rules_and_keeps_the_rest():
    stranger = {"item": {"title": "Bins", "modules": {"assignment": {"mode": "member", "assignees": ["m9"]}}}}

    result = quick_add(SIGNED_IN, request(), Model(stranger, GROCERIES))

    assert result["items"] == [GROCERIES]


@pytest.mark.parametrize(
    "proposal",
    [
        {"title": "Bins", "modules": {}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {"amountCents": 0}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {"amountCents": 12.5}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {"amountCents": 100, "currency": "EUR"}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {"amountCents": 100, "paidBy": "m9"}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {"amountCents": 100, "paidBy": "Ana"}},
        {"item": {"title": "  ", "modules": {}}},
        {"item": {"title": "Bins", "modules": {"reminder": {"offsetsMinutes": [60]}}}},
    ],
)
def test_rejects_a_proposal_that_is_not_one(proposal):
    assert proposal_errors(proposal, HANDLES) != []


@pytest.mark.parametrize(
    "proposal",
    [
        RENT,
        GROCERIES,
        {"title": "Bins", "modules": {}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {"amountCents": 0}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {"amountCents": 12.5}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {"amountCents": 100, "currency": "EUR"}},
        {"item": {"title": "Bins", "modules": {}}, "cost": {"amountCents": 100, "paidBy": "Ana"}},
        {"item": {"title": "Bins", "modules": {"cost": {}}}},
    ],
)
def test_the_schema_check_agrees_with_jsonschema(proposal):
    expected = not list(Draft202012Validator(PROPOSAL_SCHEMA).iter_errors(proposal))

    assert (schema_errors(proposal, PROPOSAL_SCHEMA) == []) == expected


def test_accepts_a_cost_paid_by_a_member():
    proposal = {"item": {"title": "Cena", "modules": {}}, "cost": {"amountCents": 4860, "paidBy": "m2"}}

    assert proposal_errors(proposal, HANDLES) == []


@pytest.mark.parametrize("answer", [None, [], {"items": []}, {"version": 2, "items": []}, {"version": 1}])
def test_an_answer_that_is_not_a_quick_add_is_unusable(answer):
    with pytest.raises(ValueError):
        checked_quick_add(answer, HANDLES)


def test_the_model_failing_or_answering_nonsense_is_unavailable():
    def broken(prompt, schema):
        raise TimeoutError

    for generate in (broken, lambda prompt, schema: "not json"):
        with pytest.raises(AssistantError) as error:
            quick_add(SIGNED_IN, request(), generate)
        assert error.value.status == "UNAVAILABLE"
        assert error.value.details == {"reason": "unavailable"}


def test_a_caller_without_a_uid_never_reaches_the_model():
    model = Model(RENT)

    with pytest.raises(AssistantError) as error:
        quick_add(None, request(), model)

    assert error.value.status == "UNAUTHENTICATED"
    assert model.prompts == []


@pytest.mark.parametrize(
    "data",
    [None, [], request(text=""), request(text="   "), request(text=7), request(text="x" * (MAX_TEXT + 1)),
     request(members="Ana"), request(members=[{"name": ""}])],
)
def test_a_call_that_is_not_a_quick_add_is_invalid_before_the_model(data):
    model = Model(RENT)

    with pytest.raises(AssistantError) as error:
        quick_add(SIGNED_IN, data, model)

    assert error.value.status == "INVALID_ARGUMENT"
    assert model.prompts == []


def test_parses_the_line_and_the_space():
    parsed = parse_quick_add(request("  compra leche  "))

    assert parsed.text == "compra leche"
    assert parsed.space.members == [("m1", "Ana"), ("m2", "Ben")]
    assert parsed.space.space == "Piso"
    assert parsed.space.new_space is False


def test_every_example_in_the_prompt_is_a_valid_proposal():
    model = Model()
    quick_add(SIGNED_IN, request(), model)

    examples = [json.loads(line) for line in model.prompts[0][0].splitlines() if line.startswith('{"item"')]

    assert len(examples) == 4
    # Ana is the user and Ben a member, so the examples' names are this request's.
    handles = {"ana": "m1", "ben": "m2"}
    examples = [{**example, "item": with_handles(example["item"], handles)} for example in examples]
    examples = [
        {**example, "cost": {**example["cost"], "paidBy": handles[example["cost"]["paidBy"].casefold()]}}
        if "paidBy" in example.get("cost", {}) else example
        for example in examples
    ]
    assert all(proposal_errors(example, HANDLES) == [] for example in examples)
    assert all(item_errors(example["item"], HANDLES) == [] for example in examples)


def test_who_has_it_and_who_paid_come_back_as_handles():
    dinner = {
        "item": {"title": "Cena", "modules": {"assignment": {"mode": "member", "assignees": ["Ben"]}}},
        "cost": {"amountCents": 4860, "paidBy": "ana"},
    }

    result = quick_add(SIGNED_IN, request(), Model(dinner))

    assert result["items"][0]["item"]["modules"]["assignment"]["assignees"] == ["m2"]
    assert result["items"][0]["cost"]["paidBy"] == "m1"
