#!/usr/bin/env python3
"""Checks undocumented behavior of the Google Tasks REST API on a test account.

Each check states what `InMemoryGoogleTasks` (fake used by tests) assumes, then tells if the real API does the same.

- Needs the OAuth web credentials used by the desktop app (see `_ci/decrypt_secrets.sh`).
- Sign-in happens in the browser. Tokens are only kept in memory.
- Refuses to run if the signed in account isn't the expected one.
- Only writes to task lists created by the script itself, and deletes them at the end.

Usage: check_google_tasks_api.py --account EMAIL [--credentials FILE] [--report FILE] [--keep]
"""

import argparse
import base64
import glob
import http.server
import json
import os
import re
import secrets
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import webbrowser
from datetime import datetime, timedelta, timezone

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
API_URL = "https://tasks.googleapis.com/tasks/v1"
SCOPES = "openid email https://www.googleapis.com/auth/tasks"
SIGN_IN_TIMEOUT_S = 300
QUOTA_REASONS = {"rateLimitExceeded", "userRateLimitExceeded", "quotaExceeded"}
# list created while checking with the MCP server, contains a task deleted on 2026-12-30
OLD_DELETION_LIST = "sync-check-A"


# region Sign-in

def sign_in(credentials_file, account):
    with open(credentials_file, encoding="utf-8") as f:
        credentials = json.load(f)["web"]
    redirect_url = credentials["redirect_uris"][0]
    state = secrets.token_urlsafe(24)
    received = {}

    class Handler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            query = dict(urllib.parse.parse_qsl(urllib.parse.urlsplit(self.path).query))
            is_valid = query.get("state") == state and ("code" in query or "error" in query)
            if is_valid:
                received.update(query)
            self.send_response(200 if is_valid else 404)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.end_headers()
            self.wfile.write(b"Done, you can close this page." if is_valid else b"Not found")

        def log_message(self, *args):
            pass  # would print the authorization code

    address = urllib.parse.urlsplit(redirect_url)
    try:
        server = http.server.HTTPServer((address.hostname, address.port or 80), Handler)
    except OSError as e:
        sys.exit(f"Can't listen on {redirect_url} ({e.strerror}). Is Taskfolio signing in?")

    url = credentials["auth_uri"] + "?" + urllib.parse.urlencode({
        "client_id": credentials["client_id"],
        "response_type": "code",
        "redirect_uri": redirect_url,
        "scope": SCOPES,
        "state": state,
        "login_hint": account,
        "prompt": "select_account",
    })
    print(f"Sign in as {account} in your browser. If it didn't open, use this link:\n{url}\n")
    webbrowser.open(url)

    server.timeout = 1
    deadline = time.monotonic() + SIGN_IN_TIMEOUT_S
    with server:
        while not received and time.monotonic() < deadline:
            server.handle_request()
    if "code" not in received:
        sys.exit(f"Sign-in failed: {received.get('error', 'timeout')}")

    request = urllib.request.Request(credentials["token_uri"], data=urllib.parse.urlencode({
        "client_id": credentials["client_id"],
        "client_secret": credentials["client_secret"],
        "code": received["code"],
        "grant_type": "authorization_code",
        "redirect_uri": redirect_url,
    }).encode())
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            token = json.load(response)
    except urllib.error.HTTPError as e:
        sys.exit(f"Can't get a token: HTTP {e.code} {e.read().decode(errors='replace')}")

    payload = token["id_token"].split(".")[1]
    email = json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4))).get("email", "")
    if email.lower() != account.lower():
        sys.exit("Signed in with another account than the one given with --account, nothing was done.")
    if "https://www.googleapis.com/auth/tasks" not in token.get("scope", ""):
        sys.exit("Access to Google Tasks wasn't granted, nothing was done.")
    return token["access_token"]

# endregion


# region API

class Response:
    def __init__(self, status, body):
        self.status = status
        self.body = body
        self.is_success = 200 <= status < 300

    @property
    def error(self):
        return self.body.get("error", {}) if isinstance(self.body, dict) else {}

    @property
    def reasons(self):
        return [e.get("reason") for e in self.error.get("errors", [])]

    def __str__(self):
        if self.is_success:
            return str(self.status)
        return f"{self.status} {','.join(filter(None, self.reasons))} \"{self.error.get('message', '')}\""


class UnexpectedResponse(Exception):
    pass


