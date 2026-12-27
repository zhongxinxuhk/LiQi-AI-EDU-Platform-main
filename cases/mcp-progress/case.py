"""A minimal MCP stdio server and a classroom client for a read-only tool."""

import argparse
import json
import subprocess
import sys
from pathlib import Path


VERSION = "2025-11-25"
INFO = {"name": "progress-lab", "version": "1.0"}
DATA = Path(__file__).with_name("data") / "groups.json"
TOOL = {
    "name": "group_progress",
    "description": "Read aggregate progress for one simulated class.",
    "inputSchema": {
        "type": "object", "required": ["group"], "additionalProperties": False,
        "properties": {"group": {"type": "string", "pattern": "^[A-Z]$"}},
    },
}


def lookup(params):
    if params.get("name") != TOOL["name"]:
        return {"error": {"code": -32602, "message": "Unknown tool"}}
    args = params.get("arguments")
    if not isinstance(args, dict) or set(args) != {"group"}:
        return {"error": {"code": -32602, "message": "Expected only group"}}
    group = args["group"]
    if not isinstance(group, str) or len(group) != 1 or not "A" <= group <= "Z":
        return {"error": {"code": -32602, "message": "Expected a single uppercase letter"}}

    groups = json.loads(DATA.read_text(encoding="utf-8"))
    if group not in groups:
        return {"result": {"isError": True, "content": [{"type": "text", "text": "No class data"}]}}
    record = groups[group]
    # 只返回规定的汇总字段，即使数据文件将来新增其他字段。
    summary = {key: record[key] for key in ("enrolled", "submitted", "mean_score")}
    return {"result": {"isError": False,
                       "content": [{"type": "text", "text": json.dumps(summary)}]}}


def serve():
    phase = "new"
    for line in sys.stdin.buffer:
        try:
            message = json.loads(line.decode("utf-8"))
        except (ValueError, RecursionError):
            print(json.dumps({"jsonrpc": "2.0", "id": None,
                              "error": {"code": -32700, "message": "Parse error"}}), flush=True)
            continue
        if not isinstance(message, dict):
            message = {}
        method, params = message.get("method"), message.get("params", {})
        if message.get("jsonrpc") != "2.0" or not isinstance(method, str):
            reply = {"error": {"code": -32600, "message": "Invalid request"}}
        elif "id" not in message:
            if method == "notifications/initialized" and phase == "negotiated":
                phase = "ready"
            continue
        elif type(message["id"]) not in (int, str):
            reply = {"error": {"code": -32600, "message": "Invalid request id"}}
        elif not isinstance(params, dict):
            reply = {"error": {"code": -32602, "message": "Expected object parameters"}}
        elif method == "ping":
            reply = {"result": {}}
        elif method == "initialize" and phase == "new":
            if not (isinstance(params.get("protocolVersion"), str)
                    and isinstance(params.get("capabilities"), dict)
                    and isinstance(params.get("clientInfo"), dict)):
                reply = {"error": {"code": -32602, "message": "Invalid initialization"}}
            else:
                phase = "negotiated"
                reply = {"result": {"protocolVersion": VERSION, "serverInfo": INFO,
                                    "capabilities": {"tools": {}}}}
        elif phase != "ready":
            reply = {"error": {"code": -32002, "message": "Not initialized"}}
        elif method == "tools/list":
            reply = {"result": {"tools": [TOOL]}}
        elif method == "tools/call":
            reply = lookup(params)
            event = "invalid" if "error" in reply else "missing" if reply["result"]["isError"] else "ok"
            print(json.dumps({"method": "tools/call", "outcome": event}), file=sys.stderr, flush=True)
        else:
            reply = {"error": {"code": -32601, "message": "Method not found"}}
        request_id = message.get("id")
        if type(request_id) not in (str, int):
            request_id = None
        print(json.dumps({"jsonrpc": "2.0", "id": request_id, **reply}), flush=True)


def demo(group):
    trace = []
    with subprocess.Popen([sys.executable, "-B", __file__, "--stdio"],
                          stdin=subprocess.PIPE, stdout=subprocess.PIPE) as server:
        def exchange(method, params, request_id=None):
            trace.append(method)
            msg = {"jsonrpc": "2.0", "method": method, "params": params}
            if request_id is not None:
                msg["id"] = request_id
            server.stdin.write((json.dumps(msg) + "\n").encode())
            server.stdin.flush()
            if request_id is None:
                return
            reply = json.loads(server.stdout.readline())
            if reply.get("id") != request_id or "result" not in reply:
                raise RuntimeError("Unexpected MCP response")
            return reply["result"]

        hello = exchange("initialize", {"protocolVersion": VERSION, "capabilities": {},
                                        "clientInfo": {"name": "student", "version": "1.0"}}, 1)
        if hello["protocolVersion"] != VERSION or "tools" not in hello["capabilities"]:
            raise RuntimeError("Incompatible server")
        exchange("notifications/initialized", {})
        tools = [tool["name"] for tool in exchange("tools/list", {}, 2)["tools"]]
        if TOOL["name"] not in tools:
            raise RuntimeError("Missing progress tool")
        result = exchange("tools/call", {"name": TOOL["name"], "arguments": {"group": group}}, 3)
        text = result["content"][0]["text"]
        return {"protocol": VERSION, "trace": trace, "tools": tools, "group": group,
                "is_error": result["isError"], "response": text if result["isError"] else json.loads(text)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="查询班级实验进度")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--stdio", action="store_true", help="仅启动 MCP 服务端")
    mode.add_argument("--group", choices=("A", "B", "C"), default="A")
    args = parser.parse_args()
    if args.stdio:
        serve()
    else:
        print(json.dumps(demo(args.group), indent=2))
