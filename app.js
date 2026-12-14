const $=s=>document.querySelector(s),ASSETS=['./','index.html','style.css','app.js','particles.js','confetti.js','font.woff2','dot.woff2','liquidglass.js','manifest.json','icon-192.png','icon-512.png'];
const SRC={tiktok:'TikTok',instagram:'Instagram',camera:'Camera',youtube:'YouTube',whatsapp:'WhatsApp',telegram:'Telegram',snapchat:'Snapchat',screen:'Screen recording',friend:'Friend',other:'Other'};
const cfg=Object.assign({mute:true,next:false,fit:'cover',speed:'1',explore:'1',only:'all',blur:'18',info:true,take:'all',calm:false,webgl:true},JSON.parse(localStorage.cfg||'{}'));
if(!cfg.wholeSet){cfg.fit='contain';cfg.wholeSet=true}
cfg.mute=false;
let db,all=[],sel=new Set(),filter='all';
const store=m=>db.transaction('v',m).objectStore('v');
const req=r=>new Promise((ok,no)=>{r.onsuccess=()=>ok(r.result);r.onerror=()=>no(r.error)});
const save=v=>req(store('readwrite').put(v));
const el=(tag,props={},...kids)=>{const e=Object.assign(document.createElement(tag),props);e.append(...kids);return e};
const btn=(t,f,cls='glass')=>el('button',{textContent:t,onclick:f,className:cls});
let tt;function toast(m){const t=$('#toast');t.textContent=m;t.classList.add('on');clearTimeout(tt);tt=setTimeout(()=>t.classList.remove('on'),2600)}

/* Source detection: MP4 metadata first, then file name */
async function detect(f){
  const n=2<<20,d=new TextDecoder('latin1');
  const m=d.decode(await f.slice(0,n).arrayBuffer())+d.decode(await f.slice(Math.max(0,f.size-n)).arrayBuffer());
  if(/vid:v[0-9a-z]{4,}|aigc_info|tiktok|musical\.ly/i.test(m))return['tiktok','TikTok tag in metadata'];
  if(/tiktok|snaptik|ssstik|musically/i.test(f.name))return['tiktok','file name'];
  if(/instagram/i.test(m))return['instagram','Instagram tag in metadata'];
  if(/insta(gram|save)?[_ .-]|instagram|snapinsta|sssinstagram|savegram/i.test(f.name))return['instagram','file name'];
  if(/instagram/i.test(f.folder||f.webkitRelativePath||''))return['instagram','Instagram folder'];
  if(/tiktok/i.test(f.folder||''))return['tiktok','TikTok folder'];
  const where=(f.folder||'')+' '+f.name;
  for(const[k,re]of[['whatsapp',/whatsapp|VID-\d{8}-WA/i],['telegram',/telegram/i],['snapchat',/snapchat/i],['youtube',/youtube|y2mate|yt5s/i],['screen',/screen[ _-]?record/i]])if(re.test(where))return[k,'folder or file name'];
  if(/com\.apple\.quicktime\.(make|model)|com\.android\.(version|capture)|\xA9xyz/.test(m))return['camera','phone camera metadata'];
  if(/^(VID_\d{8}|PXL_|IMG_\d|MOV_|\d{8}_\d{6})/i.test(f.name))return['camera','camera file name'];
  if(/DCIM\/Camera/i.test(f.folder||''))return['camera','Camera folder'];
  return['other','no clear marker'];
}
async function add(files,quiet){
  let n=0,i=0,skip=0;$('#sheet').classList.remove('on');
  for(const f of files){i++;toast(`Checking ${i} of ${files.length}`);try{
    if(f.name.endsWith('.reel')){n+=await restore(f);continue}
    const old=all.find(v=>v.name===f.name&&v.size===f.size);
    if(old&&old.src!=='other')continue;
    const[src,why]=await detect(f);
    if(old){if(src!=='other'){Object.assign(old,{src,why});await save(old)}continue}
    if(!(cfg.take==='all'||cfg.take===src||cfg.take==='social'&&(src==='tiktok'||src==='instagram'))){skip++;continue}
    const v={id:crypto.randomUUID(),blob:f,name:f.name,size:f.size,date:f.lastModified,mid:f.mid,tags:[],src,why,liked:false,views:0,score:0,seen:0};
    await save(v);all.push(v);n++
  }catch(e){toast(e.name==='QuotaExceededError'?'Storage is full':'Could not read '+f.name)}}
  if(quiet)return;
  toast(`${n} added`+(skip?`, ${skip} left out by the import filter`:''));navigator.storage?.persist?.();feed();lib();
}