class Api:
    """Every write goes through `_call`, which only accepts task lists created by this script."""

    def __init__(self, token):
        self._token = token
        self.owned_list_ids = []
        self.deleted_list_ids = []
        self.request_count = 0

    def _call(self, method, path, query=None, body=None, headers=None):
        query = {k: v for k, v in (query or {}).items() if v is not None}
        if method != "GET":
            self._check_ownership(method, path, query)
        url = API_URL + path + ("?" + urllib.parse.urlencode(query) if query else "")
        data = None if body is None else json.dumps(body).encode()
        for attempt in range(6):
            request = urllib.request.Request(url, data=data, method=method, headers={
                "Authorization": f"Bearer {self._token}",
                "User-Agent": "tasks-api-check",
                **({"Content-Type": "application/json"} if data else {"Content-Length": "0"} if method == "POST" else {}),
                **(headers or {}),
            })
            self.request_count += 1
            try:
                with urllib.request.urlopen(request, timeout=30) as http_response:
                    response = Response(http_response.status, parse_json(http_response.read()))
            except urllib.error.HTTPError as e:
                response = Response(e.code, parse_json(e.read()))
            is_throttled = response.status == 429 or (response.status == 403 and QUOTA_REASONS & set(response.reasons))
            # other requests could have been applied despite the error
            is_retryable = is_throttled or (response.status >= 500 and method == "GET")
            if not is_retryable:
                break
            time.sleep(2 ** attempt)
        return response

    def _check_ownership(self, method, path, query):
        if method == "POST" and path == "/users/@me/lists":
            return
        match = re.fullmatch(r"/users/@me/lists/([^/]+)|/lists/([^/]+)/.+", path)
        list_id = match and (match[1] or match[2])
        destination = query.get("destinationTasklist")
        is_unknown = list_id == UNKNOWN_ID or list_id in self.deleted_list_ids
        if not (list_id in self.owned_list_ids or is_unknown) or not (destination is None or destination in self.owned_list_ids):
            raise AssertionError(f"Refusing to write to a task list not created by this script: {method} {path}")

    # task lists

    def create_list(self, title):
        created = expect_success(self._call("POST", "/users/@me/lists", body={"title": title}))
        self.owned_list_ids.append(created["id"])
        return created["id"]

    def delete_list(self, list_id):
        response = self._call("DELETE", f"/users/@me/lists/{list_id}")
        if response.is_success:
            self.owned_list_ids.remove(list_id)
            self.deleted_list_ids.append(list_id)
        return response

    def list_date(self, list_id):
        return expect_success(self._call("GET", f"/users/@me/lists/{list_id}"))["updated"]

    def find_list(self, title):
        page_token = None
        while True:
            page = expect_success(self._call("GET", "/users/@me/lists", {"maxResults": 100, "pageToken": page_token}))
            for task_list in page.get("items", []):
                if task_list["title"] == title:
                    return task_list["id"]
            page_token = page.get("nextPageToken")
            if page_token is None:
                return None

    # tasks

    def try_insert(self, list_id, task, parent=None, previous=None):
        task = {"title": task} if isinstance(task, str) else task
        return self._call("POST", f"/lists/{list_id}/tasks", {"parent": parent, "previous": previous}, task)

    def insert(self, *args, **kwargs):
        return expect_success(self.try_insert(*args, **kwargs))

    def try_get(self, list_id, task_id):
        return self._call("GET", f"/lists/{list_id}/tasks/{task_id}")

    def get(self, list_id, task_id):
        return expect_success(self.try_get(list_id, task_id))

    def try_update(self, list_id, task_id, task, etag=None):
        headers = {"If-Match": etag} if etag else None
        return self._call("PUT", f"/lists/{list_id}/tasks/{task_id}", body={"id": task_id, **task}, headers=headers)

    def update(self, *args, **kwargs):
        return expect_success(self.try_update(*args, **kwargs))

    def try_patch(self, list_id, task_id, task):
        return self._call("PATCH", f"/lists/{list_id}/tasks/{task_id}", body=task)

    def try_delete(self, list_id, task_id):
        return self._call("DELETE", f"/lists/{list_id}/tasks/{task_id}")

    def delete(self, *args):
        expect_success(self.try_delete(*args))

    def try_move(self, list_id, task_id, parent=None, previous=None, destination=None):
        query = {"parent": parent, "previous": previous, "destinationTasklist": destination}
        return self._call("POST", f"/lists/{list_id}/tasks/{task_id}/move", query)

    def move(self, *args, **kwargs):
        return expect_success(self.try_move(*args, **kwargs))

    def clear(self, list_id):
        expect_success(self._call("POST", f"/lists/{list_id}/clear"))

    def try_list(self, list_id, **query):
        return self._call("GET", f"/lists/{list_id}/tasks", query)

    def list(self, list_id, **query):
        query = {"maxResults": 100, "showCompleted": "true", "showHidden": "true", **query}
        tasks, page_token = [], None
        while True:
            page = expect_success(self.try_list(list_id, **query, pageToken=page_token))
            tasks += page.get("items", [])
            page_token = page.get("nextPageToken")
            if page_token is None:
                return tasks


