#!/usr/bin/env python3
"""Writes simple-inbox-vectors.json: what the Simple inbox of RFC-0022 writes into its folder, as cases.

The Simple inbox is a gateway of the ask-a-person protocol that keeps no store: a question becomes a Markdown
file of `curl` commands, an answer marks that file, a notification becomes a file of its own. The Java module
`extensions/simple-inbox` and its twin in the Rust port run these cases. This script is part of neither: it is a
second implementation of the page, of the file names and of what the folder holds after a run of messages, so
that a case states what the gateway is to write and not what one runtime does.

Usage, from the project root (standard library only):

    python3 scripts/generate-simple-inbox-vectors.py            # rewrite the vector file
    python3 scripts/generate-simple-inbox-vectors.py --check    # exit 1 when the file is not what this writes
    python3 scripts/generate-simple-inbox-vectors.py <path>     # another copy of the file, with or without --check

To add or change a case, edit the list below, run the script and then the module's tests
(`mvn test -f extensions/simple-inbox/pom.xml`). The file is copied byte for byte to the Rust port.

- A case is a run in an empty folder: its steps in order, each with what the step answers, and the files that
  the folder holds afterwards. A step is a message at a time of the clock, a sweep, a restart of the
  application, or what a person does to a file by hand.
- The resume token of a case is a placeholder word. The inbox does not read a token: it copies it.
- Times are ISO text and never epoch milliseconds, so that no case holds a long run of digits, which a commit
  guard reads as a card number.
"""
import json
import re
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

VECTOR_FILE = "extensions/simple-inbox/src/test/resources/vectors/simple-inbox-vectors.json"
ARGS = [arg for arg in sys.argv[1:] if arg != "--check"]
CHECK = "--check" in sys.argv[1:]
if len(ARGS) > 1 or any(arg.startswith("-") for arg in ARGS):
    sys.exit("usage: generate-simple-inbox-vectors.py [--check] [path of the vector file]")
OUT = Path(ARGS[0]) if ARGS else Path(__file__).resolve().parent.parent / VECTOR_FILE

SPEC = "ask-person/1"
UTC = timezone.utc
VIA = "simple-inbox"
KEPT_MOST = 1000
COMMON = ["id", "time", "graph_id", "correlation_id"]
NEEDS = {
    "question": ["description", "summary", "items", "screening", "expires_at", "resume"],
    "answer": ["question_id", "answers", "answered_by"],
    "notification": ["summary"],
}
KINDS = ("yes_no", "choice", "text")
METHODS = ("POST", "PUT", "PATCH")
HEX32 = re.compile(r"[0-9a-f]{32}")
ISO_TIME = re.compile(
    r"(\d{4})-(\d\d)-(\d\d)T(\d\d):(\d\d)(?::(\d\d)(?:\.(\d{1,9}))?)?(?:Z|([+-])(\d\d):(\d\d))", re.ASCII)
LOCAL_TIME = re.compile(r"(\d{4})-(\d\d)-(\d\d) (\d\d):(\d\d):(\d\d) ([+-])(\d\d):(\d\d)", re.ASCII)
# what is taken for white space where a text must fit on one line: every control character and the space
BLANKS = "".join(chr(c) for c in range(0x21)) + "\x7f"
# the white space that is taken off a text to see whether it says something: the 24 characters that the Inbox
# dashboard of the language packs takes off, so that the two gateways refuse the same messages
SPACES = "\t\n\x0b\x0c\r \xa0\u1680" + "".join(map(chr, range(0x2000, 0x200B))) + "\u2028\u2029\u202f\u205f\u3000"
COMMENT_HINT = ("Add a comment as a line of its own: `- YYYY-MM-DD HH:MM name: text`. Begin the text with `@ai` or "
                "`@human` to hand the question over.")


class Refused(Exception):
    """A message that the inbox cannot write: status 400 and the reason."""


# ---------------------------------------------------------------------------------------------------------------
# reading a message
# ---------------------------------------------------------------------------------------------------------------

def said(value):
    return isinstance(value, str) and value.strip(SPACES) != ""


def parse_iso(text):
    """An ISO-8601 time with Z or an offset as a UTC instant to the millisecond, or None: the reader of the
    language packs' Inbox dashboard, so that the two gateways refuse the same messages."""
    match = ISO_TIME.fullmatch(text) if isinstance(text, str) else None
    if match is None:
        return None
    year, month, day, hour, minute = (int(part) for part in match.group(1, 2, 3, 4, 5))
    second, fraction, sign = match.group(6, 7, 8)
    offset_hours, offset_minutes = (int(part or 0) for part in match.group(9, 10))
    if offset_hours > 23 or offset_minutes > 59:
        return None
    offset = timedelta(hours=offset_hours, minutes=offset_minutes)
    millisecond = int((fraction or "").ljust(3, "0")[:3])
    try:
        written = datetime(year, month, day, hour, minute, int(second or 0), millisecond * 1000, tzinfo=UTC)
        return written + offset if sign == "-" else written - offset
    except (ValueError, OverflowError):
        return None


