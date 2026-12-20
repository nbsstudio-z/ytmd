'use strict';
const dictionary=/*DICT*/;
const systemLanguage=String(navigator.language||'').toLowerCase().startsWith('ru')?'ru':'en';
let lang=systemLanguage,lockedLanguage=false;
function tr(en,ru){return lang==='ru'?ru:en;}
function message(s){
 if(!s||lang!=='ru')return s||'';
 if(Object.prototype.hasOwnProperty.call(dictionary,s))return dictionary[s];
 const sep=s.lastIndexOf(' — ');
 if(sep>=0)return s.slice(0,sep+3)+message(s.slice(sep+3));
 return s.replace(/^Playlist (\d+) of (\d+)/,'Плейлист $1 из $2').replace(/ items$/,' записей')
   .replace(/ Queue paused\.$/,' Очередь приостановлена.');
}
function caption(id,v){
 const part=$(id),target=part.querySelector('.ink')||part;
 if(target.textContent!==v)target.textContent=v;
}
function localized(){
 document.documentElement.lang=lang;
 const strings={
  gateTitle:reviewing?['Legal','Документы']:['Before you start','Перед началом работы'],
  legalDone:['Close','Закрыть'],termsTab:['Terms','Условия'],privacyTab:['Privacy','Данные'],
  licensesTab:['Licenses','Лицензии'],decline:['Decline','Отказаться'],accept:['Accept','Принять'],
  lockTitle:['Terms declined','Условия не приняты'],
  lockInfo:['Review and accept the terms to start using YTMD.','Чтобы использовать YTMD, ознакомьтесь с условиями и примите их.'],
  review:['Review terms','Прочитать условия'],wipe:['Clear','Очистить'],audioName:['Audio','Аудио'],
  videoName:['Video','Видео'],darkName:['Dark','Тёмная'],lightName:['Light','Светлая'],
  legalButton:['Legal','Условия'],test:['Self-test','Тест'],pauseText:['Pause','Пауза'],
  resume:['Resume','Продолжить'],retry:['Retry','Повторить'],open:['Open folder','Открыть папку'],
  channelCopy:['More about this app and our other projects on our Telegram channel','Больше об этой программе и наших разработках в telegram канале'],
  goText:['Go to','Перейти'],confirmText:['Remove pending downloads? Saved files will stay in their folder.','Удалить оставшиеся загрузки? Скачанные файлы останутся в папке.'],
  discard:['Clear queue','Очистить очередь']
 };
 for(const [id,pair] of Object.entries(strings))caption(id,tr(...pair));
 const labels={
  settings:['Settings','Настройки'],close:['Close','Закрыть'],fields:['YouTube links','Ссылки YouTube'],
  tabs:['Media type','Тип файла'],themes:['Theme','Тема'],langs:['Language','Язык'],policies:['Documents','Документы'],
  readDoc:['Document','Документ'],rail:['Download progress','Прогресс загрузки'],
  queueRail:['Queue progress','Прогресс очереди'],licenseName:['Component','Компонент']
 };
 for(const [id,pair] of Object.entries(labels))$(id).setAttribute('aria-label',tr(...pair));
 $('settings').title=tr(...labels.settings);
 $('licenseName').options[0].textContent=tr('Components','Компоненты');
 if(modal)$('modalName').textContent=heading(modal);
 for(const k of ['en','ru'])$(k).setAttribute('aria-pressed',String(lang===k));
 if(ready){choose(config.mode);rows.forEach(updateRow);count();}
 requestAnimationFrame(window.inkRefresh);
}