UNKNOWN_ID = "dW5rbm93bi1pZA"
# same format as real ids, encodes 16 characters
WELL_FORMED_ID = "ekFrOW1RMnhXN2VSNHRZOA"


def parse_json(data):
    try:
        return json.loads(data) if data else {}
    except ValueError:
        return {"error": {"message": data[:200].decode(errors="replace")}}


def expect_success(response):
    if not response.is_success:
        raise UnexpectedResponse(str(response))
    return response.body

# endregion


# region Checks

CHECKS = []


def check(ref, title):
    def register(function):
        CHECKS.append((ref, title, function))
        return function
    return register


class Context:
    """Gives fresh task lists to a check and collects its results."""

    def __init__(self, api, prefix):
        self.api = api
        self.results = []
        self._prefix = prefix
        self._list_count = 0

    def new_list(self):
        self._list_count += 1
        return self.api.create_list(f"{self._prefix} {self._list_count}")

    def family(self, list_id, title="p", children=2):
        """Creates a parent task and its subtasks, returns their ids."""
        parent = self.api.insert(list_id, title)["id"]
        subtasks = []
        for index in range(children):
            previous = subtasks[-1] if subtasks else None
            subtasks.append(self.api.insert(list_id, f"{title}{index + 1}", parent=parent, previous=previous)["id"])
        return parent, *subtasks

    def same(self, name, assumed, actual):
        """The fake relies on `assumed`."""
        self.results.append({"name": name, "status": "same" if assumed == actual else "DIFFERENT", "assumed": assumed, "actual": actual})

    def refused(self, name, code, response):
        """The fake refuses this request with HTTP `code`."""
        self.results.append({
            "name": name,
            "status": "same" if response.status == code else "DIFFERENT",
            "assumed": code,
            "actual": str(response),
        })

    def accepted(self, name, response):
        self.results.append({
            "name": name,
            "status": "same" if response.is_success else "DIFFERENT",
            "assumed": "accepted",
            "actual": str(response),
        })
        return response.is_success

    def info(self, name, actual):
        """No assumption, only a fact to know."""
        self.results.append({"name": name, "status": "info", "actual": actual})


def position(index):
    return str(index).zfill(20)


def done(task):
    return {**task, "status": "completed"}


def reopened(task):
    return {**{k: v for k, v in task.items() if k != "completed"}, "status": "needsAction"}


def app_body(task, **changes):
    """Body as sent by Taskfolio: all fields, even read-only or empty ones."""
    is_completed = changes.get("status", task.get("status")) == "completed"
    return {
        "kind": "tasks#task", "id": task.get("id", ""), "etag": "", "title": task["title"],
        "updated": task.get("updated", "2026-01-01T00:00:00.000Z"), "selfLink": "", "parent": None,
        "position": task.get("position", ""), "notes": task.get("notes"), "status": task.get("status", "needsAction"),
        "due": task.get("due"), "completed": task.get("completed"), "deleted": False, "hidden": is_completed,
        "links": [], "webViewLink": "", "assignmentInfo": None, "isCompleted": is_completed, **changes,
    }


def tree(tasks):
    """Tasks in display order: `>` is a subtask, `✓` a completed task."""
    by_parent = {}
    ids = {t["id"] for t in tasks}
    for t in sorted(tasks, key=lambda t: t.get("position", "")):
        by_parent.setdefault(t.get("parent") if t.get("parent") in ids else None, []).append(t)

    def flatten(parent, level):
        for t in by_parent.get(parent, []):
            yield ">" * level + ("✓" if t["status"] == "completed" else "") + t["title"]
            yield from flatten(t["id"], level + 1)

    return " ".join(flatten(None, 0))


@check("G1 G9", "Deletion")
def check_deletion(c):
    a = c.new_list()
    p, p1, _ = c.family(a)
    c.api.delete(a, p)
    c.same("deleting a parent deletes its subtasks", True, c.api.get(a, p1).get("deleted", False))
    c.same("deleted tasks aren't listed by default", "", tree(c.api.list(a)))
    c.same("deleted tasks are listed with showDeleted", 3, len(c.api.list(a, showDeleted="true")))

    date = c.api.get(a, p)["updated"]
    c.accepted("deleting twice", c.api.try_delete(a, p))
    c.same("deleting twice changes the task date", True, c.api.get(a, p)["updated"] > date)
    c.refused("moving a deleted task", 400, c.api.try_move(a, p))
    c.same("moving a deleted task doesn't restore it", True, c.api.get(a, p).get("deleted", False))

    for name, code, task_id in (("malformed", 400, UNKNOWN_ID), ("missing", 404, WELL_FORMED_ID)):
        c.refused(f"deleting a task, {name} id", code, c.api.try_delete(a, task_id))
        c.refused(f"updating a task, {name} id", code, c.api.try_update(a, task_id, {"title": "x"}))
        c.refused(f"moving a task, {name} id", code, c.api.try_move(a, task_id))
    b = c.new_list()
    c.api.delete_list(b)
    c.refused("inserting in a deleted list", 404, c.api.try_insert(b, "n"))


@check("G1", "Restoration")
def check_restoration(c):
    a = c.new_list()
    c.api.insert(a, "z")
    p, p1, p2 = c.family(a)
    c.api.insert(a, "y")

    def is_deleted(task_id):
        return c.api.get(a, task_id).get("deleted", False)

    c.api.delete(a, p)
    c.api.update(a, p, {"title": "p", "deleted": True})
    c.same("update sending deleted=true keeps the task deleted", True, is_deleted(p))
    expect_success(c.api.try_patch(a, p, {"title": "p"}))
    c.info("patch without the deleted field keeps the task deleted", is_deleted(p))
    c.api.update(a, p, {"title": "p"})
    c.same("update without the deleted field restores the task", False, is_deleted(p))
    c.same("subtasks stay deleted", True, is_deleted(p1))
    c.same("restored task gets its place back", "y p z", tree(c.api.list(a)))
    c.api.update(a, p2, app_body(c.api.get(a, p2)))
    c.same("subtask restored by the app is under its parent", "y p >p2 z", tree(c.api.list(a)))
    c.api.delete(a, p)
    c.api.update(a, p1, {"title": "p1"})
    c.info("subtask restored while its parent is deleted", {
        "parent kept": c.api.get(a, p1).get("parent") == p, "parent deleted": is_deleted(p), "list": tree(c.api.list(a)),
    })


@check("G2 G3 G7", "Completion")
def check_completion(c):
    a = c.new_list()
    x = c.api.insert(a, "x")
    p, p1, p2 = c.family(a)
    p1a = c.api.try_insert(a, "p1a", parent=p1)
    completed = c.api.update(a, p, done(c.api.get(a, p)))
    c.same("completing a parent completes its subtasks", True, c.api.get(a, p1)["status"] == "completed")
    if p1a.is_success:
        c.same("completing a parent completes deeper subtasks", True, c.api.get(a, p1a.body["id"])["status"] == "completed")
    c.info("completed task", {k: completed.get(k) for k in ("hidden", "position", "completed")})

    c.api.update(a, p2, reopened(c.api.get(a, p2)))
    c.same("subtask reopened under a completed parent stays in place", (p, position(1)),
           (c.api.get(a, p2).get("parent"), c.api.get(a, p2)["position"]))
    c.api.update(a, p, reopened(c.api.get(a, p)))
    c.same("reopening a parent leaves its subtasks completed", "completed", c.api.get(a, p1)["status"])
    c.same("other tasks aren't shifted", position(1), c.api.get(a, x["id"])["position"])
    c.api.update(a, x["id"], done(x))
    c.api.update(a, x["id"], reopened(x))
    c.same("reopened task stays in place", position(1), c.api.get(a, x["id"])["position"])
    c.api.update(a, p1, reopened(c.api.get(a, p1)))
    c.same("subtask reopened under an open parent joins it", p, c.api.get(a, p1).get("parent"))
    if p1a.is_success:
        c.api.update(a, p1a.body["id"], reopened(c.api.get(a, p1a.body["id"])))
        c.same("deeper subtask reopened stays under its parent", p1, c.api.get(a, p1a.body["id"]).get("parent"))


