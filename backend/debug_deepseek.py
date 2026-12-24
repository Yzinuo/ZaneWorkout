"""Run a loopback-only coach for one debugging session. Never writes the key."""
import os
from getpass import getpass

import uvicorn

if __name__ == "__main__":
    key = getpass("DeepSeek API key (session only): ").strip()
    if not key:
        raise SystemExit("No key supplied")
    os.environ.update(PROVIDER="deepseek", BASE_URL="https://api.deepseek.com",
                      MODEL="deepseek-flash", SERVICE_TOKEN="", API_KEY=key)
    uvicorn.run("app.api.main:app", host="127.0.0.1", port=18765,
                access_log=False, proxy_headers=False, log_level="warning")
