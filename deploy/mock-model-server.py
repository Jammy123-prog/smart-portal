"""本地模拟的 OpenAI 兼容服务，仅用于验证界面流程（不访问外网）。

模型名为 boom 时返回 HTTP 500，其余请求回复 "echo:" 加上用户的最后一句话；
请求带 system 消息时在前面加 "S|"。流式请求返回 SSE。
"""
import json
import re
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

CONTENT = re.compile(r'"content":"([^"]*)"')
MODEL = re.compile(r'"model":"([^"]*)"')


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", 0))).decode("utf-8")
        m = MODEL.search(body)
        model = m.group(1) if m else ""
        if model == "boom":
            return self.reply(500, "application/json", '{"error":{"message":"model exploded"}}')
        user = ""
        for c in CONTENT.finditer(body):
            user = c.group(1)
        text = ("S|" if '"role":"system"' in body else "") + "echo:" + user
        if '"stream":true' in body:
            # 先输出半句再继续，模拟流式输出
            head, tail = text[:4], text[4:]
            sse = 'data: {"choices":[{"delta":{"content":"%s"}}]}\n\n' % head
            sse += 'data: {"choices":[{"delta":{"content":"%s"}}]}\n\n' % tail
            sse += "data: [DONE]\n\n"
            return self.reply(200, "text/event-stream", sse)
        resp = {"choices": [{"message": {"role": "assistant", "content": text}, "finish_reason": "stop"}],
                "usage": {"prompt_tokens": 12, "completion_tokens": 5}}
        return self.reply(200, "application/json", json.dumps(resp))

    def reply(self, status, ctype, body):
        data = body.encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 18999
    ThreadingHTTPServer(("127.0.0.1", port), Handler).serve_forever()
