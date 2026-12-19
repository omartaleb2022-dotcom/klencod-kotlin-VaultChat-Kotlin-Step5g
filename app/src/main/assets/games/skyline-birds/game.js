(()=>{
'use strict';
const $=i=>document.getElementById(i),cv=$('c'),x=cv.getContext('2d');
const W=360,H=640,GAP=150,GR=70,PW=54,BX=90,D=2;
cv.width=W*D;cv.height=H*D;x.setTransform(D,0,0,D,0,0);

/* ---------- ألوان ---------- */
const shade=(h,f)=>{const n=parseInt(h.slice(1),16),m=f<0?0:255,p=Math.abs(f);
 return '#'+[n>>16,n>>8&255,n&255].map(v=>Math.round(v+(m-v)*p).toString(16).padStart(2,'0')).join('')};

/* ---------- 20 طير: الاسم، الجسم، البطن، المنقار ---------- */
const B=[["الأزرق","#3aa0ff","#e6f4ff","#ff9a1f"],["الأحمر","#e8423f","#ffd6d2","#ffb21f"],["الأخضر","#4cbf5a","#e6f8e3","#ff7a3a"],
["الأصفر","#ffd23a","#fff6cf","#ef7a00"],["البنفسجي","#a34bd6","#f1ddfb","#ffc93a"],["البرتقالي","#ff8c1a","#ffe3bf","#6b4226"],
["الوردي","#f67fb0","#ffe0ee","#ff9f1a"],["الرمادي","#8a9fb0","#e8eef2","#ffb21f"],["الفيروزي","#16c6c0","#dffaf8","#ff7f50"],
["البني","#8a5f48","#e6d3c8","#ffd23a"],["الأسود","#2f3a46","#9fb0bf","#ffc93a"],["الذهبي","#f2b705","#fff3b0","#d9480f"],
["الجليدي","#a9dcff","#ffffff","#1288d4"],["الناري","#ff4a1c","#ffb199","#ffe14a"],["النيون","#12e07a","#c6ffe0","#ff3d8b"],
["الملكي","#3947c9","#cdd2ff","#ffcf3a"],["الكرزي","#c2185b","#f9c0d6","#fff06a"],["الفضي","#c9d4dc","#ffffff","#ff6f1a"],
["الأسطوري","#7a4dff","#dccfff","#00dfff"],["الماسي","#22e6ff","#e6ffff","#ff1f4d"]];
const GLOW=[11,13,14,18,19];
const NB={en:["Blue","Red","Green","Yellow","Purple","Orange","Pink","Gray","Teal","Brown","Black","Golden","Icy","Fiery","Neon","Royal","Cherry","Silver","Legendary","Diamond"],
zh:["蓝鸟","红鸟","绿鸟","黄鸟","紫鸟","橙鸟","粉鸟","灰鸟","青鸟","棕鸟","黑鸟","金鸟","冰鸟","火鸟","霓虹鸟","皇家鸟","樱桃鸟","银鸟","传说鸟","钻石鸟"]};
const NT={en:["Natural Sky","Golden Sunset","Glowing Night","Desert","Snow","Space"],zh:["自然天空","金色日落","璀璨夜晚","沙漠","雪地","太空"]};
const LANGS={
ar:{play:"ابدأ اللعب",best:"أفضل نتيجة",shopB:"متجر الطيور",musicOn:"الموسيقى: تشغيل",musicOff:"الموسيقى: إيقاف",shopP:"متجر الأنابيب",shopPt:"متجر الأنابيب والمناظر",settings:"الإعدادات",lang:"اللغة",back:"رجوع",hint:"اضغط للطيران",over:"انتهت اللعبة",revive:"شاهد إعلان وكمّل",restart:"إعادة البدء",home:"الرئيسية",nxB:"اشترِ الطيور بالترتيب، وكل طير أغلى من اللي قبله",nxP:"كل نمط يغيّر شكل الأنبوب والسماء والأرض",all:"اشتريت كل الطيور!",used:"مستخدم",pick:"اختيار"},
en:{play:"Play",best:"Best",shopB:"Birds Shop",musicOn:"Music: On",musicOff:"Music: Off",shopP:"Pipes Shop",shopPt:"Pipes & Scenery Shop",settings:"Settings",lang:"Language",back:"Back",hint:"Tap to fly",over:"Game Over",revive:"Watch ad to continue",restart:"Restart",home:"Home",nxB:"Buy birds in order; each costs more than the last",nxP:"Each style changes pipes, sky and ground",all:"You own all the birds!",used:"Selected",pick:"Select"},
zh:{play:"开始游戏",best:"最高分",shopB:"小鸟商店",musicOn:"音乐：开",musicOff:"音乐：关",shopP:"管道商店",shopPt:"管道与场景商店",settings:"设置",lang:"语言",back:"返回",hint:"点击飞行",over:"游戏结束",revive:"看广告继续",restart:"重新开始",home:"主页",nxB:"按顺序购买小鸟，价格逐只上涨",nxP:"每种样式会改变管道、天空和地面",all:"你已拥有所有小鸟！",used:"使用中",pick:"选择"}};
const tx=k=>LANGS[S.lang][k];
const bn=i=>S.lang=='ar'?B[i][0]:NB[S.lang][i],tn=i=>S.lang=='ar'?TH[i].n:NT[S.lang][i];
function tr(){const L=S.lang,d=LANGS[L],h=document.documentElement;h.lang=L;h.dir=L=='ar'?'rtl':'ltr';
 document.querySelectorAll('[data-t]').forEach(e=>e.textContent=d[e.dataset.t]);

 $('mu').textContent=d[mOn?'musicOn':'musicOff'];
 document.querySelectorAll('[data-l]').forEach(e=>e.className='btn'+(e.dataset.l==L?'':' glass'))}

/* ---------- 6 مناظر / أنابيب ---------- */
const TH=[
{n:"سماء طبيعية",p:0,sky:["#3aa7e8","#bfe9ff"],hl:["#7cc96b","#4a9f4f"],gr:["#6cc04a","#3f8a2e"],pp:["#6fd04f","#2f7d2a","#b7f08f"]},
{n:"غروب ذهبي",p:60,sky:["#5b2a86","#ff8a50"],hl:["#7a3a6e","#4d2257"],gr:["#9a5a2a","#5a3216"],pp:["#e8884a","#8a3b1a","#ffc08a"]},
{n:"ليل مضيء",p:200,sky:["#050b2e","#26398a"],hl:["#1a2a66","#0f1a44"],gr:["#1f2d5c","#0d1536"],pp:["#6a7cff","#2a3aa8","#b3beff"]},
{n:"صحراء",p:450,sky:["#ffb74d","#fff0c0"],hl:["#e6b25c","#cf944a"],gr:["#e8c070","#b98a3a"],pp:["#3aa86a","#1b6a3a","#9be0b0"]},
{n:"ثلج",p:800,sky:["#8fa7bd","#eef6fb"],hl:["#ffffff","#dbe8f2"],gr:["#ffffff","#bcd0e0"],pp:["#6fd2ff","#1b86c4","#d4f3ff"]},
{n:"فضاء",p:1500,sky:["#040010","#3a1166"],hl:["#4a1f7a","#2a0f4a"],gr:["#3a1a5c","#1a0a30"],pp:["#ff4fa0","#8a1458","#ffb0d8"]}];

/* ---------- الحفظ ---------- */
let S={c:0,ob:[0],sb:0,op:[0],sp:0,hi:0,lang:'ar',music:true};
try{const r=JSON.parse(localStorage.getItem('skylineBirds2'));if(r)S=Object.assign(S,r)}catch(e){}
const save=()=>{try{localStorage.setItem('skylineBirds2',JSON.stringify(S))}catch(e){}};
const PR=[0,10,15,20,30,45,70,100,150,220,320,460,700,1000,1450,2200,3200,4600,7000,10000];
const bp=i=>PR[i];

/* ---------- صوت ---------- */
let ac;
function snd(f1,f2,d,type,v){try{ac=ac||new(window.AudioContext||window.webkitAudioContext)();const t=ac.currentTime,o=ac.createOscillator(),g=ac.createGain();
 o.type=type||'sine';o.frequency.setValueAtTime(f1,t);o.frequency.exponentialRampToValueAtTime(f2,t+d);
 g.gain.setValueAtTime(v||.07,t);g.gain.exponentialRampToValueAtTime(.0001,t+d);o.connect(g);g.connect(ac.destination);o.start(t);o.stop(t+d)}catch(e){}}

/* ---------- صوت الخسارة + الموسيقى ---------- */
const loseA=new Audio('sounds/lose.wav');loseA.volume=.9;
const mus=new Audio('sounds/music.mp3');mus.loop=true;mus.volume=.5;
let mOn=S.music!==false,mReady=false,musicBlock=false;
function musicStart(){mReady=true;if(mOn&&!musicBlock&&mus.paused)mus.play().catch(()=>{})}
function musicStop(){mus.pause()}
function musicResume(){musicBlock=false;musicStart()}
function lose(){musicBlock=true;musicStop();try{loseA.currentTime=0;loseA.play().catch(()=>{})}catch(e){}}
document.addEventListener('pointerdown',musicStart);document.addEventListener('keydown',musicStart);
const back=()=>{if(mReady)[0,250,900].forEach(d=>setTimeout(musicStart,d))};
document.addEventListener('visibilitychange',()=>{if(document.hidden)musicStop();else back()});
addEventListener('pageshow',back);addEventListener('focus',back);
mus.addEventListener('pause',()=>{if(!document.hidden&&!musicBlock&&mOn&&mReady)setTimeout(musicStart,300)});

/* ---------- رسم الطير ---------- */
function bird(c,i,px,py,s,rot,f){
 const d=B[i],bd=d[1],hi=shade(bd,.4),lo=shade(bd,-.32);
 c.save();c.translate(px,py);c.rotate(rot);c.scale(s/16,s/16);c.lineJoin='round';
 // ذيل
 c.fillStyle=lo;c.beginPath();c.moveTo(-12,-2);c.lineTo(-27,-9+f);c.lineTo(-24,-2);c.lineTo(-28,4);c.lineTo(-25,9);c.lineTo(-11,6);c.closePath();c.fill();
 // ريش الرأس
 if(i<15&&i%3==1){c.fillStyle=lo;for(let k=0;k<3;k++){c.beginPath();c.moveTo(-7+k*5,-10);c.lineTo(-9+k*6,-22-(k==1?5:0));c.lineTo(-1+k*5,-11);c.fill()}}
 if(i<15&&i%3==2){c.fillStyle=lo;c.beginPath();c.moveTo(-3,-12);c.quadraticCurveTo(-5,-27,9,-24);c.quadraticCurveTo(2,-20,4,-12);c.fill()}
 // الجسم
 if(GLOW.includes(i)){c.shadowColor=bd;c.shadowBlur=16}
 let g=c.createRadialGradient(-4,-6,2,0,0,20);g.addColorStop(0,hi);g.addColorStop(.55,bd);g.addColorStop(1,lo);
 c.fillStyle=g;c.beginPath();c.ellipse(0,0,18,14.5,0,0,7);c.fill();c.shadowBlur=0;
 c.strokeStyle=shade(bd,-.55);c.lineWidth=1.4;c.stroke();
 // بطن
 c.fillStyle=d[2];c.globalAlpha=.95;c.beginPath();c.ellipse(4,6.5,12,6.5,.12,0,7);c.fill();c.globalAlpha=1;
 // جناح
 c.save();c.translate(-6,2);c.rotate(f*.18);
 g=c.createLinearGradient(0,-6,0,8);g.addColorStop(0,bd);g.addColorStop(1,lo);c.fillStyle=g;
 c.beginPath();c.moveTo(8,-2);c.quadraticCurveTo(0,-9,-10,-3);c.quadraticCurveTo(-8,7,3,8);c.quadraticCurveTo(10,5,8,-2);c.fill();
 c.strokeStyle=shade(bd,-.5);c.lineWidth=1.2;c.stroke();
 c.strokeStyle=hi;c.lineWidth=1;c.beginPath();c.moveTo(-6,0);c.quadraticCurveTo(0,2,5,0);c.stroke();c.restore();
 // خد
 c.fillStyle='rgba(255,80,90,.32)';c.beginPath();c.arc(6,2.5,3.2,0,7);c.fill();
 // عين
 c.fillStyle='#fff';c.beginPath();c.arc(9,-5,5.4,0,7);c.fill();c.strokeStyle='#0005';c.lineWidth=.8;c.stroke();
 c.fillStyle='#14161c';c.beginPath();c.arc(10.5,-5,2.8,0,7);c.fill();
 c.fillStyle='#fff';c.beginPath();c.arc(11.5,-6.2,1.1,0,7);c.fill();
 // منقار
 c.fillStyle=d[3];c.beginPath();c.moveTo(14,-2.5);c.quadraticCurveTo(22,-2,25,1.5);c.lineTo(14,2);c.closePath();c.fill();
 c.fillStyle=shade(d[3],-.25);c.beginPath();c.moveTo(14,2);c.lineTo(25,1.5);c.quadraticCurveTo(21,6.5,14,6);c.closePath();c.fill();
 // تاج
 if(i>=15){c.fillStyle='#ffcf3a';c.strokeStyle='#8a5a00';c.lineWidth=1.2;c.beginPath();c.moveTo(-8,-12);c.lineTo(-9.5,-23);c.lineTo(-4,-18);c.lineTo(0,-25);c.lineTo(4,-18);c.lineTo(9.5,-23);c.lineTo(8,-12);c.closePath();c.fill();c.stroke();
  c.fillStyle='#ff3b6b';c.beginPath();c.arc(0,-15.5,1.9,0,7);c.fill()}
 c.restore()}

/* ---------- حالة اللعبة ---------- */
let st='menu',b,pipes=[],sc=0,fr=0,t=0,scroll=0,parts=[],shake=0,cur=1,revived=false,inv=0;
function hud(){$('sc').textContent=sc;$('cn').textContent=S.c.toLocaleString()}
function reset(){b={y:290,v:0,base:290};revived=false;inv=0;pipes=[];sc=0;fr=0;parts=[];hud()}
const show=(id,on)=>$(id).classList.toggle('on',on);
function toMenu(){musicResume();reset();st='menu';show('menu',true);show('over',false);$('hud').classList.remove('on');$('hint').style.display='none';$('best').textContent=S.hi}
function start(){musicResume();reset();st='ready';show('menu',false);show('over',false);$('hud').classList.add('on');$('hint').style.display='block'}
function flap(){
 if(st=='ready'){st='play';$('hint').style.display='none'}
 if(st!='play')return;
 b.v=-6.2;snd(520,820,.12,'triangle');
 for(let k=0;k<3;k++)parts.push({x:BX-14,y:b.y+4,vx:-1-Math.random(),vy:Math.random()-.2,l:18,c:'rgba(255,255,255,.7)',s:2.5})}
function revive(){
 musicResume();revived=true;show('over',false);$('hud').classList.add('on');parts=[];
 pipes=pipes.filter(p=>p.x>BX+80);const n=pipes[0];b.base=n?n.t+GAP/2:290;b.y=b.base;b.v=0;inv=90;st='ready';$('hint').style.display='block'}
/* ===== مكان الإعلان =====
   ضع هنا كود الإعلان المكافئ (Rewarded Ad). عند انتهاء الإعلان بنجاح استدعِ revive().
   مثال:  showMyAd(() => revive());
   حالياً (للتجربة) الزر يُحيي الطير مباشرة بدون إعلان. */
function watchAd(){
 if(typeof window.showRewardedAd=='function'){window.showRewardedAd(revive);return}
 revive()}
function die(){
 if(st!='play')return;st='over';shake=12;lose();
 for(let k=0;k<14;k++)parts.push({x:BX,y:b.y,vx:(Math.random()-.5)*7,vy:(Math.random()-.8)*6,l:50,c:B[S.sb][1],s:3+Math.random()*2});
 S.hi=Math.max(S.hi,sc);save();
 setTimeout(()=>{if(st!='over')return;$('rs').textContent=sc;$('rb').textContent=S.hi;$('rc').textContent=S.c.toLocaleString();$('rv').style.display=revived?'none':'';$('ag').className='btn'+(revived?'':' glass');show('over',true);$('hud').classList.remove('on')},650)}

/* ---------- الخلفية ---------- */
function hills(col,base,amp,sp,f){x.fillStyle=col;x.beginPath();x.moveTo(0,H);
 for(let i=0;i<=W;i+=10){const u=(i+scroll*sp)*f;x.lineTo(i,base+Math.sin(u)*amp+Math.sin(u*2.3)*amp*.4)}x.lineTo(W,H);x.fill()}
function glowCircle(cx,cy,r,c1,c2){const g=x.createRadialGradient(cx,cy,r*.2,cx,cy,r*2.2);g.addColorStop(0,c1);g.addColorStop(.45,c2);g.addColorStop(1,'rgba(255,255,255,0)');
 x.fillStyle=g;x.beginPath();x.arc(cx,cy,r*2.2,0,7);x.fill()}
function bg(T){
 const k=S.sp;let g=x.createLinearGradient(0,0,0,H-GR);g.addColorStop(0,T.sky[0]);g.addColorStop(1,T.sky[1]);x.fillStyle=g;x.fillRect(0,0,W,H);
 if(k==2||k==5){x.fillStyle='#fff';for(let i=0;i<60;i++){x.globalAlpha=.35+.65*Math.abs(Math.sin(t*.03+i*1.7));x.fillRect((i*97)%W,(i*61)%480,i%5?1.5:2.5,i%5?1.5:2.5)}x.globalAlpha=1}
 if(k==0)glowCircle(270,110,30,'#fffbe0','rgba(255,240,150,.35)');
 if(k==1)glowCircle(190,410,62,'#fff0b0','rgba(255,170,80,.45)');
 if(k==3)glowCircle(270,120,32,'#fff7c2','rgba(255,220,120,.4)');
 if(k==2){glowCircle(275,100,24,'#fffbe0','rgba(255,250,200,.25)');x.fillStyle='#fffbe0';x.beginPath();x.arc(275,100,24,0,7);x.fill();x.fillStyle='#1c2a70';x.beginPath();x.arc(286,94,22,0,7);x.fill()}
 if(k==5){const pg=x.createRadialGradient(70,140,4,80,150,34);pg.addColorStop(0,'#ffd0a0');pg.addColorStop(1,'#c2446e');x.fillStyle=pg;x.beginPath();x.arc(80,150,34,0,7);x.fill();
  x.strokeStyle='#ffe0f0aa';x.lineWidth=4;x.beginPath();x.ellipse(80,150,56,12,-.35,0,7);x.stroke();
  x.fillStyle='#7e57c2';x.beginPath();x.arc(290,330,18,0,7);x.fill()}
 if(k==0||k==3||k==4){x.fillStyle=k==4?'rgba(255,255,255,.55)':'rgba(255,255,255,.85)';
  for(let i=0;i<4;i++){const L=W+170,cx=((i*150-scroll*(.2+i*.06))%L+L)%L-85,cy=70+i*62;x.beginPath();x.arc(cx,cy,22,0,7);x.arc(cx+26,cy+4,18,0,7);x.arc(cx-24,cy+6,16,0,7);x.arc(cx+4,cy-10,17,0,7);x.fill()}}
 hills(T.hl[0],430,28,.18,.012);hills(T.hl[1],488,20,.45,.02);
 if(k==4){x.fillStyle='#fff';for(let i=0;i<40;i++){x.beginPath();x.arc((i*53+Math.sin(t*.02+i)*18+W*3)%W,(i*79+t*(.7+i%3*.45))%H,1.8+i%3*.5,0,7);x.fill()}}
}
function ground(T){
 let g=x.createLinearGradient(0,H-GR,0,H);g.addColorStop(0,T.gr[0]);g.addColorStop(1,T.gr[1]);x.fillStyle=g;x.fillRect(0,H-GR,W,GR);
 x.fillStyle='rgba(0,0,0,.09)';for(let i=-1;i<10;i++){const sx=i*40-scroll%40;x.beginPath();x.moveTo(sx,H-GR+12);x.lineTo(sx+20,H-GR+12);x.lineTo(sx+8,H);x.lineTo(sx-12,H);x.fill()}
 x.fillStyle='rgba(255,255,255,.35)';x.fillRect(0,H-GR,W,4);x.fillStyle='rgba(0,0,0,.25)';x.fillRect(0,H-GR+4,W,3)}

/* ---------- الأنابيب ---------- */
function pipeDraw(T,px,top){
 const [m,d,l]=T.pp,k=S.sp,bot=top+GAP;x.save();
 if(k==2||k==5){x.shadowColor=m;x.shadowBlur=14}
 const grad=(a,w)=>{const g=x.createLinearGradient(a,0,a+w,0);g.addColorStop(0,d);g.addColorStop(.28,l);g.addColorStop(.55,m);g.addColorStop(1,d);return g};
 const box=(a,y,w,h)=>{x.fillStyle=grad(a,w);x.fillRect(a,y,w,h);x.strokeStyle='rgba(0,0,0,.5)';x.lineWidth=2;x.strokeRect(a,y,w,h)};
 box(px,0,PW,top-26);box(px-4,top-26,PW+8,26);
 box(px,bot+26,PW,H-bot-26);box(px-4,bot,PW+8,26);
 if(k==4){x.shadowBlur=0;x.fillStyle='#fff';x.beginPath();x.ellipse(px+PW/2,bot,PW/2+5,9,0,Math.PI,0);x.fill()}
 x.restore()}

/* ---------- الحلقة الرئيسية ---------- */
let last=0;
function loop(ts){
 ts=ts||16.7;const k=Math.min(2.5,Math.max(.3,(ts-(last||ts-16.7))/16.67));last=ts;
 t++;const T=TH[S.sp];
 if(st!='over')scroll+=2.5*k;
 x.save();if(shake>0){x.translate((Math.random()-.5)*shake,(Math.random()-.5)*shake);shake-=.8}
 bg(T);
 if(st=='play'){
  if(inv>0)inv-=k;
  b.v=Math.min(b.v+.3*k,7.5);b.y+=b.v*k;fr++;
  if(!pipes.length||pipes[pipes.length-1].x<W-225)pipes.push({x:W+10,t:70+Math.random()*(H-GR-GAP-140),p:0});
  for(const p of pipes){
   p.x-=2.5*k;
   if(!p.p&&p.x+PW<BX){p.p=1;sc++;S.c++;save();hud();snd(988,1319,.12,'square',.12);setTimeout(()=>snd(1319,1760,.2,'triangle',.14),70);
    for(let k=0;k<6;k++)parts.push({x:BX+18,y:b.y-16,vx:(Math.random()-.5)*3,vy:-1-Math.random()*2,l:30,c:'#ffd24a',s:2.5});
    parts.push({x:BX+10,y:b.y-26,vx:0,vy:-1,l:40,txt:'+1'})}
   if(inv<=0&&BX+11>p.x-4&&BX-11<p.x+PW+4&&(b.y-11<p.t||b.y+11>p.t+GAP))die()}
  pipes=pipes.filter(p=>p.x>-70);
  if(b.y<12){b.y=12;b.v=0}
  if(b.y+12>=H-GR){b.y=H-GR-12;die()}
 }else if(st=='ready'||st=='menu'){b.y=b.base+Math.sin(t*.07)*12;b.v=0}
 else if(st=='over'){b.v+=.4*k;b.y=Math.min(b.y+b.v*k,H-GR-12)}
 for(const p of pipes)pipeDraw(T,p.x,p.t);
 ground(T);
 const rot=st=='over'?1.4:Math.max(-.45,Math.min(1.1,b.v*.07));
 x.globalAlpha=inv>0&&(t>>2)&1?.45:1;
 bird(x,S.sb,BX,b.y,15,rot,Math.sin(t*(st=='over'?0:.55))*3);x.globalAlpha=1;
 for(const p of parts){p.x+=p.vx;p.y+=p.vy;if(!p.txt)p.vy+=.15;p.l--;x.globalAlpha=Math.max(0,p.l/30);
  if(p.txt){x.fillStyle='#ffd24a';x.strokeStyle='#5a3a00';x.lineWidth=3;x.font='900 22px sans-serif';x.strokeText(p.txt,p.x,p.y);x.fillText(p.txt,p.x,p.y)}
  else{x.fillStyle=p.c;x.beginPath();x.arc(p.x,p.y,p.s,0,7);x.fill()}}
 x.globalAlpha=1;parts=parts.filter(p=>p.l>0);
 x.restore();requestAnimationFrame(loop)}

/* ---------- المتاجر ---------- */
function prev(c,T){const g=c.getContext('2d');g.scale(2,2);const w=140,h=80;
 let gr=g.createLinearGradient(0,0,0,h);gr.addColorStop(0,T.sky[0]);gr.addColorStop(1,T.sky[1]);g.fillStyle=gr;g.fillRect(0,0,w,h);
 g.fillStyle=T.hl[0];g.beginPath();g.ellipse(30,h-14,55,24,0,0,7);g.fill();g.fillStyle=T.hl[1];g.beginPath();g.ellipse(105,h-10,60,20,0,0,7);g.fill();
 g.fillStyle=T.pp[0];g.strokeStyle=T.pp[1];g.lineWidth=2;
 for(const r of [[w-44,0,22,24],[w-48,22,30,10],[w-48,h-46,30,10],[w-44,h-36,22,30]]){g.fillRect(...r);g.strokeRect(...r)}
 g.fillStyle=T.gr[0];g.fillRect(0,h-12,w,12);g.fillStyle=T.gr[1];g.fillRect(0,h-6,w,6)}
function lockIcon(q){
 q.globalCompositeOperation='source-atop';q.fillStyle='rgba(8,14,28,.85)';q.fillRect(0,0,80,80);q.globalCompositeOperation='source-over';
 q.strokeStyle='#ffd24a';q.lineWidth=4;q.beginPath();q.moveTo(31,40);q.lineTo(31,34);q.arc(40,34,9,Math.PI,0);q.lineTo(49,40);q.stroke();
 q.fillStyle='#ffd24a';q.fillRect(26,40,28,22);q.fillStyle='#5a3a00';q.beginPath();q.arc(40,49,3.5,0,7);q.fill();q.fillRect(38.5,50,3,7)}
function shop(m){
 cur=m;show('shop',true);
 $('stt').textContent=m?tx('shopB'):tx('shopPt');$('scn').textContent=S.c.toLocaleString();
  $('nx').textContent=m?(S.ob.length>=B.length?tx('all'):tx('nxB')):tx('nxP');
 const g=$('grid'),y0=g.scrollTop;g.innerHTML='';
 (m?B:TH).forEach((d,i)=>{
  const nxt=m?B.findIndex((_,j)=>!S.ob.includes(j)):-1,own=(m?S.ob:S.op).includes(i),lock=m&&!own&&i!=nxt,sel=(m?S.sb:S.sp)==i,pr=m?bp(i):d.p,cd=document.createElement('div');cd.className='cd'+(sel?' sel':'');
  const c=document.createElement('canvas');
  if(m){c.width=c.height=160;c.style.cssText='width:80px;height:80px';const q=c.getContext('2d');q.scale(2,2);bird(q,i,38,42,19,-.1,0);if(lock)lockIcon(q)}
  else{c.width=280;c.height=160;c.className='pv';c.style.aspectRatio='140/80';prev(c,d)}
  if(lock){cd.className+=' lk';const sp=document.createElement('div');sp.className='sp';cd.append(c,sp);g.append(cd);return}
  cd.append(c,document.createTextNode(m?bn(i):tn(i)));
  const bt=document.createElement('button');bt.className='btn sm'+(own?' glass':'');
  if(own){bt.textContent=sel?tx('used'):tx('pick');bt.disabled=sel;bt.onclick=()=>{if(m)S.sb=i;else S.sp=i;save();shop(m)}}
  else{bt.innerHTML='<i class="coin"></i>'+pr.toLocaleString();bt.disabled=S.c<pr;
   bt.onclick=()=>{if(S.c<pr)return;S.c-=pr;(m?S.ob:S.op).push(i);if(m)S.sb=i;else S.sp=i;save();hud();snd(660,1100,.25,'triangle');shop(m)}}
  cd.append(bt);g.append(cd)});
 g.scrollTop=y0}
function closeShop(){show('shop',false);hud();$('rc').textContent=S.c.toLocaleString()}

/* ---------- الأحداث ---------- */
$('pl').onclick=start;$('ag').onclick=start;$('mn').onclick=toMenu;
$('b1').onclick=()=>shop(1);$('p1').onclick=()=>shop(0);
$('mu').onclick=()=>{mOn=!mOn;S.music=mOn;save();if(mOn)musicStart();else musicStop();tr()};
$('rv').onclick=watchAd;$('st1').onclick=()=>{show('menu',false);show('set',true)};$('sb').onclick=()=>{show('set',false);show('menu',true)};
document.querySelectorAll('[data-l]').forEach(e=>e.onclick=()=>{S.lang=e.dataset.l;save();tr()});$('cl').onclick=closeShop;
cv.addEventListener('pointerdown',e=>{e.preventDefault();flap()});
addEventListener('keydown',e=>{
 if(e.code!='Space'&&e.code!='ArrowUp')return;e.preventDefault();
 if(['shop','set'].some(i=>$(i).classList.contains('on')))return;
 if(st=='menu')start();else flap()});
tr();toMenu();loop();
})();
