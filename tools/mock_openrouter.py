#!/usr/bin/env python3
"""Tiny stand-in for the OpenRouter API, used for emulator tests without a real key.

Run:  python3 tools/mock_openrouter.py [port]
App:  Settings -> Advanced -> API base URL = http://10.0.2.2:<port>/api/v1  (debug builds only)

Triggers inside the meal text: "fail429" -> HTTP 429, "fail402" -> HTTP 402, "garbage" -> non-JSON reply,
"slow" -> 4 s delay. API keys containing "bad" are rejected with 401.
"""
import json
import re
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

MODELS = [
    ("google/gemini-3.5-flash-lite", "Google: Gemini 3.5 Flash Lite", ["text", "image"], "0.0000003", "0.0000025", True),
    ("openai/gpt-4o-mini", "OpenAI: GPT-4o-mini", ["text", "image"], "0.00000015", "0.0000006", True),
    ("anthropic/claude-sonnet-4.5", "Anthropic: Claude Sonnet 4.5", ["text", "image"], "0.000003", "0.000015", False),
    ("meta-llama/llama-3.3-70b-instruct", "Meta: Llama 3.3 70B Instruct", ["text"], "0.0000001", "0.00000025", False),
    ("mistralai/mistral-small-free", "Mistral: Small (free)", ["text"], "0", "0", False),
    ("qwen/qwen2.5-vl-72b-instruct", "Qwen: Qwen2.5 VL 72B", ["text", "image"], "0.0000008", "0.0000008", False),
]

# keyword -> (name, grams, kcal, carbs, protein, fat, fiber) per unit
FOODS = {
    "spiegelei": ("Spiegelei", 60, 90, 0.5, 6.5, 7, 0),
    "egg": ("Fried egg", 60, 90, 0.5, 6.5, 7, 0),
    "vollkornbrot": ("Vollkornbrot", 50, 110, 20, 4, 1, 4),
    "bread": ("Whole-grain bread", 50, 110, 20, 4, 1, 4),
    "haferflocken": ("Haferflocken", 60, 220, 38, 8, 4, 6),
    "oat": ("Oats", 60, 220, 38, 8, 4, 6),
    "banane": ("Banane", 120, 105, 27, 1.3, 0.4, 3.1),
    "banana": ("Banana", 120, 105, 27, 1.3, 0.4, 3.1),
    "skyr": ("Skyr", 150, 98, 6, 17, 0.3, 0),
    "kaffee": ("Kaffee mit Hafermilch", 250, 35, 5, 1, 1.2, 0.5),
    "coffee": ("Coffee with oat milk", 250, 35, 5, 1, 1.2, 0.5),
    "hähnchen": ("Hähnchenbrust", 150, 165, 0, 31, 3.6, 0),
    "chicken": ("Chicken breast", 150, 165, 0, 31, 3.6, 0),
    "reis": ("Reis", 180, 234, 51, 4.4, 0.4, 1.2),
    "rice": ("Rice", 180, 234, 51, 4.4, 0.4, 1.2),
    "pizza": ("Pizza Margherita", 300, 800, 96, 33, 30, 5),
    "salat": ("Salat mit Dressing", 200, 120, 8, 3, 8, 4),
    "salad": ("Salad with dressing", 200, 120, 8, 3, 8, 4),
    "apfel": ("Apfel", 180, 94, 25, 0.5, 0.3, 4.4),
    "apple": ("Apple", 180, 94, 25, 0.5, 0.3, 4.4),
    "nudeln": ("Nudeln mit Tomatensauce", 300, 420, 78, 14, 6, 6),
    "pasta": ("Pasta with tomato sauce", 300, 420, 78, 14, 6, 6),
}
PHOTO_DEFAULT = ("Pizza Margherita", 300, 800, 96, 33, 30, 5)

state = {"calls": 0}


def build_items(text):
    low = text.lower()
    items = []
    for key, food in FOODS.items():
        idx = low.find(key)
        if idx < 0 or any(food[0] == i["name"] for i in items):
            continue
        before = low[max(0, idx - 12):idx]
        m = re.search(r"(\d+)\s*(?:x\s*)?$", before.strip()) or re.search(r"\b(zwei|drei|two|three)\b", before)
        count = 1
        if m:
            word = m.group(1)
            count = {"zwei": 2, "two": 2, "drei": 3, "three": 3}.get(word) or int(word)
        name, grams, kcal, c, p, f, fi = food
        items.append({"name": name if count == 1 else f"{count}x {name}", "grams": grams * count,
                      "kcal": kcal * count, "carbs_g": c * count, "protein_g": p * count,
                      "fat_g": f * count, "fiber_g": fi * count})
    return items


