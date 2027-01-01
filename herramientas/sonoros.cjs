// Dibuja los cuadros del paquete «Prueba con sonido». Uso: node sonoros.cjs carpeta_de_salida
const {chromium}=require('/opt/node22/lib/node_modules/playwright'),fs=require('fs'),FPS=15,out=process.argv[2];
const S=Math.sin,P=Math.PI,I='#2a1a10';
const o=(x,y,rx,ry,f,k='')=>`<ellipse cx="${x}" cy="${y}" rx="${rx}" ry="${ry}" fill="${f}" ${k}/>`;
const p=(d,f,k='')=>`<path d="${d}" fill="${f}" ${k}/>`;
const l=(d,c,w,k='')=>`<path d="${d}" fill="none" stroke="${c}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round" ${k}/>`;
const g=(t,h)=>`<g transform="${t}">${h}</g>`;
const ojos=(x,y,s,m)=>[-1,1].map(d=>m=='x'?l(`M${x+d*s-9} ${y-9*d}l18 ${9*d}l-18 ${9*d}`.replace(/^M.*$/,d<0?`M${x-s-9} ${y-9}l16 9l-16 9`:`M${x+s+9} ${y-9}l-16 9l16 9`),I,6)
 :o(x+d*s,y,14,16,'#fff')+o(x+d*s+2,y+(m=='t'?5:1),8,9,I)+o(x+d*s-1,y-3,3,3,'#fff')+(m=='t'?l(`M${x+d*s-13} ${y-20+(d>0?-7:7)}L${x+d*s+13} ${y-20+(d>0?7:-7)}`,I,5):'')).join('');
