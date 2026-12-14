import json
import os
import threading
import unittest
from http.server import ThreadingHTTPServer
from unittest.mock import patch
from urllib.error import HTTPError
from urllib.request import Request, urlopen

import server


class StreamEndpointTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.httpd = ThreadingHTTPServer(("127.0.0.1", 0), server.Handler)
        cls.thread = threading.Thread(target=cls.httpd.serve_forever, daemon=True)
        cls.thread.start()
        cls.base_url = f"http://127.0.0.1:{cls.httpd.server_port}"

    @classmethod
    def tearDownClass(cls):
        cls.httpd.shutdown()
        cls.httpd.server_close()
        cls.thread.join()

    def setUp(self):
        self.shared_key = patch.dict(os.environ, {"CAMPUS_STREAM_SHARED_KEY": "test-secret"})
        self.shared_key.start()
        self.addCleanup(self.shared_key.stop)

    def test_rejects_missing_or_invalid_shared_key(self):
        for headers in ({}, {"X-Stream-Key": "wrong"}):
            request = Request(self.base_url + "/search/stream?keyword=book", headers=headers)
            with self.assertRaises(HTTPError) as response:
                urlopen(request, timeout=2)
            self.assertEqual(response.exception.code, 403)

    def test_returns_utf8_sse_and_filters_by_tenant(self):
        class SearchResponse:
            def __enter__(self):
                return self

            def __exit__(self, *_args):
                return False

            def read(self):
                return json.dumps({"hits": {"hits": [
                    {"_id": "p-1", "_source": {"name": "中文商品"}}
                ]}}).encode("utf-8")

        captured = {}

        def fake_urlopen(request, timeout):
            captured["request"] = request
            captured["timeout"] = timeout
            return SearchResponse()

        request = Request(
            self.base_url + "/search/stream?keyword=book&size=7",
            headers={"X-Stream-Key": "test-secret", "X-Tenant-Id": "42"},
        )
        with patch.object(server, "urlopen", side_effect=fake_urlopen):
            with urlopen(request, timeout=3) as response:
                payload = response.read()
                self.assertEqual(response.headers.get_content_type(), "text/event-stream")
                self.assertEqual(response.headers.get_content_charset(), "utf-8")

        body = json.loads(captured["request"].data.decode("utf-8"))
        self.assertEqual(body["query"]["bool"]["filter"][0], {"term": {"tenantId": 42}})
        self.assertEqual(body["size"], 7)
        text = payload.decode("utf-8")
        self.assertIn('event: meta\ndata: {"tenantId":42}\n\n', text)
        self.assertIn('event: product\nid: p-1\ndata: {"name":"中文商品"}\n\n', text)
        self.assertIn('event: done\ndata: {"count":1}\n\n', text)


if __name__ == "__main__":
    unittest.main()
