/* The page text of each scene, the bars, "why", and opening a story. */
let Y,TH=THEME.candy,S=[],K={},bars=[],PW=[],PE=[],PM=[],PA=[],PL=[],PG=[],PD=[];let DAYS,TOTAL,BEST,MAXD,HOURS,HT,SM,FAN,FANDAYS,FANRUN,DISC,FIN,SONGS,RANK,GEN;
const dayName=i=>Y.day(i);const GP=[[-.17,.27],[.22,-.05],[-.24,-.20],[.04,-.45],[.30,.40]];
/* The one number a scene is about, taken from its data row. A time counts as a number; a unit only when it follows. */
function statOf(s){const t=String(s||"");const time=t.match(/\b(\d{1,2}:\d{2}\s*(?:am|pm)?)\b/i);const num=t.match(/(?:^|[^\d])(\d[\d.,]*)\s*([A-Za-z%]+)?/);if(time)return{n:time[1].replace(/\s+/g," "),u:""};if(!num)return null;const stop=/^(of|in|on|to|at|by|and|with|from|the|a|an|for|per)$/i,adj=/^(full|whole|more|fewer|other|different|new|straight)$/i,after=t.slice(t.indexOf(num[1])+num[1].length).trim(),words=after.match(/^([A-Za-z%]+)(?:\s+([A-Za-z%]+))?/);let u=words?words[1]:"";if(adj.test(u)&&words&&words[2])u=words[2];if(stop.test(u)||adj.test(u))u="";return{n:num[1].replace(/[.,]$/,""),u}}
function useYear(y){Y=y;TH=THEME[y.th];DAYS=y.D;TOTAL=y.total;BEST=y.best;MAXD=y.maxd;HOURS=y.H;HT=y.ht;SM=y.sm;FAN=y.fan;FANDAYS=y.fandays;FANRUN=y.fanrun;DISC=y.disc;FIN=y.fin;SONGS=y.songs;RANK=y.rank;GEN=[34,24,18,14,10].map((p,i)=>[y.gen[i]?.[0]||"",y.gen[i]?.[1]??p,...GP[i]])}
/* the year is read and its scenes are chosen here, before the engine starts */
useYear(compose(readYear(FACTS)));
Object.keys(KITS).forEach(k=>{if(CAT[k].s!="gift")ACT[k]=1;TURN[k]=1;HOLDY[k]=.35});const DUR={quirk:11,open:99,min:10,song:13,art:13,who:12,true:13,card:17,gift:15};
function cardHtml(){const w=S_who();return`<dl class="t card" id="card"><div><dt>Minutes</dt><dd>${nf(TOTAL)}</dd></div><div><dt>Personality</dt><dd>${esc(w)}</dd></div><div><dt>${pic_("song","chip")}Top song</dt><dd>${esc(Y.top[0])}</dd></div><div><dt>${pic_("artist","chip round")}Top artist</dt><dd>${esc(Y.art)}</dd></div><div><dt>Biggest day</dt><dd>${dayName(BEST)}</dd></div>${Y.gen.length?`<div><dt>Top genre</dt><dd>${esc(GEN[0][0])}</dd></div>`:`<div><dt>Days with music</dt><dd>${DAYS.filter(x=>x>0).length}</dd></div>`}</dl>`}
/* real covers (owner, 5 Dec): Riff hands over only the pictures it has, by a name of the page's own */
const pic_=(k,cls="")=>{const u=k=="top"?null:Y.cov&&(typeof k=="number"?Y.cov.top&&Y.cov.top[k]:Y.cov[k]);return u?`<img class="cov ${cls}" src="${esc(u)}" alt="">`:""};
const S_who=()=>{const i=Y.ids.find(i=>CAT[i].s=="who");return CAT[i]?.nm||{eyes:"Night owl",bird:"Early bird",disco:"Last one dancing",then:"Night drifter",jelly:"Night drifter",align:(DISC>.3?"Restless":"Devoted")+" listener"}[i]||"Listener"};
function scene(id,i){const c=CAT[id],x=c.t?c.t(Y):{},song=c.s=="song",art=c.s=="art",disc=id=="disc";
 const tr=song?{t:Y.top[0],a:Y.top[1]}:((Y.tr&&Y.tr[id])||null);
 const cov=song?pic_("song","big"):art?pic_("artist","big round"):disc?pic_("album","big"):tr?pic_(id,"track"):"";
 const feat=()=>tr||cov?`<div class="feat${song?" wide":""}">${cov}<div>${tr?`<b>${esc(tr.t)}</b><span>${esc(tr.a)}</span>`:art?`<span>${esc(Y.art)}</span>`:disc?`<span>${esc(Y.album?.[0]||"")}</span>`:""}</div></div>`:"";
 const deck=(text,cls="",extra="")=>{const st=statOf(text);if(!tr&&!cov&&!st&&!extra)return"";return`<div class="deck ${cls}">${feat()}${st?`<div class="stat" role="note" aria-label="${esc(text)}"><b>${esc(st.n)}</b>${st.u?`<i>${esc(st.u)}</i>`:""}</div>`:""}${extra}</div>`};
 let h="";
 if(c.s=="card")h=cardHtml();else{
  const lost=Y.unspelled[(x.A||x.T||[]).join()];if(lost||x.sub)h+=`<div class="t under${x.A?" ans":""}">${lost?`<p class="big name">${esc(lost)}</p>`:""}${x.sub?`<p>${esc(x.sub)}</p>`:""}</div>`;
  if(c.month||x.month)h+=`<div class="t under"><p class="big" id="rm" style="font-size:1.4em">January</p></div>`;
  if(c.wheel)h+=`<div class="pin" id="wc"><div class="big" id="wd" style="font-size:1.9em"></div><div id="wm"></div></div><div class="t bot"><p id="ws"></p></div>`;
  if(c.hourly)h+=`<div class="t under"><p id="hs"></p></div>`;
  if(c.lanes)h+=SONGS.map((s,i)=>`<div class="pin lane">${pic_(i,"dot")}<b>${i+1}</b>${esc(s[0])} <span>${esc(s[1])}</span></div>`).join("");
  if(c.months)h+=[..."JFMAMJJASOND"].map(c=>`<div class="pin mon">${c}</div>`).join("");if(c.week)h+=[..."MTWTFSS"].map((c,i)=>`<div class="pin day${i==Y.wkTop?" you":""}">${c}</div>`).join("");
  if(c.worlds)h+=GEN.map(g=>`<div class="pin world"><b style="font-size:${Math.min(1.1+g[1]*.035,2.6)}em">${g[1]}%</b>${esc(g[0])}</div>`).join("");if(c.arms)h+=GEN.map(g=>`<div class="pin arm"><b>${g[1]}%</b>${esc(g[0])}</div>`).join("");
  if(c.eras)h+=["October to December","July to September","April to June","January to March"].map((m,i)=>`<div class="pin era"><b>${esc(Y.eras[3-i])}</b>${m}</div>`).join("");
  if(c.axes)h+=["Finishes","Skips","Repeats","Discovers","You"].map((x,i)=>`<div class="pin ax${i==4?" you":""}">${x}</div>`).join("");
  if(x.opts){const o=Y.others.slice(0,2);o.splice(1,0,Y.art);h+=`<div class="opts ask">${o.map(a=>`<button data-g="${a==Y.art?1:0}">${esc(a)}</button>`).join("")}</div>`}
  if(c.s=="gift")h+=`<div class="t bot ask" style="bottom:calc(env(safe-area-inset-bottom,0px) + 78px)"><button class="pill" data-pull>${c.pull}</button></div><div class="t ans" style="top:22%"><ol class="gl">${SONGS.map((s,i)=>`<li>${pic_(i,"row")}<span><b>${esc(s[0])}</b>${esc(s[1])}</span></li>`).join("")}</ol></div><div class="t bot ans two"><button class="pill" data-share>Share</button><button class="pill ghost" data-why>Why these scenes?</button></div>`;
  else if(c.s=="open")h+=deck(x.bot,"",`<button class="pill" data-play>Play</button>`);
  else{if(x.bot&&!c.wheel)h+=deck(x.bot,x.A?"ask":"");if(x.A&&(x.abot||x.abig))h+=deck(x.abot||x.abig,"ans")}
 }
 const T=c.s=="card"?[L(.8,["ENCORE"])]:[L(x.y??(x.top?.72:.80),x.T)];if(x.T2)T.push(L(-.42,x.T2));
 let p;if(Y.th=="candy")p=PAL[id]||POOL[(i*3+Y.seed)%POOL.length];else{const a=TP[Y.th],f=(FIXP[Y.th]||{})[id];const free=a.map((_,j)=>j).filter(j=>!Object.values(FIXP[Y.th]||{}).includes(j));p=f!=null?a[f]:a[free[(i+(Y.seed%3))%free.length]]}
 return{id,kind:c.k||id,dur:DUR[c.s],press:{mins:1,wheel:0,cut:.6,disc:0,worlds:0,vase:0,harp:0,hour:.7,city:1,fish:1.6,speaker:.2,bird:.3,tower:.2,ghost:.25,butter:.15,gift:.4}[id]??(KITS[id]?.35:.8),T,A:x.A&&[L(x.ay??(x.atop?.72:.80),x.A)],html:h,pal:p,sub:x.top||"",subA:x.atop||x.top||"",track:tr?tr.t:"",cap:Y.th=="candy"&&CAP[id]||capOf(p,Y.th)}}
