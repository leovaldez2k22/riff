/* Turns the block of facts Riff hands over (facts.js, made by ToyboxFacts.kt) into the year a story is drawn from.
   Everything a scene says comes from that block; only what the eye needs (smooth curves, month and day of each string) is worked out here. */
/* Titles as solid letters: the atlas has plain capitals, digits and a little punctuation. Accents are dropped; a title it cannot spell, or one far too long,
   gives null and is shown as page text instead, in the phone's own letters. */
const plain=s=>{const a=s.replace(/\s*[([{].*$/,"").trim()||s;const t=a.normalize("NFD").replace(/[̀-ͯ]/g,"").toUpperCase().replace(/[‘’ʼ`´"“”]/g,"'").replace(/[–—_\/|~+*]/g,"-").replace(/\$/g,"S").replace(/ß/g,"SS").replace(/Æ/g,"AE").replace(/Œ/g,"OE").replace(/Ø/g,"O").replace(/Ł/g,"L").replace(/;/g,",").replace(/…/g,"...").replace(/[()[\]{}#]/g,"").replace(/\s+/g," ").trim();return t&&t.length<=30&&/[A-Z0-9]/.test(t)&&[...t].every(c=>c==" "||CH_.includes(c))?t:null};
const halves=t=>{const w=t.split(" ");if(w.length<2)return w;let b=1,bd=99;for(let i=1;i<w.length;i++){const d=Math.abs(w.slice(0,i).join(" ").length-w.slice(i).join(" ").length);if(d<bd){bd=d;b=i}}return[w.slice(0,b).join(" "),w.slice(b).join(" ")]};
function readYear(s){const Y={...s},d0=Date.UTC(s.year,0,1);Y.off=(new Date(d0).getUTCDay()+6)%7;Y.D=s.D;Y.maxd=Math.max(1,...Y.D);Y.best=Y.D.indexOf(Math.max(...Y.D));
 Y.ht=Y.H.reduce((a,b)=>a+b,0)||1;Y.W=Array(7).fill(0);Y.D.forEach((v,i)=>Y.W[(i+Y.off)%7]+=v);Y.wkTop=Y.W.indexOf(Math.max(...Y.W));Y.wkTimes=Math.max(...Y.W)/Math.max(1,Math.min(...Y.W));
 const a=Y.D.map((_,i)=>{let t=0,w=0;for(let k=-16;k<=16;k++){const j=i+k;if(j<0||j>364)continue;const g=Math.exp(-k*k/90);t+=Y.D[j]*g;w+=g}return t/w}),lo=Math.min(...a),hi=Math.max(...a);Y.sm=a.map(v=>(v-lo)/(hi-lo||1));
 Y.md=Y.D.map((_,i)=>{const d=new Date(d0+i*864e5);return[d.getUTCMonth(),d.getUTCDate()-1]});Y.swing=hi>0?(hi-lo)/hi:0;
 Y.fan=Array(365).fill(0);s.fan.forEach(i=>Y.fan[i]=1);Y.rank0=Y.rank[0];
 Y.day=i=>new Date(d0+i*864e5).toLocaleDateString("en-GB",{day:"numeric",month:"long",timeZone:"UTC"});Y.top=Y.songs[0];Y.days=Math.floor(Y.total/1440);
 Y.name=Y.name?plain(Y.name)||"":"";Y.U=x=>x.toUpperCase();Y.unspelled={};
 /* letters(x): the title in solid letters, or a stand-in, with the real one kept for the page text. */
 Y.letters=x=>{const p=plain(x);if(p)return halves(p);const t=x==Y.top[0]?["NUMBER","ONE"]:["YOUR","ARTIST"];Y.unspelled[t.join()]=x;return t};Y.two=Y.letters;return Y}
/* choose: the best fit in each place, then the truest extras, never anything from last year. The same seed tells the same story. */
const eligible=(id,f)=>{const n=NEEDS[id];return n=="never"||n=="tempo"?false:n=="genres"?f.gen.length>=(id=="worlds"||id=="octo"||id=="vase"?5:1)&&(id!="vase"||f.eras&&!f.short)&&(id!="butter"||!!f.shift):n=="year"?!f.short:true};
const scores=f=>Object.entries(CAT).map(([id,c])=>({id,c,w:eligible(id,f)&&(!c.ok||c.ok(f))?Math.max(0,c.w(f)):0})).map(x=>({...x,v:f.old.includes(x.c.k||x.id)?0:x.w*(.5+.7*hsh(f.seed,x.id,99))}));
function compose(f){const sc=scores(f),top=s=>sc.filter(x=>x.c.s==s&&x.v>0).sort((a,b)=>b.v-a.v),one=s=>(top(s)[0]||sc.filter(x=>x.c.s==s&&x.w>0).sort((a,b)=>b.w-a.w)[0])?.id;
 const tr=top("true").filter(x=>x.v>.3).slice(0,2).map(x=>x.id),q=[],fam={};for(const pass of[0,1])for(const x of top("quirk")){if(q.length>=7-tr.length)break;if(q.includes(x.id)||(fam[x.c.fam]||0)>pass)continue;fam[x.c.fam]=(fam[x.c.fam]||0)+1;q.push(x.id)}
 const o=[one("open"),one("min"),q[0],one("song"),tr[0]||q[5],q[1],one("art"),q[2],one("who"),q[3],tr[1]||q[6]||q[5],q[4],one("card"),one("gift")].filter(Boolean);f.ids=[...new Set(o)];f.kinds=f.ids.flatMap(i=>[CAT[i].k||i,...(i=="then"?["jelly"]:[])]);return f}
