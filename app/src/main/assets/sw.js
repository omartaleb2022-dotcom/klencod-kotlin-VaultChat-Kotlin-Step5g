// Service Worker: الشبكة أول (حد أقصى 0.9 ثانية) ثم الكاش، فالتحديثات بتظهر فوراً وبيشتغل بدون نت
const SHELL='cc-shell-v109',RT='cc-rt-v12',MEDIA=['dev-song.m4a','ring.mp3'],GAME=['games/sfx.js','games/ultra-attack/index.html','games/ultra-attack/app.js','games/ultra-attack/app.css','games/skyline-birds/index.html','games/skyline-birds/style.css','games/skyline-birds/game.js','games/skyline-birds/sounds/lose.wav','games/skyline-birds/sounds/music.mp3','games/vault-chess/index.html','games/vault-chess/engine.js','games/melon-slice/index.html','games/snake/index.html','games/dama/index.html','games/domino-online/index.html','games/damma-online/index.html','games/damma/index.html','games/watermelon/index.html'];
const LIB=['https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.min.js','https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.worker.min.js','https://cdnjs.cloudflare.com/ajax/libs/jszip/3.10.1/jszip.min.js'];
const FB='https://www.gstatic.com/firebasejs/10.14.1/',SDK=['firebase-app.js','firebase-auth.js','firebase-database.js'].map(x=>FB+x);
self.addEventListener('install',e=>{
  e.waitUntil((async()=>{const c=await caches.open(SHELL);try{await c.addAll(['./','index.html'])}catch{}
    SDK.forEach(u=>{c.add(u).catch(()=>{})});
    MEDIA.forEach(u=>{c.add(u).catch(()=>{})});
    GAME.forEach(u=>{c.add(u).catch(()=>{})});
    LIB.forEach(u=>{c.add(new Request(u,{mode:'cors'})).catch(()=>{})})})());
  self.skipWaiting()});
self.addEventListener('activate',e=>{e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k!==SHELL&&k!==RT&&k!=='cc-ug-v1').map(k=>caches.delete(k)))).then(()=>self.clients.claim()))});
// المتصفح بيطلب الصوت على دفعات (Range)، فبنقطّع الملف المحفوظ بنفسنا
async function rangeFrom(m,req){
  const buf=await m.arrayBuffer(),h=/bytes=(\d*)-(\d*)/.exec(req.headers.get('range')||'');
  let s=h&&h[1]?+h[1]:0,e=h&&h[2]?+h[2]:buf.byteLength-1;e=Math.min(e,buf.byteLength-1);
  return new Response(buf.slice(s,e+1),{status:206,statusText:'Partial Content',headers:{'Content-Type':m.headers.get('Content-Type')||'audio/mpeg','Content-Range':'bytes '+s+'-'+e+'/'+buf.byteLength,'Content-Length':String(e-s+1),'Accept-Ranges':'bytes'}})}
self.addEventListener('fetch',e=>{
  const r=e.request;if(r.method!=='GET')return;const u=new URL(r.url);
  if(r.mode==='navigate'&&!u.pathname.includes('/games/')){
    e.respondWith((async()=>{
      const c=await caches.open(SHELL),m=await c.match('index.html');
      const net=fetch(r,{cache:'no-cache'}).then(res=>{if(res&&res.ok)c.put('index.html',res.clone());return res}).catch(()=>null);
      if(!m)return (await net)||(await caches.match('./'))||Response.error();
      e.waitUntil(net);return m;
      // الشبكة أول (حتى 2.5 ثانية) عشان التحديثات تظهر فوراً، وإلا الكاش (يعني يشتغل بدون نت وبنت بطيء)
      const first=await Promise.race([net,new Promise(z=>setTimeout(()=>z(null),900))]);
      if(first)return first;e.waitUntil(net);return m})());return}
  if(r.headers.has('range')&&u.origin===location.origin){
    e.respondWith((async()=>{const m=await caches.match(r.url,{ignoreSearch:true});return m?rangeFrom(m,r):fetch(r)})());return}
  if(u.origin===location.origin||/^(www\.gstatic\.com|fonts\.googleapis\.com|fonts\.gstatic\.com|cdnjs\.cloudflare\.com)$/.test(u.hostname)){
    e.respondWith((async()=>{
      const c=await caches.open(RT),m=await caches.match(r);
      const net=fetch(r).then(res=>{if(res&&res.ok&&res.status===200)c.put(r,res.clone());return res}).catch(()=>m);
      return m||net})())}});

self.addEventListener('notificationclick',e=>{e.notification.close();const p=e.notification.data&&e.notification.data.peer;
  e.waitUntil(self.clients.matchAll({type:'window',includeUncontrolled:true}).then(async l=>{if(!l[0])return self.clients.openWindow('./');const c=await l[0].focus();if(p)c.postMessage({openChat:p})}))});
