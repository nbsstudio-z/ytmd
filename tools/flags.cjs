/* Extract language flags from the UI atlas.
   Usage: node tools/flags.cjs from the source directory. Requires ImageMagick 7. */
const fs = require('node:fs');
const path = require('node:path');
const {execFileSync} = require('node:child_process');
const {createHash} = require('node:crypto');
process.chdir(path.join(__dirname,'..'));
const input='art/interface.webp';
if(createHash('sha256').update(fs.readFileSync(input)).digest('hex')!=='885ad3fa75e171d9dca5c4c4e3b405d77725b98a5d2388524345e3a3e8bfd625')throw Error('Unexpected SHA-256 for art/interface.webp');
const run=(args,input)=>execFileSync('magick',args,{input,maxBuffer:16000000});
fs.mkdirSync('ui/sprites',{recursive:true});
fs.mkdirSync('android/res/drawable-nodpi',{recursive:true});
for(const [id,x,y,w,h] of [['en',473,693,34,25],['ru',473,665,34,24]]){
  const size=w+'x'+h;
  const pixels=run([input,'-crop',size+'+'+x+'+'+y,'+repage','-depth','8','rgba:-']);
  // Remove only connected dark background pixels. Retain all original RGB values within the mark.
  const seen=new Set(),pending=[0];
  while(pending.length){
    const i=pending.pop();
    if(seen.has(i))continue;
    seen.add(i);
    const p=i*4;
    if(Math.max(pixels[p],pixels[p+1],pixels[p+2])>=70)continue;
    pixels[p+3]=0;
    if(i%w)pending.push(i-1);
    if(i%w!==w-1)pending.push(i+1);
    if(i>=w)pending.push(i-w);
    if(i<w*(h-1))pending.push(i+w);
  }
  const png=run(['-size',size,'-depth','8','rgba:-','-strip','-define','png:exclude-chunk=time,date','png32:-'],pixels);
  const a='ui/sprites/'+id+'Flag.png';
  const b='android/res/drawable-nodpi/ytmd_flag_'+id+'.png';
  fs.writeFileSync(a,png);
  fs.writeFileSync(b,png);
  const check=run([a,'-depth','8','rgba:-']);
  const original=run([input,'-crop',size+'+'+x+'+'+y,'+repage','-depth','8','rgba:-']);
  let visible=0;
  for(let i=0;i<check.length;i+=4){
    if(![0,255].includes(check[i+3]))throw Error('Antialiasing detected');
    if(!check[i+3])continue;
    if(!check.subarray(i,i+3).equals(original.subarray(i,i+3)))throw Error('Pixel colour changed');
    visible++;
  }
  if(visible<440||!fs.readFileSync(a).equals(fs.readFileSync(b)))throw Error('Incorrect export');
  console.log(id,size,visible,'original opaque pixels. Android and desktop match.');
}
