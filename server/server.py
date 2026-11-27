#!/usr/bin/env python3
"""Carbit 日志接收服务。

接口：
  GET  /health          健康检查
  GET  /                列出已收日志（最近 20 个）
  PUT  /upload/<name>   写入 /data/<name>
  POST /upload?name=x   同上
  PUT  /upload          文件名取自 ?name= 或 Content-Disposition

校验：请求头可选 X-Token，与容器环境变量 TOKEN 一致才放行（TOKEN 为空则不校验）。
"""
import os
import json
import time
import hashlib
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

DATA = os.environ.get("DATA_DIR", "/data")
TOKEN = os.environ.get("TOKEN", "")
MAX_BYTES = 32 * 1024 * 1024


def safe_name(raw):
    name = os.path.basename(urllib.parse.unquote(raw or ""))
    name = name.replace("\x00", "")
    if not name or name in (".", ".."):
        return None
    return name


class Handler(BaseHTTPRequestHandler):
    server_version = "CarbitReceiver/1.0"

    def log_message(self, fmt, *args):
        print("[%s] %s" % (time.strftime("%H:%M:%S"), fmt % args), flush=True)

    def _json(self, obj, code=200):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        try:
            self.wfile.write(body)
        except Exception:
            pass

    def _authed(self):
        if not TOKEN:
            return True
        return self.headers.get("X-Token", "") == TOKEN

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path == "/health":
            return self._json({"ok": True, "ts": int(time.time()), "dir": DATA})
        if parsed.path in ("/", "/list"):
            try:
                files = [f for f in os.listdir(DATA)
                         if os.path.isfile(os.path.join(DATA, f))]
                files.sort(key=lambda f: os.path.getmtime(os.path.join(DATA, f)), reverse=True)
                rows = [{
                    "name": f,
                    "size": os.path.getsize(os.path.join(DATA, f)),
                    "mtime": int(os.path.getmtime(os.path.join(DATA, f))),
                } for f in files[:20]]
                return self._json({"ok": True, "count": len(files), "recent": rows})
            except Exception as e:
                return self._json({"ok": False, "error": str(e)}, 500)
        return self._json({"ok": False, "error": "not found"}, 404)

    def _receive(self, name_hint):
        if not self._authed():
            return self._json({"ok": False, "error": "bad token"}, 401)
        parsed = urllib.parse.urlparse(self.path)
        query = urllib.parse.parse_qs(parsed.query)
        path_part = parsed.path
        if path_part.startswith("/upload/"):
            raw = path_part[len("/upload/"):]
        else:
            raw = (query.get("name", [name_hint]) or [name_hint])[0]
        name = safe_name(raw)
        if not name:
            return self._json({"ok": False, "error": "bad name"}, 400)
        length = int(self.headers.get("Content-Length", "0") or 0)
        if length <= 0 or length > MAX_BYTES:
            return self._json({"ok": False, "error": "bad length %d" % length}, 400)
        os.makedirs(DATA, exist_ok=True)
        tmp = os.path.join(DATA, "." + name + ".part")
        digest = hashlib.sha256()
        remain = length
        with open(tmp, "wb") as fh:
            while remain > 0:
                chunk = self.rfile.read(min(65536, remain))
                if not chunk:
                    break
                fh.write(chunk)
                digest.update(chunk)
                remain -= len(chunk)
        if remain != 0:
            os.remove(tmp)
            return self._json({"ok": False, "error": "incomplete body"}, 400)
        final = os.path.join(DATA, name)
        os.replace(tmp, final)
        print("saved %s (%d bytes)" % (name, length), flush=True)
        return self._json({
            "ok": True,
            "name": name,
            "size": length,
            "sha256": digest.hexdigest(),
        })

    def do_PUT(self):
        return self._receive(None)

    def do_POST(self):
        disp = self.headers.get("X-Filename")
        return self._receive(disp)


if __name__ == "__main__":
    os.makedirs(DATA, exist_ok=True)
    port = int(os.environ.get("PORT", "8080"))
    print("Carbit receiver on :%d, data=%s" % (port, DATA), flush=True)
    ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()