function build(){$("#bars").style.visibility=S.length>20?"hidden":"";$("#scenes").innerHTML=S.map((s,i)=>`<div class="sc" id="s${i}" data-k="${s.id}">${s.html}</div>`).join("");$("#bars").innerHTML=S.length>1?S.map(()=>"<i></i>").join(""):"";K=Object.fromEntries(S.map((x,i)=>[x.id,i]));const pins=c=>[...document.querySelectorAll(c)];bars=pins("#bars i");PW=pins(".world");PE=pins(".era");PM=pins(".mon");PA=pins(".ax");PL=pins(".lane");PG=pins(".arm");PD=pins(".day");
 const on_=(s,f)=>pins(s).forEach(b=>b.onclick=f);on_("[data-play]",e=>{if(FACTS.sound)sound(true);auto=!RM;tell("seen",Y.ids.join()+"|"+Y.kinds.join());go(1,e.clientX?at(e):[0,-.7])});on_("[data-pull]",e=>unwrap(e.clientX?at(e):null));on_("[data-share]",share);on_("[data-why]",why);
 pins("[data-g]").forEach(b=>b.onclick=e=>{if(b.dataset.g=="1")solve(e.clientX?at(e):null);else{b.classList.remove("no");void b.offsetWidth;b.classList.add("no");LT.forEach(o=>o.w[2]+=(Math.random()-.5)*26)}})}
