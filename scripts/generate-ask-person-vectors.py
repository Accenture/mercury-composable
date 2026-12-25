#!/usr/bin/env python3
"""Writes ask-person-vectors.json: the contract of RFC-0022 as cases, computed by an implementation of its own.

The Java extension `ask-person`, the Rust crate and, for the messages, the language packs run the cases. This
script is part of none of them: it is a second implementation of the token, the three functions and a consumer's
reading of a message, so that a case states what the contract says and not what one runtime does. When the two
disagree, one of them is wrong, and it has been this script.

Usage, from the project root (standard library only):

    python3 scripts/generate-ask-person-vectors.py            # rewrite the vector file
    python3 scripts/generate-ask-person-vectors.py --check    # exit 1 when the file is not what this writes
    python3 scripts/generate-ask-person-vectors.py <path>     # another copy of the file, with or without --check

To add or change a case, edit a list below, run the script and then the module's tests
(`mvn test -f extensions/ask-person/pom.xml`). The file is copied byte for byte to the other repositories.

- The fixture signing texts are the `settings` of the vector file itself, which this script reads before it
  rewrites the file, so that no signing text is written in a source file. They sign nothing but these cases.
- Times are ISO text and never epoch milliseconds, so that no case holds a long run of digits, which a commit
  guard reads as a card number.
"""
import base64
import hashlib
import hmac
import json
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

VECTOR_FILE = "extensions/ask-person/src/test/resources/vectors/ask-person-vectors.json"
ARGS = [arg for arg in sys.argv[1:] if arg != "--check"]
CHECK = "--check" in sys.argv[1:]
if len(ARGS) > 1 or any(arg.startswith("-") for arg in ARGS):
    sys.exit("usage: generate-ask-person-vectors.py [--check] [path of the vector file]")
OUT = Path(ARGS[0]) if ARGS else Path(__file__).resolve().parent.parent / VECTOR_FILE
if not OUT.is_file():
    sys.exit(f"{OUT} is not there - the script reads the fixture signing texts from its settings")
FIXTURES = json.loads(OUT.read_text(encoding="utf-8"))["settings"]

SPEC = "ask-person/1"
CURRENT = FIXTURES["token_key"]
PREVIOUS = FIXTURES["previous_key"]
# the text of an installation that is neither: it signs the tokens that must be refused
OTHER = CURRENT.rsplit("-", 1)[0] + "-of-another-installation"
NOW = "2026-12-22T07:30:20.001Z"
RESUME_URL = "https://graphs.example.com/api/graph/{graph_id}"
# the form that ask.person refuses, built here so that no such URL is written in a source file
URL_WITH_USER_AND_PASSWORD = RESUME_URL.replace("://", "://" + "user:word" + "@")
SETTINGS = {
    "token_key": CURRENT, "previous_key": PREVIOUS, "resume_url": RESUME_URL,
    "question_topic": "ask-person", "notify_topic": "notify-person", "correlation_header": "X-Correlation-Id",
}
QID = "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06"
AID = "c41d07b2a9e84f13b6d5a0e7f2c98b14"
NID = "5a2b8c7d1e0f4936a7b8c9d0e1f2a3b4"