def one_line_text(value):
    return isinstance(value, str) and not any(c < " " or c == "\x7f" for c in value)


def check_resume(resume):
    if not isinstance(resume, dict):
        raise Refused("resume must be a map with a method, a url and headers")
    method = resume.get("method")
    if not isinstance(method, str) or method.upper() not in METHODS:
        raise Refused("resume.method must be POST, PUT or PATCH")
    url = resume.get("url")
    if (not isinstance(url, str) or not url.startswith(("http://", "https://")) or " " in url
            or not one_line_text(url)):
        raise Refused("resume.url must be an http or https URL")
    headers = resume.get("headers")
    if not isinstance(headers, dict) or not all(isinstance(value, str) for value in headers.values()):
        raise Refused("resume.headers must be a map of text")
    if not all(said(name) and one_line_text(name) and one_line_text(value) for name, value in headers.items()):
        raise Refused("resume.headers must be a map of one-line text")


def check_items(items):
    if not isinstance(items, list) or not items:
        raise Refused("items must be a list with at least one item")
    for item in items:
        if (not isinstance(item, dict) or not said(item.get("id")) or not said(item.get("prompt"))
                or not isinstance(item.get("kind"), str)):
            raise Refused("each item needs an id, a kind and a prompt")
        ident, kind = item["id"], item["kind"]
        if kind not in KINDS:
            raise Refused(f"item '{ident}' has kind '{kind}' - a kind is yes_no, choice or text")
        if kind == "choice":
            options = item.get("options")
            if (not isinstance(options, list) or not options or not all(
                    isinstance(option, dict) and said(option.get("value")) and said(option.get("label"))
                    for option in options)):
                raise Refused(f"item '{ident}' is a choice and needs options, each with a value and a label")


def read(message):
    """The type of a message that the inbox writes, or None for one it ignores."""
    if not isinstance(message, dict):
        raise Refused("the message is not a JSON object")
    spec = message.get("spec")
    if not said(spec):
        raise Refused("the message names no spec")
    if spec != SPEC:
        raise Refused(f"{spec} is not a version this consumer reads")
    kind = message.get("type")
    if not isinstance(kind, str) or kind not in NEEDS:
        return None
    for field in COMMON + NEEDS[kind]:
        if message.get(field) is None:
            raise Refused(f"{'an' if kind == 'answer' else 'a'} {kind} needs {field}")
    if not isinstance(message["id"], str) or not HEX32.fullmatch(message["id"]):
        raise Refused("id must be 32 hexadecimal characters")
    if parse_iso(message["time"]) is None:
        raise Refused("time must be an ISO-8601 time")
    for name in ("graph_id", "correlation_id"):
        if not said(message[name]):
            raise Refused(f"{name} must be a text that is not blank")
    if kind == "question":
        for name in ("description", "summary", "screening"):
            if not said(message[name]):
                raise Refused(f"{name} must be a text that is not blank")
        check_items(message["items"])
        if parse_iso(message["expires_at"]) is None:
            raise Refused("expires_at must be an ISO-8601 time")
        check_resume(message["resume"])
    elif kind == "answer":
        if not isinstance(message["question_id"], str) or not HEX32.fullmatch(message["question_id"]):
            raise Refused("question_id must be 32 hexadecimal characters")
        if not isinstance(message["answers"], list):
            raise Refused("answers must be a list")
        if not isinstance(message["answered_by"], dict):
            raise Refused("answered_by must be a map")
    else:
        if not said(message["summary"]):
            raise Refused("summary must be a text that is not blank")
        follows = message.get("question_id")
        if follows is not None and not (isinstance(follows, str) and HEX32.fullmatch(follows)):
            raise Refused("question_id must be 32 hexadecimal characters")
    return kind


# ---------------------------------------------------------------------------------------------------------------
# the page
# ---------------------------------------------------------------------------------------------------------------

def one_line(text):
    return re.sub(r"[\x00-\x20\x7f]+", " ", text).strip(" ")


def heading(text):
    return one_line(text) or "(none)"


def code(text):
    return one_line(text).replace("`", "'")


def word(value):
    return (code(value) if isinstance(value, str) else "") or "unknown"


def para(text):
    return re.sub(r"\r\n?", "\n", text).strip(BLANKS)


