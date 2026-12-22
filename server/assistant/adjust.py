"""Plan adjustments (#88): the user writes what to change in the proposed plan, and the model returns the adjusted plan.

Like the interview, the server keeps no state: the call brings the plan's proposals as the app has them, the user's
request, what they said before it (#385) and the space's context. Each proposal goes to the model as a handle (p1, p2), and comes back kept (its handle
alone), changed (its handle with the new item), or not at all, which removes it. An item without a handle is added.
What comes back is checked like a plan's (#65); the app marks each proposal added, changed or removed for review. The
model also answers the user in a sentence, which the app shows over the plan.
"""

import json
import logging
from dataclasses import dataclass
from string import Template

from assistant import PROMPTS
from assistant.interview import (
    MAX_ITEMS,
    MAX_TEXT,
    AssistantError,
    Generate,
    Interview,
    calendar_text,
    context_text,
    conversation_text,
    example_dates,
    parse_conversation,
    parse_interview,
    today_text,
    user_name,
)
from assistant.proposals import by_name, item_errors, load, renamed, with_handles

ADJUST_PROMPT = Template((PROMPTS / "adjust.v4.md").read_text(encoding="utf-8"))

# The adjustment schema's version this server writes. A change an older app cannot read gets a new version.
ADJUSTMENT_VERSION = 1
ADJUSTMENT_SCHEMA = load(f"adjustment.v{ADJUSTMENT_VERSION}.json")

# The context fields of a call: the same as an interview's.
CONTEXT = ("language", "today", "newSpace", "members", "items", "space")

# The longest reply the app shows. A longer one is cut rather than losing the plan with it.
MAX_REPLY = 300


@dataclass(frozen=True)
class Adjustment:
    """What a call brings: the user's request, the proposals it is about, by handle (p1 first), and their space."""

    text: str
    proposals: dict[str, dict]
    space: Interview
    conversation: list[tuple[bool, str]]


def parse_adjustment(data: object) -> Adjustment:
    """The call's `data`. Raises ValueError when it is not the shape the app sends."""
    if not isinstance(data, dict):
        raise ValueError("data is not an object")
    text = data.get("text")
    if not isinstance(text, str) or not text.strip():
        raise ValueError("the text is blank")
    if len(text) > MAX_TEXT:
        raise ValueError(f"the text is longer than {MAX_TEXT} characters")
    proposals = data.get("proposals")
    if not isinstance(proposals, list) or not 0 < len(proposals) <= MAX_ITEMS:
        raise ValueError(f"proposals must be a list of 1 to {MAX_ITEMS}")
    if not all(isinstance(proposal, dict) for proposal in proposals):
        raise ValueError("a proposal is not an object")
    return Adjustment(
        text.strip(),
        {f"p{index}": proposal for index, proposal in enumerate(proposals, start=1)},
        parse_interview({key: data[key] for key in CONTEXT if key in data}),
        parse_conversation(data.get("conversation")),
    )


def adjust_plan(uid: str | None, data: object, generate: Generate) -> dict:
    """The signed-in caller's plan with their change made, checked: `{"version": 1, "items": [{"from"?, "item"}], "reply"?}`.
    A rejected call never reaches the AI."""
    if uid is None:
        raise AssistantError("UNAUTHENTICATED", "Sign in to use the assistant.")
    try:
        request = parse_adjustment(data)
    except ValueError as e:
        raise AssistantError("INVALID_ARGUMENT", f"Not a plan adjustment: {e}.") from e
    try:
        return checked_adjustment(generate(_prompt(request), _schema(request)), request)
    except Exception as e:
        logging.exception("The assistant could not adjust the plan")
        raise AssistantError("UNAVAILABLE", "The assistant could not answer.", details={"reason": "unavailable"}) from e


def _schema(request: Adjustment) -> dict:
    """The schema as the model is given it: members by name, and only the handles of the proposals sent."""
    schema = by_name(ADJUSTMENT_SCHEMA, request.space.names)
    entry = schema["properties"]["items"]["items"]
    source = {**entry["properties"]["from"], "enum": list(request.proposals)}
    del source["pattern"]
    entry = {**entry, "properties": {**entry["properties"], "from": source}}
    return {**schema, "properties": {**schema["properties"], "items": {**schema["properties"]["items"], "items": entry}}}


def _prompt(request: Adjustment) -> str:
    space = request.space
    if space.new_space:
        space_rule = (
            f"The space is new: until the user invites people they are its only member, {user_name(space)}. Assign "
            "items to them or to anyone, and never propose a rotation."
        )
    else:
        space_rule = "The space exists already."
    name_of = dict(space.members)
    proposals = "\n".join(
        f"{handle}: {json.dumps(renamed(proposal, lambda member: name_of.get(member, member)), ensure_ascii=False)}"
        for handle, proposal in request.proposals.items()
    )
    return ADJUST_PROMPT.substitute(
        language=space.language,
        today=today_text(space.today),
        calendar=calendar_text(space.today),
        **example_dates(space.today),
        space_rule=space_rule,
        context=context_text(space),
        user=user_name(space),
        proposals=proposals,
        conversation=conversation_text(request.conversation),
        text=request.text,
    )


def checked_adjustment(answer: object, request: Adjustment) -> dict:
    """
    The model's [answer], checked. A proposal named again with no item stays as the app sent it, and so does one whose
    new item breaks a rule: a change that cannot be made is not a removal. A handle named twice counts once, an unknown
    one is ignored, and a new item that breaks a rule is dropped. Each drop is logged. Raises ValueError when the answer
    is not an adjustment of this version.
    """
    if (
        not isinstance(answer, dict)
        or answer.get("version") != ADJUSTMENT_VERSION
        or not isinstance(answer.get("items"), list)
    ):
        raise ValueError(f"not an adjustment of version {ADJUSTMENT_VERSION}")
    used: set[str] = set()
    items = []
    for index, entry in enumerate(answer["items"]):
        adjusted_entry = _adjusted_entry(entry, request, used, index)
        if adjusted_entry is not None:
            items.append(adjusted_entry)
    adjusted = {"version": ADJUSTMENT_VERSION, "items": items}
    reply = answer.get("reply")
    if isinstance(reply, str) and reply.strip():
        adjusted["reply"] = reply.strip()[:MAX_REPLY]
    return adjusted


def _adjusted_entry(entry: object, request: Adjustment, used: set[str], index: int) -> dict | None:
    """
    One entry of the answer: a proposal it keeps (changed, or as the app sent it), a new item, or None, which is logged.
    A proposal it keeps is added to [used], so a second entry naming it is a new item or nothing.
    """
    entry = entry if isinstance(entry, dict) else {}
    source = entry.get("from")
    source = source if source in request.proposals and source not in used else None
    item = _checked_item(entry.get("item"), request.space, index)
    if source is not None:
        used.add(source)
        return {"from": source, "item": item if item is not None else request.proposals[source]}
    if item is not None:
        return {"item": item}
    logging.warning("Dropped proposal %d of the adjustment: no item and no proposal it keeps", index)
    return None


def _checked_item(item: object, space: Interview, index: int) -> dict | None:
    """The model's [item] with its members by handle, or None when there is none or it breaks a rule, which is logged."""
    if item is None:
        return None
    item = with_handles(item, space.handle_of)
    errors = item_errors(item, {handle for handle, _ in space.members})
    if errors:
        logging.warning("Dropped proposal %d of the adjustment: %s", index, "; ".join(errors))
        return None
    return item
