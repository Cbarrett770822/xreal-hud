// The page comes from the network first, so updates show at once. The text reader comes from the cache first.
const C="hud-v2",SHELL=["./","manifest.webmanifest","icon-192.png"];
self.addEventListener("install",e=>{self.skipWaiting();e.waitUntil(caches.open(C).then(c=>c.addAll(SHELL)))});
self.addEventListener("activate",e=>e.waitUntil(caches.keys().then(k=>Promise.all(k.filter(n=>n!==C).map(n=>caches.delete(n)))).then(()=>self.clients.claim())));
self.addEventListener("fetch",e=>{
  const u=new URL(e.request.url);
  if(e.request.method!=="GET"||u.origin!==location.origin||u.pathname.endsWith(".apk"))return;
  e.respondWith((async()=>{
    const c=await caches.open(C),hit=()=>c.match(e.request,{ignoreSearch:true});
    if(u.pathname.includes("/ocr/")){const h=await hit();if(h)return h}
    try{const r=await fetch(e.request);if(r.ok)e.waitUntil(c.put(e.request,r.clone()));return r}
    catch(err){const h=await hit();if(h)return h;throw err}
  })());
});