def shown(value):
    """True for a text that a page shows as a paragraph: there is something left of it as one."""
    return isinstance(value, str) and para(value) != ""


def utf16(text):
    """The order of two texts in both engines: by their UTF-16 code units, as Java compares strings."""
    return text.encode("utf-16-be")


def ordered(value):
    if isinstance(value, dict):
        return {key: ordered(value[key]) for key in sorted(value, key=utf16)}
    return [ordered(item) for item in value] if isinstance(value, list) else value


def offset_text(zone):
    minutes = int(zone.utcoffset(None).total_seconds()) // 60
    sign = "-" if minutes < 0 else "+"
    return f"{sign}{abs(minutes) // 60:02d}:{abs(minutes) % 60:02d}"


def local(moment, zone):
    there = moment.astimezone(zone)
    return (f"{there.year:04d}-{there.month:02d}-{there.day:02d} "
            f"{there.hour:02d}:{there.minute:02d}:{there.second:02d} {offset_text(zone)}")


def parse_local(text):
    match = LOCAL_TIME.fullmatch(text)
    if match is None:
        return None
    year, month, day, hour, minute, second = (int(part) for part in match.group(1, 2, 3, 4, 5, 6))
    offset = timedelta(hours=int(match.group(8)), minutes=int(match.group(9)))
    try:
        written = datetime(year, month, day, hour, minute, second, tzinfo=UTC)
        return written + offset if match.group(7) == "-" else written - offset
    except (ValueError, OverflowError):
        return None


def stamp(moment, zone):
    there = moment.astimezone(zone)
    return (f"{there.year:04d}{there.month:02d}{there.day:02d}-"
            f"{there.hour:02d}{there.minute:02d}{there.second:02d}-{there.microsecond // 1000:03d}")


def jstr(text):
    return json.dumps(text, ensure_ascii=False)


def pretty(value):
    return json.dumps(ordered(value), indent=2, ensure_ascii=False)


def quoted(text):
    """A word of a POSIX shell: single quotes, and a single quote inside as '\\''."""
    return "'" + text.replace("'", "'\\''") + "'"


def facts(lead, context):
    if not isinstance(context, dict) or not context:
        return []
    return [lead, "", "```json", *pretty(context).split("\n"), "```", ""]


def command(resume, values):
    answers = ",".join(f'{{"id":{jstr(ident)},"value":{value}}}' for ident, value in values)
    payload = (f'{{"answers":[{answers}],'
               f'"answered_by":{{"kind":"human","id":"YOUR-ID","via":{jstr(VIA)}}}}}')
    lines = [f"curl -s -X {resume['method'].upper()} {quoted(resume['url'])} "
             f"-H 'content-type: application/json' \\"]
    for name in sorted(resume["headers"], key=utf16):
        lines.append(f"  -H {quoted(name + ': ' + resume['headers'][name])} \\")
    lines.append(f"  -d {quoted(payload)}")
    return ["```bash", *lines, "```", ""]


def one_item(item, resume):
    lines = [f"## {heading(item['prompt'])}", "", *facts("Facts of this item:", item.get("context"))]
    if item["kind"] == "yes_no":
        for label, value in (("Yes", "true"), ("No", "false")):
            lines += [f"{label}:", "", *command(resume, [(item["id"], value)])]
    elif item["kind"] == "choice":
        for option in item["options"]:
            lines += [f"{heading(option['label'])}:", "", *command(resume, [(item["id"], jstr(option["value"]))])]
    else:
        lines += ["Replace `YOUR-TEXT` with the answer:", "", *command(resume, [(item["id"], jstr("YOUR-TEXT"))])]
    return lines


def several_items(items, resume):
    lines, values = [], []
    for item in items:
        lines += [f"## {heading(item['prompt'])}", "", *facts("Facts of this item:", item.get("context"))]
        ident = code(item["id"])
        if item["kind"] == "yes_no":
            lines += [f"Item `{ident}`: answer `true` or `false`.", ""]
            values.append((item["id"], "TRUE-OR-FALSE"))
        elif item["kind"] == "choice":
            lines += [f"Item `{ident}`: answer with the value of one option.", ""]
            lines += [f"- `{code(option['value'])}` - {heading(option['label'])}" for option in item["options"]]
            lines.append("")
            values.append((item["id"], jstr("OPTION-VALUE")))
        else:
            lines += [f"Item `{ident}`: answer with a text.", ""]
            values.append((item["id"], jstr("YOUR-TEXT")))
    lines += ["## Reply", "", "One reply answers every item. Replace each placeholder, then run the command:", ""]
    return lines + command(resume, values)


