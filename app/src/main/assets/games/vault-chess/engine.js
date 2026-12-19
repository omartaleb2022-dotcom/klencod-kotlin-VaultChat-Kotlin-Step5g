/* VAULT CHESS engine: legal moves, check/mate/draw detection, alpha-beta AI */
(function(G){
'use strict';
var FILES='abcdefgh';
var N=[[-2,-1],[-2,1],[-1,-2],[-1,2],[1,-2],[1,2],[2,-1],[2,1]],K=[[-1,-1],[-1,0],[-1,1],[0,-1],[0,1],[1,-1],[1,0],[1,1]],DG=[[-1,-1],[-1,1],[1,-1],[1,1]],OR=[[-1,0],[1,0],[0,-1],[0,1]];
function newState(){var b=Array(64).fill(null),bk=['r','n','b','q','k','b','n','r'];for(var c=0;c<8;c++){b[c]='b'+bk[c];b[8+c]='bp';b[48+c]='wp';b[56+c]='w'+bk[c]}return{b:b,t:'w',cs:{wK:1,wQ:1,bK:1,bQ:1},ep:-1,hm:0,fm:1}}
function sqName(i){return FILES[i&7]+(8-(i>>3))}
function sqIdx(s){return (8-(+s[1]))*8+FILES.indexOf(s[0])}
function attacked(b,i,by){var r=i>>3,c=i&7,k,d,rr,cc,p;
  var pr=by==='w'?r+1:r-1;if(pr>=0&&pr<8){for(d=-1;d<=1;d+=2){cc=c+d;if(cc>=0&&cc<8&&b[pr*8+cc]===by+'p')return true}}
  for(k=0;k<8;k++){rr=r+N[k][0];cc=c+N[k][1];if(rr>=0&&rr<8&&cc>=0&&cc<8&&b[rr*8+cc]===by+'n')return true;
    rr=r+K[k][0];cc=c+K[k][1];if(rr>=0&&rr<8&&cc>=0&&cc<8&&b[rr*8+cc]===by+'k')return true}
  for(k=0;k<4;k++){rr=r+DG[k][0];cc=c+DG[k][1];while(rr>=0&&rr<8&&cc>=0&&cc<8){p=b[rr*8+cc];if(p){if(p[0]===by&&(p[1]==='b'||p[1]==='q'))return true;break}rr+=DG[k][0];cc+=DG[k][1]}
    rr=r+OR[k][0];cc=c+OR[k][1];while(rr>=0&&rr<8&&cc>=0&&cc<8){p=b[rr*8+cc];if(p){if(p[0]===by&&(p[1]==='r'||p[1]==='q'))return true;break}rr+=OR[k][0];cc+=OR[k][1]}}
  return false}
function pseudo(S){var out=[],b=S.b,t=S.t,o=t==='w'?'b':'w',i,k,r,c,p,rr,cc,q,d;
  function addP(f,to,prRow){if(prRow){['q','r','b','n'].forEach(function(x){out.push({f:f,t:to,pr:x})})}else out.push({f:f,t:to})}
  for(i=0;i<64;i++){p=b[i];if(!p||p[0]!==t)continue;r=i>>3;c=i&7;var ty=p[1];
    if(ty==='p'){var dr=t==='w'?-1:1,sr=t==='w'?6:1,pe=t==='w'?0:7,r1=r+dr;
      if(r1>=0&&r1<8){
        if(!b[r1*8+c]){addP(i,r1*8+c,r1===pe);if(r===sr&&!b[(r+2*dr)*8+c])out.push({f:i,t:(r+2*dr)*8+c,dp:1})}
        for(d=-1;d<=1;d+=2){cc=c+d;if(cc<0||cc>7)continue;var ti=r1*8+cc;q=b[ti];
          if(q&&q[0]===o)addP(i,ti,r1===pe);else if(!q&&ti===S.ep)out.push({f:i,t:ti,ep:1})}}}
    else if(ty==='n'||ty==='k'){var arr=ty==='n'?N:K;
      for(k=0;k<8;k++){rr=r+arr[k][0];cc=c+arr[k][1];if(rr<0||rr>7||cc<0||cc>7)continue;q=b[rr*8+cc];if(!q||q[0]===o)out.push({f:i,t:rr*8+cc})}
      if(ty==='k'){var hr=t==='w'?7:0;if(i===hr*8+4&&!attacked(b,i,o)){
        if(S.cs[t+'K']&&b[hr*8+7]===t+'r'&&!b[hr*8+5]&&!b[hr*8+6]&&!attacked(b,hr*8+5,o)&&!attacked(b,hr*8+6,o))out.push({f:i,t:hr*8+6,cs:'K'});
        if(S.cs[t+'Q']&&b[hr*8]===t+'r'&&!b[hr*8+1]&&!b[hr*8+2]&&!b[hr*8+3]&&!attacked(b,hr*8+3,o)&&!attacked(b,hr*8+2,o))out.push({f:i,t:hr*8+2,cs:'Q'})}}}
    else{var dirs=ty==='b'?DG:ty==='r'?OR:DG.concat(OR);
      for(k=0;k<dirs.length;k++){rr=r+dirs[k][0];cc=c+dirs[k][1];while(rr>=0&&rr<8&&cc>=0&&cc<8){q=b[rr*8+cc];if(!q)out.push({f:i,t:rr*8+cc});else{if(q[0]===o)out.push({f:i,t:rr*8+cc});break}rr+=dirs[k][0];cc+=dirs[k][1]}}}}
  return out}
function apply(S,m){var b=S.b.slice(),t=S.t,p=b[m.f],cap=b[m.t],cs={wK:S.cs.wK,wQ:S.cs.wQ,bK:S.cs.bK,bQ:S.cs.bQ},ep=-1;
  b[m.t]=m.pr?t+m.pr:p;b[m.f]=null;
  if(m.ep)b[m.t+(t==='w'?8:-8)]=null;
  if(m.cs==='K'){b[m.t-1]=b[m.t+1];b[m.t+1]=null}
  if(m.cs==='Q'){b[m.t+1]=b[m.t-2];b[m.t-2]=null}
  if(m.dp)ep=(m.f+m.t)/2;
  if(p[1]==='k'){cs[t+'K']=0;cs[t+'Q']=0}
  if(m.f===63||m.t===63)cs.wK=0;if(m.f===56||m.t===56)cs.wQ=0;if(m.f===7||m.t===7)cs.bK=0;if(m.f===0||m.t===0)cs.bQ=0;
  return{b:b,t:t==='w'?'b':'w',cs:cs,ep:ep,hm:(p[1]==='p'||cap||m.ep)?0:S.hm+1,fm:S.fm+(t==='b'?1:0)}}
function kingSq(b,t){for(var i=0;i<64;i++)if(b[i]===t+'k')return i;return -1}
function inCheck(S,t){t=t||S.t;var k=kingSq(S.b,t);return k>=0&&attacked(S.b,k,t==='w'?'b':'w')}
function legal(S){var ps=pseudo(S),out=[],t=S.t,o=t==='w'?'b':'w';
  for(var i=0;i<ps.length;i++){var n=apply(S,ps[i]),k=kingSq(n.b,t);if(k>=0&&!attacked(n.b,k,o))out.push(ps[i])}
  return out}
function uci(m){return sqName(m.f)+sqName(m.t)+(m.pr||'')}
function fromUci(S,u,list){list=list||legal(S);var f=sqIdx(u.slice(0,2)),t=sqIdx(u.slice(2,4)),pr=u[4]||'';
  for(var i=0;i<list.length;i++){var m=list[i];if(m.f===f&&m.t===t&&(m.pr||'')===pr)return m}return null}
function key(S){return S.b.map(function(x){return x||'-'}).join('')+S.t+S.cs.wK+S.cs.wQ+S.cs.bK+S.cs.bQ+S.ep}
function insufficient(S){var n=[],i,p;for(i=0;i<64;i++){p=S.b[i];if(p&&p[1]!=='k'){if(p[1]==='p'||p[1]==='r'||p[1]==='q')return false;n.push(p)}}
  if(n.length<=1)return true;
  if(n.every(function(x){return x[1]==='b'})){var cols={};for(i=0;i<64;i++){p=S.b[i];if(p&&p[1]==='b')cols[((i>>3)+(i&7))&1]=1}return Object.keys(cols).length===1}
  return false}
/* status of position: {over,res:'mate'|'stalemate'|'fifty'|'material'|'repeat',winner} */
function status(S,keys){var L=legal(S);
  if(!L.length)return inCheck(S)?{over:1,res:'mate',winner:S.t==='w'?'b':'w'}:{over:1,res:'stalemate',winner:null};
  if(S.hm>=100)return{over:1,res:'fifty',winner:null};
  if(insufficient(S))return{over:1,res:'material',winner:null};
  if(keys){var k=key(S),c=0;for(var i=0;i<keys.length;i++)if(keys[i]===k)c++;if(c>=3)return{over:1,res:'repeat',winner:null}}
  return{over:0}}
/* ---- AI ---- */
var V={p:100,n:320,b:335,r:500,q:900,k:0};
var PP=[0,0,0,0,0,0,0,0,50,50,50,50,50,50,50,50,10,10,20,30,30,20,10,10,5,5,10,25,25,10,5,5,0,0,0,20,20,0,0,0,5,-5,-10,0,0,-10,-5,5,5,10,10,-20,-20,10,10,5,0,0,0,0,0,0,0,0];
var PN=[-50,-40,-30,-30,-30,-30,-40,-50,-40,-20,0,0,0,0,-20,-40,-30,0,10,15,15,10,0,-30,-30,5,15,20,20,15,5,-30,-30,0,15,20,20,15,0,-30,-30,5,10,15,15,10,5,-30,-40,-20,0,5,5,0,-20,-40,-50,-40,-30,-30,-30,-30,-40,-50];
var PB=[-20,-10,-10,-10,-10,-10,-10,-20,-10,0,0,0,0,0,0,-10,-10,0,5,10,10,5,0,-10,-10,5,5,10,10,5,5,-10,-10,0,10,10,10,10,0,-10,-10,10,10,10,10,10,10,-10,-10,5,0,0,0,0,5,-10,-20,-10,-10,-10,-10,-10,-10,-20];
var PR=[0,0,0,0,0,0,0,0,5,10,10,10,10,10,10,5,-5,0,0,0,0,0,0,-5,-5,0,0,0,0,0,0,-5,-5,0,0,0,0,0,0,-5,-5,0,0,0,0,0,0,-5,-5,0,0,0,0,0,0,-5,0,0,0,5,5,0,0,0];
var PK=[-30,-40,-40,-50,-50,-40,-40,-30,-30,-40,-40,-50,-50,-40,-40,-30,-30,-40,-40,-50,-50,-40,-40,-30,-30,-40,-40,-50,-50,-40,-40,-30,-20,-30,-30,-40,-40,-30,-30,-20,-10,-20,-20,-20,-20,-20,-20,-10,20,20,0,0,0,0,20,20,20,30,10,0,0,10,30,20];
var PT={p:PP,n:PN,b:PB,r:PR,q:null,k:PK};
function evalS(S){var s=0,b=S.b,i,p,v,t;
  for(i=0;i<64;i++){p=b[i];if(!p)continue;t=p[0];v=V[p[1]];var tb=PT[p[1]];if(tb)v+=t==='w'?tb[i]:tb[i^56];s+=t==='w'?v:-v}
  return S.t==='w'?s:-s}
var ctx;
function order(S,ms){var b=S.b;for(var i=0;i<ms.length;i++){var m=ms[i],c=b[m.t],sc=0;if(c)sc=10*V[c[1]]-V[b[m.f][1]]+1000;else if(m.ep)sc=1100;if(m.pr)sc+=V[m.pr];m.o=sc}
  ms.sort(function(a,b2){return b2.o-a.o})}
function qs(S,a,b,d){if(++ctx.n>ctx.max)throw 'T';var st=evalS(S);if(d<=0)return st;if(st>=b)return st;if(st>a)a=st;
  var ms=legal(S).filter(function(m){return S.b[m.t]||m.ep||m.pr});order(S,ms);
  for(var i=0;i<ms.length;i++){var sc=-qs(apply(S,ms[i]),-b,-a,d-1);if(sc>=b)return sc;if(sc>a)a=sc}return a}
function nega(S,d,a,b,ply){if(++ctx.n>ctx.max)throw 'T';
  var ms=legal(S);if(!ms.length)return inCheck(S)?-30000+ply:0;
  if(S.hm>=100||insufficient(S))return 0;
  if(d<=0)return qs(S,a,b,3);
  order(S,ms);var best=-1e9;
  for(var i=0;i<ms.length;i++){var sc=-nega(apply(S,ms[i]),d-1,-b,-a,ply+1);if(sc>best)best=sc;if(sc>a)a=sc;if(a>=b)break}
  return best}
/* level 1 easy, 2 medium, 3 hard */
function pick(S,level,keys){var ms=legal(S);if(!ms.length)return null;if(ms.length===1)return ms[0];
  var maxD=level===1?1:level===2?2:4,limit=level===1?400:level===2?4000:90000,deadline=Date.now()+(level===3?1500:600),best=null,bestSc=-1e9;
  order(S,ms);
  if(level===1){ctx={n:0,max:1e9};var arr=ms.map(function(m){return{m:m,s:-nega(apply(S,m),0,-1e9,1e9,1)+Math.random()*220}});arr.sort(function(a,b){return b.s-a.s});return arr[0].m}
  for(var d=1;d<=maxD;d++){
    ctx={n:0,max:limit*d*8};var cur=null,curSc=-1e9,done=true;
    try{for(var i=0;i<ms.length;i++){var n=apply(S,ms[i]),sc=-nega(n,d-1,-1e9,-curSc+0,1);
        if(keys&&keys.indexOf(key(n))>=0)sc-=30;
        if(Date.now()>deadline&&d>1){done=false;break}
        if(sc>curSc){curSc=sc;cur=ms[i]}}}
    catch(e){if(e!=='T')throw e;done=false}
    if(done&&cur){best=cur;bestSc=curSc;ms.sort(function(a,b2){return a===best?-1:b2===best?1:0});if(bestSc>20000)break}
    else{if(!best&&cur)best=cur;break}
    if(Date.now()>deadline)break}
  return best||ms[0]}
G.VC={newState:newState,legal:legal,apply:apply,inCheck:inCheck,uci:uci,fromUci:fromUci,key:key,status:status,sqName:sqName,sqIdx:sqIdx,pick:pick,kingSq:kingSq};
})(typeof window!=='undefined'?window:globalThis);
