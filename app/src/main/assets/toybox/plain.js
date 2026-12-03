/* Draws nothing: the chosen scenes one under another as headings and text, with the same words as the moving story. */
(()=>{const f=compose(readYear(FACTS));if(f.keep.length&&f.keep.every(i=>CAT[i]&&eligible(i,f)&&(!CAT[i].ok||CAT[i].ok(f)))){f.ids=f.keep}
 const p=s=>s?`<p>${esc(s.replace(/\s*(?:Tap|Touch|Pull|Spin|Swipe|Throw|Push|Drag|Shake|Press|Squeeze|Poke|Squash|Flick|Stretch|Give|Try|Pet|Open|Boop|Race|Tickle|Wave|Stir|Flip|Peel|Hug|Roll|Strike|Knock|Tip|Light|Bounce|Claim|Count|Start|Pop|Rewind|Scratch|Strum|Crank|Turn|Ring|Hit|Blow|Rock|Swing|Make a wish|Smell|Steer|Raise|Take|Cut|Cast|Let it|Place|Sniff|Toss|Hurry|Pat|Stamp|Tug|Dunk|Splash|Stroke|Careful|Go on|Brush|Wind|Haul|Admire|Water it|Dust them|Break|Lift|Catch|Let them|Let Jack|Take it|Pull it)\b[^.]*\.\s*$/,""))}</p>`:"";
 const h=f.ids.map((id,i)=>{const c=CAT[id],x=c.t?c.t(f):{T:["ENCORE"]},real=f.unspelled[(x.A||x.T).join()],name=real||(x.A||x.T).join(" "),lead=x.A?x.atop:x.top;
  if(c.s=="open")return`<section><h1>${esc(`Your ${f.year}`)}</h1>${p(f.short?`${f.since}, ${f.n} days.`:"")}</section>`;
  if(c.s=="min")return`<section>${p(x.top)}<h2>${nf(f.total)} minutes</h2>${p(x.bot)}</section>`;
  if(c.s=="gift")return`<section><h2>Your five</h2><ol>${f.songs.map(s=>`<li><b>${esc(s[0])}</b>, ${esc(s[1])}</li>`).join("")}</ol></section>`;
  if(c.s=="card")return`<section><h2>All of it</h2><dl><div><dt>Top song</dt><dd>${esc(f.top[0])}</dd></div><div><dt>Top artist</dt><dd>${esc(f.art)}</dd></div><div><dt>Biggest day</dt><dd>${f.day(f.best)}</dd></div>${f.gen.length?`<div><dt>Top genre</dt><dd>${esc(f.gen[0][0])}</dd></div>`:""}</dl></section>`;
  if(id=="wheel")return`<section><h2>${f.day(f.best)}</h2>${p("Your biggest day, with "+hm(f.maxd)+".")}</section>`;
  if(id=="hour")return`<section><h2>${String(f.peak).padStart(2,"0")}:00</h2>${p(x.bot)}</section>`;
  if(id=="race"||id=="harp"||id=="shell")return"";
  if(id=="worlds"||id=="octo")return`<section><h2>Five worlds</h2><ol>${f.gen.map(g=>`<li>${esc(g[0])}, ${g[1]}%</li>`).join("")}</ol></section>`;
  if(id=="vase")return`<section><h2>Four eras</h2><ol>${f.eras.map(e=>`<li>${esc(e)}</li>`).join("")}</ol></section>`;
  return`<section>${p(lead)}<h2>${esc(name)}</h2>${x.T2?`<h2>${x.T2}</h2>`:""}${p(x.sub)}${p(x.abig)}${p(x.abot||x.bot)}</section>`});
 $("#plain").innerHTML=h.join("");const r=document.documentElement.style,t=THEME[f.th];r.setProperty("--display",t.css+',"Arial Black",Impact,sans-serif');r.setProperty("--dw",/Anybody|Unbounded/.test(t.font)?900:400);$("#end").onclick=()=>tell("done");tell("seen",f.ids.join()+"|"+f.ids.flatMap(i=>[CAT[i].k||i]).join());tell("ready")})();
