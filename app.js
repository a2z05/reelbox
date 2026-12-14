const $=s=>document.querySelector(s),NATIVE=window.Phone,VIDEO=/\.(mp4|mov|m4v|webm|mkv|3gp)$/i;
const ASSETS=['./','index.html','style.css','ui.css','dot.woff2','app.js','m3.js','icons.js','manifest.json','icon-192.png','icon-512.png'];
const SRC={tiktok:'TikTok',instagram:'Instagram',camera:'Camera',youtube:'YouTube',whatsapp:'WhatsApp',telegram:'Telegram',snapchat:'Snapchat',screen:'Screen recording',friend:'Friend',other:'Other'};
const cfg=Object.assign({fit:'contain',speed:'1',explore:'1',next:false,hideSeen:false,dbl:'like',hold:'2',haptics:true,dark:'dark'},JSON.parse(localStorage.cfg||'{}'));
cfg.ui??='m3';delete cfg.gh;const M3=()=>cfg.ui==='m3';
if(!['mono','you','expressive','blue','warm','green'].includes(cfg.theme))cfg.theme=NATIVE?'you':'mono';
let db,all=[],queue=[],source='all',filter='all',sel=new Set(),page='';
const store=m=>db.transaction('v',m).objectStore('v'),req=r=>new Promise((ok,no)=>{r.onsuccess=()=>ok(r.result);r.onerror=()=>no(r.error)}),save=v=>req(store('readwrite').put(v));
const el=(tag,props={},...kids)=>{const e=document.createElement(tag);for(const[k,v]of Object.entries(props))k in e?e[k]=v:e.setAttribute(k,v);e.append(...kids);return e};
const icon=n=>{const s=document.createElementNS('http://www.w3.org/2000/svg','svg');s.setAttribute('viewBox','0 -960 960 960');s.innerHTML=`<path d="${ICONS[n]}"/>`;return s};
const button=(text,onclick,tag='md-filled-button')=>M3()?el(tag,{onclick},text):el('button',{onclick,className:'btn'+(tag==='md-filled-button'?' main':'')},text);
const chipSet=(...k)=>el(M3()?'md-chip-set':'div',{className:M3()?'':'chips'},...k);
function chip(label,selected,fn){if(M3()){const c=el('md-filter-chip',{label,selected});c.onclick=()=>fn(c.selected);return c}
  const c=el('button',{className:'chip'+(selected?' on':'')},label);c.onclick=()=>fn(c.classList.toggle('on'));return c}
function flip(on,label){if(M3())return el('md-switch',{selected:on,ariaLabel:label});return el('span',{className:'sw'+(on?' on':'')})}
let tt;function toast(m){$('#toast').textContent=m;$('#toast').classList.add('on');clearTimeout(tt);tt=setTimeout(()=>$('#toast').classList.remove('on'),2200)}
const keep=()=>localStorage.cfg=JSON.stringify(cfg);
function apply(){
  document.documentElement.dataset.ui=cfg.ui;
  const seeds={mono:0xff777777,you:NATIVE?.accent?.()||0xff6750a4,expressive:0xff6750a4,blue:0xff3367d6,warm:0xffb3651f,green:0xff386a20};
  const dark=cfg.dark==='system'?matchMedia('(prefers-color-scheme: dark)').matches:cfg.dark==='dark';
  m3Theme(seeds[cfg.theme],cfg.theme==='mono'?'mono':cfg.theme==='expressive'?'expressive':'tonal',dark);
  document.documentElement.style.setProperty('--fit',cfg.fit);keep();
}
/* sheet */
function sheet(title,...nodes){$('#sheet').replaceChildren(el('h2',{textContent:title}),...nodes);$('#sheet').classList.add('on');$('#scrim').classList.add('on')}
function shut(){$('#sheet').classList.remove('on');$('#scrim').classList.remove('on')}
$('#scrim').onclick=shut;
function item(text,ic,onclick,sub,end){
  if(!M3()){const t=el('span',{},text);if(sub)t.append(el('small',{textContent:sub}));const r=el('button',{className:'row',onclick},t);if(ic)r.prepend(icon(ic));if(end)r.append(end);return r}
  const i=el('md-list-item',{type:'button',onclick},el('div',{slot:'headline'},text));
  if(ic){const s=icon(ic);s.setAttribute('slot','start');i.append(s)}if(sub)i.append(el('div',{slot:'supporting-text'},sub));if(end){end.slot='end';i.append(end)}return i}