def answered_line(answer, zone):
    by = answer["answered_by"]
    return (f"- Answered by `{word(by.get('id'))}` ({word(by.get('kind'))}) through `{word(by.get('via'))}` "
            f"at {local(parse_iso(answer['time']), zone)}")


def question_page(message, state, answer, zone):
    lines = [
        f"# {heading(message['summary'])}", "",
        f"- Question `{message['id']}` of graph `{code(message['graph_id'])}`, "
        f"case `{code(message['correlation_id'])}`",
        f"- Screening: `{code(message['screening'])}` - Expires: {local(parse_iso(message['expires_at']), zone)} "
        f"- State: {state}",
    ]
    if answer is not None:
        lines.append(answered_line(answer, zone))
    lines += ["", para(message["description"]), ""]
    if shown(message.get("details")):
        lines += [para(message["details"]), ""]
    lines += facts("## Facts", message.get("context"))
    items = message["items"]
    lines += one_item(items[0], message["resume"]) if len(items) == 1 else several_items(items, message["resume"])
    lines += ["## Comments", "", COMMENT_HINT]
    return "\n".join(lines) + "\n"


def notification_page(message, zone):
    sent = f"- Sent: {local(parse_iso(message['time']), zone)}"
    if message.get("question_id") is not None:
        sent += f" - Follows question `{message['question_id']}`"
    lines = [
        f"# {heading(message['summary'])}", "",
        f"- Notification `{message['id']}` of graph `{code(message['graph_id'])}`, "
        f"case `{code(message['correlation_id'])}`",
        sent,
    ]
    if shown(message.get("details")):
        lines += ["", para(message["details"])]
    return "\n".join(lines) + "\n"


def file_name(message, zone, suffix, taken):
    graph = re.sub(r"[^A-Za-z0-9_-]", "-", message["graph_id"])[:80]
    base = f"{stamp(parse_iso(message['time']), zone)}-{graph}{suffix}"
    name, counter = f"{base}.md", 1
    while name in taken:
        counter += 1
        name = f"{base}-{counter}.md"
    return name


# ---------------------------------------------------------------------------------------------------------------
# the folder
# ---------------------------------------------------------------------------------------------------------------

def header_of(text):
    """What the first lines of a file say: (kind, id, state, expiry, where the state begins) or None for a file
    that the inbox did not write. A question whose state line a person changed has the state None."""
    lines = text.split("\n")
    if len(lines) < 4:
        return None
    for kind in ("Question", "Notification"):
        lead = f"- {kind} `"
        ident = lines[2][len(lead):len(lead) + 32]
        if lines[2].startswith(lead) and HEX32.fullmatch(ident) and lines[2][len(lead) + 32:].startswith("` of graph "):
            if kind == "Notification":
                return kind, ident, None, None, -1
            at = lines[3].rfind(" - State: ")
            state = lines[3][at + 10:] if at >= 0 else None
            if not lines[3].startswith("- Screening: ") or state not in ("open", "answered", "expired"):
                return kind, ident, None, None, -1
            begins = lines[3].rfind(" - Expires: ", 0, at)
            expiry = parse_local(lines[3][begins + 12:at]) if begins >= 0 else None
            return kind, ident, state, expiry, at
    return None


class Inbox:
    """The application over a folder: what it remembers lasts until it is restarted."""

    def __init__(self, files, zone):
        self.files = files
        self.zone = zone
        self.kept = {}
        self.known = {}
        for name in sorted(files):
            header = header_of(files[name])
            if name.endswith(".md") and header is not None:
                self.known.setdefault(header[1], name)

    def find(self, ident):
        name = self.known.get(ident)
        if name is not None and name not in self.files:
            del self.known[ident]
            return None
        return name

    def intake(self, message, now):
        kind = read(message)
        if kind is None:
            return "ignored", None
        if kind == "answer":
            return self.answer(message)
        name = self.find(message["id"])
        if name is not None:
            return "unchanged", name
        if kind == "notification":
            name = file_name(message, self.zone, "-notification", self.files)
            self.files[name] = notification_page(message, self.zone)
        else:
            answer = self.kept.pop(message["id"], None)
            expired = parse_iso(message["expires_at"]) < now
            state = "answered" if answer is not None else "expired" if expired else "open"
            name = file_name(message, self.zone, "", self.files)
            self.files[name] = question_page(message, state, answer, self.zone)
        self.known[message["id"]] = name
        return "written", name

    def answer(self, message):
        name = self.find(message["question_id"])
        if name is None:
            if message["question_id"] not in self.kept:
                if len(self.kept) >= KEPT_MOST:
                    del self.kept[next(iter(self.kept))]
                self.kept[message["question_id"]] = message
            return "kept", None
        header = header_of(self.files[name])
        if header is None or header[1] != message["question_id"] or header[2] not in ("open", "expired"):
            return "unchanged", name
        lines = self.files[name].split("\n")
        lines[3] = lines[3][:header[4]] + " - State: answered"
        lines.insert(4, answered_line(message, self.zone))
        self.files[name] = "\n".join(lines)
        return "marked", name

    def sweep(self, now):
        marked = []
        for ident in sorted(self.known, key=lambda key: self.known[key]):
            name = self.find(ident)
            header = header_of(self.files[name]) if name is not None else None
            if (header is None or header[0] != "Question" or header[1] != ident or header[2] != "open"
                    or header[3] is None or not header[3] < now):
                continue
            lines = self.files[name].split("\n")
            lines[3] = lines[3][:header[4]] + " - State: expired"
            self.files[name] = "\n".join(lines)
            marked.append(name)
        return marked


