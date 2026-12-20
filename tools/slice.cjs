/* Atlas coordinates use exclusive right and bottom bounds.
   The 'erase' rectangles clear only example captions and controls extracted separately. */
const fs=require('node:fs'),path=require('node:path'),{execFileSync}=require('node:child_process');
process.chdir(path.join(__dirname,'..'));
const magick=(args,input)=>execFileSync('magick',args,{input,maxBuffer:16000000});
const pixels=magick(['art/interface.webp','-depth','8','rgb:-']);
if(pixels.length!==1600*1200*3)throw Error('Incorrect sprite sheet');
let definitions={};
function cut(name,x,y,r,b,erase=[],type='ink'){definitions[name]={x,y,w:r-x,h:b-y,erase,type};}
cut('ruFlag',473,665,507,689,[],'flag');
cut('enFlag',473,693,507,718,[],'flag');
cut('telegram',353,31,389,67,[],'cyan');
cut('settings',399,34,428,65);
cut('phoneTelegram',1015,772,1048,805,[],'cyan');
cut('phoneSettings',1051,773,1080,801);
cut('music',96,157,118,184);
cut('video',298,162,319,179);
cut('link',35,98,58,126);
cut('down',183,261,203,285,[],'negative');
cut('moon',94,690,112,712);
cut('sun',229,688,255,712);
cut('next',311,744,324,764);
cut('close',310,646,326,664);
cut('pause',34,1103,48,1119);
cut('smallPlane',554,986,575,1007,[],'cyan');
cut('input',26,88,433,139,[[33,98,59,126],[366,96,424,129]]);
cut('paste',368,97,422,128,[[374,101,418,123]]);
cut('audio',28,148,223,189,[[94,157,166,183]]);
cut('film',230,148,432,189,[[297,156,364,182]]);
cut('aac',23,198,154,237,[[73,207,105,227]]);
cut('low',158,196,293,238,[[200,204,251,228]]);
cut('high',293,196,430,238,[[336,205,387,229]]);
cut('download',20,248,430,297,[[180,256,284,287]],'paper');
cut('white',24,429,434,475,[],'paper');
cut('error',23,311,430,354,[[30,321,246,344]],'red');
cut('hatch',26,367,396,386);
cut('rail',25,399,397,417);
cut('open',25,496,232,542,[[90,505,175,534]]);
cut('new',233,498,436,540,[[289,503,390,531]]);
cut('resume',26,557,228,602,[[96,566,165,592]]);
cut('clear',235,557,436,603,[[286,566,379,596]]);
cut('filmOn',479,26,681,68,[[545,36,612,59]]);
cut('audioOn',482,78,677,121,[[548,86,618,113]]);
cut('aacOn',483,127,617,168,[[532,136,566,158]]);
cut('lowOn',482,177,619,220,[[527,184,576,211]]);
cut('highOn',484,223,623,267,[[529,233,579,256]]);
for(const [i,left,right,tx1,tx2] of [[0,484,567,512,542],[1,568,647,590,626],[2,649,729,673,705],[3,730,811,755,786],[4,813,894,835,868]]){
 cut('v'+i,left,288,right,331,[[tx1,299,tx2,319]]);
 cut('v'+i+'On',left,342,right,384,[[tx1,354,tx2,373]]);
}
cut('night',50,680,189,725,[[92,687,153,714]]);
cut('day',194,677,335,723,[[224,685,296,714]]);
cut('nightOn',502,423,643,468,[[546,432,606,457]]);
cut('dayOn',652,422,794,468,[[687,431,755,458]]);
cut('prefs',25,623,356,833,[[42,640,338,671],[43,675,340,818]]);
cut('confirm',22,871,357,1047,[[42,890,341,1030]]);
cut('discard',42,982,340,1029,[[156,995,231,1016]]);
cut('channel',422,879,748,1045,[[448,894,734,1023]]);
cut('go',519,977,649,1017,[[551,985,612,1009]]);
cut('phoneInput',804,821,1087,867);
cut('phoneAudio',808,884,946,924);
cut('phoneVideo',947,884,1086,927);
cut('phoneAac',804,930,898,969);
cut('phoneLow',900,931,990,969);
cut('phoneHigh',993,931,1087,968);
cut('phoneDownload',801,981,1085,1029);
const coords={};let cursor=0;
const width=416;
const height=Object.values(definitions).reduce((t,d)=>t+d.h+2,0);
const atlas=Buffer.alloc(width*height*4);
require('./flags.cjs');
for(const [name,d] of Object.entries(definitions)){
 const {x,y,w,h,erase,type}=d;
 const flag=type==='flag'?magick(['ui/sprites/'+name+'.png','-depth','8','rgba:-']):null;
 for(let j=0;j<h;j++)for(let i=0;i<w;i++){
   const X=x+i,Y=y+j,p=((cursor+j)*width+i)*4,k=3*(Y*1600+X);
   if(flag){const m=(j*w+i)*4;if(flag[m+3])flag.copy(atlas,p,m,m+4);continue;}
   const clear=erase.some(([a,b,c,e])=>X>=a&&X<c&&Y>=b&&Y<e);
   if(clear){if(type==='paper')atlas.fill(255,p,p+4);continue;}
   const r=pixels[k],g=pixels[k+1],b=pixels[k+2],lum=(r+g+b)/3;
   if(type==='red'||type==='cyan'){
     if((type==='red'?r:Math.max(g,b))>67){
        atlas[p]=r;atlas[p+1]=g;atlas[p+2]=b;atlas[p+3]=255;
     }
   }else if(type==='negative'?lum<126:lum>115)atlas.fill(255,p,p+4);
 }
 coords[name]=[0,cursor,w,h,type];
 cursor+=h+2;
}
fs.mkdirSync('ui/sprites',{recursive:true});
fs.writeFileSync('ui/sprites/rects.json',JSON.stringify(coords,null,1)+'\n');
fs.writeFileSync('ui/sprites/atlas.png',magick(['-size',width+'x'+height,'-depth','8','rgba:-','-strip','-define','png:exclude-chunk=time,date','png32:-'],atlas));
const convert=(args)=>magick(['art/icon.webp','-background','black','-gravity','center','-extent','808x808','-filter','point',...args]);
fs.writeFileSync('ui/icon.png',convert(['-strip','-define','png:exclude-chunk=time,date','png:-']));
fs.copyFileSync('ui/icon.png','android/res/drawable-nodpi/ytmd.png');
fs.writeFileSync('windows/YTMD.ico',convert(['-define','icon:auto-resize=256,128,64,48,32,24,16','ico:-']));
const light=convert(['-depth','8','rgb:-']);
for(let y=0;y<808;y++)for(let x=0;x<808;x++){
 const i=3*(808*y+x),r=light[i],g=light[i+1],b=light[i+2];
 if((x>=292&&x<=335&&y>=240&&y<=288)||Math.max(r,g,b)-Math.min(r,g,b)>40)continue;
 for(let k=i;k<i+3;k++)light[k]=255-light[k];
}
fs.writeFileSync('ui/mark-light.png',magick(['-size','808x808','-depth','8','rgb:-','-strip','-define','png:exclude-chunk=time,date','png:-'],light));
console.log(Object.keys(coords).length+' sprites, '+width+'x'+height);