/* For You ranking: likes, watch time, source taste, freshness, a bit of chance */
function rank(){
  const pool=all.filter(v=>cfg.only==='all'||v.src===cfg.only),taste={};
  for(const k in SRC){const a=pool.filter(v=>v.src===k&&v.views);taste[k]=a.reduce((s,v)=>s+v.score/v.views,0)/(a.length||1)}
  const like={};for(const v of pool)for(const t of v.tags||[])like[t]=(like[t]||0)+(v.liked?1:0)+(v.views?v.score/v.views-.5:0);
  const topic=v=>(v.tags||[]).reduce((s,t)=>s+like[t],0)/((v.tags||[]).length*3||1);
  const list=pool.map(v=>({v,s:(v.liked?1.5:0)+(v.views?v.score/v.views:.8)+taste[v.src]+Math.max(-1,Math.min(1.5,topic(v)))-(Date.now()-v.seen<36e5?3:0)+Math.random()*cfg.explore})).sort((a,b)=>b.s-a.s).map(x=>x.v);
  const out=[];while(list.length){const i=list.findIndex(v=>!(out.at(-1)?.src===v.src&&out.at(-2)?.src===v.src));out.push(...list.splice(Math.max(i,0),1))}
  return out;
}
const io=new IntersectionObserver(es=>es.forEach(e=>e.isIntersecting?play(e.target):stop(e.target)),{root:$('#feed'),threshold:.6});
function play(c){
  const v=c.v,vid=c.querySelector('video');if(!vid.src)vid.src=URL.createObjectURL(v.blob);
  Object.assign(vid,{muted:cfg.mute,loop:!cfg.next,playbackRate:+cfg.speed});c.max=0;c.on=true;
  if($('[data-t=feed].on'))vid.play().catch(()=>{vid.muted=true;vid.play().catch(()=>{})});
  if(c===$('#feed').lastChild&&all.length>1)append();
}
function stop(c){
  const vid=c.querySelector('video');if(!c.on)return;c.on=false;vid.pause();if(c.classList.contains('wide'))setWide(c,false);
  c.v.views++;c.v.score+=c.max;c.v.seen=Date.now();if(all.includes(c.v))save(c.v);
  URL.revokeObjectURL(vid.src);vid.removeAttribute('src');vid.load();
}
const ICON={"info":"M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 11v6M12 7h.01", "wide": "M3 7h18v10H3zM9 3h6M9 21h6", "like": "M12 20S3 15 3 8.5A4.5 4.5 0 0 1 12 6a4.5 4.5 0 0 1 9 2.500C21 15 12 20 12 20z", "share": "M14 5l7 7-7 7v-4c-6 0-9 2-11 5 0-7 4-11 11-11z", "tag": "M3 3h8l10 10-8 8L3 11zM7.500 7.500h.01", "trash": "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13", "vol": "M4 9h4l5-4v14l-5-4H4zM17 9a4 4 0 0 1 0 6"};
const act=(icon,text,f)=>el('button',{innerHTML:`<svg viewBox="0 0 24 24"><path d="${ICON[icon]}"/></svg>${text}`,onclick:f});
function clip(v){
  const vid=el('video',{playsInline:true,preload:'none'}),bar=el('div',{className:'bar'}),c=el('article',{className:'clip',v},vid,bar);
  const like=act('like','Like',()=>{v.liked=!v.liked;like.classList.toggle('liked',v.liked);save(v)});like.classList.toggle('liked',v.liked);
  const title=el('b',{textContent:SRC[v.src]});
  const tag=act('tag','Label',()=>{const k=Object.keys(SRC);v.src=k[(k.indexOf(v.src)+1)%k.length];v.why='set by you';title.textContent=SRC[v.src];save(v)});
  c.append(el('div',{className:'side'},like,act('share','Share',()=>share(v)),act('info','Details',()=>details(v)),tag,act('trash','Delete',async()=>{if(await del([v.id]))c.remove()})));
  if(cfg.info)c.append(el('div',{className:'info'},title,el('span',{textContent:new Date(v.date).toLocaleDateString()+', '+v.why}),el('span',{textContent:v.name})));
  let last=0,timer,hold,held;
  const release=()=>{clearTimeout(hold);$('#badge').classList.remove('on');vid.playbackRate=+cfg.speed};
  vid.onpointerdown=()=>{held=false;hold=setTimeout(()=>{held=true;vid.playbackRate=2;$('#badge').classList.add('on')},350)};
  vid.onpointerup=vid.onpointercancel=vid.onpointerleave=release;vid.oncontextmenu=e=>e.preventDefault();
  vid.onclick=()=>{if(held)return;vid.muted=false;const now=Date.now();if(now-last<280){clearTimeout(timer);if(!v.liked)like.click();if(!cfg.calm)confetti({particleCount:60,spread:70,startVelocity:28,colors:['#ffffff','#999999'],origin:{y:.45}});const h=el('div',{className:'heart',textContent:'♥',onanimationend:()=>h.remove()});c.append(h)}else timer=setTimeout(()=>vid.paused?vid.play():vid.pause(),280);last=now};
  vid.ontimeupdate=()=>{const p=vid.currentTime/vid.duration||0;c.max=Math.max(c.max,p);bar.style.transform=`scaleX(${p})`};
  vid.onended=()=>c.nextSibling?.scrollIntoView({behavior:'smooth'});
  const wide=act('wide','Sideways',()=>setWide(c,!c.classList.contains('wide')));wide.hidden=true;
  c.querySelector('.side').prepend(wide);vid.onloadedmetadata=()=>wide.hidden=vid.videoWidth<=vid.videoHeight;
  io.observe(c);return c;
}
function setWide(c,on){
  const vid=c.querySelector('video');c.classList.toggle('wide',on);document.body.classList.toggle('wide',on);
  vid.style.width=on?c.clientHeight+'px':'';vid.style.height=on?c.clientWidth+'px':'';
}
function append(){$('#feed').append(...rank().map(clip))}
function feed(){
  const f=$('#feed');[...f.children].forEach(c=>{if(c.v){stop(c);io.unobserve(c)}});f.replaceChildren();
  append();
  if(!f.children.length)f.append(el('div',{className:'empty'},el('h1',{textContent:'Your feed is empty'}),el('p',{textContent:'Pick videos saved on this phone. They never leave it unless you share them.'}),btn('Add videos',()=>$('#sheet').classList.add('on'),'pill main')));
}

