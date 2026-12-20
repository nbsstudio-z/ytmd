'use strict';
const $=id=>document.getElementById(id);

let state={}, serial=0, seq=0, last='', modal=null, focusReturn=null;
let rows=[],inbox=[],ready=false,session=0,pending=0;
let config={mode:'audio',theme:'dark',video:0,audio:0,lang:systemLanguage};
const formats={video:['Best','1080p','720p','480p','360p'],audio:['M4A','MP3 192','MP3 320']};
function icon(id){return '<i aria-hidden="true" class="sprite" data-cut="'+id+'"></i>';}
function warn(t){caption('warning',message(t));$('warning').hidden=!t;}
function heading(p){return p==='prefs'?tr('Settings','Настройки'):p==='confirm'?tr('Clear queue?','Очистить очередь?'):'';}
function show(panel){
 focusReturn=document.activeElement;modal=panel;
 const channel=panel==='community';
 for(let id of ['prefs','confirm','community'])$(id).hidden=panel!==id;
 $('panel').dataset.cut=channel?'channel':panel;
 $('panel').setAttribute('aria-labelledby',channel?'channelCopy':'modalName');
 $('modalName').hidden=channel;
 $('modalName').textContent=heading(panel);
 document.querySelector('.shell').inert=true;
 $('shade').hidden=false;document.body.classList.add('covered');requestAnimationFrame(window.inkRefresh);document.body.style.overflow='hidden';$(channel?'goChannel':'close').focus({preventScroll:true});
}
window.closePanel=function(){
 if(!modal)return false;
 document.querySelector('.shell').inert=false;
 document.body.classList.remove("covered");modal=null;$('shade').hidden=true;document.body.style.overflow='';
 if(focusReturn&&focusReturn.focus)focusReturn.focus({preventScroll:true});return true;
};
$('close').onclick=closePanel;
$('shade').onclick=e=>{if(e.target===$('shade'))closePanel();};
document.addEventListener('keydown',e=>{
 if(e.key==='Escape')closePanel();
 if(modal&&e.key==='Tab'){
   const stops=Array.from($('panel').querySelectorAll('button:not(:disabled),a[href]')).filter(b=>b.offsetWidth);
   if(e.shiftKey&&document.activeElement===stops[0]){e.preventDefault();stops[stops.length-1].focus();}
   else if(!e.shiftKey&&document.activeElement===stops[stops.length-1]){e.preventDefault();stops[0].focus();}
 }
});
$('telegram').onclick=()=>{if(state.accepted)show('community');};
$('goChannel').onclick=e=>{
 if(!state.accepted||modal!=='community'){e.preventDefault();return;}
 closePanel();send('channel');
};
$('settings').onclick=()=>show('prefs');
$('open').onclick=()=>send('open');
$('pick').onclick=()=>send('pick');

