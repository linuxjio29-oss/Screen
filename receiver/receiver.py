from flask import Flask, request, Response, render_template_string, jsonify
import threading, time

app = Flask(__name__)
TOKEN = "change-this-test-token"
MAX_BYTES = 5 * 1024 * 1024
latest_frame = None
frame_lock = threading.Lock()

PAGE = '''
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Screen Stream Lab</title>
<style>
body{font-family:system-ui;background:#111827;color:#f9fafb;text-align:center;padding:22px}
main{max-width:950px;margin:auto} img{max-width:100%;max-height:78vh;object-fit:contain;background:#000;border-radius:12px}
#status{color:#a7f3d0;margin:14px}
small{color:#9ca3af}
</style></head><body><main><h2>Screen Stream Lab Receiver</h2>
<div id="status">Waiting for phone…</div><img id="screen" alt="No frames yet">
<p><small>Local receiver · 5 FPS target · Stop sharing from the Android app or its notification.</small></p>
</main><script>
const img=document.getElementById('screen'),status=document.getElementById('status');
async function poll(){try{let r=await fetch('/latest?t='+Date.now(),{cache:'no-store'});
if(r.status===200){let b=await r.blob(),u=URL.createObjectURL(b),old=img.dataset.url;img.src=u;img.dataset.url=u;if(old)URL.revokeObjectURL(old);status.textContent='Receiving frames · '+new Date().toLocaleTimeString();}
else status.textContent='Waiting for phone…';}catch(e){status.textContent='Receiver connection error';}}
setInterval(poll,200);poll();
</script></body></html>
'''

@app.get("/")
def index():
    return render_template_string(PAGE)

@app.post("/frame")
def frame():
    global latest_frame
    if request.headers.get("X-Lab-Token") != TOKEN:
        return jsonify(error="unauthorized"), 401
    if request.mimetype != "image/jpeg":
        return jsonify(error="JPEG required"), 415
    data = request.get_data(cache=False)
    if not data or len(data) > MAX_BYTES:
        return jsonify(error="invalid frame size"), 413
    if not data.startswith(b"\xff\xd8\xff"):
        return jsonify(error="invalid JPEG"), 400
    with frame_lock:
        latest_frame = data
    return jsonify(ok=True, bytes=len(data))

@app.get("/latest")
def latest():
    with frame_lock:
        data = latest_frame
    if data is None:
        return Response(status=204)
    r = Response(data, mimetype="image/jpeg")
    r.headers["Cache-Control"] = "no-store, no-cache, must-revalidate"
    return r

if __name__ == "__main__":
    print("Open http://127.0.0.1:5000 on this computer")
    app.run(host="0.0.0.0", port=5000, debug=False, threaded=True)
