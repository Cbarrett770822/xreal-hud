// Runs only inside the Android app. Makes the app's camera look like a normal browser camera to the page.
(() => {
  const N = window.HUDNative;
  if (!N) return;
  const waiting = {}, md = new EventTarget();
  let request = 0, now = null;
  const nap = ms => new Promise(r => setTimeout(r, ms));
  const list = () => JSON.parse(N.cameras());
  window.hudCameraOpened = (id, error) => { waiting[id]?.(error); delete waiting[id]; };
  window.hudCameraLost = () => { const t = now; if (t) { now = null; t.readyStateLost = true; t.dispatchEvent(new Event("ended")); } };
  window.hudCamerasChanged = () => md.dispatchEvent(new Event("devicechange"));
  md.enumerateDevices = async () => list().map(c => ({ kind: "videoinput", deviceId: c.id, label: c.label, groupId: "" }));
  md.getUserMedia = async ({ video }) => {
    const all = list(), want = video.deviceId?.exact;
    const cam = want ? all.find(c => c.id === want) : all.find(c => c.facing === "environment") || all[0];
    if (!cam) throw new DOMException("No camera", "NotFoundError");
    const id = ++request, answer = new Promise(r => waiting[id] = r);
    N.open(id, cam.id, video.width?.ideal || 0, video.height?.ideal || 0, video.frameRate?.ideal || 0);
    const error = await answer;
    if (error) throw new DOMException("The camera could not be opened", error);
    const canvas = document.createElement("canvas"), x = canvas.getContext("2d");
    canvas.width = 640; canvas.height = 480;
    const stream = canvas.captureStream(0), track = stream.getVideoTracks()[0], stop = track.stop.bind(track);
    Object.defineProperty(track, "label", { value: cam.label });
    track.getSettings = () => ({ deviceId: cam.id });
    track.stop = () => { if (now === track) { now = null; N.close(); } stop(); };
    now = track;
    (async () => {
      while (now === track) {
        try {
          const r = await fetch("frame", { cache: "no-store" });
          if (r.status !== 200) { await nap(100); continue; }
          const turn = +r.headers.get("X-Turn"), flip = r.headers.get("X-Mirror") === "1", b = await createImageBitmap(await r.blob());
          const side = turn % 180 !== 0, w = side ? b.height : b.width, h = side ? b.width : b.height;
          if (canvas.width !== w || canvas.height !== h) { canvas.width = w; canvas.height = h; }
          x.setTransform(1, 0, 0, 1, w / 2, h / 2);
          if (flip) x.scale(-1, 1);
          x.rotate(turn * Math.PI / 180);
          x.drawImage(b, -b.width / 2, -b.height / 2);
          b.close();
          track.requestFrame();
          await nap(30);
        } catch { await nap(200); }
      }
    })();
    return stream;
  };
  Object.defineProperty(navigator, "mediaDevices", { value: md, configurable: true });
})();