def scale(items, factor):
    return [{**i, **{k: round(v * factor, 1) for k, v in i.items() if k != "name"}} for i in items]


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        sys.stdout.write("[mock] " + fmt % args + "\n")
        sys.stdout.flush()

    def _send(self, code, payload):
        body = json.dumps(payload).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _auth_ok(self):
        auth = self.headers.get("Authorization", "")
        if not auth.startswith("Bearer ") or "bad" in auth:
            self._send(401, {"error": {"code": 401, "message": "No auth credentials found"}})
            return False
        return True

    def do_GET(self):
        if self.path.endswith("/models"):
            data = [{
                "id": mid, "name": name, "pricing": {"prompt": pp, "completion": cp},
                "architecture": {"input_modalities": mods, "output_modalities": ["text"]},
                "supported_parameters": ["temperature", "max_tokens"] + (["structured_outputs"] if structured else []),
            } for mid, name, mods, pp, cp, structured in MODELS]
            self._send(200, {"data": data})
        elif self.path.endswith("/key"):
            if self._auth_ok():
                self._send(200, {"data": {"label": "sk-or-v1-mock", "usage": 0.42, "limit": 10.0, "is_free_tier": False}})
        else:
            self._send(404, {"error": {"message": "not found"}})

    def do_POST(self):
        if not self.path.endswith("/chat/completions"):
            return self._send(404, {"error": {"message": "not found"}})
        if not self._auth_ok():
            return
        length = int(self.headers.get("Content-Length", 0))
        req = json.loads(self.rfile.read(length) or b"{}")
        state["calls"] += 1
        messages = req.get("messages", [])
        has_image = False
        texts = []
        for m in messages:
            if m["role"] != "user":
                continue
            content = m["content"]
            if isinstance(content, list):
                for part in content:
                    if part.get("type") == "image_url":
                        has_image = True
                    elif part.get("type") == "text":
                        texts.append(part["text"])
            else:
                texts.append(content)
        rf = (req.get("response_format") or {}).get("type")
        self.log_message("chat model=%s image=%s response_format=%s messages=%d",
                         req.get("model"), has_image, rf, len(messages))
        first_text = texts[0] if texts else ""
        all_text = " ".join(texts).lower()
        if "fail429" in all_text:
            return self._send(429, {"error": {"code": 429, "message": "Rate limit exceeded"}})
        if "fail402" in all_text:
            return self._send(402, {"error": {"code": 402, "message": "Insufficient credits"}})
        if "slow" in all_text:
            time.sleep(4)
        if "garbage" in all_text:
            return self._send(200, {"choices": [{"message": {"role": "assistant", "content": "Sorry, I cannot help."}}]})

        desc = first_text.split("Description:", 1)[-1] if "Description:" in first_text else ""
        items = build_items(desc)
        if not items and has_image:
            n, g, k, c, p, f, fi = PHOTO_DEFAULT
            items = [{"name": n, "grams": g, "kcal": k, "carbs_g": c, "protein_g": p, "fat_g": f, "fiber_g": fi}]
        if not items:
            items = [{"name": desc.strip()[:40] or "Mahlzeit", "grams": 250, "kcal": 400, "carbs_g": 45,
                      "protein_g": 18, "fat_g": 15, "fiber_g": 5}]
        # a correction turn: "double"/"doppelt"/"half"/"halb" or an explicit gram value for the first item
        if len(texts) > 1:
            corr = texts[-1].lower()
            if "doppelt" in corr or "double" in corr:
                items = scale(items, 2)
            elif "halb" in corr or "half" in corr:
                items = scale(items, 0.5)
            else:
                m = re.search(r"(\d+)\s*g", corr)
                if m and items and items[0].get("grams"):
                    items = scale(items, int(m.group(1)) / items[0]["grams"])
        title = items[0]["name"] if len(items) == 1 else " + ".join(i["name"] for i in items[:2])
        result = {"title": title, "items": items, "notes": "Mock estimate"}
        content = json.dumps(result, ensure_ascii=False)
        if state["calls"] % 3 == 0:  # exercise the parser's fence handling
            content = "```json\n" + content + "\n```"
        self._send(200, {"id": "mock", "model": req.get("model"), "usage": {"prompt_tokens": 812, "completion_tokens": 143, "total_tokens": 955}, "choices": [{"message": {"role": "assistant", "content": content}}]})


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8787
    server = ThreadingHTTPServer(("0.0.0.0", port), Handler)
    print(f"mock OpenRouter on :{port}")
    server.serve_forever()