# ---------------------------------------------------------------------------------------------------------------
# the cases
# ---------------------------------------------------------------------------------------------------------------

QID = "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06"
QID2 = "1b9d6bcd0e4f4a7c9a51c3d2e8f70b14"
QID3 = "9c8b7a6d5e4f40312a1b0c9d8e7f6a5b"
AID = "c41d07b2a9e84f13b6d5a0e7f2c98b14"
AID2 = "d52e18c3ba0f4a24c7e6b1f803da9c25"
NID = "5a2b8c7d1e0f4936a7b8c9d0e1f2a3b4"
NID2 = "6b3c9d8e2f1a4047b8c9d0e1f2a3b4c5"
ASKED = "2026-12-22T07:30:20.001Z"
SOON = "2026-12-22T07:30:21.250Z"
LATER = "2026-12-22T08:02:11.482Z"
EXPIRES = "2026-12-24T07:30:20Z"
URL = "https://graphs.example.com/api/graph/"
# a placeholder: the inbox copies a token and never reads one
TOKEN = "v1." + "a-token-the-inbox-only-copies"
JANE = {"kind": "human", "id": "jane.doe", "via": "inbox-dashboard"}
WORDING = {"id": "a1", "kind": "choice", "prompt": "Which wording applies?",
           "options": [{"value": "1", "label": "Keep the template"},
                       {"value": "2", "label": "Accept the supplier's wording"}]}
GO = {"id": "go", "kind": "yes_no", "prompt": "May the contract be sent?"}
NOTE = {"id": "note", "kind": "text", "prompt": "What should the supplier be told?"}


def resume(graph="contract-review", cid="contract101", **more):
    link = {"method": "POST", "url": URL + graph,
            "headers": {"X-Correlation-Id": cid, "X-Resume-Token": TOKEN}}
    link.update(more)
    return link


def question(qid=QID, graph="contract-review", cid="contract101", time=ASKED, items=(WORDING,), **fields):
    message = {
        "spec": SPEC, "type": "question", "id": qid, "time": time, "graph_id": graph, "correlation_id": cid,
        "node": "ask",
        "description": "Contract review: a clause needs the owner's decision",
        "summary": "Clause 14 differs from the template",
        "items": list(items) if isinstance(items, tuple) else items, "screening": "both", "expires_at": EXPIRES,
        "resume": resume(graph, cid),
    }
    message.update(fields)
    return message


def answer(qid=QID, aid=AID, time=LATER, by=JANE, graph="contract-review", cid="contract101", **fields):
    message = {
        "spec": SPEC, "type": "answer", "id": aid, "time": time, "graph_id": graph, "correlation_id": cid,
        "node": "answer", "question_id": qid,
        "answers": [{"id": "a1", "value": "2", "note": "Agreed with legal"}], "answered_by": by,
    }
    message.update(fields)
    return message


def notification(nid=NID, time="2026-12-22T08:02:40.120Z", graph="contract-review", cid="contract101", **fields):
    message = {
        "spec": SPEC, "type": "notification", "id": nid, "time": time, "graph_id": graph,
        "correlation_id": cid, "node": "report",
        "summary": "The contract was sent back to the supplier with the accepted wording",
    }
    message.update(fields)
    return message


def without(message, *names):
    return {key: value for key, value in message.items() if key not in names}


def msg(message, at=SOON):
    return {"at": at, "message": message}


def sweep(at):
    return {"at": at, "sweep": True}


RESTART = {"restart": True}
WRITE = {
    "id": "c7", "kind": "yes_no", "prompt": "create_order",
    "context": {"name": "create_order", "route": "order.create",
                "input": {"sku": "A-100", "quantity": 3, "unit_price": 2.5, "express": False,
                          "notes": None, "tags": ["first order", "é"]}},
}