@check("G7 G12", "Completed and hidden tasks")
def check_hidden(c):
    a = c.new_list()
    c.api.insert(a, "todo")

    def view(task_id):
        task = c.api.get(a, task_id)
        return {k: task.get(k) for k in ("status", "hidden", "position", "completed")}

    task = c.api.insert(a, "app")
    c.api.update(a, task["id"], app_body(task, status="completed", completed="2026-01-02T03:04:05.678Z"))
    updated = view(task["id"])
    c.same("hidden sent by the app is ignored on update of a completed task", False, bool(updated["hidden"]))
    c.same("completion date sent by the app is kept", "2026-01-02T03:04:05", (updated["completed"] or "")[:19])
    c.info("completed by the app", updated)

    inserted = c.api.insert(a, app_body({"title": "inserted"}, status="completed", completed="2026-01-02T03:04:05.678Z"))
    c.same("hidden sent by the app is ignored on insert of a completed task", False, inserted.get("hidden", False))
    c.info("inserted as completed by the app", view(inserted["id"]))

    plain = c.api.insert(a, "plain")
    c.api.update(a, plain["id"], done(plain))
    c.info("completed without hidden, before clear", view(plain["id"]))
    c.api.clear(a)
    cleared = view(plain["id"])
    c.same("clear hides completed tasks", True, bool(cleared["hidden"]))
    c.info("completed without hidden, after clear", cleared)
    epoch = int(datetime(2026, 1, 2, 3, 4, 5, tzinfo=timezone.utc).timestamp()) * 1000 + 678
    c.same("position of a hidden task depends on its completion date, in milliseconds", str(9999999999999999999 - epoch).zfill(20),
           view(inserted["id"])["position"])
    c.same("hidden tasks aren't listed without showHidden", "todo", tree(c.api.list(a, showHidden="false")))

    c.refused("moving a hidden task after another one", 400, c.api.try_move(a, plain["id"], previous=c.api.list(a, showCompleted="false")[0]["id"]))
    c.refused("inserting after a hidden task", 404, c.api.try_insert(a, "n", previous=plain["id"]))
    c.refused("inserting under a hidden task", 404, c.api.try_insert(a, "n", parent=plain["id"]))

    c.api.insert(a, "newer")
    c.api.update(a, plain["id"], reopened(c.api.get(a, plain["id"])))
    after = view(plain["id"])
    c.same("reopened hidden task is first and visible", (position(0), False), (after["position"], bool(after["hidden"])))
    todo = c.api.insert(a, "hidden?")
    c.api.update(a, todo["id"], app_body(todo, hidden=True))
    c.same("hidden is ignored on a task which isn't completed", False, c.api.get(a, todo["id"]).get("hidden", False))


@check("G3 G7", "Hidden subtasks")
def check_hidden_subtasks(c):
    a = c.new_list()
    p, p1, p2 = c.family(a)
    p1a = c.api.insert(a, "p1a", parent=p1)["id"]
    c.api.insert(a, "x")

    def reopen(task_id):
        c.api.update(a, task_id, reopened(c.api.get(a, task_id)))
        return tree(c.api.list(a))

    c.api.update(a, p, done(c.api.get(a, p)))
    c.api.clear(a)
    c.same("subtasks are hidden too", [True] * 4, [c.api.get(a, i).get("hidden", False) for i in (p, p1, p2, p1a)])
    c.info("hidden subtasks keep their parent", c.api.get(a, p1).get("parent") == p)
    reopen(p2)
    c.same("hidden subtask reopened under a completed parent is first, at top level", (None, position(0)),
           (c.api.get(a, p2).get("parent"), c.api.get(a, p2)["position"]))
    c.info("then", tree(c.api.list(a)))
    c.info("after the parent is reopened", reopen(p))
    reopen(p1)
    c.same("hidden subtask reopened under an open parent joins it", p, c.api.get(a, p1).get("parent"))
    reopen(p1a)
    c.same("hidden deeper subtask reopened is at top level", None, c.api.get(a, p1a).get("parent"))
    c.info("finally", tree(c.api.list(a)))