/* One .reel file format for sharing, saving and backup */
function pack(list){
  const head=new TextEncoder().encode(JSON.stringify(list.map(({blob,id,...m})=>({...m,type:blob.type}))));
  return new File(['RBX1',String(head.length).padStart(10,'0'),head,...list.map(v=>v.blob)],`reelbox-${list.length}-${Date.now()}.reel`);
}
async function restore(f){
  if(await f.slice(0,4).text()!=='RBX1')throw Error('bad file');
  const len=+await f.slice(4,14).text(),meta=JSON.parse(await f.slice(14,14+len).text());
  const own=confirm('Is this your own backup? Cancel if a friend sent it.');let at=14+len,n=0;
  for(const m of meta){
    const size=+m.size,blob=f.slice(at,at+size,/^video\//.test(m.type)?m.type:'video/mp4');at+=size;
    const name=String(m.name);if(all.some(v=>v.name===name&&v.size===size))continue;
    const v={id:crypto.randomUUID(),blob,name,size,date:+m.date||Date.now(),src:own&&SRC[m.src]?m.src:'friend',why:own?'restored':'shared with you',liked:own&&!!m.liked,views:own?+m.views||0:0,score:own?+m.score||0:0,seen:0};
    await save(v);all.push(v);n++
  }
  return n;
}
function download(file){const a=el('a',{href:URL.createObjectURL(file),download:file.name});a.click();setTimeout(()=>URL.revokeObjectURL(a.href),6e4)}
async function share(v){
  if(window.Phone&&v.mid)return Phone.share(String(v.mid));
  const file=new File([v.blob],v.name,{type:v.blob.type||'video/mp4'});
  if(navigator.canShare?.({files:[file]}))await navigator.share({files:[file]}).catch(()=>{});else download(file);
}
async function del(ids){
  if(!confirm(`Delete ${ids.length} from Reelbox? Your phone's originals stay.`))return false;
  for(const id of ids)await req(store('readwrite').delete(id));
  all=all.filter(v=>!ids.includes(v.id));sel.clear();lib();return true;
}
const thumbs=new IntersectionObserver(es=>es.forEach(e=>{const t=e.target;if(e.isIntersecting){t.src=URL.createObjectURL(t.blob)+'#t=0.5';thumbs.unobserve(t)}}));
const picked=()=>all.filter(v=>sel.has(v.id));
function lib(){
  const L=$('#lib');L.querySelectorAll('video[src]').forEach(t=>URL.revokeObjectURL(t.src.split('#')[0]));
  const list=all.filter(v=>filter==='all'||v.src===filter),acts=el('div',{className:'acts glass'});
  const mark=()=>acts.classList.toggle('on',sel.size>0);
  const chips=['all',...Object.keys(SRC)].map(k=>btn(k==='all'?'All':SRC[k],()=>{filter=k;lib()},'pill'+(filter===k?' on':'')));
  const cells=list.map(v=>{const t=el('video',{muted:true,preload:'metadata',blob:v.blob});thumbs.observe(t);
    const b=btn('',()=>{sel.has(v.id)?sel.delete(v.id):sel.add(v.id);b.classList.toggle('sel');mark()},'cell'+(sel.has(v.id)?' sel':''));b.append(t,el('span',{textContent:SRC[v.src]}));return b});
  acts.append(btn('All',()=>{list.forEach(v=>sel.add(v.id));lib()},''),btn('Share',async()=>{const f=pack(picked());if(navigator.canShare?.({files:[f]}))await navigator.share({files:[f]}).catch(()=>{});else download(f)},''),btn('Save',()=>download(pack(picked())),''),btn('Delete',()=>del([...sel]).then(ok=>ok&&feed()),''),btn('Cancel',()=>{sel.clear();lib()},''));
  mark();
  L.replaceChildren(el('h1',{textContent:'Library'}),el('p',{textContent:`${all.length} videos, ${(all.reduce((s,v)=>s+v.size,0)/1e6).toFixed(0)} MB. Tap to select.`}),el('div',{className:'chips'},...chips),el('div',{className:'grid'},...cells),acts);
}

/* Settings, install, update */
function apply(){const s=document.documentElement.style;s.setProperty('--fit',cfg.fit);s.setProperty('--blur',cfg.blur+'px');document.body.classList.toggle('calm',cfg.calm);localStorage.cfg=JSON.stringify(cfg)}
function settings(){
  const row=(text,key,opts)=>{let i;
    if(opts){i=el('select',{},...Object.entries(opts).map(([value,textContent])=>el('option',{value,textContent})));i.value=cfg[key]}else i=el('input',{type:'checkbox',checked:cfg[key]});
    i.onchange=()=>{cfg[key]=opts?i.value:i.checked;apply();feed();liquid()};return el('label',{},text,i)};
  const group=(t,...k)=>[el('h2',{textContent:t}),el('div',{className:'group'},...k)];
  const b=(t,f)=>btn(t,f,'pill');
  const ava=btn('',()=>{const i=el('input',{type:'file',accept:'image/*'});i.onchange=async()=>{const m=await createImageBitmap(i.files[0]),c=el('canvas',{width:192,height:192}),k=Math.max(192/m.width,192/m.height);c.getContext('2d').drawImage(m,(192-m.width*k)/2,(192-m.height*k)/2,m.width*k,m.height*k);cfg.pfp=c.toDataURL('image/jpeg',.85);apply();settings()};i.click()},'ava');
  if(cfg.pfp)ava.style.backgroundImage=`url(${cfg.pfp})`;
  const who=el('input',{value:cfg.name||'',placeholder:'Your name',maxLength:20,onchange:()=>{cfg.name=who.value;apply()}});
  $('#set').replaceChildren(el('div',{className:'me'},ava,who),el('p',{textContent:`${all.length} videos, ${all.filter(v=>v.liked).length} liked`}),
    el('h2',{textContent:'Videos'}),el('div',{className:'wrap'},b('Add videos',()=>$('#sheet').classList.add('on')),b('Read details',readAll)),
    ...group('Playback',row('Auto-scroll at the end','next'),row('Video fit','fit',{cover:'Fill screen',contain:'Whole video'}),row('Speed','speed',{'0.75':'0.75×','1':'1×','1.25':'1.25×','1.5':'1.5×','2':'2×'})),
    ...group('Feed',row('Variety','explore',{'0.2':'Favorites','1':'Balanced','4':'Surprise me'}),row('Shows','only',{all:'Everything',...SRC}),row('File details','info')),
    ...group('Look',row('WebGL liquid glass','webgl'),row('Glass blur','blur',{'6':'Light','18':'Medium','32':'Heavy'}),row('Reduce motion','calm')),
    el('h2',{textContent:'Data and app'}),el('div',{className:'wrap'},b('Back up',()=>all.length?download(pack(all)):toast('Nothing to back up yet')),b('Restore',()=>$('#pick').click()),b('Reset taste',async()=>{for(const v of all){Object.assign(v,{liked:false,views:0,score:0,seen:0});await save(v)}feed();toast('Taste reset')}),b('Update app',()=>window.Phone?Phone.update(cfg.gh||'',false):update()),b('GitHub token',()=>{const k=prompt('Read-only token for your private repo',cfg.gh||'');if(k!==null){cfg.gh=k.trim();apply()}}),b('Tag videos online',tagAll),b(cfg.key?'Change API key':'Add API key',()=>{const k=prompt('Anthropic API key (usage is billed to you)',cfg.key||'');if(k!==null){cfg.key=k.trim();apply();settings()}}),b('Install app',install)));
}
async function update(){
  if(!navigator.onLine)return toast('Connect to the internet to update');
  try{toast('Downloading update');
    const got=await Promise.all(ASSETS.map(async u=>{const r=await fetch(u,{cache:'reload'});if(!r.ok||r.redirected&&!r.url.startsWith(location.origin))throw 0;return[u,r]}));
    const c=await caches.open('reelbox');for(const[u,r]of got)await c.put(u,r);location.reload();
  }catch{toast('Update failed. The current version still works.')}
}
let prompt_;
addEventListener('beforeinstallprompt',e=>{e.preventDefault();prompt_=e;$('#install').hidden=false});
addEventListener('appinstalled',()=>$('#install').hidden=true);
function install(){if(prompt_){prompt_.prompt();prompt_=null;$('#install').hidden=true}else toast('Use the browser menu, then Add to Home screen')}
$('#install').onclick=install;
$('#gallery').onclick=()=>$('#gal').click();$('#scrim').onclick=()=>$('#sheet').classList.remove('on');
$('#gal').onchange=e=>{add([...e.target.files]).then(()=>e.target.value='')};
$('#files').onclick=()=>$('#pick').click();$('#scan').onclick=()=>scan();$('#rescan').onclick=()=>scan(true);
$('#only').value=cfg.take;$('#only').onchange=e=>{cfg.take=e.target.value;apply()};
const VIDEO=/\.(mp4|mov|m4v|webm|mkv|3gp)$/i;
$('#folder').onchange=e=>{add([...e.target.files].filter(f=>VIDEO.test(f.name))).then(()=>e.target.value='')};

/* Folder scan. The folder handle is remembered for one-tap rescans. */
async function dirStore(mode){const o=indexedDB.open('reelbox-dir',1);o.onupgradeneeded=()=>o.result.createObjectStore('d');return(await req(o)).transaction('d',mode).objectStore('d')}
async function walk(dir,out){for await(const h of dir.values()){try{
  if(h.kind==='directory'){if(!h.name.startsWith('.'))await walk(h,out)}
  else if(VIDEO.test(h.name)){const f=await h.getFile();f.folder=dir.name;out.push(f)}}catch{}}return out}
async function scan(again){
  if(!window.showDirectoryPicker)return $('#folder').click();
  try{
    let h=again&&await req((await dirStore('readonly')).get('last'));
    if(again&&!h)return toast('Scan a folder first');
    if(!h)h=await showDirectoryPicker();else if(await h.requestPermission()!=='granted')return;
    await req((await dirStore('readwrite')).put(h,'last'));
    toast('Scanning '+h.name);const found=await walk(h,[]);
    if(!found.length)return toast('No videos in that folder');
    await add(found);
  }catch(e){if(e.name!=='AbortError')toast('Could not open that folder. Try DCIM or Movies.')}
}

/* Liquid glass: the current video is mirrored behind the dock so the shader can refract it */
let glass,starting,drawn;
async function liquid(){
  if(!cfg.webgl){glass?.destroy();glass=null;$('#dock').classList.remove('lg');return}
  if(glass||starting||!window.LG)return;starting=true;
  try{const nav=$('nav');nav.dataset.config=JSON.stringify({cornerRadius:32,blurAmount:.15,refraction:.8,chromAberration:.06,edgeHighlight:.12,specular:.2});
    $('#dock').classList.add('lg');paint();glass=await LG.LiquidGlass.init({root:$('#dock'),glassElements:[nav]});drawn='';
  }catch{$('#dock').classList.remove('lg')}starting=false;
}
function paint(){
  const c=$('#bg'),r=$('#dock').getBoundingClientRect(),vids=[...document.querySelectorAll('.clip video[src]')],onFeed=!!$('[data-t=feed].on');
  const key=[onFeed,r.width,$('#feed').scrollTop,...vids.map(v=>v.currentTime+':'+v.readyState)].join();
  if(key===drawn)return;drawn=key;
  if(c.width!==Math.round(r.width)){c.width=r.width;c.height=r.height}
  const x=c.getContext('2d');x.fillStyle='#07080d';x.fillRect(0,0,c.width,c.height);
  if(onFeed)for(const v of vids){const b=v.getBoundingClientRect();if(!v.videoWidth||b.bottom<r.top||b.top>r.bottom)continue;
    const s=(cfg.fit==='cover'?Math.max:Math.min)(b.width/v.videoWidth,b.height/v.videoHeight),w=v.videoWidth*s,h=v.videoHeight*s;
    x.save();x.beginPath();x.rect(b.left-r.left,b.top-r.top,b.width,b.height);x.clip();
    x.drawImage(v,b.left-r.left+(b.width-w)/2,b.top-r.top+(b.height-h)/2,w,h);x.restore()}
  glass?.markChanged(c);
}
(function loop(){if(glass)paint();requestAnimationFrame(loop)})();
$('#pick').onchange=e=>{add([...e.target.files]).then(()=>e.target.value='')};
document.querySelectorAll('[data-t]').forEach(b=>b.onclick=()=>{
  $('#sheet').classList.remove('on');
  document.querySelectorAll('[data-t]').forEach(x=>x.classList.toggle('on',x===b));
  $('nav i').style.transform=`translateX(${[...document.querySelectorAll('nav button')].indexOf(b)}00%)`;
  for(const id of['lib','set'])$('#'+id).classList.toggle('on',b.dataset.t===id);
  if(b.dataset.t==='lib')lib();
  document.body.classList.toggle('still',b.dataset.t!=='feed');$('#panel').classList.remove('on');
  document.querySelectorAll('.clip').forEach(c=>{const v=c.querySelector('video');b.dataset.t!=='feed'?v.pause():c.on&&v.play().catch(()=>{})});
});
if('serviceWorker'in navigator&&!window.Phone)navigator.serviceWorker.register('sw.js');
const open=indexedDB.open('reelbox',1);open.onupgradeneeded=()=>open.result.createObjectStore('v',{keyPath:'id'});
req(open).then(async d=>{db=d;all=await req(store('readonly').getAll());apply();settings();feed();liquid();shared();particlesJS('fx',{particles:{number:{value:45},color:{value:'#ffffff'},size:{value:2,random:true},opacity:{value:.6,random:true},line_linked:{enable:false},move:{speed:.6}},retina_detect:true});document.body.classList.toggle('still',!all.length);if(window.Phone&&cfg.gh)Phone.update(cfg.gh,true)});
/* Videos shared into the app from the gallery wait in this cache */
async function shared(){const c=await caches.open('shared'),keys=await c.keys();if(!keys.length)return;
  const files=await Promise.all(keys.map(async k=>{const r=await c.match(k),b=await r.blob();return new File([b],decodeURIComponent(r.headers.get('x-name')),{type:b.type,lastModified:+r.headers.get('x-date')})}));
  await add(files);for(const k of keys)await c.delete(k)}

/* Panel, phone folders, video details */
function panel(title,...nodes){$('#sheet').classList.remove('on');$('#panel').replaceChildren(el('h1',{textContent:title}),...nodes,btn('Close',()=>$('#panel').classList.remove('on'),'pill'));$('#panel').classList.add('on')}
let busy;
if(window.Phone){$('#phone').hidden=false;$('#phone').onclick=()=>{
  const r=Phone.list();if(r==='denied'){Phone.ask();return toast('Allow access, then tap again')}
  const dirs={};for(const m of JSON.parse(r))if(!all.some(v=>v.name===m.name&&v.size===m.size))(dirs[m.path]??=[]).push(m);
  const boxes=Object.entries(dirs).map(([path,list])=>[el('input',{type:'checkbox'}),path,list]);
  panel('Import',...boxes.map(([box,path,list])=>el('label',{},`${path} (${list.length}, ${(list.reduce((t,m)=>t+m.size,0)/1e6).toFixed(0)} MB)`,box)),btn(boxes.length?'Import selected':'Nothing new',async()=>{
    const items=boxes.filter(b=>b[0].checked).flatMap(b=>b[2]);if(busy||!items.length)return;busy=true;$('#panel').classList.remove('on');let i=0;
    Phone.progress(0,items.length);
    for(const m of items){try{const f=new File([await(await fetch('media/'+m.id)).blob()],m.name,{type:'video/mp4',lastModified:m.date});f.folder=m.path;f.mid=m.id;await add([f],true)}catch{}Phone.progress(++i,items.length);toast(`Imported ${i} of ${items.length}`)}
    busy=false;feed();lib();
  },'pill main'))}}
async function readInfo(v){
  const n=2<<20,d=new TextDecoder('latin1'),m=d.decode(await v.blob.slice(0,n).arrayBuffer())+d.decode(await v.blob.slice(Math.max(0,v.size-n)).arrayBuffer());
  const gps=m.match(/([+-]\d{2}\.\d+)([+-]\d{3}\.\d+)/);if(gps)v.gps=[+gps[1],+gps[2]];
  await new Promise(ok=>{const x=document.createElement('video'),u=URL.createObjectURL(v.blob),end=()=>{URL.revokeObjectURL(u);ok()};x.preload='metadata';x.onloadedmetadata=()=>{v.res=x.videoWidth+'×'+x.videoHeight;v.dur=Math.round(x.duration);end()};x.onerror=end;x.src=u});
  await save(v);
}
async function readAll(){let i=0;for(const v of all){toast(`Reading ${++i} of ${all.length}`);if(!v.res)await readInfo(v)}toast('Details saved')}
async function lookUp(v){
  if(!navigator.onLine)return toast('Connect to the internet first');
  try{const id=v.name.match(/(?<!\d)7\d{18}(?!\d)/);
    if(v.src==='tiktok'&&id){const j=await(await fetch('https://www.tiktok.com/oembed?url=https://www.tiktok.com/@_/video/'+id[0])).json();v.title=j.title;v.author=j.author_name}
    if(v.gps)v.place=(await(await fetch(`https://nominatim.openstreetmap.org/reverse?format=json&zoom=10&lat=${v.gps[0]}&lon=${v.gps[1]}`)).json()).display_name;
    if(!v.title&&!v.place)return toast('No TikTok ID or location in this file');
    await save(v);details(v);
  }catch{toast('Lookup failed')}
}
async function details(v){
  if(!v.res)await readInfo(v);
  panel('Details',...[['File',v.name],['Source',SRC[v.src]+', '+v.why],['Date',new Date(v.date).toLocaleString()],['Size',(v.size/1e6).toFixed(1)+' MB'],['Resolution',v.res],['Length',v.dur&&v.dur+' s'],['Creator',v.author],['Caption',v.title],['Place',v.place||v.gps?.join(', ')],['Tags',v.tags?.join(', ')]].filter(x=>x[1]).map(([k,t])=>el('p',{textContent:k+': '+t})),btn('Look up online',()=>lookUp(v),'pill main'));
}

/* Online topic tags: one still frame per video goes to the Anthropic API */
function frame(v){return new Promise((ok,no)=>{const x=document.createElement('video'),u=URL.createObjectURL(v.blob);x.muted=true;x.preload='auto';x.src=u+'#t=1';
  x.onloadeddata=()=>{const c=document.createElement('canvas'),s=384/Math.max(x.videoWidth,x.videoHeight);c.width=x.videoWidth*s;c.height=x.videoHeight*s;c.getContext('2d').drawImage(x,0,0,c.width,c.height);URL.revokeObjectURL(u);ok(c.toDataURL('image/jpeg',.7).split(',')[1])};x.onerror=no;setTimeout(no,8000)})}
async function tagAll(){
  if(!navigator.onLine)return toast('Connect to the internet first');if(!cfg.key)return toast('Add your API key first');
  const todo=all.filter(v=>!v.tags?.length).slice(0,25);let n=0;
  for(const v of todo){toast(`Tagging ${++n} of ${todo.length}`);try{
    const r=await fetch('https://api.anthropic.com/v1/messages',{method:'POST',headers:{'content-type':'application/json','x-api-key':cfg.key,'anthropic-version':'2023-06-01','anthropic-dangerous-direct-browser-access':'true'},
      body:JSON.stringify({model:'claude-haiku-5-5',max_tokens:100,messages:[{role:'user',content:[{type:'image',source:{type:'base64',media_type:'image/jpeg',data:await frame(v)}},{type:'text',text:'Reply with only 3 to 5 lowercase topic tags for this video frame, comma separated.'}]}]})});
    if(!r.ok)return toast('Tagging stopped, error '+r.status);
    v.tags=(await r.json()).content.map(c=>c.text||'').join('').toLowerCase().split(',').map(t=>t.trim()).filter(Boolean).slice(0,5);await save(v);
  }catch{}}
  toast('Tagging finished');feed();
}
/* Motion blur that follows scroll speed */
let py=0,pt=0,still;$('#feed').addEventListener('scroll',e=>{if(cfg.calm)return;const f=e.target,speed=Math.abs(f.scrollTop-py)/Math.max(16,e.timeStamp-pt);py=f.scrollTop;pt=e.timeStamp;
  $('#mb feGaussianBlur').setAttribute('stdDeviation','0 '+Math.min(14,speed*4));f.style.filter='url(#mb)';clearTimeout(still);still=setTimeout(()=>f.style.filter='',90)},{passive:true});