def b64u(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def canonical(value):
    return json.dumps(value, separators=(",", ":"), sort_keys=True, ensure_ascii=False)


def sign(payload_bytes, key):
    return hmac.new(key.encode("utf-8"), payload_bytes, hashlib.sha256).digest()


def issue(payload, key):
    encoded = canonical(payload).encode("utf-8")
    return f"v1.{b64u(encoded)}.{b64u(sign(encoded, key))}"


def signed_raw(text, key):
    """A token whose payload part is this text exactly, signed: the text need not be canonical."""
    raw = text.encode("utf-8")
    return f"v1.{b64u(raw)}.{b64u(sign(raw, key))}"


def parse(stamp):
    return datetime.strptime(stamp, "%Y-%m-%dT%H:%M:%S.%fZ").replace(tzinfo=timezone.utc)


def seconds_of(stamp):
    return int(parse(stamp).timestamp())


def stamp_s(moment):
    return moment.strftime("%Y-%m-%dT%H:%M:%SZ")


def expiry(now, ttl_seconds):
    moment = parse(now).replace(microsecond=0) + timedelta(seconds=ttl_seconds)
    return stamp_s(moment), int(moment.timestamp())


def resume(graph, cid, qid, e, key=CURRENT, url=RESUME_URL, header="X-Correlation-Id"):
    return {
        "method": "POST",
        "url": url.replace("{graph_id}", graph),
        "headers": {header: cid, "X-Resume-Token": issue({"g": graph, "c": cid, "q": qid, "e": e}, key)},
    }


def publish(topic, message):
    return {"topic": topic, "headers": {"type": message["type"], "spec": SPEC, "graph_id": message["graph_id"]},
            "message": message}


# --- the token --------------------------------------------------------------------------------

E_LATER = seconds_of(NOW) + 172800
PAYLOAD = {"g": "contract-review", "c": "contract101", "q": QID, "e": E_LATER}
UNICODE = {"g": "contract-review", "c": "合同-101", "q": QID, "e": E_LATER}
TOKEN = issue(PAYLOAD, CURRENT)
parts = TOKEN.split(".")

token = {
    "about": "v1.<payload>.<mac>: the canonical JSON of {c,e,g,q} - keys sorted, no spaces, Unicode kept - and its "
             "HMAC-SHA256 under the signing text's UTF-8 bytes, each part base64url without padding. A token is "
             "verified against the signing texts in order; e is epoch seconds and is not judged here.",
    "issue": [
        {"name": "a token", "payload": PAYLOAD, "signing_text": CURRENT, "token": TOKEN},
        {"name": "a correlation id beyond ASCII is kept as it is", "payload": UNICODE, "signing_text": CURRENT,
         "token": issue(UNICODE, CURRENT)},
    ],
    "verify": [
        {"name": "signed with the current text", "token": TOKEN, "signing_texts": [CURRENT, PREVIOUS],
         "payload": PAYLOAD},
        {"name": "signed with the previous text, during a rotation", "token": issue(PAYLOAD, PREVIOUS),
         "signing_texts": [CURRENT, PREVIOUS], "payload": PAYLOAD},
        {"name": "signed by another installation", "token": issue(PAYLOAD, OTHER),
         "signing_texts": [CURRENT, PREVIOUS], "status": 401, "reason": "the token's signature is invalid"},
        {"name": "the previous text is not accepted once it is retired", "token": issue(PAYLOAD, PREVIOUS),
         "signing_texts": [CURRENT], "status": 401, "reason": "the token's signature is invalid"},
        {"name": "two parts", "token": parts[0] + "." + parts[1], "signing_texts": [CURRENT],
         "status": 401, "reason": "the token is malformed"},
        {"name": "an empty part", "token": "v1.." + parts[2], "signing_texts": [CURRENT],
         "status": 401, "reason": "the token is malformed"},
        {"name": "another version", "token": "v2." + parts[1] + "." + parts[2], "signing_texts": [CURRENT],
         "status": 401, "reason": "the token's version is not supported"},
        {"name": "padding on a part", "token": parts[0] + "." + parts[1] + "=." + parts[2],
         "signing_texts": [CURRENT], "status": 401, "reason": "the token is malformed"},
        {"name": "a character outside base64url", "token": parts[0] + "." + parts[1][:-1] + "+." + parts[2],
         "signing_texts": [CURRENT], "status": 401, "reason": "the token is malformed"},
        {"name": "a signature that is not as long as the MAC", "token": parts[0] + "." + parts[1] + "." + parts[2][:-4],
         "signing_texts": [CURRENT], "status": 401, "reason": "the token is malformed"},
        {"name": "a payload changed after it was signed",
         "token": parts[0] + "." + b64u(canonical({**PAYLOAD, "c": "contract102"}).encode("utf-8")) + "." + parts[2],
         "signing_texts": [CURRENT], "status": 401, "reason": "the token's signature is invalid"},
        {"name": "signed, but with a space in the payload",
         "token": signed_raw(canonical(PAYLOAD).replace(",", ", ", 1), CURRENT), "signing_texts": [CURRENT],
         "status": 401, "reason": "the token is malformed"},
        {"name": "signed, but with a fifth field",
         "token": signed_raw(canonical({**PAYLOAD, "t": 2}), CURRENT), "signing_texts": [CURRENT],
         "status": 401, "reason": "the token is malformed"},
        {"name": "signed, but with a field missing",
         "token": signed_raw(canonical({k: v for k, v in PAYLOAD.items() if k != "q"}), CURRENT),
         "signing_texts": [CURRENT], "status": 401, "reason": "the token is malformed"},
        {"name": "signed, but the expiry is not a whole number",
         "token": signed_raw(canonical(PAYLOAD).replace(str(E_LATER), str(E_LATER) + ".0"), CURRENT),
         "signing_texts": [CURRENT], "status": 401, "reason": "the token is malformed"},
        {"name": "signed, but the expiry is text",
         "token": signed_raw(canonical({**PAYLOAD, "e": str(E_LATER)}), CURRENT), "signing_texts": [CURRENT],
         "status": 401, "reason": "the token is malformed"},
        {"name": "signed, but the payload is not JSON", "token": signed_raw("not json", CURRENT),
         "signing_texts": [CURRENT], "status": 401, "reason": "the token is malformed"},
    ],
}

# --- ask.person -------------------------------------------------------------------------------

GRAPH_HEADERS = {"x-graph-id": "contract-review", "x-node": "ask"}
CHOICE = {"id": "a1", "kind": "choice", "prompt": "Which wording applies?",
          "options": [{"value": "1", "label": "Keep the template"},
                      {"value": "2", "label": "Accept the supplier's wording"}]}
ASK_INPUT = {
    "correlation_id": "contract101",
    "description": "Contract review: a clause needs the owner's decision",
    "summary": "Clause 14 differs from the template",
    "details": "The supplier's draft limits liability to the contract value; the template names no limit.",
    "items": [CHOICE],
    "context": {"clause": 14},
    "screening": "both",
    "ttl": "2d",
    "turn": 2,
    "conversation": "0f8e7d6c5b4a39281706f5e4d3c2b1a0",
}
EXPIRES, E2D = expiry(NOW, 172800)


def question(graph="contract-review", node="ask", cid="contract101", qid=QID, now=NOW, ttl=172800, **fields):
    expires_at, e = expiry(now, ttl)
    message = {"spec": SPEC, "type": "question", "id": qid, "time": now, "graph_id": graph, "correlation_id": cid}
    if node:
        message["node"] = node
    message.update(fields)
    message["expires_at"] = expires_at
    message["resume"] = resume(graph, cid, qid, e)
    return message


def asked(message, notify_topic="notify-person", calls=None):
    shown = {k: v for k, v in message.items() if k != "resume"}
    result = {"question_id": message["id"], "expires_at": message["expires_at"], "question": shown,
              "notify_topic": notify_topic}
    if calls is not None:
        result["calls"] = calls
    return result


Q1 = question(turn=2, description=ASK_INPUT["description"], summary=ASK_INPUT["summary"],
              details=ASK_INPUT["details"], items=[CHOICE], context={"clause": 14}, screening="both",
              conversation=ASK_INPUT["conversation"])
YES_NO = {"id": "ok", "kind": "yes_no", "prompt": "Send the report?"}
Q2 = question(graph="daily-report", node="confirm", cid="report-7", ttl=3600, description="Daily report",
              summary="The report is ready to send", items=[YES_NO], screening="human")
CALLS = [
    {"id": "call_1", "name": "refund_order", "route": "v1.refund.order", "input": {"order": "A-17", "amount": 25},
     "wait": True},
    {"id": "call_2", "name": "ask_person", "input": {"question": "Which address is right?",
                                                     "options": ["Home", "Office"]}, "wait": True, "ask": True},
    {"id": "call_3", "name": "get_order", "route": "v1.get.order", "input": {"order": "A-17"}, "wait": False},
]
ITEMS_OF_CALLS = [
    {"id": "call_1", "kind": "yes_no", "prompt": "refund_order",
     "context": {"name": "refund_order", "route": "v1.refund.order", "input": {"order": "A-17", "amount": 25}}},
    {"id": "call_2", "kind": "choice", "prompt": "Which address is right?",
     "options": [{"value": "Home", "label": "Home"}, {"value": "Office", "label": "Office"}]},
]
Q3 = question(graph="order-assistant", node="ask", cid="order-55", turn=3, ttl=86400,
              description="Order assistant: the agent waits for a person", summary="A refund and a question wait",
              items=ITEMS_OF_CALLS, screening="human",
              context={"calls": [{"id": "call_3", "name": "get_order", "route": "v1.get.order",
                                  "input": {"order": "A-17"}}]})
WAITING = [{"id": "call_1", "ask": False}, {"id": "call_2", "ask": True}]
TEXT_ROW = [{"id": "call_9", "name": "ask_person", "input": {"question": "Who signs for the supplier?"},
             "wait": True, "ask": True}]
Q4 = question(graph="plan-assistant", node="ask", cid="plan-3", turn=1, ttl=600, description="Plan assistant",
              summary="The agent asks", screening="ai",
              items=[{"id": "call_9", "kind": "text", "prompt": "Who signs for the supplier?"}])
KIND_ROW = [{"id": "call_4", "name": "ask_person",
             "input": {"question": "Proceed?", "kind": "yes_no"}, "wait": True, "ask": True},
            {"id": "call_5", "name": "ask_person",
             "input": {"question": "Which plan?", "options": [{"value": "a", "label": "Plan A"},
                                                               {"value": "b", "label": "Plan B"}]},
             "wait": True, "ask": True}]
Q5 = question(graph="plan-assistant", node="ask", cid="plan-4", ttl=600, description="Plan assistant",
              summary="The agent asks twice", screening="human",
              context={"case": "plan-4"},
              items=[{"id": "call_4", "kind": "yes_no", "prompt": "Proceed?"},
                     {"id": "call_5", "kind": "choice", "prompt": "Which plan?",
                      "options": [{"value": "a", "label": "Plan A"}, {"value": "b", "label": "Plan B"}]}])
Q6 = question(graph="daily-report", node="confirm", cid="report-8", ttl=90, description="Daily report",
              summary="The report is ready to send", items=[YES_NO], screening="human")


def ask_case(name, headers, given, message=None, result=None, topic="ask-person", ids=(QID,), now=NOW,
             status=None, reason=None, settings=None, publisher="ok"):
    case = {"name": name, "now": now, "ids": list(ids), "headers": headers, "input": given}
    if settings:
        case["settings"] = settings
    if publisher != "ok":
        case["publisher"] = publisher
    if status:
        case["expect"] = {"status": status, "reason": reason}
    else:
        case["expect"] = {"published": [publish(topic, message)], "result": result}
    return case


def without(d, *names):
    return {k: v for k, v in d.items() if k not in names}


ask = [
    ask_case("a choice, with every optional field", GRAPH_HEADERS, ASK_INPUT, Q1, asked(Q1)),
    ask_case("the defaults: a person answers, and a time to live in seconds",
             {"x-graph-id": "daily-report", "x-node": "confirm"},
             {"correlation_id": "report-7", "description": "Daily report",
              "summary": "The report is ready to send", "items": [YES_NO], "ttl": 3600},
             Q2, asked(Q2)),
    ask_case("the loop's calls: a marked write, an ask row with options, and a call that does not wait",
             {"x-graph-id": "order-assistant", "x-node": "ask"},
             {"correlation_id": "order-55", "description": "Order assistant: the agent waits for a person",
              "summary": "A refund and a question wait", "calls": CALLS, "ttl": "1d", "turn": 3},
             Q3, asked(Q3, calls=WAITING)),
    ask_case("an ask row without options is a text, screened by the agent first",
             {"x-graph-id": "plan-assistant", "x-node": "ask"},
             {"correlation_id": "plan-3", "description": "Plan assistant", "summary": "The agent asks",
              "calls": TEXT_ROW, "ttl": "10m", "turn": 1, "screening": "ai"},
             Q4, asked(Q4, calls=[{"id": "call_9", "ask": True}])),
    ask_case("an ask row's own kind, options as objects, and the author's context kept",
             {"x-graph-id": "plan-assistant", "x-node": "ask"},
             {"correlation_id": "plan-4", "description": "Plan assistant", "summary": "The agent asks twice",
              "calls": KIND_ROW, "ttl": "600s", "context": {"case": "plan-4"}},
             Q5, asked(Q5, calls=[{"id": "call_4", "ask": True}, {"id": "call_5", "ask": True}])),
    ask_case("the node's own topics",
             {"x-graph-id": "daily-report", "x-node": "confirm"},
             {"correlation_id": "report-8", "description": "Daily report",
              "summary": "The report is ready to send", "items": [YES_NO], "ttl": "90",
              "topic": "reports-ask", "notify_topic": "reports-notify"},
             Q6, asked(Q6, notify_topic="reports-notify"), topic="reports-ask"),
    ask_case("an installation that renames its correlation header",
             {"x-graph-id": "daily-report", "x-node": "confirm"},
             {"correlation_id": "report-7", "description": "Daily report",
              "summary": "The report is ready to send", "items": [YES_NO], "ttl": 3600},
             {**Q2, "resume": resume("daily-report", "report-7", QID, expiry(NOW, 3600)[1], header="X-Case-Id")},
             asked(Q2), settings={"correlation_header": "X-Case-Id"}),
    # --- refused before anything is published
    ask_case("one iteration of the node's own for_each", {**GRAPH_HEADERS, "x-iteration-index": "0"}, ASK_INPUT,
             status=400, reason="ask.person does not run in a for_each iteration (node 'ask') - one question for "
                                "each suspension: put what must be answered into the items of one question"),
    ask_case("a subgraph that a parent's for_each runs", {**GRAPH_HEADERS, "x-iteration-index": "3"}, ASK_INPUT,
             status=400, reason="ask.person does not run in a for_each iteration (node 'ask') - one question for "
                                "each suspension: put what must be answered into the items of one question"),
    ask_case("no graph context", {}, ASK_INPUT, status=400,
             reason="ask.person is reached with graph.task - the x-graph-id header is missing"),
    ask_case("no correlation id", GRAPH_HEADERS, without(ASK_INPUT, "correlation_id"), status=400,
             reason="correlation_id is required"),
    ask_case("a blank summary", GRAPH_HEADERS, {**ASK_INPUT, "summary": "  "}, status=400,
             reason="summary is required"),
    ask_case("a description that is not text", GRAPH_HEADERS, {**ASK_INPUT, "description": 7}, status=400,
             reason="description must be text"),
    ask_case("items and calls together", GRAPH_HEADERS, {**ASK_INPUT, "calls": CALLS}, status=400,
             reason="give items or calls, not both"),
    ask_case("neither items nor calls", GRAPH_HEADERS, without(ASK_INPUT, "items"), status=400,
             reason="items or calls is required"),
    ask_case("an empty list of items", GRAPH_HEADERS, {**ASK_INPUT, "items": []}, status=400,
             reason="items must be a non-empty list"),
    ask_case("an item without a prompt", GRAPH_HEADERS, {**ASK_INPUT, "items": [{"id": "a1", "kind": "text"}]},
             status=400, reason="each item needs an id, a kind and a prompt"),
    ask_case("an item's id twice", GRAPH_HEADERS, {**ASK_INPUT, "items": [YES_NO, YES_NO]}, status=400,
             reason="item 'ok' is given twice"),
    ask_case("a kind that is not one of the three", GRAPH_HEADERS,
             {**ASK_INPUT, "items": [{"id": "a1", "kind": "multi", "prompt": "Pick"}]}, status=400,
             reason="item 'a1' has kind 'multi' - a kind is yes_no, choice or text"),
    ask_case("a choice without options", GRAPH_HEADERS,
             {**ASK_INPUT, "items": [{"id": "a1", "kind": "choice", "prompt": "Pick"}]}, status=400,
             reason="item 'a1' is a choice and needs options, each with a value and a label"),
    ask_case("an option without a label", GRAPH_HEADERS,
             {**ASK_INPUT, "items": [{"id": "a1", "kind": "choice", "prompt": "Pick", "options": [{"value": "1"}]}]},
             status=400, reason="item 'a1' is a choice and needs options, each with a value and a label"),
    ask_case("an option's value twice", GRAPH_HEADERS,
             {**ASK_INPUT, "items": [{"id": "a1", "kind": "choice", "prompt": "Pick",
                                      "options": [{"value": "1", "label": "One"}, {"value": "1", "label": "Uno"}]}]},
             status=400, reason="option '1' of item 'a1' is given twice"),
    ask_case("options on a text", GRAPH_HEADERS,
             {**ASK_INPUT, "items": [{"id": "a1", "kind": "text", "prompt": "Say",
                                      "options": [{"value": "1", "label": "One"}]}]},
             status=400, reason="item 'a1' takes no options - only a choice has them"),
    ask_case("calls of which none waits", GRAPH_HEADERS,
             {**without(ASK_INPUT, "items"), "calls": [CALLS[2]]}, status=400,
             reason="no call waits for a person"),
    ask_case("calls that are not the loop's", GRAPH_HEADERS, {**without(ASK_INPUT, "items"), "calls": [{"x": 1}]},
             status=400, reason="each call needs an id and a name"),
    ask_case("a screening that is not one of the three", GRAPH_HEADERS, {**ASK_INPUT, "screening": "nobody"},
             status=400, reason="screening is human, ai or both"),
    ask_case("no time to live", GRAPH_HEADERS, without(ASK_INPUT, "ttl"), status=400, reason="ttl is required"),
    ask_case("a time to live of zero", GRAPH_HEADERS, {**ASK_INPUT, "ttl": "0s"}, status=400,
             reason="ttl '0s' is not a time to live - use seconds or a number with s, m, h or d"),
    ask_case("a time to live that is no number", GRAPH_HEADERS, {**ASK_INPUT, "ttl": "soon"}, status=400,
             reason="ttl 'soon' is not a time to live - use seconds or a number with s, m, h or d"),
    ask_case("a turn below zero", GRAPH_HEADERS, {**ASK_INPUT, "turn": -1}, status=400,
             reason="turn must be a whole number from 0"),
    ask_case("a context that is not an object", GRAPH_HEADERS, {**ASK_INPUT, "context": "clause 14"}, status=400,
             reason="context must be an object"),
    # --- the installation
    ask_case("no signing text is configured", GRAPH_HEADERS, ASK_INPUT, status=500,
             reason="ask.token.key is not set", settings={"token_key": ""}),
    ask_case("a resume URL that holds a user id and a password", GRAPH_HEADERS, ASK_INPUT, status=500,
             reason="ask.resume.url must not hold a user id and a password",
             settings={"resume_url": URL_WITH_USER_AND_PASSWORD}),
    ask_case("the publisher fails", GRAPH_HEADERS, ASK_INPUT, status=503,
             reason="the question could not be published to topic 'ask-person'", publisher="fails"),
]

# --- ask.answer -------------------------------------------------------------------------------

LATER = "2026-12-22T08:02:11.482Z"
# a question of a short time to live is answered inside it
SOON = "2026-12-22T07:31:05.250Z"
JANE = {"kind": "human", "id": "jane.doe", "via": "inbox-dashboard"}
PILOT = {"kind": "ai", "id": "autopilot", "via": "simple-inbox"}
ANSWER_HEADERS = {"x-graph-id": "contract-review", "x-node": "answer"}


def shown(message):
    return {k: v for k, v in message.items() if k != "resume"}


def token_of(message, key=CURRENT):
    return issue({"g": message["graph_id"], "c": message["correlation_id"], "q": message["id"],
                  "e": seconds_of(message["expires_at"].replace("Z", ".000Z"))}, key)


def answer_message(q, node, answers, by, now=LATER, aid=AID):
    message = {"spec": SPEC, "type": "answer", "id": aid, "time": now, "graph_id": q["graph_id"],
               "correlation_id": q["correlation_id"], "node": node}
    if "turn" in q:
        message["turn"] = q["turn"]
    message.update({"question_id": q["id"], "answers": answers, "answered_by": by})
    return message


def answer_case(name, q, given, headers=None, answers=None, by=None, decisions=None, status=None, reason=None,
                topic="notify-person", now=LATER, settings=None, publisher="ok", accepted=True):
    headers = headers or {"x-graph-id": q["graph_id"], "x-node": "answer"}
    case = {"name": name, "now": now, "ids": [AID], "headers": headers, "input": given}
    if settings:
        case["settings"] = settings
    if publisher != "ok":
        case["publisher"] = publisher
    if status:
        case["expect"] = {"status": status, "reason": reason}
    elif not accepted:
        case["expect"] = {"published": [], "result": {"accepted": False}}
    else:
        result = {"accepted": True, "question_id": q["id"], "answers": answers, "answered_by": by,
                  "answered_at": now}
        if decisions is not None:
            result["decisions"] = decisions
        case["expect"] = {"published": [publish(topic, answer_message(q, headers.get("x-node"), answers, by, now))],
                          "result": result}
    return case


def reply(q, answers, by=JANE, token=None, **more):
    given = {"question": shown(q), "correlation_id": q["correlation_id"],
             "token": token if token is not None else token_of(q), "answers": answers, "answered_by": by}
    given.update(more)
    return given


A1 = [{"id": "a1", "value": "2", "note": "Agreed with legal"}]
A3 = [{"id": "call_1", "value": True, "note": "Within the limit"}, {"id": "call_2", "value": "Office"}]
D3 = [{"id": "call_1", "approved": True, "note": "[jane.doe at 2026-12-22T08:02:11.482Z] Within the limit"},
      {"id": "call_2", "answer": "Office"}]
AFTER_EXPIRY = "2026-12-24T07:30:21.000Z"
# the expiry is a second: a reply in that second is in time, and one a millisecond later is not
AT_EXPIRY = "2026-12-24T07:30:20.000Z"
JUST_AFTER_EXPIRY = "2026-12-24T07:30:20.001Z"

answer = [
    answer_case("a request without a token is not a reply",
                Q1, {"question": shown(Q1), "correlation_id": "contract101"}, accepted=False),
    answer_case("a blank token is no token",
                Q1, {"question": shown(Q1), "correlation_id": "contract101", "token": " ", "answers": A1,
                     "answered_by": JANE}, accepted=False),
    answer_case("a choice, answered by a person", Q1, reply(Q1, A1), answers=A1, by=JANE),
    answer_case("a question screened both, answered by the agent", Q1, reply(Q1, [{"id": "a1", "value": "1"}], PILOT),
                answers=[{"id": "a1", "value": "1"}], by=PILOT),
    answer_case("a token signed with the previous text", Q1, reply(Q1, A1, token=token_of(Q1, PREVIOUS)),
                answers=A1, by=JANE),
    answer_case("a reply in the second of the expiry is in time", Q1, reply(Q1, A1), answers=A1, by=JANE,
                now=AT_EXPIRY),
    answer_case("the loop's calls: decisions in the shape llm.run takes, in the order of the calls",
                Q3, reply(Q3, list(reversed(A3)), calls=WAITING), answers=A3, by=JANE, decisions=D3),
    answer_case("a write that is declined without a note carries who decided and when",
                Q3, reply(Q3, [{"id": "call_1", "value": False}, {"id": "call_2", "value": "Home"}], calls=WAITING),
                answers=[{"id": "call_1", "value": False}, {"id": "call_2", "value": "Home"}], by=JANE,
                decisions=[{"id": "call_1", "approved": False, "note": "[jane.doe at 2026-12-22T08:02:11.482Z]"},
                           {"id": "call_2", "answer": "Home"}]),
    answer_case("a text, answered by the agent that screens first",
                Q4, reply(Q4, [{"id": "call_9", "value": "The managing director"}], PILOT,
                          calls=[{"id": "call_9", "ask": True}]),
                answers=[{"id": "call_9", "value": "The managing director"}], by=PILOT,
                decisions=[{"id": "call_9", "answer": "The managing director"}], now=SOON),
    answer_case("the node's own notify topic", Q6,
                reply(Q6, [{"id": "ok", "value": True}], notify_topic="reports-notify"),
                answers=[{"id": "ok", "value": True}], by=JANE, topic="reports-notify", now=SOON),
    # --- refused, in the order of the checks
    answer_case("a token that is not one", Q1, reply(Q1, A1, token="hello"), status=401,
                reason="the token is malformed"),
    answer_case("a token of another installation", Q1, reply(Q1, A1, token=token_of(Q1, OTHER)), status=401,
                reason="the token's signature is invalid"),
    answer_case("a token of another graph", Q1, reply(Q1, A1),
                headers={"x-graph-id": "daily-report", "x-node": "answer"},
                status=401, reason="the token is for another graph or transaction"),
    answer_case("a token of another transaction", Q1, {**reply(Q1, A1), "correlation_id": "contract102"}, status=401,
                reason="the token is for another graph or transaction"),
    answer_case("a token past its expiry", Q1, reply(Q1, A1), now=AFTER_EXPIRY, status=410,
                reason="the token has expired"),
    answer_case("a token one millisecond past its expiry", Q1, reply(Q1, A1), now=JUST_AFTER_EXPIRY, status=410,
                reason="the token has expired"),
    answer_case("an expired token is refused before its answers are read", Q1, reply(Q1, [{"id": "zz", "value": 1}]),
                now=AFTER_EXPIRY, status=410, reason="the token has expired"),
    answer_case("a token of an earlier question of this transaction",
                Q1, reply(Q1, A1, token=issue({"g": "contract-review", "c": "contract101",
                                               "q": "00000000000000000000000000000abc", "e": E2D}, CURRENT)),
                status=409, reason="the token is for another question of this transaction"),
    answer_case("a valid token and no question in the model",
                Q1, {"correlation_id": "contract101", "token": token_of(Q1), "answers": A1, "answered_by": JANE},
                status=409, reason="the token is for another question of this transaction"),
    answer_case("an agent answers a question screened for a person", Q2,
                reply(Q2, [{"id": "ok", "value": True}], PILOT),
                status=403, reason="an answer of kind ai is refused for a question screened human"),
    answer_case("nobody is named", Q1, without(reply(Q1, A1), "answered_by"), status=400,
                reason="answered_by needs a kind (human or ai), an id and a via"),
    answer_case("a kind that is neither", Q1, reply(Q1, A1, {"kind": "bot", "id": "x", "via": "y"}), status=400,
                reason="answered_by needs a kind (human or ai), an id and a via"),
    answer_case("no answers", Q1, without(reply(Q1, A1), "answers"), status=400,
                reason="answers must be a list with one entry for each item"),
    answer_case("an answer without an id", Q1, reply(Q1, [{"value": "2"}]), status=400,
                reason="each answer needs the id of its item"),
    answer_case("an answer for no item", Q1, reply(Q1, A1 + [{"id": "a9", "value": "2"}]), status=400,
                reason="'a9' is not an item of the question"),
    answer_case("an item answered twice", Q1, reply(Q1, A1 + A1), status=400, reason="item 'a1' is answered twice"),
    answer_case("an item left out", Q3, reply(Q3, [A3[0]], calls=WAITING), status=400,
                reason="item 'call_2' is not answered"),
    answer_case("a yes or no answered with text", Q2, reply(Q2, [{"id": "ok", "value": "yes"}]), status=400,
                reason="item 'ok' takes true or false"),
    answer_case("a choice answered with a label", Q1, reply(Q1, [{"id": "a1", "value": "Keep the template"}]),
                status=400, reason="item 'a1' takes the value of one of its options"),
    answer_case("a text answered with a number", Q4, reply(Q4, [{"id": "call_9", "value": 7}]), status=400,
                reason="item 'call_9' takes text", now=SOON),
    answer_case("a note that is not text", Q1, reply(Q1, [{"id": "a1", "value": "2", "note": 5}]), status=400,
                reason="the note of item 'a1' must be text"),
    answer_case("the publisher fails, and the question stays open", Q1, reply(Q1, A1), status=503,
                reason="the answer could not be published to topic 'notify-person'", publisher="fails"),
    answer_case("no signing text is configured", Q1, reply(Q1, A1), status=500, reason="ask.token.key is not set",
                settings={"token_key": "", "previous_key": ""}),
]

# --- notify.person ----------------------------------------------------------------------------

NOTE_TIME = "2026-12-22T08:02:40.120Z"


def notify_case(name, headers, given, message=None, topic="notify-person", status=None, reason=None,
                publisher="ok"):
    case = {"name": name, "now": NOTE_TIME, "ids": [NID], "headers": headers, "input": given}
    if publisher != "ok":
        case["publisher"] = publisher
    if status:
        case["expect"] = {"status": status, "reason": reason}
    else:
        case["expect"] = {"published": [publish(topic, message)], "result": {"id": NID, "time": NOTE_TIME}}
    return case


REPORT_HEADERS = {"x-graph-id": "contract-review", "x-node": "report"}
N1 = {"spec": SPEC, "type": "notification", "id": NID, "time": NOTE_TIME, "graph_id": "contract-review",
      "correlation_id": "contract101", "node": "report",
      "summary": "The contract was sent back to the supplier with the accepted wording"}
N2 = {**N1, "turn": 2, "details": "Clause 14 follows the supplier's draft. Nothing further is needed from you.",
      "question_id": QID}
notify = [
    notify_case("a notification", REPORT_HEADERS, {"correlation_id": "contract101", "summary": N1["summary"]}, N1),
    notify_case("with the question it follows, on the node's own topic", REPORT_HEADERS,
                {"correlation_id": "contract101", "summary": N1["summary"], "details": N2["details"], "turn": 2,
                 "question_id": QID, "topic": "reports-notify"}, N2, topic="reports-notify"),
    notify_case("no summary", REPORT_HEADERS, {"correlation_id": "contract101"}, status=400,
                reason="summary is required"),
    notify_case("no graph context", {}, {"correlation_id": "contract101", "summary": "Done"}, status=400,
                reason="notify.person is reached with graph.task - the x-graph-id header is missing"),
    notify_case("the publisher fails", REPORT_HEADERS, {"correlation_id": "contract101", "summary": "Done"},
                status=503, reason="the notification could not be published to topic 'notify-person'",
                publisher="fails"),
]

# --- what a consumer does with a message ------------------------------------------------------

A_MESSAGE = answer_message(Q1, "answer", A1, JANE)
# a comment is a gateway's message: its time is the gateway's own, and it names no node
C1 = {"spec": SPEC, "type": "comment", "id": "3d9c1b7e2a5f48c06e1d4b8a9f0c7e25", "time": "2026-12-22T07:41:00.000Z",
      "graph_id": "contract-review", "correlation_id": "contract101", "question_id": QID,
      "text": "@human the knowledge base holds no earlier decision on a liability limit", "by": PILOT,
      "refer_to": "human"}
consume = [
    {"name": "a question", "message": Q1, "expect": "accept"},
    {"name": "an answer", "message": A_MESSAGE, "expect": "accept"},
    {"name": "a notification", "message": N2, "expect": "accept"},
    {"name": "a field that the consumer does not know is ignored", "message": {**N1, "priority": "high"},
     "expect": "accept"},
    {"name": "a comment", "message": C1, "expect": "accept"},
    {"name": "a comment that asks nobody to follow up", "message": without(C1, "refer_to"), "expect": "accept"},
    {"name": "a type that the consumer does not know is ignored", "message": {**N1, "type": "reminder"},
     "expect": "ignore"},
    {"name": "another major version is refused", "message": {**Q1, "spec": "ask-person/2"}, "expect": "refuse",
     "reason": "ask-person/2 is not a version this consumer reads"},
    {"name": "a message of another format is refused", "message": {**N1, "spec": "cloudevents/1.0"},
     "expect": "refuse", "reason": "cloudevents/1.0 is not a version this consumer reads"},
    {"name": "no spec", "message": without(N1, "spec"), "expect": "refuse", "reason": "the message names no spec"},
    {"name": "a question without its resume link", "message": without(Q1, "resume"), "expect": "refuse",
     "reason": "a question needs resume"},
    {"name": "a question without items", "message": without(Q1, "items"), "expect": "refuse",
     "reason": "a question needs items"},
    {"name": "an answer that names no question", "message": without(A_MESSAGE, "question_id"), "expect": "refuse",
     "reason": "an answer needs question_id"},
    {"name": "a notification without a summary", "message": without(N1, "summary"), "expect": "refuse",
     "reason": "a notification needs summary"},
    {"name": "a comment that names no question", "message": without(C1, "question_id"), "expect": "refuse",
     "reason": "a comment needs question_id"},
    {"name": "a comment without a text", "message": without(C1, "text"), "expect": "refuse",
     "reason": "a comment needs text"},
    {"name": "a comment that does not say who wrote it", "message": without(C1, "by"), "expect": "refuse",
     "reason": "a comment needs by"},
    {"name": "a message without an id", "message": without(N1, "id"), "expect": "refuse",
     "reason": "a notification needs id"},
]

vectors = {
    "spec": SPEC,
    "about": "The contract of RFC-0022 as cases: the resume token, the three functions of the engine's extension "
             "and what a consumer does with a message - a question, an answer, a notification or a gateway's "
             "comment. Each implementation runs every case that applies to it. "
             "The signing texts are fixtures and sign nothing else.",
    "settings": SETTINGS,
    "token": token,
    "ask": {"about": "ask.person: the request's headers and input, the ids it draws in order and the time; then "
                     "what it publishes and returns, or the status and reason of its refusal. A case may replace "
                     "a setting, and a publisher that fails answers no publish.",
            "cases": ask},
    "answer": {"about": "ask.answer, in the same form. The checks run in a fixed order: the signature, the graph "
                        "and the transaction, the expiry, the question, who answered, the screening, the answers.",
               "cases": answer},
    "notify": {"about": "notify.person, in the same form.", "cases": notify},
    "consume": {"about": "What a consumer of the two topics does with a message: accept it, ignore it, or refuse "
                         "it with a reason.", "cases": consume},
}
text = json.dumps(vectors, indent=2, ensure_ascii=False) + "\n"
counts = (f"token {len(token['issue'])}+{len(token['verify'])}, ask {len(ask)}, answer {len(answer)}, "
          f"notify {len(notify)}, consume {len(consume)}")
if CHECK:
    if OUT.read_text(encoding="utf-8") != text:
        sys.exit(f"{OUT} is not what this script writes ({counts}) - run it without --check and read the diff")
    print(f"{OUT} is what this script writes ({counts})")
else:
    OUT.write_text(text, encoding="utf-8")
    print(f"{counts} -> {OUT}")