@check("G5", "Invalid parent or previous task")
def check_placement(c):
    a, b = c.new_list(), c.new_list()
    target = c.api.insert(a, "target")["id"]
    other = c.api.insert(b, "other")["id"]
    parent, child = c.family(a, "parent", children=1)
    deleted = c.api.insert(a, "deleted")["id"]
    c.api.delete(a, deleted)
    completed = c.api.insert(a, "completed")
    c.api.update(a, completed["id"], done(completed))

    ids = ("deleted", 404, deleted), ("malformed", 400, UNKNOWN_ID), ("missing", 404, WELL_FORMED_ID), ("other list's", 404, other)
    for name, code, task_id in ids:
        for kind in ("parent", "previous"):
            inserted = c.api.try_insert(a, "n", **{kind: task_id})
            c.refused(f"insert, {name} {kind}", code, inserted)
            if inserted.is_success:
                c.info(f"insert, {name} {kind}: result", {k: inserted.body.get(k) for k in ("parent", "position")})
            c.refused(f"move, {name} {kind}", code, c.api.try_move(a, target, **{kind: task_id}))
    c.refused("insert, previous is a subtask of another task", 400, c.api.try_insert(a, "n", previous=child))
    c.refused("move, parent is the task itself", 400, c.api.try_move(a, parent, parent=parent))
    c.refused("move, parent is a subtask of the task", 400, c.api.try_move(a, parent, parent=child))

    under_completed = c.api.try_insert(a, "n", parent=completed["id"])
    if c.accepted("insert under a completed task, not hidden", under_completed):
        c.info("inserted under a completed task", {
            "task": {k: under_completed.body.get(k) for k in ("parent", "status")},
            "parent status": c.api.get(a, completed["id"])["status"],
        })
        c.same("task inserted under a completed task is completed", "completed", under_completed.body["status"])
    if c.accepted("move under a completed task, not hidden", c.api.try_move(a, target, parent=completed["id"])):
        c.same("task moved under a completed task isn't completed", "needsAction", c.api.get(a, target)["status"])
    c.refused("insert in a list, malformed id", 400, c.api.try_insert(UNKNOWN_ID, "n"))


@check("G6", "Nesting deeper than one level")
def check_nesting(c):
    a = c.new_list()
    p, p1, _ = c.family(a)
    x = c.api.insert(a, "x")["id"]
    q, _ = c.family(a, "q", children=1)
    if c.accepted("insert under a subtask", c.api.try_insert(a, "p1a", parent=p1)):
        c.info("after insert under a subtask", tree(c.api.list(a)))
    if c.accepted("move under a subtask", c.api.try_move(a, x, parent=p1)):
        c.info("after move under a subtask", tree(c.api.list(a)))
    if c.accepted("move a parent under another task", c.api.try_move(a, q, parent=p)):
        c.info("after move of a parent under another task", tree(c.api.list(a)))


@check("G4", "Move to another list")
def check_move_to_list(c):
    a, b = c.new_list(), c.new_list()
    c.api.insert(b, "y")
    p, p1, p2 = c.family(a)
    q, q1 = c.family(a, "q", children=1)
    before = c.api.get(a, p1)["updated"]
    list_dates = c.api.list_date(a), c.api.list_date(b)
    time.sleep(1)

    moved = c.api.move(a, p, destination=b)
    c.same("ids are kept", True, moved["id"] == p and {p, p1, p2} <= {t["id"] for t in c.api.list(b)})
    c.same("subtasks follow, parent is first", "p >p1 >p2 y", tree(c.api.list(b)))
    c.same("source list has no deleted marker", False, p in {t["id"] for t in c.api.list(a, showDeleted="true")})
    c.refused("task is unknown in its previous list", 404, c.api.try_get(a, p))
    c.same("date of subtasks changes", True, c.api.get(b, p1)["updated"] > before)
    c.same("date of both lists changes", (True, True), (c.api.list_date(a) > list_dates[0], c.api.list_date(b) > list_dates[1]))

    c.api.move(a, q1, destination=b)
    c.same("subtask moved alone is at top level", None, c.api.get(b, q1).get("parent"))
    response = c.api.try_move(a, q, parent=p, destination=b)
    if c.accepted("move to another list under a parent", response):
        c.same("task is under the given parent", p, c.api.get(b, q).get("parent"))


