import json
import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer

import agent

import urllib.parse


class FakeServer(BaseHTTPRequestHandler):
    def _json(self, status, payload):
        raw = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("X-Request-Id", "req-1")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self):
        if self.path == "/ok":
            self._json(200, {"hello": "world"})
        elif self.path == "/denied":
            self._json(403, {"error": "nope"})
        elif self.path == "/empty":
            self.send_response(401)           # like Spring Security: a status and no body
            self.send_header("Content-Length", "0")
            self.end_headers()
        elif self.path == "/notjson":
            raw = b"<html>oops</html>"
            self.send_response(500)
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)
        else:
            self._json(404, {})

    def do_POST(self):
        length = int(self.headers.get("Content-Length", 0))
        raw = self.rfile.read(length)
        content_type = self.headers.get("Content-Type")
        if content_type == "application/x-www-form-urlencoded":
            received = {key: values[0] for key, values in urllib.parse.parse_qs(raw.decode()).items()}
        else:
            received = json.loads(raw or b"{}")
        self._json(200, {"echo": received, "content_type": content_type})

    def log_message(self, *args):
        pass                                   # keep the test output quiet


class CallTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = HTTPServer(("127.0.0.1", 0), FakeServer)   # port 0: any free port
        cls.base = f"http://127.0.0.1:{cls.server.server_port}"
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    def test_a_good_answer_returns_status_request_id_and_body(self):
        self.assertEqual(agent.call("GET", f"{self.base}/ok"), (200, "req-1", {"hello": "world"}))

    def test_a_refusal_is_an_answer_not_an_exception(self):
        status, request_id, body = agent.call("GET", f"{self.base}/denied")
        self.assertEqual((status, request_id, body), (403, "req-1", {"error": "nope"}))

    def test_an_empty_body_gives_an_empty_dict_and_a_dash_for_the_missing_request_id(self):
        self.assertEqual(agent.call("GET", f"{self.base}/empty"), (401, "-", {}))

    def test_a_body_that_is_not_json_does_not_crash_the_client(self):
        status, _, body = agent.call("GET", f"{self.base}/notjson")
        self.assertEqual((status, body), (500, {}))

    def test_json_bodies_are_sent_as_json(self):
        _, _, body = agent.call("POST", f"{self.base}/x", json_body={"a": 1})
        self.assertEqual(body["echo"], {"a": 1})
        self.assertEqual(body["content_type"], "application/json")

    def test_forms_are_sent_as_forms(self):
        _, _, body = agent.call("POST", f"{self.base}/x", form={"a": "1", "b": "x y"})
        self.assertEqual(body["echo"], {"a": "1", "b": "x y"})
        self.assertEqual(body["content_type"], "application/x-www-form-urlencoded")


class WhyTest(unittest.TestCase):
    def test_401_means_the_credentials_were_not_accepted(self):
        self.assertIn("not accepted", agent.why(401, {}))

    def test_403_includes_the_servers_reason_when_there_is_one(self):
        self.assertEqual(agent.why(403, {"error": "agent is revoked"}), "not permitted: agent is revoked")

    def test_403_without_a_reason_still_says_something(self):
        self.assertEqual(agent.why(403, {}), "not permitted by policy")

    def test_other_statuses_are_reported_plainly(self):
        self.assertEqual(agent.why(500, {}), "unexpected answer 500")


if __name__ == "__main__":
    unittest.main()