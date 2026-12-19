/* VAULT SFX — مؤثرات صوتية واقعية مولّدة برمجياً (بدون ملفات صوت، تعمل أوفلاين)
   الاستخدام: VSFX.play('domino.place')  |  VSFX.setOn(false)  |  VSFX.isOn() */
(function(){
'use strict';
var AC=null,master=null,dry=null,wet=null,rev=null,nb=null,on=true,KEY='vault_sfx_on';
try{on=localStorage.getItem(KEY)!=='0'}catch(e){}
function init(){
  if(AC){if(AC.state==='suspended')AC.resume();return AC}
  try{
    AC=new(window.AudioContext||window.webkitAudioContext)();
    var cm=AC.createDynamicsCompressor();cm.threshold.value=-14;cm.knee.value=10;cm.ratio.value=6;cm.attack.value=.002;cm.release.value=.18;
    master=AC.createGain();master.gain.value=1.15;master.connect(cm);cm.connect(AC.destination);
    dry=AC.createGain();dry.connect(master);
    /* صدى: استجابة نبضية مولّدة (ضجيج يتلاشى تدريجياً) */
    var len=Math.floor(AC.sampleRate*1.7),ir=AC.createBuffer(2,len,AC.sampleRate);
    for(var c=0;c<2;c++){var d=ir.getChannelData(c);for(var i=0;i<len;i++){d[i]=(Math.random()*2-1)*Math.pow(1-i/len,3.2)}}
    rev=AC.createConvolver();rev.buffer=ir;
    var hp=AC.createBiquadFilter();hp.type='highpass';hp.frequency.value=380;
    wet=AC.createGain();wet.gain.value=.55;rev.connect(hp);hp.connect(wet);wet.connect(master);
    nb=AC.createBuffer(1,AC.sampleRate,AC.sampleRate);var n=nb.getChannelData(0);for(var j=0;j<n.length;j++)n[j]=Math.random()*2-1;
    document.addEventListener('visibilitychange',function(){if(!AC)return;if(document.hidden)AC.suspend();else AC.resume()});
  }catch(e){AC=null}
  return AC}
/* مسار الإخراج: جاف + نسبة صدى */
function out(g,echo){var o=AC.createGain();o.gain.value=g==null?1:g;o.connect(dry);if(echo){var s=AC.createGain();s.gain.value=echo;o.connect(s);s.connect(rev)}return o}
function R(a,b){return a+Math.random()*(b-a)}
function tone(dest,f,t,dur,type,g,f2,att){
  var o=AC.createOscillator(),v=AC.createGain();o.type=type||'sine';o.frequency.setValueAtTime(f,t);
  if(f2)o.frequency.exponentialRampToValueAtTime(f2,t+dur);att=att||.002;
  v.gain.setValueAtTime(.0001,t);v.gain.linearRampToValueAtTime(g,t+att);v.gain.exponentialRampToValueAtTime(.0001,t+dur);
  o.connect(v);v.connect(dest);o.start(t);o.stop(t+dur+.03)}
function noise(dest,t,dur,type,f,q,g,f2){
  var s=AC.createBufferSource(),b=AC.createBiquadFilter(),v=AC.createGain();s.buffer=nb;s.playbackRate.value=R(.9,1.1);
  b.type=type;b.frequency.setValueAtTime(f,t);if(f2)b.frequency.exponentialRampToValueAtTime(f2,t+dur);b.Q.value=q;
  v.gain.setValueAtTime(g,t);v.gain.exponentialRampToValueAtTime(.0001,t+dur);
  s.connect(b);b.connect(v);v.connect(dest);s.start(t,R(0,.5));s.stop(t+dur+.02)}

/* ===== أصوات أساسية ===== */
/* نقرة حجر دومينو (سيراميك/عظم على خشب): طقة حادة + جسم رنّان + دقّة خشبية منخفضة */
function dClack(t,v,echo){
  v=v||1;var o=out(.95*v,echo==null?.22:echo),p=R(.94,1.07);
  noise(o,t,.014,'bandpass',3400*p,2.2,1.5);
  tone(o,1850*p,t,.05,'sine',.55,1500*p);
  tone(o,2760*p,t,.035,'sine',.3);
  tone(o,235*p,t,.085,'sine',.9,170*p);
  tone(o,120*p,t,.11,'sine',.55)}
/* طقّة قطعة خشب (شطرنج/داما) */
function wood(t,v,echo,pitch){
  v=v||1;pitch=pitch||1;var o=out(.9*v,echo==null?.5:echo),p=R(.95,1.05)*pitch;
  noise(o,t,.02,'bandpass',2300*p,1.6,1.5);
  tone(o,330*p,t,.1,'sine',.95,210*p);
  tone(o,640*p,t,.05,'triangle',.35,420*p);
  tone(o,110*p,t,.13,'sine',.6)}
function bell(t,f,g,echo){var o=out(g||.4,echo==null?.6:echo);tone(o,f,t,1.3,'sine',.6);tone(o,f*2.76,t,.7,'sine',.18);tone(o,f*5.4,t,.3,'sine',.07)}
function seq(arr,t,step,fn){arr.forEach(function(n,i){fn(t+i*step,n)})}
function mid(n){return 440*Math.pow(2,(n-69)/12)}

var S={
 /* ---- الدومينو ---- */
 'domino.place':function(t){dClack(t,1.1,.3);dClack(t+.045,.35,.15)},  /* وضع حجر + ارتداد خفيف */
 'domino.select':function(t){var o=out(.5,.05);noise(o,t,.012,'bandpass',2600,2,.8);tone(o,900,t,.04,'sine',.3)},
 'domino.deal':function(t){for(var i=0;i<7;i++)dClack(t+i*.07+R(0,.012),.55+i*.03,.12)},
 'domino.draw':function(t){var o=out(.7,.12);noise(o,t,.22,'bandpass',900,.9,.5,2600);dClack(t+.2,.7,.15)},
 'domino.pass':function(t){var o=out(.8,.25);tone(o,150,t,.12,'sine',.9,110);tone(o,150,t+.17,.12,'sine',.9,110);noise(o,t,.02,'lowpass',900,.5,.8);noise(o,t+.17,.02,'lowpass',900,.5,.8)},
 'domino.turn':function(t){var o=out(.5,.4);tone(o,mid(88),t,.35,'sine',.3);tone(o,mid(95),t+.08,.4,'sine',.2)},
 'domino.shuffle':function(t){for(var i=0;i<14;i++){var o=out(.5,.1);noise(o,t+i*.045,.05,'bandpass',R(1200,2600),1.1,.6)}dClack(t+.7,.6,.2)},
 /* ---- الشطرنج ---- */
 'chess.move':function(t){wood(t,1,.55)},
 'chess.capture':function(t){wood(t,1.25,.6,.9);wood(t+.06,.9,.5,.75);var o=out(.6,.4);noise(o,t,.12,'lowpass',1200,.6,.7)},
 'chess.check':function(t){wood(t,1,.5);bell(t+.1,mid(81),.35,.75)},
 'chess.castle':function(t){wood(t,1,.55);wood(t+.13,.9,.55,1.1)},
 'chess.promote':function(t){wood(t,1,.5);seq([72,76,79,84],t+.1,.08,function(tt,n){bell(tt,mid(n),.22,.6)})},
 /* ---- عام ---- */
 'win':function(t){seq([60,64,67,72,76,79],t,.11,function(tt,n){var o=out(.4,.5);tone(o,mid(n),tt,.8,'triangle',.5);tone(o,mid(n-12),tt,.8,'sine',.3)})},
 'lose':function(t){seq([67,64,60,55],t,.22,function(tt,n){var o=out(.45,.5);tone(o,mid(n),tt,.7,'triangle',.5)})},
 'draw':function(t){var o=out(.45,.5);tone(o,mid(64),t,.6,'triangle',.5);tone(o,mid(60),t+.25,.7,'triangle',.5)},
 'error':function(t){var o=out(.4,.1);tone(o,160,t,.16,'square',.3,110)},
 'tick':function(t){var o=out(.35,0);tone(o,1500,t,.03,'square',.18)}
};
function play(name){
  if(!on)return;if(!init())return;
  var f=S[name];if(!f)return;
  try{f(AC.currentTime+.005)}catch(e){}}
window.VSFX={play:play,init:init,isOn:function(){return on},
  setOn:function(v){on=!!v;try{localStorage.setItem(KEY,on?'1':'0')}catch(e){}if(on)init()}};
/* فكّ قفل الصوت عند أول لمسة (سياسة المتصفح) */
['pointerdown','touchstart','keydown'].forEach(function(e){document.addEventListener(e,function(){if(on)init()},{passive:true})});
})();