@check("G8", "Dates")
def check_dates(c):
    a = c.new_list()
    z = c.api.insert(a, "z")["id"]
    c.api.insert(a, "y")
    x = c.api.insert(a, "x")["id"]

    def dates():
        return {t["title"]: t["updated"] for t in c.api.list(a)}, c.api.list_date(a)

    tasks_before, list_before = dates()
    time.sleep(1)
    c.api.move(a, z)
    tasks_after, list_after = dates()
    c.same("order after move", "z x y", tree(c.api.list(a)))
    c.same("reorder doesn't change task dates", tasks_before, tasks_after)
    c.same("reorder changes the list date", True, list_after > list_before)
    time.sleep(1)
    c.api.move(a, x, parent=z)
    tasks_indented, _ = dates()
    c.same("indent doesn't change task dates", tasks_after, tasks_indented)

    _, list_before = dates()
    time.sleep(1)
    edited = c.api.update(a, x, {**c.api.get(a, x), "title": "x"})
    c.info("update without any change modifies the task date", edited["updated"] > tasks_after["x"])
    edited = c.api.update(a, x, {**c.api.get(a, x), "notes": "edited"})
    c.same("edit doesn't change the list date", list_before, dates()[1])
    c.same("updatedMin is inclusive", ["x"], [t["title"] for t in c.api.list(a, updatedMin=edited["updated"])])


@check("G11", "Conflict detection with ETag")
def check_etag(c):
    a = c.new_list()
    task = c.api.insert(a, "x")
    c.api.update(a, task["id"], {**task, "title": "other device"})
    stale = c.api.try_update(a, task["id"], {"title": "stale"}, etag=task["etag"])
    c.info("update with an old etag (If-Match)", str(stale))
    current = c.api.get(a, task["id"])
    c.info("update with the current etag (If-Match)", str(c.api.try_update(a, task["id"], {"title": "fresh"}, etag=current["etag"])))
    y = c.api.insert(a, "y")
    etag = c.api.get(a, y["id"])["etag"]
    c.api.insert(a, "z")
    c.info("etag changes when position does, after an insertion", c.api.get(a, y["id"])["etag"] != etag)
    etags = {t["title"]: t["etag"] for t in c.api.list(a)}
    c.api.move(a, y["id"])
    c.info("tasks with another etag after moving y first", sorted(t["title"] for t in c.api.list(a) if t["etag"] != etags[t["title"]]))


@check("G12", "Fields sent on update")
def check_fields(c):
    a = c.new_list()
    p, p1, _ = c.family(a)
    x = c.api.insert(a, "x")["id"]
    before = c.api.get(a, p1)
    c.accepted("body sent by the app", c.api.try_update(a, p1, app_body(before, notes="notes", due="2026-03-04T15:16:17.000Z")))
    after = c.api.get(a, p1)
    c.same("parent isn't changed by an update", p, after.get("parent"))
    c.same("time of due date is dropped", "2026-03-04T00:00:00.000Z", after.get("due"))
    c.api.update(a, x, {"title": "x", "parent": p, "position": position(7), "updated": "2020-01-01T00:00:00.000Z"})
    after = c.api.get(a, x)
    c.same("parent, position & updated are ignored", (None, position(0), False),
           (after.get("parent"), after["position"], after["updated"].startswith("2020")))
    c.api.update(a, p1, {"title": "p1"})
    after = c.api.get(a, p1)
    c.same("update clears omitted fields", (None, None), (after.get("notes"), after.get("due")))
    c.api.update(a, p1, {"title": "p1", "notes": "kept"})
    expect_success(c.api.try_patch(a, p1, {"title": "patched"}))
    c.same("patch keeps omitted fields", "kept", c.api.get(a, p1).get("notes"))
    inserted = c.api.insert(a, app_body({"title": "n"}, position=position(3), id=""))
    c.same("position is ignored on insert", position(0), inserted["position"])


@check("-", "Pagination")
def check_pagination(c):
    a = c.new_list()
    for title in "321":
        c.api.insert(a, title)
    page = expect_success(c.api.try_list(a, maxResults=2))
    c.same("pages", (2, True), (len(page["items"]), "nextPageToken" in page))
    c.same("all pages", 3, len(c.api.list(a, maxResults=2)))
    c.accepted("maxResults above 100", c.api.try_list(a, maxResults=1000))
    in_an_hour = (datetime.now(timezone.utc) + timedelta(hours=1)).strftime("%Y-%m-%dT%H:%M:%S.000Z")
    c.same("updatedMin in the future gives nothing", 0, len(c.api.list(a, updatedMin=in_an_hour)))