const list=(...k)=>el(M3()?'md-list':'div',{className:M3()?'':'rows'},...k);

/* import */
async function detect(f){
  const n=1<<20,d=new TextDecoder('latin1'),m=d.decode(await f.slice(0,n).arrayBuffer())+d.decode(await f.slice(Math.max(0,f.size-n)).arrayBuffer());
  if(/vid:v[0-9a-z]{4,}|aigc_info|tiktok/i.test(m))return'tiktok';
  const g=guess('',f.name);if(g!=='other')return g;
  return /com\.apple\.quicktime\.make|com\.android\.version|\xA9xyz/.test(m)?'camera':'other';
}
function guess(path,name){const t=path+' '+name;
  for(const[k,re]of[['tiktok',/tiktok|snaptik|ssstik/i],['instagram',/instagram|snapinsta/i],['whatsapp',/whatsapp|-WA\d/i],['telegram',/telegram/i],['snapchat',/snapchat/i],['youtube',/youtube|y2mate/i],['screen',/screen[ _-]?record/i],['camera',/DCIM| (VID_|PXL_|IMG_)\d/i]])if(re.test(t))return k;
  return'other'}
const has=(name,size)=>all.some(v=>v.name===name&&v.size===size);
const fresh=o=>({id:crypto.randomUUID(),liked:false,views:0,score:0,seen:0,...o});
function chooser(items){
  if(!items.length)return toast('No new videos found');
  const on=new Set(),cells=new Map();let busy;
  const go=button('',async()=>{
    if(busy||!on.size)return;busy=true;const picked=[...on],line=el(M3()?'md-linear-progress':'progress',{value:0,max:1});go.before(line);let i=0,bad=0;
    for(const m of picked){try{const v=fresh(await m.make());await save(v);all.push(v)}catch{bad++}line.value=++i/picked.length;go.textContent=`Adding ${i} of ${picked.length}`}
    shut();refresh();toast(`${i-bad} added`+(bad?`, ${bad} failed`:''))});
  const sync=()=>{cells.forEach((c,m)=>c.classList.toggle('sel',on.has(m)));go.textContent=on.size?`Add ${on.size} videos`:'Select videos'};
  const pick=(label,group)=>chip(label,false,add=>{group.forEach(m=>add?on.add(m):on.delete(m));sync()});
  for(const m of items){const c=el('button',{className:'cell',onclick:()=>{on.has(m)?on.delete(m):on.add(m);sync()}},el('img',{loading:'lazy',alt:'',...m.thumb&&{src:m.thumb}}),el('b',{textContent:m.name}));cells.set(m,c)}
  sheet('What do you want to add?',chipSet(pick(`All ${items.length}`,items),...Object.keys(SRC).map(k=>[k,items.filter(m=>m.src===k)]).filter(x=>x[1].length).map(([k,g])=>pick(`${SRC[k]} ${g.length}`,g))),el('div',{className:'grid'},...cells.values()),go);sync();
  items.filter(m=>m.file).reduce((p,m)=>p.then(async()=>{if(!$('#sheet').classList.contains('on'))return;const t=await frame(m.file);if(t){m.thumb=t;cells.get(m).querySelector('img').src=t}}),Promise.resolve());
}
async function pickFiles(files){
  shut();const items=[];
  for(const f of files){
    if(f.name.endsWith('.reel')){try{toast(`${await restore(f)} restored`);refresh()}catch{toast('That backup could not be read')}continue}
    if(has(f.name,f.size))continue;toast('Reading '+f.name);
    let src='other';try{src=await detect(f)}catch{}
    const m={name:f.name,size:f.size,src,file:f};m.make=async()=>({blob:f,name:f.name,size:f.size,date:f.lastModified,src:m.src,thumb:m.thumb});items.push(m)}
  if(files.some(f=>!f.name.endsWith('.reel')))chooser(items);
}
/* Android: videos stay where they are, so adding is instant */
function phoneImport(){
  const r=NATIVE.list();if(r==='denied')return NATIVE.ask();
  chooser(JSON.parse(r).filter(p=>!has(p.name,p.size)).map(p=>{const src=guess(p.path,p.name);return{name:p.name,size:p.size,src,thumb:'thumb/'+p.id,make:async()=>({mid:p.id,name:p.name,size:p.size,date:p.date,src:NATIVE.kind(p.id)||src})}}));
}
window.onAccess=phoneImport;
async function walk(dir,out){for await(const h of dir.values()){try{if(h.kind==='directory'){if(!h.name.startsWith('.'))await walk(h,out)}else if(VIDEO.test(h.name))out.push(await h.getFile())}catch{}}return out}
async function scan(){if(!window.showDirectoryPicker)return $('#folder').click();try{const h=await showDirectoryPicker();shut();toast('Scanning');pickFiles(await walk(h,[]))}catch(e){if(e.name!=='AbortError')toast('That folder could not be opened')}}
const addSheet=()=>sheet('Add videos',list(...NATIVE?[item('Videos on this phone','image',phoneImport,'Choose what to add')]:[item('From gallery','image',()=>$('#gal').click()),item('Scan a folder','folder_open',scan)],item('From files or a backup','description',()=>$('#pick').click())));
for(const id of['pick','gal','folder'])$('#'+id).onchange=e=>{const f=[...e.target.files].filter(f=>VIDEO.test(f.name)||f.name.endsWith('.reel')||f.type.startsWith('video/'));e.target.value='';pickFiles(f)};

