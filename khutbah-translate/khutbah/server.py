"""Tiny caption server: serves the captions page and pushes captions live (SSE).

Runs on the masjid's local network; no internet needed. Phones open
http://<computer-ip>:8000/ and OBS uses http://<computer-ip>:8000/?overlay=1.
"""
from __future__ import annotations

import json
import os
import queue
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

WEB = os.path.join(os.path.dirname(__file__), "..", "web")


class CaptionHub:
    """Fan out each caption to every connected screen/phone."""

    def __init__(self, keep: int = 3):
        self.clients: set[queue.Queue] = set()
        self.recent: list[dict] = []
        self.keep = keep
        self.lock = threading.Lock()

    def publish(self, caption: dict) -> None:
        with self.lock:
            self.recent = (self.recent + [caption])[-self.keep :]
            for q in self.clients:
                q.put(caption)

    def subscribe(self) -> queue.Queue:
        q: queue.Queue = queue.Queue()
        with self.lock:
            for c in self.recent:  # late joiners see the last few lines
                q.put(c)
            self.clients.add(q)
        return q

    def unsubscribe(self, q: queue.Queue) -> None:
        with self.lock:
            self.clients.discard(q)


def make_handler(hub: CaptionHub):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *args):  # keep the console for captions
            pass

        def do_GET(self):
            path = self.path.split("?")[0]
            if path in ("/", "/index.html"):
                body = open(os.path.join(WEB, "captions.html"), "rb").read()
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)
            elif path == "/events":
                self.send_response(200)
                self.send_header("Content-Type", "text/event-stream")
                self.send_header("Cache-Control", "no-cache")
                self.end_headers()
                q = hub.subscribe()
                try:
                    while True:
                        try:
                            c = q.get(timeout=15)
                            data = json.dumps(c, ensure_ascii=False)
                            self.wfile.write(f"data: {data}\n\n".encode())
                        except queue.Empty:
                            self.wfile.write(b": ping\n\n")  # keep phones connected
                        self.wfile.flush()
                except (BrokenPipeError, ConnectionResetError):
                    pass
                finally:
                    hub.unsubscribe(q)
            else:
                self.send_error(404)

    return Handler


def serve(hub: CaptionHub, host: str = "0.0.0.0", port: int = 8000) -> ThreadingHTTPServer:
    srv = ThreadingHTTPServer((host, port), make_handler(hub))
    srv.daemon_threads = True
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv
