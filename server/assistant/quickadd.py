"""Quick add (#93): one line of the user's text turned into item proposals, checked like a plan's (#65).

Like the interview, the server keeps no state: the call brings the line, what was said before it (#385) and the space's context, and members reach the
model as handles (m1, m2), the user first. The app shows what comes back for review; nothing is saved here.
"""

import logging
from dataclasses import dataclass
from string import Template

from assistant import PROMPTS
from assistant.interview import (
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
from assistant.proposals import by_name, item_errors, kept, load, schema_errors, with_handles

QUICK_ADD_PROMPT = Template((PROMPTS / "quickadd.v3.md").read_text(encoding="utf-8"))

# The quick add schema's version this server writes. A change an older app cannot read gets a new version.
QUICK_ADD_VERSION = 1
QUICK_ADD_SCHEMA = load(f"quickadd.v{QUICK_ADD_VERSION}.json")
PROPOSAL_SCHEMA = QUICK_ADD_SCHEMA["properties"]["items"]["items"]

# The context fields of a call: the same as an interview's for an existing space.
CONTEXT = ("language", "today", "members", "items", "space")


@dataclass(frozen=True)
class QuickAdd:
    """What a call brings: the user's line, the space it is for and what was said before it."""

    text: str
    space: Interview
    conversation: list[tuple[bool, str]]


def parse_quick_add(data: object) -> QuickAdd:
    """The call's `data`. Raises ValueError when it is not the shape the app sends."""
    if not isinstance(data, dict):
        raise ValueError("data is not an object")
    text = data.get("text")
    if not isinstance(text, str) or not text.strip():
        raise ValueError("the text is blank")
    if len(text) > MAX_TEXT:
        raise ValueError(f"the text is longer than {MAX_TEXT} characters")
    return QuickAdd(
        text.strip(),
        parse_interview({key: data[key] for key in CONTEXT if key in data}),
        parse_conversation(data.get("conversation")),
    )


def quick_add(uid: str | None, data: object, generate: Generate) -> dict:
    """The items the signed-in caller's line asks for, checked: `{"version": 1, "items": [...]}`, which may be empty
    when the line asks for nothing the model could turn into an item. A rejected call never reaches the AI."""
    if uid is None:
        raise AssistantError("UNAUTHENTICATED", "Sign in to use the assistant.")
    try:
        request = parse_quick_add(data)
    except ValueError as e:
        raise AssistantError("INVALID_ARGUMENT", f"Not a quick add: {e}.") from e
    try:
        answer = generate(_prompt(request), by_name(QUICK_ADD_SCHEMA, request.space.names))
        answer = _with_handles(answer, request.space.handle_of)
        return checked_quick_add(answer, {handle for handle, _ in request.space.members})
    except Exception as e:
        logging.exception("The assistant could not turn a quick add into items")
        raise AssistantError("UNAVAILABLE", "The assistant could not answer.", details={"reason": "unavailable"}) from e


def _prompt(request: QuickAdd) -> str:
    space = request.space
    return QUICK_ADD_PROMPT.substitute(
        language=space.language,
        today=today_text(space.today),
        calendar=calendar_text(space.today),
        **example_dates(space.today),
        context=context_text(space),
        user=user_name(space),
        conversation=conversation_text(request.conversation),
        text=request.text,
    )


def _with_handles(answer: object, handle_of: dict[str, str]) -> object:
    """The model's [answer] with the members it named, who has each item and who paid, back to their handles."""
    if not isinstance(answer, dict) or not isinstance(answer.get("items"), list):
        return answer
    proposals = []
    for proposal in answer["items"]:
        if isinstance(proposal, dict):
            proposal = {**proposal, "item": with_handles(proposal.get("item"), handle_of)}
            cost = proposal.get("cost")
            if isinstance(cost, dict) and isinstance(cost.get("paidBy"), str):
                proposal["cost"] = {**cost, "paidBy": handle_of.get(cost["paidBy"].strip().casefold(), cost["paidBy"])}
        proposals.append(proposal)
    return {**answer, "items": proposals}


def checked_quick_add(answer: object, handles: set[str]) -> dict:
    """The model's [answer] without the proposals that break the schema or the rules, each logged with why. [handles]
    are the members the request names. Raises ValueError when the answer is not a quick add of this version."""
    if (
        not isinstance(answer, dict)
        or answer.get("version") != QUICK_ADD_VERSION
        or not isinstance(answer.get("items"), list)
    ):
        raise ValueError(f"not a quick add of version {QUICK_ADD_VERSION}")
    items = kept(answer["items"], lambda proposal: proposal_errors(proposal, handles), "quick add")
    return {"version": QUICK_ADD_VERSION, "items": items}


def proposal_errors(proposal: object, handles: set[str]) -> list[str]:
    """Why [proposal] is not one the app can show: its shape, the item's own rules, then who pays."""
    errors = schema_errors(proposal, PROPOSAL_SCHEMA)
    # The schema says it is an object; saying it again lets the type checkers see it too.
    if errors or not isinstance(proposal, dict):
        return errors
    errors = item_errors(proposal["item"], handles)
    paid_by = proposal.get("cost", {}).get("paidBy")
    if paid_by is not None and paid_by not in handles:
        errors.append(f"{paid_by} not in the space")
    return errors
