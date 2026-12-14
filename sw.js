const A=['./','index.html','style.css','app.js','particles.js','confetti.js','font.woff2','dot.woff2','liquidglass.js','manifest.json','icon-192.png','icon-512.png'];
self.addEventListener('install',e=>e.waitUntil(caches.open('reelbox').then(c=>c.addAll(A)).then(()=>skipWaiting())));
self.addEventListener('activate',e=>e.waitUntil(clients.claim()));
self.addEventListener('fetch',e=>e.request.method==='POST'&&e.request.url.endsWith('/share')?e.respondWith(receive(e.request)):e.respondWith(caches.match(e.request,{ignoreSearch:true}).then(r=>r||fetch(e.request))));
async function receive(req){const c=await caches.open('shared');let i=0;
  for(const f of (await req.formData()).getAll('videos'))await c.put('shared-'+Date.now()+'-'+i++,new Response(f,{headers:{'content-type':f.type,'x-name':encodeURIComponent(f.name),'x-date':f.lastModified}}));
  return Response.redirect('./',303)}
