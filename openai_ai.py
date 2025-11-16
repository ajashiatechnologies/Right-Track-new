# openai_ai.py
import os
import time
from datetime import datetime
from typing import Optional, Any, Dict

from flask import Flask, request, jsonify
from flask_cors import CORS

# openai client
try:
    import openai
except Exception as e:
    raise RuntimeError("Missing dependency 'openai'. Install with: pip install openai") from e

# ----- Config -----
OPENAI_API_KEY = os.environ.get("OPENAI_API_KEY")
if not OPENAI_API_KEY:
    raise RuntimeError("OPENAI_API_KEY not set in environment. Set it before running the server.")
openai.api_key = OPENAI_API_KEY

# default model; change via env var if needed
OPENAI_MODEL = os.environ.get("OPENAI_MODEL", "gpt-3.5-turbo")

app = Flask(__name__)
CORS(app)


@app.get("/health")
def health():
    return jsonify({"ok": True, "time": int(time.time()), "model": OPENAI_MODEL})


def safe_extract_answer(resp: Any) -> str:
    """
    Extract assistant text from OpenAI response in a tolerant way.
    """
    try:
        # typical ChatCompletion shape
        choices = resp.get("choices") if isinstance(resp, dict) else None
        if choices and isinstance(choices, list) and len(choices) > 0:
            msg = choices[0].get("message") if isinstance(choices[0], dict) else None
            if msg and isinstance(msg, dict) and "content" in msg:
                return str(msg["content"]).strip()
            # fallback for older shapes
            text = choices[0].get("text") if isinstance(choices[0], dict) else None
            if text:
                return str(text).strip()
    except Exception:
        pass
    # last resort: convert resp to string
    try:
        return str(resp)
    except Exception:
        return ""


@app.post("/ask")
def ask_ai():
    """
    POST JSON body:
    {
      "query": "Which platform is train 16205 arriving at Chennai Central?",
      "train_no": "16205",            # optional
      "context": {...},               # optional small structured context
      "max_tokens": 256,              # optional
      "temperature": 0.0              # optional
    }
    """
    body = request.get_json(force=True, silent=True)
    if not body or "query" not in body:
        return jsonify({"ok": False, "error": "Missing 'query' in JSON body"}), 400

    user_query = str(body["query"]).strip()
    train_no = body.get("train_no")
    context = body.get("context")
    max_tokens = int(body.get("max_tokens", 256))
    temperature = float(body.get("temperature", 0.0))

    system_prompt = (
        "You are RightTrack assistant — concise, factual assistant for Indian trains. "
        "Answer shortly (1-3 sentences). If you are unsure, say you don't know and advise checking live timetable."
    )

    # Build context snippet (short)
    ctx_text = ""
    if context:
        try:
            if isinstance(context, dict):
                # include up to first 8 key-values
                kv = []
                for k in list(context.keys())[:8]:
                    kv.append(f"{k}: {context[k]}")
                ctx_text = "\nContext:\n" + "\n".join(kv)
            else:
                ctx_text = "\nContext:\n" + str(context)[:1000]
        except Exception:
            ctx_text = ""

    train_hint = f"\nTrain number: {train_no}" if train_no else ""
    user_message = f"{user_query}{train_hint}\n{ctx_text}\n\nAnswer concisely."

    try:
        # Use ChatCompletion API — will work for openai package versions supporting it
        resp = openai.ChatCompletion.create(
            model=OPENAI_MODEL,
            messages=[
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": user_message}
            ],
            max_tokens=max_tokens,
            temperature=temperature,
            n=1,
        )

        answer = safe_extract_answer(resp)

        # Return a trimmed raw object (only important keys) to avoid serializing non-JSON types
        trimmed_raw: Dict[str, Any] = {}
        if isinstance(resp, dict):
            trimmed_raw["id"] = resp.get("id")
            trimmed_raw["model"] = resp.get("model")
            trimmed_raw["usage"] = resp.get("usage")
            # do NOT include full choices to keep response small, but include first choice summary
            try:
                first = resp.get("choices", [None])[0]
                if isinstance(first, dict):
                    trimmed_raw["choice_index"] = 0
                    trimmed_raw["choice_message_excerpt"] = (first.get("message", {}).get("content") or first.get("text") or "")[:1000]
            except Exception:
                pass

        return jsonify({
            "ok": True,
            "answer": answer,
            "model": OPENAI_MODEL,
            "raw": trimmed_raw
        })

    except Exception as e:
        # catch-all — returns the error text
        return jsonify({"ok": False, "error": "OpenAI call failed: " + str(e)}), 502


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=5010, debug=True)