$('test').onclick=()=>{closePanel();send('test');};
function setTheme(theme){
 config.theme=theme;
 document.documentElement.dataset.theme=theme;
 document.querySelector('meta[name=theme-color]').content=theme==='dark'?'#000000':'#ffffff';
 for(let id of ['dark','light'])$(id).setAttribute('aria-pressed',String(theme===id));
}
for(const id of ['dark','light'])$(id).onclick=()=>{setTheme(id);send('settings',config);};
for(const id of ['en','ru'])$(id).onclick=()=>{lang=config.lang=id;localized();paint(state);send('settings',config);};
function choose(mode){
 config.mode=mode;
 const video=mode==='video',group=$('formats');
 for(let id of ['video','audio'])$(id+'Tab').setAttribute('aria-pressed',String(mode===id));
 group.textContent='';
 group.classList.toggle('video',video);
 group.setAttribute('aria-label',video?tr('MP4 resolution','Разрешение MP4'):tr('Audio format','Аудиоформат'));
 formats[mode].forEach((label,i)=>{
   const b=document.createElement('button'),text=document.createElement('span');
   const type=video?'v'+i:['aac','low','high'][i];
   b.dataset.cut=type;b.dataset.on=type+'On';
   text.className='label ink';text.textContent=video&&!i?tr('Best','Макс'):label;
   b.appendChild(text);
   b.title=video?'MP4 · '+text.textContent:i?label+tr(' kbps',' кбит/с'):'M4A · AAC';
   b.setAttribute('aria-label',b.title);b.setAttribute('aria-pressed',String(i===config[mode]));
   b.onclick=()=>{config[mode]=i;for(const opt of group.children)opt.setAttribute('aria-pressed',String(opt===b));send('settings',config);};
   group.appendChild(b);
 });
}
for(const mode of ['video','audio'])$(mode+'Tab').onclick=()=>{choose(mode);send('settings',config);};
function value(row){return row.input.value.trim();}
function updateRow(r,i){
 const val=value(r);
 const mixed=/[?&]list=[\w-]+/.test(val)&&!/(?:\/playlist|\/embed\/videoseries)\/?\?/i.test(val);
 r.full.hidden=!mixed;
 if(!mixed)r.check.checked=false;
 r.idx.textContent=String(i+1);
 r.idx.hidden=rows.length<3;
 r.symbol.style.display=r.idx.hidden?'':'none';
 r.input.placeholder=i?tr('Another link','Ещё одна ссылка'):tr('YouTube video or playlist','Видео или плейлист YouTube');
 r.input.setAttribute('aria-label',tr('Link ','Ссылка ')+(i+1));
 r.full.querySelector('span').textContent=tr('Entire playlist','Весь плейлист');
 r.btn.className=val?'remove':'';
 r.btn.setAttribute('aria-label',val?tr('Remove link ','Удалить ссылку ')+(i+1):tr('Paste','Вставить'));
 if(r.action!==!!val||r.language!==lang){
  r.btn.innerHTML=val?icon('close'):'<span class="ink">'+tr('Paste','Вставить')+'</span>';
  r.btn._texture=null;
  if(val)r.btn.removeAttribute('data-cut');else r.btn.dataset.cut='paste';
  r.action=!!val;r.language=lang;
 }
}
function count(){
 const n=rows.filter(value).length;
 $('multi').hidden=n<2;
 $('count').textContent=tr(n+' links','Ссылок · '+n);
 $('startText').textContent=n>1?tr('Download all','Скачать всё'):tr('Download','Скачать');
}
function normalize(focus){
 if(!rows.length||value(rows[rows.length-1]))append('');
 rows=rows.filter((row,i)=>{
  if(value(row)||i===rows.length-1||focus===row)return true;
  row.el.remove();return false;
 });
 rows.forEach(updateRow);count();
}
function empty(){$('fields').textContent='';rows=[];normalize();warn('');}
function append(text){
 const el=document.createElement('div');el.className='row';
 el.innerHTML='<div class="inputbox" data-cut="input">'+icon('link')+'<span class="index ink" hidden></span><input type="url" inputmode="url" autocomplete="off" autocapitalize="off" spellcheck="false" maxlength="4096" enterkeyhint="next"><button></button></div><label class="full" hidden><input type="checkbox"><span class="ink">Entire playlist</span></label>';
 const row={el,input:el.querySelector('input'),symbol:el.querySelector('.sprite'),btn:el.querySelector('button'),idx:el.querySelector('.index'),full:el.querySelector('.full'),check:el.querySelector('.full input')};
 const input=row.input;
 input.id='url'+(++serial);input.value=text;
 input.oninput=()=>{
   warn('');
   if(value(row)&&/\s+https?:\/\//i.test(value(row))){insert(input.value,row);return;}
   if(!value(row)&&rows[rows.length-2]===row){rows.pop().el.remove();normalize(row);}
   if(row===rows[rows.length-1]&&value(row)){
     append('');normalize();
     const field=$('fields');
     field.scrollTop=field.scrollHeight;
     if(row.el.getBoundingClientRect().top<field.getBoundingClientRect().top)
       field.scrollTop+=row.el.getBoundingClientRect().top-field.getBoundingClientRect().top-2;
   }else updateRow(row,rows.indexOf(row));
   count();
 };
 input.onblur=()=>{setTimeout(()=>{if(document.activeElement!==input&&!value(row)&&row!==rows[rows.length-1])normalize();},170);};
 input.onkeydown=e=>{
  if(e.key==='Enter'){e.preventDefault();normalize(row);let r=rows[rows.indexOf(row)+1];if(r)r.input.focus();}
 };
 input.onpaste=e=>{
  let s=e.clipboardData&&e.clipboardData.getData('text');
  if(s&&(s.trim().split(/\s+/).length>1||/[\r\n]/.test(s))){e.preventDefault();insert(s,row);}
 };
 row.btn.onclick=async()=>{
  if(value(row)){row.el.remove();rows=rows.filter(r=>r!==row);normalize();warn('');return;}

  try{const t=await navigator.clipboard.readText();insert(t,row);}
  catch(e){input.focus();if(state.platform==='windows')send('paste');else warn('Press Ctrl + V to paste.');}
 };
 $('fields').appendChild(el);rows.push(row);
 return row;
}
function insert(text,row){
 const trimmed=String(text||'').trim();
 if(!trimmed){warn('Clipboard is empty.');return;}
 const matches=trimmed.match(/(?:^|[\s<(])((?:https?:\/\/)?(?:(?:www|m|music)\.)?(?:youtube(?:-nocookie)?\.com|youtu\.be)\/[^\s<>"'«»]+)/gi);
 let parts=matches&&matches.length?matches:trimmed.split(/\s+/);
 parts=parts.map(t=>t.replace(/^[\s<(]+|[,;.)]+$/g,''));
 if(parts.some(t=>t.length>4096)){warn('Link too long. Check your clipboard.');return;}
 let target=row||rows[rows.length-1];
 target.input.value=parts.shift();
 const after=rows.splice(rows.indexOf(target)+1);
 for(let part of parts)append(part);
 after.forEach(r=>{$('fields').appendChild(r.el);rows.push(r);});
 normalize();warn('');
 const field=$('fields');
 if(parts.length>1)field.scrollTop=Math.max(0,field.scrollTop+target.el.getBoundingClientRect().top-field.getBoundingClientRect().top-2);
 else field.scrollTop=field.scrollHeight;
}
window.receiveLink=function(raw){
 if(!ready||$('form').hidden){inbox.push(raw);if(ready)warn('Shared link saved for your next download.');return;}
 insert(raw);
};
$('wipe').onclick=empty;
function validLink(r){
 let v=value(r);if(!/^https?:\/\//i.test(v))v='https://'+v;
 try{
  let u=new URL(v),id='',p=u.pathname.replace(/^\/|\/$/g,'').split('/'),list=u.searchParams.get('list')||'';
  if(u.username||u.password||u.port||!/^https?:$/.test(u.protocol))return false;
  const short=/^(www\.)?youtu\.be$/.test(u.hostname);
  if(short&&p.length===1)id=p[0];
  else if(/^(www\.|music\.|m\.)?youtube\.com$|^(www\.)?youtube-nocookie\.com$/.test(u.hostname)){
   if(p.length===1&&p[0]==='watch')id=u.searchParams.get('v')||'';
   else if((p.length===1&&p[0]==='playlist')||p.join('/')==='embed/videoseries')id='';
   else if(/^(live|shorts|embed|v)$/.test(p[0])&&p.length===2)id=p[1];
   else return false;
  }else return false;
  if(r.check.checked||!id)return /^[\w-]{8,160}$/.test(list)&&!/^RD/.test(list);
  return /^[\w-]{11}$/.test(id);
 }catch(e){return false;}
}
$('start').onclick=()=>{
 if(state.busy)return;
 const active=rows.filter(value);
 if(!active.length){rows[0].input.focus();warn('Paste a video or playlist link.');return;}
 let bad=active.find(r=>!validLink(r));
 if(bad){bad.input.focus();const i=rows.indexOf(bad)+1;warn(tr('Check link '+i+'. Use a YouTube video or public playlist.','Проверьте ссылку '+i+'. Укажите видео или открытый плейлист YouTube.'));return;}
 const links=active.map(r=>({url:value(r),all:r.check.checked}));
 send('start',{links,mode:config.mode==='video'?'mp4':config.audio?'mp3':'m4a',cap:[0,1080,720,480,360][config.video],rate:config.audio===2?320:192});
};
$('pauseBtn').onclick=()=>send('pause');
$('resume').onclick=()=>send('resume');
$('retry').onclick=()=>send('retry');
function clearResult(){
 if(!state.test&&state.status!=='error')empty();
 send('clear');
}
$('again').onclick=()=>{
 if(state.status==='paused'||state.failed||state.sourceErrors)show('confirm');else clearResult();
};
$('discard').onclick=()=>{closePanel();clearResult();};
const docs=JSON.parse($('documents').textContent);
const shell=document.querySelector('.shell');
let topic='terms',reviewing=false;
$('publisher').textContent='YTMD  ·  '+docs.publisher+'  ·  '+docs.version;
const names={'LGPL-2.1':'FFmpeg · LGPL-2.1','GPL-3.0':'YTMD · GPL-3.0','LAME':'LAME · Library GPL v2'};
const licenseKeys=['yt-dlp','LGPL-2.1','LAME','GPL-3.0',...Object.keys(docs.licenses)];
$('licenseName').add(new Option('Components',''));
for(const key of new Set(licenseKeys))$('licenseName').add(new Option(names[key]||key,key));
function documentView(tab){
 topic=tab;
 for(const t of ['terms','privacy','licenses'])$(t+'Tab').setAttribute('aria-pressed',String(tab===t));
 const components=tab==='licenses',name=$('licenseName').value;
 $('language').textContent=lang==='ru'?'EN':'RU';
 $('language').title=lang==='ru'?'Read in English':'Read in Russian';
 $('language').hidden=reviewing||components;$('libraryInfo').hidden=components;
 $('licenseName').hidden=!components;
 const reading=$('readDoc');
 reading.lang=components?'en':lang;
 reading.textContent='';
 const doc=components?(name?docs.licenses[name]:docs.notices):docs[tab+'-'+lang];
 if(components)reading.textContent=doc;
 else doc.split('\n\n').forEach((part,i)=>{
   const node=document.createElement(i===0||/^\d+\. /.test(part)?'h3':'p');
   node.textContent=part;reading.appendChild(node);
 });
 if(reviewing&&tab==='terms'&&state.acceptedAt){
   const date=document.createElement('p');date.className='tiny';
   date.textContent=tr('Accepted · ','Принято · ')+new Date(state.acceptedAt).toLocaleString(tr('en-GB','ru-RU'));
   reading.appendChild(date);
 }
 reading.scrollTop=0;
 $('agreement').lang=lang;
 $('agreement').textContent=lang==='ru'?'Принимаю условия. Буду скачивать только разрешённые материалы.':'I accept the terms and will only download authorized material.';
}
function openLegal(review){
 if(modal)closePanel();
 reviewing=review;
 shell.hidden=true;
 localized();
 $('legal').hidden=false;
 $('locked').hidden=true;
 $('choices').hidden=review;$('legalDone').hidden=!review;
 $('agree').checked=false;$('accept').disabled=true;
 $('licenseName').value='';
 documentView('terms');
}
for(const t of ['terms','privacy','licenses'])$(t+'Tab').onclick=()=>documentView(t);
$('libraryInfo').onclick=()=>{$('licenseName').value='';documentView('licenses');};
$('language').onclick=()=>{lang=lang==='ru'?'en':'ru';lockedLanguage=true;localized();documentView(topic);};
$('licenseName').onchange=()=>documentView('licenses');
$('agree').onchange=()=>{$('accept').disabled=!$('agree').checked;};
$('accept').onclick=async()=>{
 if(!$('agree').checked||state.accepted)return;
 $('accept').disabled=$('decline').disabled=true;
 config.lang=lang;await send('accept',{agree:true,digest:docs.digest,version:docs.version,lang});
 $('accept').disabled=!$('agree').checked;$('decline').disabled=false;
};
$('decline').onclick=()=>{
 $('agree').checked=false;$('accept').disabled=true;
 $('legal').hidden=true;$('locked').hidden=false;$('review').focus();
};
$('review').onclick=()=>openLegal(false);
$('legalButton').onclick=()=>{if(state.accepted)openLegal(true);};
$('legalDone').onclick=()=>{
 if(!state.accepted||!reviewing)return;
 reviewing=false;$('legal').hidden=true;shell.hidden=false;show('prefs');
};
document.addEventListener('keydown',e=>{if(e.key==='Escape'&&reviewing)$('legalDone').click();});
function legalError(msg){
 $('legalError').textContent=msg||'';$('legalError').hidden=!msg;
}
openLegal(false);
function paint(d){
 const wasAccepted=state.accepted;
 state=d;
 if(d.accepted!==true){
    ready=false;
    setTheme(d.settings?.theme==='light'?'light':'dark');
    if(wasAccepted||reviewing)openLegal(false);
    if(!lockedLanguage){
      const next=d.settings?.lang||systemLanguage;
      if(lang!==next){lang=next;localized();documentView(topic);}
    }
    legalError(message(d.notice));
    return;
 }
 if(!reviewing){
    $('legal').hidden=$('locked').hidden=true;
    shell.hidden=false;
 }
 legalError('');
 if(!ready){
   for(const k of Object.keys(config))if(d.settings?.[k]!==undefined)config[k]=d.settings[k];
   lang=config.lang==='ru'?'ru':'en';
   setTheme(config.theme==='light'?'light':'dark');
   ready=true;localized();
 }
 $('folderName').textContent=d.folder||'Downloads / YTMD';
 $('pick').title=tr('Change folder','Изменить папку')+' · '+$('folderName').textContent;
 $('pick').setAttribute('aria-label',$('pick').title);
 $('pick').disabled=!!d.busy||!!d.picking;
 $('pick').hidden=!!d.busy||!['idle','paused','error'].includes(d.status||'idle');
 $('test').disabled=!!d.busy||d.status!=='idle';
 const idle=!d.status||d.status==='idle';
 $('form').hidden=!idle;$('progress').hidden=idle;
 if(d.notice)warn(d.notice);
 if(idle){
   while(inbox.length)insert(inbox.shift());
   return;
 }
 const n=d.total||0,ok=d.done||0,fail=d.failed||0,cur=d.current||0;
 let isTest=d.test||d.status==='tested',pct=d.pct||0;
 const complete=d.status==='finished',paused=d.status==='paused',failed=d.status==='error';
 const batch=n>1,fmt=x=>Number(x).toLocaleString('en-US');
 const showQueue=batch&&cur>0&&!isTest&&!complete&&!failed;
 const finished=Math.min(n,Math.max(0,ok+fail));
 $('progress').classList.toggle('runningQueue',showQueue&&!!d.busy);
 const showItem=!failed&&!paused&&(!complete||ok>0);
 $('position').textContent=isTest?tr('Offline self-test','Самопроверка'):(batch&&cur&&!complete?tr('Item '+fmt(cur)+' of '+fmt(n),'Файл '+fmt(cur)+' из '+fmt(n)):batch?tr('Queue','Очередь'):tr('Download','Загрузка'));
 $('mode').textContent=(d.mode||'').toUpperCase();
 $('stage').textContent=message(d.stage||'Preparing');
 const title=complete&&d.last?d.last:isTest?message(d.title):d.title||'';
 $('title').textContent=title;
 $('title').title=title;
 $('title').hidden=!title;
 $('transfer').hidden=!showItem;
 $('rail').dataset.level=String(pct/100);
 $('rail').setAttribute('aria-valuenow',String(pct));
 $('pct').textContent=pct+'%';
 $('summary').hidden=!n||(!batch&&!fail&&!complete);
 $('stats').textContent=n?tr(fmt(ok)+' of '+fmt(n)+' saved','Сохранено '+fmt(ok)+' из '+fmt(n))+(fail?' · '+tr(fmt(fail)+' failed','Ошибок '+fmt(fail)):''):'';
 $('queueRail').hidden=$('overall').hidden=!showQueue;
 if(showQueue){
   const ratio=100*finished/n;
   $('queueRail').dataset.level=String(finished/n);
   $('queueRail').setAttribute('aria-valuemax',String(n));
   $('queueRail').setAttribute('aria-valuenow',String(finished));
   $('overall').textContent=tr('Queue ','Очередь ')+Math.floor(ratio)+'%';
 }
 let tips=[];
 if(d.duplicates)tips.push(tr('Duplicates skipped: ','Пропущено повторов: ')+d.duplicates);
 if(d.noCover)tips.push(tr('Missing covers: ','Без обложки: ')+d.noCover);
 if(d.missing)tips.push(tr('Unavailable: ','Недоступно: ')+d.missing);
 if(d.sourceErrors)tips.push(tr('Playlist issues: ','Ошибок плейлистов: ')+d.sourceErrors);
 $('extra').textContent=tips.join(' · ');
 const messages=d.errors||[],signature=lang+JSON.stringify(messages);
 $('details').hidden=!messages.length&&!tips.length;
 if($('errors').dataset.list!==signature){
   $('errors').dataset.list=signature;
   $('errors').textContent='';
   for(const m of messages){let line=document.createElement('div');line.textContent=message(m);$('errors').appendChild(line);}
 }
 $('pauseBtn').hidden=!d.busy||isTest||complete;
 $('resume').hidden=d.busy||d.status!=='paused';
 $('retry').hidden=d.busy||!complete||!(fail||d.sourceErrors);
 $('again').hidden=!!d.busy;
 caption('again',isTest||failed?tr('Back','Назад'):paused?tr('Clear queue','Очистить'):tr('New download','Скачать ещё'));
 $('open').hidden=!!d.busy||!ok||!complete;

 $('actions').hidden=!$('actions').querySelector('button:not([hidden])');
}
let requests=Promise.resolve();
async function request(action,extra){
 const id=++seq,isPoll=action==='state';
 try{
  const req=JSON.stringify(Object.assign({action},extra||{}));
  const res=await fetch('./api',{method:'POST',headers:{'Content-Type':'application/json','X-YTMD':'1'},body:req});
  if(!res.ok)throw Error();
  const raw=await res.text();
  if(id<session)return;session=id;
  if(raw!==last||!ready||!isPoll){last=raw;const data=JSON.parse(raw);paint(data);if(data.accepted&&Array.isArray(data.incoming))for(const item of data.incoming)window.receiveLink(item);}
 }catch(e){(state.accepted?warn:legalError)(message('Connection lost. Reopen YTMD.'));}
 finally{if(!isPoll){pending--;$('start').disabled=pending>0;}}
}
function send(action,extra){
 if(action==='state')return pending?Promise.resolve():request(action);
 pending++;warn('');$('start').disabled=true;
 const copy=Object.assign({},extra);
 requests=requests.then(()=>request(action,copy));
 return requests;
}
empty();choose('audio');
async function poll(){await send('state');setTimeout(poll,state.busy||state.picking?560:1050);}
poll();
document.addEventListener('visibilitychange',()=>{if(!document.hidden)send('state');});