/* media */
const source_=v=>v.blob?URL.createObjectURL(v.blob):'media/'+v.mid;
function frame(blob){return new Promise(done=>{const x=document.createElement('video'),u=URL.createObjectURL(blob),end=r=>{clearTimeout(t);URL.revokeObjectURL(u);x.removeAttribute('src');done(r)},t=setTimeout(end,2500,'');
  x.muted=true;x.playsInline=true;x.preload='auto';x.onloadeddata=()=>{const c=el('canvas',{width:240,height:240*x.videoHeight/x.videoWidth||320});c.getContext('2d').drawImage(x,0,0,c.width,c.height);end(c.toDataURL('image/jpeg',.7))};x.onerror=()=>end('');x.src=u+'#t=.5'})}
let tq=Promise.resolve();
const thumb=v=>v.thumb?Promise.resolve(v.thumb):v.mid?Promise.resolve('thumb/'+v.mid):tq=tq.then(async()=>{v.thumb=await frame(v.blob);if(v.thumb)await save(v);return v.thumb});

/* For You ranking */
function rank(){
  const pool=all.filter(v=>(source==='all'||v.liked)&&!(cfg.hideSeen&&v.views&&source==='all')),avg=v=>v.views?v.score/v.views:.7,sum={},n={};
  for(const v of pool){sum[v.src]=(sum[v.src]||0)+(v.liked?1:0)+(v.views?avg(v)-.5:0);n[v.src]=(n[v.src]||0)+1}
  const out=pool.map(v=>({v,s:(v.liked?1:0)+avg(v)+sum[v.src]/n[v.src]+(v.views?0:1.5)-(v.seen?3*Math.exp((v.seen-Date.now())/432e5):0)-(v.views&&avg(v)<.2?1.5:0)+Math.random()*cfg.explore})).sort((a,b)=>b.s-a.s).map(x=>x.v),mix=[];
  while(out.length){const i=out.findIndex(v=>!(mix.at(-1)?.src===v.src&&mix.at(-2)?.src===v.src));mix.push(...out.splice(Math.max(i,0),1))}return mix;
}
const io=new IntersectionObserver(es=>es.forEach(e=>e.isIntersecting?play(e.target):stop(e.target)),{root:$('#feed'),threshold:.6});
const onFeed=()=>!page&&!$('#sheet').classList.contains('on');
function play(c){const vid=c.vid;if(!vid.src)vid.src=source_(c.v);vid.loop=!cfg.next;vid.playbackRate=+cfg.speed;c.max=0;c.on=true;
  if(!page)vid.play().catch(()=>c.center.hidden=false);if(c===$('#feed').lastChild&&all.length>1)more()}