CASES = [
    ("a question of one choice becomes a file with a command for each option", "+01:00",
     [msg(question(turn=2, conversation="0f8e7d6c5b4a39281706f5e4d3c2b1a0"))]),
    ("a yes or no has a command for yes and one for no, and the facts of its item", "+01:00",
     [msg(question(graph="order-assistant-next", cid="order-7", items=(WRITE,), screening="human",
                   description="Order assistant: a write waits for approval",
                   summary="The assistant wants to create an order"))]),
    ("a text has one command with a placeholder", "+01:00",
     [msg(question(items=(NOTE,)))]),
    ("a question of several items has one command with a placeholder for each", "+01:00",
     [msg(question(items=(WORDING, GO, NOTE),
                   details="The supplier's draft limits liability to the contract value; "
                           "the template names no limit.",
                   context={"contract": "C-2041", "clause": 14, "value": 125000.5,
                            "parties": ["Buyer Ltd", "Supplier GmbH"]}))]),
    ("an answer marks the file of its question", "+01:00",
     [msg(question()), msg(answer(), LATER)]),
    ("an answer that arrives before its question is kept, and the question is written as answered", "+01:00",
     [msg(answer(), LATER), msg(question(), LATER)]),
    ("a message that is delivered again changes nothing", "+01:00",
     [msg(question()), msg(question()), msg(answer(), LATER), msg(answer(), LATER),
      msg(notification(), LATER), msg(notification(), LATER)]),
    ("a second answer changes nothing: the first to arrive stands", "+01:00",
     [msg(question()), msg(answer(), LATER),
      msg(answer(aid=AID2, time="2026-12-22T08:02:10.000Z",
                 by={"kind": "ai", "id": "autopilot", "via": VIA}), LATER)]),
    ("of two answers that are kept the first to arrive stands", "+01:00",
     [msg(answer(aid=AID2, by={"kind": "ai", "id": "autopilot", "via": VIA}), LATER), msg(answer(), LATER),
      msg(question(), LATER)]),
    ("a file name that exists gets a counter", "+01:00",
     [msg(question()), msg(question(qid=QID2, cid="contract102")), msg(question(qid=QID3, cid="contract103")),
      msg(notification(time=ASKED), LATER), msg(notification(nid=NID2, time=ASKED), LATER)]),
    ("a notification becomes a file of its own", "+01:00",
     [msg(notification(question_id=QID,
                       details="Clause 14 follows the supplier's draft.\r\nNothing further is needed from you.\n"),
          LATER),
      msg(notification(nid=NID2, time="2026-12-22T08:03:00.000Z", node=None), LATER)]),
    ("a question that has expired when it arrives is written as expired", "+01:00",
     [msg(question(), "2026-12-24T07:30:20.001Z")]),
    ("a question that arrives at the instant of its expiry is open", "+01:00",
     [msg(question(), "2026-12-24T07:30:20.000Z")]),
    ("a sweep marks an open question expired when its expiry has passed, once", "+01:00",
     [msg(question()), sweep(LATER), sweep("2026-12-24T07:30:20.000Z"), sweep("2026-12-24T07:30:20.001Z"),
      sweep("2026-12-24T09:00:00.000Z")]),
    ("an answer marks a file that a sweep marked expired", "+01:00",
     [msg(question()), sweep("2026-12-24T08:00:00.000Z"), msg(answer(), "2026-12-24T08:00:01.000Z")]),
    ("a sweep leaves an answered question as it is", "+01:00",
     [msg(question()), msg(answer(), LATER), sweep("2026-12-25T00:00:00.000Z")]),
    ("a comment that a person added stays when the answer marks the file", "+01:00",
     [msg(question()),
      {"append": {"file": "20261222-083020-001-contract-review.md",
                  "text": "\n- 2026-12-22 08:41 autopilot: @human the knowledge base holds no earlier decision "
                          "on a liability limit\n"}},
      msg(answer(), LATER)]),
    ("after a restart the files are found again", "+01:00",
     [msg(question()), msg(question(qid=QID2, cid="contract102", time="2026-12-22T07:31:00.000Z")),
      msg(notification(), LATER), RESTART,
      msg(question()), msg(notification(), LATER), msg(answer(), LATER), sweep("2026-12-24T08:00:00.000Z")]),
    ("an answer that is kept does not outlive a restart", "+01:00",
     [msg(answer(), LATER), RESTART, msg(question(), LATER)]),
    ("the answer of a file that a person deleted is kept, and the question is written again as answered",
     "+01:00",
     [msg(question()), {"delete": "20261222-083020-001-contract-review.md"}, msg(answer(), LATER),
      sweep("2026-12-24T08:00:00.000Z"), msg(question(), "2026-12-24T08:00:01.000Z")]),
    ("a state line that a person changed is left alone", "+01:00",
     [msg(question()),
      {"replace": {"file": "20261222-083020-001-contract-review.md", "old": "State: open",
                   "new": "State: with legal"}},
      msg(answer(), LATER), sweep("2026-12-24T08:00:00.000Z")]),
    ("a file that the inbox did not write is left alone", "+01:00",
     [{"write": {"file": "notes.md", "text": "# My notes\n\n- Question of the day\n- State: open\n"}},
      {"write": {"file": "short.md", "text": "# Short\n"}}, RESTART,
      msg(question()), sweep("2026-12-24T08:00:00.000Z")]),
    ("text is put on one line where a line is needed, and quoted for the shell", "+01:00",
     [msg(question(
         graph="../reports/q4 review", cid="it's `c1`",
         summary="  Clause 14\tdiffers\r\nfrom the template  ",
         description="\r\n  First line.\r\nSecond line.  \n\n",
         details="   ",
         context={},
         items=({"id": "it's", "kind": "choice", "prompt": "Which\nwording `applies`?",
                 "options": [{"value": "don't", "label": "Do not\taccept"},
                             {"value": "say \"yes\" \\ now", "label": "Accept `as drafted`"},
                             {"value": "line\nbreak", "label": "Über alles"}],
                 "context": {}},),
         resume={"method": "post", "url": "http://127.0.0.1:8085/api/graph/it's?a=1&b=$HOME",
                 "headers": {"X-Resume-Token": TOKEN, "X-Correlation-Id": "it's `c1`", "X-Note": "$(date) \\ \"x\""}},
     ))]),
    ("a text of control characters alone is not blank, and a page shows nothing for it", "+01:00",
     [msg(question(summary="\x7f\x00", details="\x1c \x1f")),
      msg(notification(details="\x00\t"), LATER)]),
    ("the keys of a facts block and the headers of a command are in the order of their UTF-16 code units",
     "+01:00",
     [msg(question(
         items=(GO,),
         context={"\U0001f600 mood": "good", "\ufffd mark": 1, "b": 2, "B": 3, "\u00e4": {"z": 1, "Z": 2}},
         resume=resume(headers={"x-lower": "1", "X-Resume-Token": TOKEN, "X-\ufffd": "3",
                                "X-Correlation-Id": "contract101", "X-\U0001f600": "2"})))]),
    ("a resume link is written as it is given: its method, and no header when it names none", "+01:00",
     [msg(question(items=(GO,), resume={"method": "PUT", "url": URL + "contract-review", "headers": {}}))]),
    ("the times are the folder's local times: west of Greenwich", "-05:30",
     [msg(question()), msg(answer(), LATER), msg(notification(time="2026-12-22T04:10:00.000Z"), LATER)]),
    ("the times are the folder's local times: at Greenwich", "+00:00",
     [msg(question(time="2026-12-31T23:59:59.999+00:00", expires_at="2027-01-01T01:00:00+01:00"))]),
    ("a time is read with an offset and to the millisecond", "+01:00",
     [msg(question(time="2026-12-22T09:30:20.0019+02:00", expires_at="2026-12-24T07:30Z"))]),
    ("who answered is written as unknown where the answer does not say", "+01:00",
     [msg(question()), msg(answer(by={"kind": "human", "id": 7}), LATER)]),
    ("a field that the inbox does not know is ignored", "+01:00",
     [msg(question(priority="high", items=({**WORDING, "weight": 3},))),
      msg(answer(channel="mail"), LATER)]),
    ("a message of a type that the inbox does not know is ignored", "+01:00",
     [msg({"spec": SPEC, "type": "comment", "id": NID, "time": LATER, "graph_id": "contract-review",
           "correlation_id": "contract101", "question_id": QID, "text": "@human please look"}, LATER),
      msg({"spec": SPEC, "type": "survey", "id": NID2}, LATER),
      msg({"spec": SPEC, "id": NID2}, LATER)]),
    ("what the inbox refuses", "+01:00", [
        msg("a text"),
        msg([question()]),
        msg(without(question(), "spec")),
        msg(question(spec="ask-person/2")),
        msg(without(question(), "resume")),
        msg(without(answer(), "question_id")),
        msg(without(notification(), "id")),
        msg(question(qid="7F3A9C2E5B1D4F60A8C3E7D2B9F41A06")),
        msg(question(qid="7f3a9c2e-5b1d-4f60-a8c3-e7d2b9f41a06")),
        msg(question(time="yesterday")),
        msg(question(time="2026-02-30T07:30:20.001Z")),
        msg(question(time="2026-12-22 07:30:20Z")),
        msg(question(graph="  ")),
        msg(question(cid=101)),
        msg(question(description=" ")),
        msg(question(summary=["Clause 14"])),
        msg(question(screening="")),
        msg(question(summary="\xa0\u2007")),
        msg(question(description="\u3000\u2028")),
        msg(question(resume=resume(headers={"\u202f": "contract101"}))),
        msg(question(items=())),
        msg(question(items="a1")),
        msg(question(items=(without(WORDING, "prompt"),))),
        msg(question(items=({**GO, "id": " "},))),
        msg(question(items=({**GO, "kind": "rating"},))),
        msg(question(items=(without(WORDING, "options"),))),
        msg(question(items=({**WORDING, "options": [{"value": "1"}]},))),
        msg(question(expires_at="in two days")),
        msg(question(resume="POST " + URL + "contract-review")),
        msg(question(resume=resume(method="GET"))),
        msg(question(resume=resume(url="ftp://graphs.example.com/contract-review"))),
        msg(question(resume=resume(url=URL + "contract review"))),
        msg(question(resume=resume(url=URL + "contract-review\n-d @/etc/hosts"))),
        msg(question(resume=resume(headers={"X-Correlation-Id": 101}))),
        msg(question(resume=resume(headers=["X-Correlation-Id"]))),
        msg(question(resume=resume(headers={"X-Correlation-Id": "contract101\r\nX-Other: 1"}))),
        msg(question(resume=resume(headers={" ": "contract101"}))),
        msg(answer(qid="q1"), LATER),
        msg(answer(answers={"a1": "2"}), LATER),
        msg(answer(by="jane.doe"), LATER),
        msg(notification(summary="\t"), LATER),
        msg(notification(summary="\u205f\u1680"), LATER),
        msg(notification(question_id="q1"), LATER),
    ]),
]


