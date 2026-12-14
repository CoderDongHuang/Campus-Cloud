"""Tenant-scoped Elasticsearch results delivered as UTF-8 SSE frames."""
import hmac
import json
import os
import socket
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlsplit
from urllib.request import Request, urlopen


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def do_GET(self):
        path = urlsplit(self.path)
        if path.path == "/health":
            self.send_response(200)
            self.send_header("Content-Length", "2")
            self.end_headers()
            self.wfile.write(b"OK")
            return
        key = os.environ.get("CAMPUS_STREAM_SHARED_KEY", "")
        if not key or not hmac.compare_digest(self.headers.get("X-Stream-Key", ""), key):
            self.send_error(403)
            return
        if path.path != "/search/stream":
            self.send_error(404)
            return
        try:
            query = parse_qs(path.query)
            keyword = query.get("keyword", [""])[0]
            size = int(query.get("size", ["20"])[0])
            tenant = int(self.headers["X-Tenant-Id"])
            if not keyword.strip() or len(keyword) > 200 or not 1 <= size <= 100 or tenant < 0:
                raise ValueError("Invalid parameters")
        except (ValueError, TypeError, KeyError):
            self.send_error(400)
            return
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream; charset=utf-8")
        self.send_header("Cache-Control", "no-cache, no-transform")
        self.send_header("X-Accel-Buffering", "no")
        self.send_header("Connection", "close")
        self.end_headers()
        self.close_connection = True
        self.connection.settimeout(10)
        try:
            self.frame("meta", {"tenantId": tenant})
            body = {"size": size, "sort": [{"salesCount": "desc"}], "query": {"bool": {
                "filter": [{"term": {"tenantId": tenant}}, {"term": {"status": 1}}],
                "must": [{"multi_match": {"query": keyword, "fields": ["name^3", "description"]}}]}}}
            request = Request(os.environ.get("ELASTICSEARCH_URL", "http://localhost:9200")
                              + "/campus_product_spu/_search", json.dumps(body).encode(),
                              {"Content-Type": "application/json"}, method="POST")
            with urlopen(request, timeout=8) as response:
                result = json.load(response)
            hits = result["hits"]["hits"]
            for hit in hits:
                self.frame("product", hit["_source"], str(hit["_id"]))
            self.frame("done", {"count": len(hits)})
        except (BrokenPipeError, ConnectionResetError, socket.timeout):
            pass
        except Exception:
            try:
                self.frame("error", {"code": "SEARCH_UNAVAILABLE"})
            except (OSError, TimeoutError):
                pass

    def frame(self, event, data, identifier=None):
        frame = f"event: {event}\n"
        if identifier is not None:
            frame += "id: " + identifier.replace("\r", "").replace("\n", "") + "\n"
        frame += "data: " + json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n\n"
        self.wfile.write(frame.encode("utf-8"))
        self.wfile.flush()

    def log_message(self, format, *args):
        # Query strings and shared authentication headers stay out of access logs.
        pass


if __name__ == "__main__":
    if not os.environ.get("CAMPUS_STREAM_SHARED_KEY"):
        raise SystemExit("CAMPUS_STREAM_SHARED_KEY is required")
    ThreadingHTTPServer(("0.0.0.0", int(os.environ.get("PORT", "8091"))), Handler).serve_forever()