// v: fuerza de 0 a 1; t: segundos
const L={
 bocina:{d:1.3,f:(t,v)=>{const a=S(t*52)*4*v,k=1+.05*v;return g(`rotate(${-8+a} 256 270)`,
  p('M52 262q-14 44 0 88 40 34 84 6l0-100q-44-28-84 6z','#c22b3a')+p('M64 270q12-14 34-12-20 12-26 34z','#f0808a')+p('M130 276h70v56h-70z','#8a5a12')
  +g(`translate(200 304) scale(${k}) translate(-200 -304)`,p('M196 272Q300 262 384 176L404 432Q300 346 196 336Z','#f4b92a')+p('M206 282Q300 270 366 210L370 236Q290 288 206 298Z','#ffe08a')+o(394,304,34,130,'#d8920f')+o(398,304,24,108,'#6b2a08')+ojos(290,296,26,v>.1?'x':'')))
  +(v>.1?[-34,0,34].map((r,i)=>g(`rotate(${r} 400 290)`,l(`M${446+v*8*((i+t*20|0)%2)} 290h34`,'#e8274b',13))).join(''):'')}},
 gong:{d:2.9,f:(t,v)=>{const a=S(t*17)*9*v,m=t<.12?t/.12:Math.max(0,1-(t-.12)/.5);return l('M96 452V92H416V452M60 452h72M380 452h72','#8c2f1c',24)+l('M96 92H416','#c04a2a',24)
  +g(`rotate(${a*.6} 256 92)`,l('M196 96L190 170M316 96L322 170','#3d2314',7)+o(256,280,132+a*.5,132,'#b97a10')+o(256,276,122+a*.5,122,'#f0b429')+o(256,276,92,92,'none','stroke="#c98a14" stroke-width="7"')+o(214,206,30,13,'#ffe49a','transform="rotate(-34 214 206)"')
  +ojos(256,262,34,v>.25?'x':'')+(v>.25?o(256,314,17,14+12*v,'#6b1220'):l('M238 308q18 14 36 0',I,6)))
  +g(`translate(442 380) rotate(${-34*(1-m)*-1-28*m})`,l('M0 0L-52 -78','#6e3b1e',13)+o(-60,-90,29,29,'#e8513a')+o(-68,-99,9,7,'#ffa08c'))
  +(v>.15?l(`M${70-10*v} 200q-24 76 0 150M${442+10*v} 190q18 46 14 80`,'#f0b429',9,`opacity="${Math.min(1,v*1.6)}"`):'')}},
 timbre:{d:1.7,f:(t,v)=>{const a=S(t*60)*7*v;return p('M92 396h328q22 0 22 22t-22 22H92q-22 0-22-22t22-22z','#4a3f8f')+p('M96 402h318v9H96z','#8b7fd6')
  +g(`rotate(${a} 256 396)`,p('M100 392Q100 210 256 210T412 392Z','#dfe6ee')+p('M330 226Q412 262 412 392H352Q366 286 330 226Z','#aeb9c9')+p('M132 344Q142 262 206 242 170 284 162 352Z','#fff')+ojos(256,312,34,v>.2?'x':'')+(v>.2?o(256,360,16,8+10*v,'#6b1220'):l('M238 352q18 14 36 0',I,6)))
  +g(`translate(0 ${t<.16?22*S(t/.16*P):0})`,p('M238 180h36v34h-36z','#8d99ab')+o(256,172,40,22,'#e8274b')+o(244,165,14,6,'#ff93a4'))
  +(v>.2?l('M84 236L54 206M128 180L108 144M428 236L458 206M384 180L404 144','#ffc21c',13,`opacity="${Math.min(1,v*1.5)}"`):'')}},
 trombon:{d:2.6,f:(t,v,k)=>{const x=k*50,b=S(t*24)*2*v;return g(`translate(4 10) rotate(${-6+b} 256 256)`,l(`M118 214H${330+x}Q${376+x} 214 ${376+x} 254T${330+x} 294H214`,'#b97a10',26)+l(`M118 210H${330+x}Q${372+x} 210 ${372+x} 252T${330+x} 290H214`,'#f4c03a',15)
  +l(`M${258+x} 210V290`,'#d8920f',13)+p('M126 180Q196 178 232 214 196 250 126 248Z','#f4b92a')+p('M118 100Q140 214 118 328Q76 300 66 214T118 100Z','#d8920f')+o(98,214,30,108,'#6b2a08')+p('M112 110Q196 196 240 200V228Q196 232 112 318Q144 214 112 110Z','#f4b92a')+p('M136 146Q190 196 236 206 180 206 144 196Z','#ffe49a')
  +ojos(178,212,19,'t'))
  +p(`M${206} ${250+((t*70)%60)}q-13 20 0 27 13-7 0-27z`,'#58b7ee')
  +(v>.1?[0,1].map(i=>{const q=((t*.6+i*.5)%1);return g(`translate(${66-22*q} ${386+i*4-0+34*q-60*i*0}) rotate(${-14+20*q}) scale(${.9+.2*q})`,`<g transform="translate(${i*74} ${i*20})">`+o(0,34,15,11,I,'transform="rotate(-20 0 34)"')+l('M13 30V-22q18 6 20 26',I,7)+'</g>')}).join(''):'')}},
};
// La fuerza sigue el volumen real de cada sonido.
const forma=Object.fromEntries(fs.readFileSync(process.argv[3],'utf8').trim().split('\n').map(x=>x.split('|')).map(x=>[x[0],Buffer.from(x[4],'hex')]));
(async()=>{const b=await chromium.launch(),pg=await b.newPage({viewport:{width:512,height:512}});await pg.setContent('<style>*{margin:0}svg{display:block}</style><div id=r></div>');
for(const [id,x] of Object.entries(L)){const n=Math.round(x.d*FPS),e=forma[id],mx=Math.max(...e);fs.mkdirSync(`${out}/${id}`,{recursive:true});
 for(let i=0;i<n;i++){const t=i/FPS,v=i==0||i==n-1?0:Math.sqrt(e[Math.min(e.length-1,Math.floor(i/n*e.length))]/mx),k=Math.floor(t/x.d*4)/3*(i==n-1?0:1);
  const h=`<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 512 512"><filter id="b" filterUnits="userSpaceOnUse" x="0" y="0" width="512" height="512"><feMorphology in="SourceAlpha" operator="dilate" radius="9"/><feGaussianBlur stdDeviation="1.6"/><feComponentTransfer><feFuncR type="linear" slope="0" intercept="1"/><feFuncG type="linear" slope="0" intercept="1"/><feFuncB type="linear" slope="0" intercept="1"/><feFuncA type="linear" slope="4" intercept="-1.2"/></feComponentTransfer><feMerge><feMergeNode/><feMergeNode in="SourceGraphic"/></feMerge></filter><g filter="url(#b)"><g transform="translate(256 256) scale(.92) translate(-256 -256)">${x.f(t,v,k)}</g></g></svg>`;
  await pg.evaluate(h=>{document.getElementById('r').innerHTML=h},h);await pg.screenshot({path:`${out}/${id}/${String(i).padStart(3,0)}.png`,omitBackground:true})}}
await b.close()})();