function stop(c){if(!c.on)return;c.on=false;const{v,vid}=c;vid.pause();setWide(c,false);v.views++;v.score+=c.max;v.seen=Date.now();if(all.includes(v))save(v);if(v.blob)URL.revokeObjectURL(vid.src);vid.removeAttribute('src');vid.load()}
function setWide(c,on){c.classList.toggle('wide',on);c.vid.style.width=on?c.clientHeight+'px':'';c.vid.style.height=on?c.clientWidth+'px':''}
function like(c,on,x,y){const v=c.v;v.liked=on;save(v);c.heart.replaceChildren(icon(on?'favorite-fill':'favorite'));c.heart.classList.toggle('liked',on);
  c.heart.animate([{scale:1},{scale:.6},{scale:1.35},{scale:1}],{duration:450,easing:'ease-out'});if(cfg.haptics)navigator.vibrate?.(15);
  if(on&&x!=null){const h=icon('favorite-fill'),tilt=Math.random()*40-20;h.setAttribute('class','burst');h.style.cssText=`left:${x}px;top:${y}px`;c.append(h);
    h.animate([{transform:`rotate(${tilt}deg) scale(0)`},{transform:`rotate(${tilt}deg) scale(1.2)`,offset:.25},{transform:`rotate(${tilt}deg) scale(1)`,offset:.6},{transform:`translateY(-160px) rotate(${tilt}deg) scale(.6)`,opacity:0}],{duration:850,easing:'cubic-bezier(.2,.8,.2,1)'}).onfinish=()=>h.remove()}}
async function share(v){
  if(v.mid&&!v.blob)return NATIVE.share(String(v.mid));
  const file=new File([v.blob],v.name,{type:v.blob.type||'video/mp4'});
  if(navigator.canShare?.({files:[file]}))await navigator.share({files:[file]}).catch(()=>{});else download(file)}
async function remove(ids){if(!confirm(`Remove ${ids.length} from Reelsbox? Files on your phone stay.`))return;for(const id of ids)await req(store('readwrite').delete(id));all=all.filter(v=>!ids.includes(v.id));sel.clear();shut();refresh()}
function more_(c){const v=c.v;sheet(SRC[v.src],list(
  c.vid.videoWidth>c.vid.videoHeight?item(c.classList.contains('wide')?'Exit sideways':'Watch sideways','screen_rotation',()=>{setWide(c,!c.classList.contains('wide'));shut()}):'',
  item('Details','info',()=>details(v,c.vid)),item('Change source label','label',()=>sheet('Source',list(...Object.entries(SRC).map(([k,t])=>item(t,'',()=>{v.src=k;save(v);c.label.textContent=t;shut()}))))),
  item('Remove','delete',()=>remove([v.id]))))}
