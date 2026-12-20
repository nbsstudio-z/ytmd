/* Keep frame ends intact and repeat or trim the middle strip. */
(function(){
 const rect=/*RECTS*/,atlas=new Image(),parts={},mounted=new WeakSet(),active=new Set(),maps=new Map();
 let prepared=false;
 function slice(k){
   if(parts[k])return parts[k];
   const [x,y,w,h,kind]=rect[k],p=document.createElement('canvas');
   p.width=w;p.height=h;const c=p.getContext('2d',{willReadFrequently:true});
   c.imageSmoothingEnabled=false;c.drawImage(atlas,x,y,w,h,0,0,w,h);
   return parts[k]={p,w,h,kind,raw:new Uint32Array(c.getImageData(0,0,w,h).data.buffer)};
 }
 function splice(id,s,vert,target){
   const key=id+vert+target;if(maps.has(key))return maps.get(key);
   const n=vert?s.h:s.w,thick=vert?s.w:s.h,d=target-n;
   const val=(i,j)=>s.raw[vert?i*s.w+j:j*s.w+i];
   const a=new Int32Array(target);
   for(let i=0;i<target;i++)a[i]=i;
   if(d){
     const length=Math.min(Math.abs(d),Math.max(1,Math.floor(n*.28)));
     const start=Math.floor((n-(d<0?-d:length))/2);
     let best=Math.max(0,start),score=Infinity;
     const limit=Math.min(Math.floor(Math.min(target,n)*.22),35);
     for(let q=Math.max(1,start-limit);q<=start+limit;q++){
       const right=q+(d<0?-d:length);
       if(right>=n-1)continue;
       const l=d<0?q-1:right-1,r=d<0?right:q;
       let cost=Math.abs(q-start);
       for(let j=0;j<thick;j++){
         const edge=Math.min(j,thick-1-j);
         if(edge<=13&&!!val(l,j)!==!!val(r,j))cost+=edge<8?150:25;
       }
       if(cost<score){score=cost;best=q;}
     }
     for(let i=best;i<target;i++)a[i]=d<0?i-d:i<best+d?best+(i-best)%length:i-d;
   }
   if(maps.size>640)maps.clear();maps.set(key,a);return a;
 }
 function sprite(node){
   if(!prepared||!node.isConnected)return;
   let id=node.dataset.cut;
   const yes=node.getAttribute('aria-pressed')==='true';
   if(yes&&node.dataset.on)id=node.dataset.on;
   if(!rect[id])return;
   const s=slice(id),icon=node.classList.contains('sprite');
   const down=node.classList.contains('pressed')&&!icon;
   const margin=down?Math.max(3,Math.floor(node.offsetWidth*.025)):0;
   const w=Math.max(1,node.clientWidth-margin*2),h=Math.max(1,node.clientHeight-(down?4:0));
   if(w<2||h<2)return;
   const label=yes?node.querySelector('.label'):null;
   const slot=label?Math.min(w-8,label.offsetWidth+6):0;
   const level=id==='rail'?Math.min(1,Math.max(0,Number(node.dataset.level||0))):0;
   const key=[id,w,h,slot,level,margin].join(':');
   let cv=node._texture;
   if(cv&&cv.parentElement===node&&cv.dataset.key===key)return;
   if(!cv||cv.parentElement!==node){
     cv=document.createElement('canvas');cv.className='texture';cv.setAttribute('aria-hidden','true');
     node.insertBefore(cv,node.firstChild);node._texture=cv;
   }
   cv.dataset.key=key;cv.width=w;cv.height=h;cv.style.left=margin+'px';cv.style.top=(down?2:0)+'px';
   cv.classList.toggle('color',['red','cyan','flag'].includes(s.kind));
   const c=cv.getContext('2d');c.imageSmoothingEnabled=false;
   if(icon){c.drawImage(s.p,0,0,w,h);return;}
   const xm=splice(id,s,false,w),ym=splice(id,s,true,h);
   const img=c.createImageData(w,h),out=new Uint32Array(img.data.buffer);
   for(let x=0;x<w;x++){
     const blank=slot&&Math.abs(x+.5-w/2)<=slot/2,sourceX=xm[x];
     let top=6,bottom=h-7;
     if(blank){
       for(let y=0;y<Math.min(11,h);y++)if(s.raw[ym[y]*s.w+sourceX]){top=Math.max(top,y);break;}
       for(let y=h-1;y>=Math.max(h-11,0);y--)if(s.raw[ym[y]*s.w+sourceX]){bottom=Math.min(bottom,y);break;}
     }
     for(let y=0;y<h;y++)if(!blank||y<=top||y>=bottom)out[y*w+x]=s.raw[ym[y]*s.w+sourceX];
   }
   if(id==='rail'&&level>0){
     const hatch=slice('hatch'),end=Math.round((w-6)*level)+3;
     for(let x=4;x<end;x++){
       let t=0,b=h-1;
       while(t<h/2&&!out[t*w+x])t++;
       while(b>h/2&&!out[b*w+x])b--;
       for(let y=t+1;y<b;y++){
         let ink=hatch.raw[((y+Math.floor((hatch.h-h)/2)+hatch.h)%hatch.h)*hatch.w+(x%(hatch.w-6))+2];
         if(ink)out[y*w+x]=ink;
       }
     }
   }
   c.putImageData(img,0,0);
 }
 function drawAll(){for(const el of active)if(el.isConnected)sprite(el);else active.delete(el);}
 const observer=new ResizeObserver(entries=>{for(const r of entries)if(active.has(r.target))sprite(r.target);});
 const visibility=new IntersectionObserver(entries=>{
   for(const e of entries){
     if(e.isIntersecting&&e.target.isConnected){active.add(e.target);sprite(e.target);}
     else active.delete(e.target);
   }
 },{rootMargin:'140px'});
 function scan(root){
   if(root.nodeType!==1)return;
   const all=[...root.querySelectorAll('[data-cut]')];
   if(root.hasAttribute('data-cut'))all.push(root);
   for(const el of all)if(!mounted.has(el)){
     mounted.add(el);observer.observe(el);visibility.observe(el);
   }
 }
 function detach(el){
   if(el.nodeType!==1)return;
   const drop=e=>{mounted.delete(e);active.delete(e);visibility.unobserve(e);observer.unobserve(e)};
   drop(el);el.querySelectorAll('[data-cut]').forEach(drop);
 }
 new MutationObserver(records=>{
   for(const r of records){
     if(r.type==='attributes'){if(r.target.hasAttribute('data-cut')&&!mounted.has(r.target))scan(r.target);if(active.has(r.target))sprite(r.target);continue;}
     for(const el of r.addedNodes)if(el.nodeName!=='CANVAS')scan(el);
     for(const el of r.removedNodes)detach(el);
     if(r.target._texture&&!r.target._texture.isConnected&&active.has(r.target))sprite(r.target);
   }
 }).observe(document.body,{childList:true,subtree:true,attributes:true,attributeFilter:['aria-pressed','data-cut','data-level']});
 let pressed=null;
 function up(){
   if(!pressed)return;
   pressed.classList.remove('pressed');sprite(pressed);pressed=null;
 }
 function press(e){
   const b=e.target.closest('button:not(:disabled)');
   if(!b||b.closest('#legal,#locked'))return;
   up();pressed=b;b.classList.add('pressed');sprite(b);
 }
 document.addEventListener('pointerdown',press,true);
 document.addEventListener('keydown',e=>{if(!e.repeat&&[' ','Enter'].includes(e.key))press(e);});
 for(const type of ['pointerup','pointercancel','keyup','dragstart'])window.addEventListener(type,up,true);
 window.addEventListener('blur',up);
 window.inkRefresh=drawAll;
 atlas.onload=()=>{prepared=true;scan(document.body);drawAll();document.documentElement.dataset.atlas='ready';};
 atlas.src='data:image/png;base64,ATLASDATA';
 document.fonts.ready.then(drawAll);
})();
