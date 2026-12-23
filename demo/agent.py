#!/usr/bin/env python3
"""Demo agent for the Agent Delegation Gateway (standard library only).

It proves its own identity, asks the gateway for delegated access on behalf of
a user, uses the ticket tool, and handles refusals calmly: it reports them and
carries on, it never retries and never tries to escalate.

Run with --pause to revoke the agent from another terminal in the middle of the run.
"""
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request

GATEWAY = os.environ.get("GATEWAY", "http://localhost:8080")
KEYCLOAK = os.environ.get("KEYCLOAK", "http://localhost:8081/realms/agentgw")
AGENT_ID = os.environ.get("AGENT_ID", "agent-1")
AGENT_SECRET = os.environ.get("AGENT_SECRET", "agent-1-secret")
USER = os.environ.get("DEMO_USER", "alice")
USER_PASSWORD = os.environ.get("DEMO_USER_PASSWORD", "alice")


def call(method, url, headers=None, json_body=None, form=None):
    """Returns (status, request_id, body). An HTTP error is an answer, not an exception."""
    data, sent = None, dict(headers or {})
    if json_body is not None:
        data = json.dumps(json_body).encode()
        sent["Content-Type"] = "application/json"
    elif form is not None:
        data = urllib.parse.urlencode(form).encode()
        sent["Content-Type"] = "application/x-www-form-urlencoded"
    request = urllib.request.Request(url, data=data, headers=sent, method=method)
    try:
        with urllib.request.urlopen(request, timeout=10) as response:
            status, received, raw = response.status, response.headers, response.read()
    except urllib.error.HTTPError as error:
        status, received, raw = error.code, error.headers, error.read()
    try:
        body = json.loads(raw) if raw else {}
    except ValueError:
        body = {}
    return status, received.get("X-Request-Id", "-"), body


def why(status, body):
    """A human sentence for a refusal."""
    if status == 401:
        return "my credentials were not accepted (invalid, expired or revoked)"
    if status == 403:
        detail = body.get("error") if isinstance(body, dict) else None
        return "not permitted" + (f": {detail}" if detail else " by policy")
    return f"unexpected answer {status}"


def get_token(form):
    status, _, body = call("POST", f"{KEYCLOAK}/protocol/openid-connect/token", form=form)
    if status != 200 or "access_token" not in body:
        sys.exit(f"could not get a token from Keycloak ({status}): "
                 f"{body.get('error_description') or body.get('error') or 'no details'}")
    return body["access_token"]


def step(title):
    print(f"\n== {title}")


def expect(status, wanted, rid, what, body):
    if status != wanted:
        sys.exit(f"{what} failed with {status} (request {rid}): {why(status, body)}")


def run():
    step("1. My own identity (client credentials from Keycloak)")
    agent_token = get_token({"grant_type": "client_credentials",
                             "client_id": AGENT_ID, "client_secret": AGENT_SECRET})
    print(f"   I am {AGENT_ID} and hold my own credential.")

    step("2. The user's token (a real app hands it to me; the demo logs in as the user)")
    user_token = get_token({"grant_type": "password", "client_id": "demo-cli",
                            "username": USER, "password": USER_PASSWORD})
    user_headers = {"Authorization": f"Bearer {user_token}"}
    print(f"   dev-only password grant for {USER}; the token itself is never printed.")

    step("Setup by the owner: register the agent (409 means it already is)")
    status, rid, body = call("POST", f"{GATEWAY}/agents", user_headers,
                             {"agentId": AGENT_ID, "purpose": "Demo agent",
                              "environment": "dev", "ttlDays": 30})
    if status not in (201, 409):
        sys.exit(f"registration failed with {status} (request {rid}): {why(status, body)}")
    print("   registered." if status == 201 else "   already registered.")

    step("3. Ask the gateway for delegated access (I ask for more than I should get)")
    wanted = ["tickets:read", "tickets:comment", "tickets:delete"]
    status, rid, body = call("POST", f"{GATEWAY}/delegate",
                             {**user_headers, "X-Agent-Token": agent_token},
                             {"agentId": AGENT_ID, "scopes": wanted, "ttlSeconds": 300})
    expect(status, 200, rid, "delegation", body)
    tool_headers = {"Authorization": f"Bearer {body['accessToken']}"}
    print(f"   asked for : {', '.join(sorted(wanted))}")
    print(f"   granted   : {', '.join(sorted(body['grantedScopes']))}")
    print(f"   expires at: {body['expiresAt']}   token id: {body['tokenId']}   request: {rid}")
    delegation_request = rid

    step("4. Use the tool: list tickets (allowed)")
    status, rid, body = call("GET", f"{GATEWAY}/tools/tickets", tool_headers)
    expect(status, 200, rid, "listing tickets", body)
    for ticket in body["tickets"]:
        print(f"   {ticket['id']}: {ticket['title']}")
    print(f"   acting for {body['onBehalfOf']} as {body['actor']}   request: {rid}")

    step("5. Use the tool: comment on T-1 (allowed)")
    status, rid, body = call("POST", f"{GATEWAY}/tools/tickets/T-1/comments", tool_headers,
                             {"text": "Triaged by the demo agent"})
    expect(status, 201, rid, "commenting", body)
    print(f"   comment added to {body['ticketId']} as {body['author']}   request: {rid}")

    if "--pause" in sys.argv:
        step("Pause: revoke me from another terminal, then press Enter")
        input("   > ")
        status, rid, body = call("GET", f"{GATEWAY}/tools/tickets", tool_headers)
        print(f"   answer {status}: {why(status, body)}   request: {rid}")
        print("   I report this and stop.")
        return

    step("6. Try something I was never granted: delete T-1")
    status, rid, body = call("DELETE", f"{GATEWAY}/tools/tickets/T-1", tool_headers)
    if status not in (401, 403):
        sys.exit(f"SECURITY PROBLEM: the delete answered {status}")
    print(f"   answer {status}: {why(status, body)}   request: {rid}")
    print("   I report this and carry on; I do not retry or look for another way in.")

    step("7. Ask for access I was never given: only tickets:delete")
    status, rid, body = call("POST", f"{GATEWAY}/delegate",
                             {**user_headers, "X-Agent-Token": agent_token},
                             {"agentId": AGENT_ID, "scopes": ["tickets:delete"], "ttlSeconds": 60})
    if status == 200:
        sys.exit("SECURITY PROBLEM: a scope outside the policy was granted")
    print(f"   answer {status}: {why(status, body)}   request: {rid}")

    step("Follow the trail in the audit log")
    print(f"   grep {delegation_request} logs/audit.log | jq .")


def main():
    try:
        run()
    except urllib.error.URLError as error:
        sys.exit(f"cannot connect ({error.reason}): are Keycloak "
                 "(docker compose up -d) and the gateway running?")


if __name__ == "__main__":
    main()