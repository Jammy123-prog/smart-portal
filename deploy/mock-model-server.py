"""本地模拟的 OpenAI 兼容服务，仅用于验证界面流程（不访问外网）。

模型名为 boom 时返回 HTTP 500，其余请求回复 "echo:" 加上用户的最后一句话；
请求带 system 消息时在前面加 "S|"。流式请求返回 SSE。
"""
import json
import re
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

CONTENT = re.compile(r'"content":"([^"]*)"')
TEXT = re.compile(r'"text":"([^"]*)"')
MODEL = re.compile(r'"model":"([^"]*)"')
# 请求里的图片：OpenAI 兼容格式的 image_url，或 Ollama 格式的 images 数组
IMAGE = re.compile(r'"type":"image_url"|"images":\["[A-Za-z0-9+/]{20,}')

# 今日简报请求（系统提示词含「今日简报」）返回的示例简报
SAMPLE_BRIEFING = """## 今日重点

- 已完成 1 项待办，继续推进手头的工作

## 待办提醒

- 先完成「写周报」

## 一句话建议

先做最重要的一件事。
"""

# 周报生成请求（系统提示词含“职场写作助手”）返回的示例周报
SAMPLE_REPORT = """# 工作周报（12月15日—12月21日）

## 本周工作

- **完成**登录模块开发，接口自测通过
- 梳理了周报助手需求，确定了记录方式与生成流程
- 修复了两个线上反馈的问题

| 事项 | 进度 | 说明 |
| --- | --- | --- |
| 登录模块 | 100% | 已提交测试 |
| 周报助手 | 60% | 接口开发完成 |

## 问题与风险

- 第三方接口响应较慢，需要跟进

## 下周计划

1. 完成周报助手联调
2. 补充单元测试

## 需协调事项

- 无
"""


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", 0))).decode("utf-8")
        m = MODEL.search(body)
        model = m.group(1) if m else ""
        if model == "boom":
            return self.reply(500, "application/json", '{"error":{"message":"model exploded"}}')
        if "职场写作助手" in body:
            resp = {"choices": [{"message": {"role": "assistant", "content": SAMPLE_REPORT}, "finish_reason": "stop"}],
                    "usage": {"prompt_tokens": 300, "completion_tokens": 400}}
            return self.reply(200, "application/json", json.dumps(resp, ensure_ascii=False))
        user = ""
        for c in CONTENT.finditer(body):
            user = c.group(1)
        # 带图片的消息 content 为数组，文字在 text 字段里
        for c in TEXT.finditer(body):
            user = c.group(1)
        images = len(IMAGE.findall(body))
        if images:
            print("mock: received %d image(s)" % images, flush=True)
        if "「今日简报」" in body:
            # AI 今日简报请求：返回一份示例简报
            resp = {"choices": [{"message": {"role": "assistant", "content": SAMPLE_BRIEFING}, "finish_reason": "stop"}],
                    "usage": {"prompt_tokens": 300, "completion_tokens": 200}}
            return self.reply(200, "application/json", json.dumps(resp, ensure_ascii=False))
        if images:
            text = "看图(%d)：%s" % (images, user)
        else:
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
