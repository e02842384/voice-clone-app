"""Bridge between the app and GPT-SoVITS api_v2.py. Put next to api_v2.py and run on your PC."""
import os, tempfile, requests, uvicorn
from fastapi import FastAPI, Request, Response
app = FastAPI()

@app.post("/clone")
async def clone(request: Request, text: str, text_lang: str, prompt_text: str, prompt_lang: str):
    fd, path = tempfile.mkstemp(suffix=".audio")
    with os.fdopen(fd, "wb") as f:
        f.write(await request.body())
    try:
        r = requests.post("http://127.0.0.1:9880/tts", timeout=300, json=dict(
            text=text, text_lang=text_lang, ref_audio_path=path,
            prompt_text=prompt_text, prompt_lang=prompt_lang, media_type="wav"))
        if not r.ok:
            print(r.text)
        return Response(r.content, status_code=r.status_code, media_type="audio/wav")
    finally:
        os.remove(path)

uvicorn.run(app, host="0.0.0.0", port=8000)