function details(v,vid){sheet('Details',list(...[['File',v.name],['Added from',SRC[v.src]],['Date',new Date(v.date).toLocaleString()],['Size',(v.size/1e6).toFixed(1)+' MB'],['Resolution',vid.videoWidth&&vid.videoWidth+'×'+vid.videoHeight],['Length',vid.duration&&Math.round(vid.duration)+' s']].filter(x=>x[1]).map(([k,t])=>item(t,'',null,k))))}
function clip(v){
  const vid=el('video',{playsInline:true,preload:'none'}),seek=el('input',{type:'range',className:'seek',min:0,max:1000,value:0}),center=icon('play_arrow-fill'),c=el('article',{className:'clip'},vid);
  center.setAttribute('class','center');center.style.display='none';Object.assign(c,{v,vid,center});
  c.heart=el('button',{ariaLabel:'Like',onclick:()=>like(c,!v.liked)},icon(v.liked?'favorite-fill':'favorite'));c.heart.classList.toggle('liked',v.liked);
  c.label=el('b',{textContent:SRC[v.src]});
  c.append(center,el('div',{className:'info'},c.label,el('span',{textContent:new Date(v.date).toLocaleDateString()})),el('div',{className:'side'},c.heart,el('button',{ariaLabel:'Share',onclick:()=>share(v)},icon('share-fill')),el('button',{ariaLabel:'More',onclick:()=>more_(c)},icon('more_vert'))),seek);
  thumb(v).then(t=>{if(t)vid.poster=t});
  let timer,hold,held,last=0,x0,y0;const release=()=>{clearTimeout(hold);if(held==='fast'){vid.playbackRate=+cfg.speed;$('#toast').classList.remove('on')}};
  vid.onpointerdown=e=>{held='';x0=e.clientX;y0=e.clientY;hold=setTimeout(()=>{const edge=e.clientX<innerWidth*.25||e.clientX>innerWidth*.75;if(edge){held='fast';vid.playbackRate=+cfg.hold;toast(cfg.hold+'× speed')}else{held='menu';more_(c)}},400)};
  vid.onpointermove=e=>{if(Math.hypot(e.clientX-x0,e.clientY-y0)>12)clearTimeout(hold)};
  vid.onpointerup=vid.onpointercancel=release;vid.oncontextmenu=e=>e.preventDefault();
  vid.onclick=e=>{if(held)return;const now=Date.now(),r=c.getBoundingClientRect();
    if(now-last<280){clearTimeout(timer);if(cfg.dbl==='seek')vid.currentTime+=e.clientX<innerWidth/2?-10:10;else like(c,true,e.clientX-r.left,e.clientY-r.top)}
    else timer=setTimeout(()=>vid.paused?vid.play():vid.pause(),280);last=now};
  vid.onplay=()=>center.style.display='none';vid.onpause=()=>{if(c.on)center.style.display=''};
  vid.ontimeupdate=()=>{const p=vid.currentTime/vid.duration||0;c.max=Math.max(c.max,p);seek.value=p*1000;seek.style.setProperty('--p',p*100+'%')};
  seek.oninput=()=>{vid.currentTime=seek.value/1000*vid.duration||0};
  vid.onended=()=>c.nextSibling?.scrollIntoView({behavior:'smooth'});
  vid.onerror=()=>{if(vid.getAttribute('src'))toast('This video cannot be played or was moved')};
  io.observe(c);return c;
}
function more(){if(!queue.length)queue=rank();$('#feed').append(...queue.splice(0,5).map(clip))}
function feed(){const f=$('#feed');[...f.children].forEach(c=>{if(c.vid){stop(c);io.unobserve(c)}});f.replaceChildren();f.scrollTop=0;queue=[];more();
  if(!f.children.length)f.append(el('div',{className:'empty'},el('h1',{textContent:source==='liked'?'No likes yet':'Add your videos'}),el('p',{textContent:source==='liked'?'Double tap a video to like it.':'Everything plays offline and stays on this phone.'}),source==='liked'?'':button('Add videos',addSheet)))}
document.querySelectorAll('[data-f]').forEach(b=>b.onclick=()=>{source=b.dataset.f;document.querySelectorAll('[data-f]').forEach(x=>x.classList.toggle('on',x===b));feed()});

/* library */
function library(){
  const shown=all.filter(v=>filter==='all'||(filter==='liked'?v.liked:v.src===filter)),bar=el('div',{className:'bar',hidden:!sel.size});
  const chips=['all','liked',...Object.keys(SRC).filter(k=>all.some(v=>v.src===k))].map(k=>chip(SRC[k]||(k==='all'?'All':'Liked'),filter===k,()=>{filter=k;library()}));
  const cells=shown.map(v=>{const img=el('img',{loading:'lazy',alt:''});thumb(v).then(t=>{if(t)img.src=t});
    const c=el('button',{className:'cell'+(sel.has(v.id)?' sel':''),onclick:()=>{sel.has(v.id)?sel.delete(v.id):sel.add(v.id);c.classList.toggle('sel');bar.hidden=!sel.size}},img,el('b',{textContent:(v.liked?'♥ ':'')+SRC[v.src]}));return c});
  bar.append(button('All',()=>{shown.forEach(v=>sel.add(v.id));library()},'md-text-button'),button('Share',()=>{const p=all.filter(v=>sel.has(v.id));p.length===1?share(p[0]):exportPack(p)},'md-text-button'),button('Remove',()=>remove([...sel]),'md-text-button'),button('Cancel',()=>{sel.clear();library()},'md-text-button'));
  $('#lib').replaceChildren(el('h1',{textContent:'Library'}),el('p',{textContent:`${all.length} videos, ${all.filter(v=>v.liked).length} liked`}),chipSet(...chips),el('div',{className:'grid'},...cells),all.length?bar:button('Add videos',addSheet));
}
/* backup: .reel files (web copies only) */
function download(file){const a=el('a',{href:URL.createObjectURL(file),download:file.name});a.click();setTimeout(()=>URL.revokeObjectURL(a.href),6e4)}
async function exportPack(items){
  const copies=items.filter(v=>v.blob);if(!copies.length)return toast('Share phone videos one at a time');
  const head=new TextEncoder().encode(JSON.stringify(copies.map(({blob,id,thumb,mid,...m})=>({...m,type:blob.type}))));
  const f=new File(['RBX1',String(head.length).padStart(10,'0'),head,...copies.map(v=>v.blob)],`reelsbox-${copies.length}.reel`);
  if(navigator.canShare?.({files:[f]}))await navigator.share({files:[f]}).catch(()=>{});else download(f)}