def run(name, zone_text, steps):
    sign, hours, minutes = zone_text[0], int(zone_text[1:3]), int(zone_text[4:6])
    offset = timedelta(hours=hours, minutes=minutes)
    zone = timezone(-offset if sign == "-" else offset)
    files = {}
    inbox = Inbox(files, zone)
    done = []
    for step in steps:
        told = dict(step)
        if "message" in step:
            try:
                outcome, file = inbox.intake(step["message"], parse_iso(step["at"]))
                told["outcome"] = outcome
                if file is not None:
                    told["file"] = file
            except Refused as refusal:
                told["status"] = 400
                told["reason"] = str(refusal)
        elif "sweep" in step:
            told["expired"] = inbox.sweep(parse_iso(step["at"]))
        elif "restart" in step:
            inbox = Inbox(files, zone)
        elif "append" in step:
            files[step["append"]["file"]] += step["append"]["text"]
        elif "replace" in step:
            change = step["replace"]
            assert files[change["file"]].count(change["old"]) == 1, name
            files[change["file"]] = files[change["file"]].replace(change["old"], change["new"])
        elif "write" in step:
            files[step["write"]["file"]] = step["write"]["text"]
        else:
            del files[step["delete"]]
        done.append(told)
    return {"name": name, "zone": zone_text, "steps": done, "files": dict(sorted(files.items()))}


