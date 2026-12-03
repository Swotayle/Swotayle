import RFB from './core/rfb.js';
const $=id=>document.getElementById(id);
const english = new URLSearchParams(location.search).get('lang') === 'en';
const tr = (turkish, translated) => english ? translated : turkish;
if (english) {
  document.documentElement.lang = 'en';
  for (const [id, label] of Object.entries({
    status:'Verifying PC…', full:'Fullscreen', right:'Right click', pan:'Pan', refresh:'Refresh',
    end:'Disconnect', send:'Send'
  })) $(id).textContent = label;
  $('txt').placeholder = 'Type on PC';
  const qualityLabels = ['Balanced', 'Low traffic', 'High quality'];
  Array.from($('quality').options).forEach((item, i) => { item.textContent = qualityLabels[i]; });
  const directions = ['Left', 'Up', 'Right', 'Down'];
  document.querySelectorAll('[aria-label]').forEach((item, i) => { item.setAttribute('aria-label', directions[i]); });
}
let viewer,networkMs=0,received=0,online=false, frames=0, processing=0, draw=0, last=performance.now();
const channel={binaryType:'arraybuffer',protocol:'',readyState:'open',onerror:null,onmessage:null,onopen:null,onclose:null,
 send(bytes){const a=new Uint8Array(bytes.buffer||bytes,bytes.byteOffset||0,bytes.byteLength);let s='';for(let i=0;i<a.length;i++)s+=String.fromCharCode(a[i]);DeskHost.write(btoa(s));},
 close(){this.readyState='closed';DeskHost.disconnected();}};
window.receive=s=>{const begun=performance.now();const raw=atob(s),bytes=new Uint8Array(raw.length);for(let i=0;i<raw.length;i++)bytes[i]=raw.charCodeAt(i);received+=bytes.length;channel.onmessage({data:bytes.buffer});processing+=performance.now()-begun;};
window.connected=ms=>{networkMs=ms;viewer=new RFB($('surface'),channel);viewer.scaleViewport=true;viewer.qualityLevel=6;
 viewer.addEventListener('connect',()=>{$('status').textContent=tr('Bağlı','Connected');online=true;DeskHost.ready();});
 viewer.addEventListener('nexframe',e=>{frames++;draw+=e.detail;});
 viewer.addEventListener('disconnect',()=>DeskHost.disconnected());};
$('quality').onchange=()=>{if(viewer)viewer.qualityLevel=Number($('quality').value);};
$('send').onclick=()=>{if(!viewer)return;for(const c of $('txt').value){let k=c.codePointAt(0);viewer.sendKey(k<=255?k:0x1000000+k,'');}$('txt').value='';};
$('enter').onclick=()=>viewer&&viewer.sendKey(0xff0d,'Enter');$('back').onclick=()=>viewer&&viewer.sendKey(0xff08,'Backspace');
$('end').onclick=()=>DeskHost.close();$('full').onclick=()=>DeskHost.full();let zoom=1,initial=1,distance=1;
const viewport=$('screen'),surface=$('surface');
for(const name of ['gesturestart','gesturemove','gestureend']){
 viewport.addEventListener(name,e=>{
   if(e.detail.type!=='pinch')return;
   e.stopPropagation();
   const d=Math.max(1,Math.hypot(e.detail.magnitudeX,e.detail.magnitudeY));
   if(name==='gesturestart'){initial=zoom;distance=d;}
   if(name==='gesturemove'){
     const old=zoom;zoom=Math.max(1,Math.min(4,initial*d/distance));
     const r=viewport.getBoundingClientRect(),x=e.detail.clientX-r.left,y=e.detail.clientY-r.top;
     surface.style.width=100*zoom+'%';surface.style.height=100*zoom+'%';
     viewport.scrollLeft=(viewport.scrollLeft+x)*zoom/old-x;
     viewport.scrollTop=(viewport.scrollTop+y)*zoom/old-y;
   }
 },true);
}
setInterval(()=>{
 const now=performance.now(), interval=now-last;last=now;
 if(online){
  const fps=frames*1000/interval;
  $('status').textContent=tr('Bağlı • ','Connected • ')+networkMs+tr(' ms (ilk TCP) • ',' ms (initial TCP) • ')+fps.toFixed(1)+tr(' kare/sn',' FPS');
  DeskHost.metrics(processing,draw,frames,interval);
 }
 received=0;frames=0;processing=0;draw=0;
},1000);
const modifiers=new Set();
function releaseModifiers(){
 for(const btn of document.querySelectorAll('[data-mod]')){
  const sym=Number(btn.dataset.mod);
  if(modifiers.delete(sym))viewer?.sendKey(sym,'',false);
  btn.setAttribute('aria-pressed','false');
 }
}
for(const btn of document.querySelectorAll('[data-key],[data-mod],[data-shortcut]')){
 btn.onclick=()=>{
  if(!online)return;
  if(btn.dataset.key){viewer.sendKey(Number(btn.dataset.key),'');return;}
  if(btn.dataset.shortcut){
   releaseModifiers();
   viewer.sendKey(65507,'ControlLeft',true);
   viewer.sendKey(Number(btn.dataset.shortcut),'');
   viewer.sendKey(65507,'ControlLeft',false);
   return;
  }
  const sym=Number(btn.dataset.mod),down=!modifiers.has(sym);
  if(down)modifiers.add(sym);else modifiers.delete(sym);
  viewer.sendKey(sym,'',down);
  btn.setAttribute('aria-pressed',String(down));
 };
}
window.addEventListener('blur',releaseModifiers);
let right=false,pan=false,drag=null;
$('right').onclick=()=>{right=!right;$('right').setAttribute('aria-pressed',String(right));if(right&&pan)$('pan').click();};
$('pan').onclick=()=>{pan=!pan;$('pan').setAttribute('aria-pressed',String(pan));if(pan&&right)$('right').click();};
for(const name of ['gesturestart','gesturemove','gestureend']){
 viewport.addEventListener(name,e=>{
  const kind=e.detail.type;
  if(pan && kind!=='pinch'){
   e.stopPropagation();
   if(name==='gesturestart')drag={x:e.detail.clientX,y:e.detail.clientY};
   if(name==='gesturemove'&&drag){
    viewport.scrollLeft+=drag.x-e.detail.clientX;
    viewport.scrollTop+=drag.y-e.detail.clientY;
    drag={x:e.detail.clientX,y:e.detail.clientY};
   }
   if(name==='gestureend')drag=null;
   return;
  }
  if(!online || name!=='gesturestart' || !(kind==='longpress' || (right && kind==='onetap')))return;
  const canvas=surface.querySelector('canvas');
  if(!canvas)return;
  const r=canvas.getBoundingClientRect(),x=e.detail.clientX-r.left,y=e.detail.clientY-r.top;
  if(x<0||y<0||x>=r.width||y>=r.height)return;
  e.stopPropagation();
  // noVNC 1.6.0 converts scaled canvas coordinates to framebuffer coordinates.
  viewer._sendMouse(x,y,4);
  viewer._sendMouse(x,y,0);
  if(right)$('right').click();
 },true);
}
let lastRefresh=-10000;
function refresh(){
 if(!online || performance.now()-lastRefresh<2000)return;
 lastRefresh=performance.now();
 viewer.requestFullFrame();
}
$('refresh').onclick=refresh;
document.addEventListener('visibilitychange',()=>{if(!document.hidden)refresh();});
DeskHost.start();



document.documentElement.classList.toggle("light", new URLSearchParams(window.location.search).get("theme") === "light");