async function restore(f){
  if(await f.slice(0,4).text()!=='RBX1')throw 0;const len=+await f.slice(4,14).text(),meta=JSON.parse(await f.slice(14,14+len).text());let at=14+len,n=0;
  for(const m of meta){const size=+m.size,blob=f.slice(at,at+size,/^video\//.test(m.type)?m.type:'video/mp4');at+=size;const name=String(m.name);if(has(name,size))continue;
    const v=fresh({blob,name,size,date:+m.date||Date.now(),src:SRC[m.src]?m.src:'friend',liked:!!m.liked});await save(v);all.push(v);n++}return n}

/* settings */
const OPT={ui:['Interface',{m3:'Material 3',nothing:'Nothing',classic:'Classic'}],theme:['Color',{you:'Material You',mono:'Monochrome',expressive:'Expressive',blue:'Blue',warm:'Warm',green:'Green'}],dark:['Mode',{dark:'Dark',light:'Light',system:'System'}],fit:['Video fit',{contain:'Whole video',cover:'Fill screen'}],speed:['Speed',{'0.5':'0.5×','1':'1×','1.25':'1.25×','1.5':'1.5×','2':'2×'}],explore:['Feed variety',{'0.2':'Favorites','1':'Balanced','4':'Surprise me'}],dbl:['Double tap',{like:'Like',seek:'Seek 10 s'}],hold:['Hold an edge',{'1.5':'1.5×','2':'2×','3':'3×'}]};
const TOGGLES={next:'Scroll to next when a video ends',hideSeen:'Hide watched videos',haptics:'Vibrate on like'};
function choice(k){const[title,o]=OPT[k];return item(title,'',()=>sheet(title,list(...Object.entries(o).map(([val,t])=>{const pick=()=>{cfg[k]=val;apply();shut();settings();if(k==='ui')feed();if(['fit','speed','explore'].includes(k))feed()};return item(t,'',pick,'',M3()?el('md-radio',{checked:cfg[k]===val,onclick:pick}):el('b',{},cfg[k]===val?'●':'○'))}))),o[cfg[k]])}
function toggle(k){const w=flip(cfg[k],TOGGLES[k]),set=on=>{cfg[k]=on;keep();if(k!=='haptics')feed()};
  if(M3()){w.onchange=()=>set(w.selected);return item(TOGGLES[k],'',null,'',w)}
  return item(TOGGLES[k],'',()=>set(w.classList.toggle('on')),'',w)}
function settings(){
  const face=el('button',{ariaLabel:'Change photo',onclick:()=>$('#face').click()});if(cfg.pfp)face.style.backgroundImage=`url(${cfg.pfp})`;
  const name=el(M3()?'md-outlined-text-field':'input',{label:'Your name',placeholder:M3()?'':'Your name',className:M3()?'':'btn',value:cfg.name||'',maxLength:24});name.onchange=()=>{cfg.name=name.value;keep()};
  const link='https://github.com/a2z05';
  $('#set').replaceChildren(el('h1',{textContent:'Settings'}),el('div',{className:'me'},face,name),
    el('h2',{textContent:'Videos'}),list(item('Add videos','add',addSheet),item('Back up','backup',()=>exportPack(all)),item('Restore a backup','history',()=>$('#pick').click())),
    el('h2',{textContent:'Appearance'}),list(choice('ui'),...M3()?[choice('theme'),choice('dark')]:[],choice('fit')),
    el('h2',{textContent:'Feed and playback'}),list(choice('explore'),choice('speed'),choice('dbl'),choice('hold'),...Object.keys(TOGGLES).map(toggle)),
    el('h2',{textContent:'About'}),list(item('Made by a2z (Vnerxy)','code',()=>location.href=link,'github.com/a2z05'),item('Update now','sync',()=>update(false),'Checks automatically when the app opens')));
}
$('#face').onchange=async e=>{const m=await createImageBitmap(e.target.files[0]),c=el('canvas',{width:192,height:192}),k=Math.max(192/m.width,192/m.height);c.getContext('2d').drawImage(m,(192-m.width*k)/2,(192-m.height*k)/2,m.width*k,m.height*k);cfg.pfp=c.toDataURL('image/jpeg',.85);keep();settings()};
async function update(quiet){
  if(NATIVE)return NATIVE.update('',quiet);if(!navigator.onLine)return quiet||toast('Connect to the internet to update');
  if(quiet)return navigator.serviceWorker?.getRegistration().then(r=>r?.update());
  try{const got=await Promise.all(ASSETS.map(async u=>{const r=await fetch(u,{cache:'reload'});if(!r.ok)throw 0;return[u,r]})),c=await caches.open('reelbox');for(const[u,r]of got)await c.put(u,r);location.reload()}catch{toast('Update failed')}}

/* navigation and the back button */
function go(tab){page=tab;shut();for(const id of['lib','set'])$('#'+id).classList.toggle('on',tab===id);$('#top').hidden=!!tab;
  document.querySelectorAll('nav button').forEach(b=>b.classList.toggle('on',b.dataset.t===tab));
  if(tab==='lib')library();if(tab==='set')settings();
  document.querySelectorAll('.clip').forEach(c=>{if(c.on)tab?c.vid.pause():c.vid.play().catch(()=>{})})}
for(const[t,ic,label]of[['','home','Home'],['lib','video_library','Library'],['set','settings','Settings']])
  $('nav').append(el('button',{'data-t':t,className:t?'':'on',onclick:()=>{go(t);swap()}},el('span',{},icon(ic),el('md-ripple')),label));
function swap(){const n={'':'home',lib:'video_library',set:'settings'};document.querySelectorAll('nav button').forEach(b=>{const t=b.dataset.t;b.querySelector('svg').replaceWith(icon(n[t]+(t===page?'-fill':'')))})}
let exitAt=0;
window.back=()=>{const wide=$('.clip.wide');
  if($('#sheet').classList.contains('on'))shut();else if(sel.size){sel.clear();library()}else if(wide)setWide(wide,false);else if(page){go('');swap()}
  else if(Date.now()-exitAt<2000){NATIVE?NATIVE.exit():(removeEventListener('popstate',pop),history.back())}
  else{exitAt=Date.now();toast('Press back again to exit')}};
const pop=()=>{history.pushState(1,'');back()};
if(!NATIVE){history.pushState(1,'');addEventListener('popstate',pop);navigator.serviceWorker?.register('sw.js')}
function refresh(){feed();if(page==='lib')library();if(page==='set')settings()}
async function shared(){if(!window.caches)return;const c=await caches.open('shared'),keys=await c.keys();if(!keys.length)return;
  const files=await Promise.all(keys.map(async k=>{const r=await c.match(k),b=await r.blob();return new File([b],decodeURIComponent(r.headers.get('x-name')),{type:b.type,lastModified:+r.headers.get('x-date')})}));
  for(const k of keys)await c.delete(k);pickFiles(files)}
apply();swap();
const open=indexedDB.open('reelbox',1);open.onupgradeneeded=()=>open.result.createObjectStore('v',{keyPath:'id'});
req(open).then(async d=>{db=d;all=await req(store('readonly').getAll());feed();
  const done=()=>$('#splash').classList.add('off'),first=$('.clip video');if(first){first.addEventListener('loadeddata',done,{once:true});setTimeout(done,1500)}else done();
  shared();update(true)}).catch(()=>{$('#splash').classList.add('off');toast('Storage could not be opened')});
