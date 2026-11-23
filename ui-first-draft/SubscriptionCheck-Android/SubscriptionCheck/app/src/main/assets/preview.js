const screenBox=document.querySelector('#screen'), historyStack=[];
let page='24-47', taps=[], game=null, frame=0;
function bounds(el,[x,y,w,h]){
 Object.assign(el.style,{left:x+'px',top:y+'px',width:w+'px',height:h+'px'});
}
function fit(){
 const [w,h]=pages[page].size;
 const scale=Math.min(innerWidth/w,innerHeight/h);
 screenBox.style.transform='translate(-50%,-50%) scale('+scale+')';
}
function stop(){
 cancelAnimationFrame(frame);game?.remove();game=null;taps=[];
}
function render(){
 stop();screenBox.replaceChildren();
 const data=pages[page];
 [screenBox.style.width,screenBox.style.height]=data.size.map(v=>v+'px');fit();
 for(const layer of data.layers){
  const el=document.createElement(layer.image?'img':'button');
  bounds(el,layer.rect);
  if(layer.image){el.src=layer.image;el.alt='';}
  else{el.ariaLabel=layer.name;el.onclick=()=>{if(page!==layer.to){historyStack.push(page);page=layer.to;}render();};}
  screenBox.append(el);
 }
 if(page==='24-47'){
  const el=document.createElement('button');el.ariaLabel='월 구독료';bounds(el,[20,116,240,80]);screenBox.append(el);
  el.onclick=()=>{const t=performance.now();if(!taps.length||t-taps[0]>2000)taps=[];taps.push(t);if(taps.length===3)start();};
 }
}
function backInPreview(){
 if(game){stop();return true;}
 if(!historyStack.length)return false;
 page=historyStack.pop();render();return true;
}
function start(){
 stop();game=document.createElement('div');game.id='game';screenBox.append(game);
 const target=document.createElement('button'), image=document.createElement('img'), bubble=document.createElement('img');
 target.ariaLabel='도망가는 지갑';target.style.zIndex=1;image.style.inset='0';image.style.width=image.style.height='100%';target.append(image);game.append(target,bubble);
 const origin=poses[0][0].rect;
 let x=origin[0],y=origin[1],caught=false;
 bubble.src=poses[0][1].image;bounds(bubble,poses[0][1].rect);
 function move(i,duration,hold,done){
  const pose=poses[i][0],[ex,ey,w,h]=pose.rect,sx=x,sy=y,t0=performance.now();
  image.src=pose.image;
  function draw(now){
   const p=Math.min(1,(now-t0)/duration),q=p*p*(3-2*p);
   x=sx+(ex-sx)*q;y=sy+(ey-sy)*q;bounds(target,[x,y,w,h]);
   if(i===23)target.style.opacity=String(1-p);
   if(now-t0<duration+hold)frame=requestAnimationFrame(draw);else done();
  }
  draw(t0);
 }
 function chase(i){
  bubble.hidden=true;
  move(i,[480,720,560,810,630][i%5],[180,300,220,380,260][i%5],()=>chase(i===21?3:i+1));
 }
 target.onclick=()=>{
  if(caught)return;caught=true;cancelAnimationFrame(frame);bubble.hidden=true;
  move(22,420,100,()=>move(23,300,0,stop));
 };
 move(0,1,430,()=>move(1,90,120,()=>move(2,90,600,()=>chase(3))));
}
document.addEventListener('visibilitychange',()=>{if(document.hidden)stop();});
window.addEventListener('resize',fit);render();