@check("G10", "Retention of deleted tasks (read-only)")
def check_retention(c):
    list_id = c.api.find_list(OLD_DELETION_LIST)
    if list_id is None:
        c.info("deleted tasks", f"no list named {OLD_DELETION_LIST}")
        return
    completed = [t for t in c.api.list(list_id) if t["status"] == "completed"]
    c.info("tasks completed with Google's MCP server", [{k: t.get(k) for k in ("title", "hidden", "position")} for t in completed])
    deleted = [f"{t['title']} ({t['updated'][:10]})" for t in c.api.list(list_id, showDeleted="true") if t.get("deleted")]
    c.info(f"tasks still returned as deleted, on {datetime.now(timezone.utc):%Y-%m-%d}", deleted)

# endregion


def run_checks(api):
    prefix = f"api-check {datetime.now():%Y-%m-%d %H:%M:%S}"
    report = []
    try:
        for index, (ref, title, function) in enumerate(CHECKS):
            context = Context(api, f"{prefix} {index + 1}.")
            error = None
            try:
                function(context)
            except (UnexpectedResponse, KeyError, urllib.error.URLError, TimeoutError) as e:
                error = f"{type(e).__name__}: {e}"
            report.append({"ref": ref, "title": title, "results": context.results, "error": error})
            print_check(report[-1])
    except KeyboardInterrupt:
        print("\nInterrupted")
    return report


def print_check(entry):
    print(f"\n{entry['ref']} {entry['title']}")
    for result in entry["results"]:
        if result["status"] == "same":
            print(f"  [same]      {result['name']}")
        elif result["status"] == "info":
            print(f"  [info]      {result['name']}: {result['actual']}")
        else:
            print(f"  [DIFFERENT] {result['name']}\n                assumed: {result['assumed']}\n                actual:  {result['actual']}")
    if entry["error"]:
        print(f"  [ERROR]     stopped by {entry['error']}")


def clean_up(api):
    for list_id in list(api.owned_list_ids):
        try:
            response = api.delete_list(list_id)
            if response.is_success:
                continue
            error = str(response)
        except (urllib.error.URLError, TimeoutError) as e:
            error = str(e)
        print(f"Can't delete a list created by the script ({error}), delete the ones named 'api-check …' by hand.")


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--account", required=True, help="email of the test account, sign-in with another one is refused")
    parser.add_argument("--credentials", help="OAuth web credentials, the ones of the desktop app by default")
    parser.add_argument("--report", default=os.path.join(ROOT, "build", "google-tasks-api-check.json"))
    parser.add_argument("--keep", action="store_true", help="don't delete the task lists created")
    args = parser.parse_args()

    found = glob.glob(os.path.join(ROOT, "tasks-app-shared/src/jvmMain/composeResources/files/client_secret_*.json"))
    credentials_file = args.credentials or (found[0] if found else None)
    if credentials_file is None or not os.path.isfile(credentials_file):
        sys.exit("No OAuth credentials, use --credentials or run _ci/decrypt_secrets.sh")

    api = Api(sign_in(credentials_file, args.account))
    start = time.monotonic()
    report = []
    try:
        report = run_checks(api)
    finally:
        if not args.keep:
            clean_up(api)
        os.makedirs(os.path.dirname(os.path.abspath(args.report)), exist_ok=True)
        with open(args.report, "w", encoding="utf-8") as f:
            json.dump({"date": datetime.now(timezone.utc).isoformat(), "checks": report}, f, indent=2, ensure_ascii=False)

    statuses = [r["status"] for entry in report for r in entry["results"]]
    errors = sum(1 for entry in report if entry["error"]) + len(CHECKS) - len(report)
    print(f"\n{statuses.count('same')} same, {statuses.count('DIFFERENT')} different, {statuses.count('info')} info, "
          f"{errors} incomplete checks ({api.request_count} requests, {time.monotonic() - start:.0f} s)")
    print(f"Report: {args.report}")
    sys.exit(1 if errors else 0)


if __name__ == "__main__":
    main()