function why(){const w=$("#why"),old=Y.old.length?` Nothing shown in ${Y.year-1} may come back${Y.ids.includes("then")?", except the owl, on purpose":""}.`:"";w.hidden=false;$("#why ol").innerHTML=Y.ids.filter(i=>CAT[i].why).map(i=>`<li>${esc(CAT[i].why(Y))}</li>`).join("");$("#why h2").textContent="Why these scenes";$("#why p").textContent=`Picked from ${Object.keys(CAT).length} scenes by how true and how unusual they are for you, from your own listening on this phone.${old}`;$("#why button").focus()}
/* a still picture: wait for fonts, images, and two frames (capped at 3 s), then ask Riff to copy what is on the screen */
let sharing_=false;
function shareReady(doc=document,raf=requestAnimationFrame,capMs=3000){const fonts=doc.fonts&&doc.fonts.ready?doc.fonts.ready.catch(()=>0):Promise.resolve();const imgs=[...(doc.images||[])].map(img=>{if(img.complete&&img.naturalWidth>0)return img.decode?img.decode().catch(()=>0):Promise.resolve();return new Promise(res=>{const ok=()=>img.decode?img.decode().catch(()=>0).then(res):res();img.addEventListener("load",ok,{once:true});img.addEventListener("error",res,{once:true})})});return Promise.race([Promise.all([fonts,...imgs]),new Promise(res=>setTimeout(res,capMs))]).then(()=>new Promise(res=>raf(()=>raf(res))))}
function share(){if(sharing_)return;sharing_=true;document.body.classList.add("shot");shareReady().then(()=>tell("share"))}
function shotDone(){sharing_=false;document.body.classList.remove("shot");tell("shareDone")}
const FONTS={};const fontUp=f=>FONTS[f]||(FONTS[f]=Promise.race([document.fonts.load(`${f=="Anybody"||f=="Unbounded"?900:400} 84px ${f}`,CH_),new Promise(r=>setTimeout(r,2500))]).catch(()=>0));
async function openStory(y,at0=0){await fontUp(THEME[y.th].font);useYear(y);S=Y.ids.map(scene);build();setYearData();atlas(TH.font);const r=document.documentElement.style;r.setProperty("--display",TH.css+',"Arial Black",Impact,sans-serif');r.setProperty("--dw",/Anybody|Unbounded/.test(TH.font)?900:400);setTempo();$("#whoami").textContent=Y.year;st.sea=Y.room=="sea"?1:0;auto=false;cur=-1;go(at0,null,false)}