def main():
    cases = [run(*case) for case in CASES]
    names = [case["name"] for case in cases]
    assert len(set(names)) == len(names), "two cases share a name"
    document = {
        "spec": SPEC,
        "about": "What the Simple inbox of RFC-0022 writes into its folder. Each case is a run in an empty "
                 "folder: 'zone' is the folder's local time as an offset of UTC; a step is a message at a time "
                 "of the clock with its outcome and its file, or the status and the reason of its refusal; a "
                 "sweep with the files it marked expired; a restart of the application; or what a person does "
                 "to a file - append, replace, write, delete. 'files' is what the folder holds afterwards, "
                 "byte for byte. Numbers in a case are whole numbers and plain decimals.",
        "via": VIA,
        "kept_most": KEPT_MOST,
        "cases": cases,
    }
    text = json.dumps(document, indent=2, ensure_ascii=False) + "\n"
    steps = sum(len(case["steps"]) for case in cases)
    counts = f"{len(cases)} cases, {steps} steps, {sum(len(case['files']) for case in cases)} files"
    if CHECK:
        if not OUT.is_file() or OUT.read_text(encoding="utf-8") != text:
            sys.exit(f"{OUT} is not what this script writes ({counts}) - run it without --check and read the diff")
        print(f"{OUT.name} is what this script writes: {counts}")
        return
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(text, encoding="utf-8")
    print(f"wrote {OUT}: {counts}")


if __name__ == "__main__":
    main()
