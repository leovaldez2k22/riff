/* ---------- sound: an original loop, made here ---------- */
let ac=null,out,nz,scr,on=false,step=0,nextT=0,t0=0; let BPM=112,S16=60/BPM/4;
let CH=[[45,57,60,64,67],[41,57,60,65,69],[48,55,60,64,67],[43,55,59,62,69]], PENT=[57,60,62,64,67,69,72,74,76,79,81,84,86,88,91];
let RIFF=[7,-1,5,-1,6,4,-1,5,-1,7,-1,8,6,-1,5,3];
//            kick hat bass riff pad semitones
const MIXES={mark:[.0,.0,.5,.35,1,0],mins:[1,.6,1,.2,.6,0],wheel:[.9,.9,1,.8,.5,0],cut:[.0,.5,.5,.0,1.2,0],race:[1.1,1,1,.7,.3,2],guess:[.0,.3,.6,.5,1,2],worlds:[.9,.7,.9,.5,.8,-3],vase:[.7,.9,1,.6,.8,-3],hour:[.4,.2,.6,.3,1.1,-3],eyes:[.6,.4,1,.4,.6,-5],harp:[.0,.0,.3,.0,.8,0]},
MSLOT={quirk:[.8,.7,1,.6,.6,0],open:[0,.0,.4,.35,1,0],min:[1,.7,1,.3,.6,0],song:[.6,.6,1,.7,.8,0],art:[.8,.7,.8,1,.6,2],who:[.8,.6,1,.5,.6,-5],true:[.9,.9,1,.7,.6,-3],card:[1,.9,1,1,.8,0],gift:[0,.3,.4,.9,1,0]};
const MX=()=>{const s=S[cur];if(!s||!CAT[s.id])return MIXES.mark;return CAT[s.id].s=="gift"&&solved?MSLOT.card:MIXES[s.id]||MSLOT[CAT[s.id].s]};
const BAND={candy:[CH,PENT,RIFF],wool:[[[38,57,62,66,69],[47,59,62,66,71],[43,55,59,62,67],[45,57,61,64,69]],[57,59,62,64,66,69,71,74,76,78,81,83,86,88,90],[0,3,5,-1,6,5,3,-1,2,3,5,7,6,-1,5,3]],chrome:[[[33,57,60,64,67],[33,57,60,64,67],[29,56,60,63,68],[31,55,58,62,65]],[57,60,62,63,67,69,72,74,75,79,81,84,86,87,91],[0,-1,-1,0,-1,-1,4,-1,0,-1,-1,0,-1,5,-1,4]],pearl:[[[41,57,60,64,69],[40,55,59,62,67],[38,53,57,60,64],[36,52,55,59,62]],[57,60,62,64,67,69,72,74,76,79,81,84,86,88,91],[4,-1,-1,6,-1,-1,8,-1,-1,7,-1,-1,5,-1,-1,-1]]};
function setTempo(){const b=BAND[Y.th];CH=b[0];PENT=b[1];RIFF=b[2];BPM=TH.bpm;S16=60/BPM/4;if(ac){t0=nextT=ac.currentTime+.08;step=0}}
const hz=m=>440*2**((m-69)/12);
function tone(m,t,d,v,type,fc,at=.005){const o=ac.createOscillator(),g=ac.createGain(),f=ac.createBiquadFilter();o.type=type;o.frequency.value=hz(m);f.type="lowpass";f.frequency.setValueAtTime(fc,t);f.frequency.exponentialRampToValueAtTime(Math.max(120,fc*.25),t+d);
  g.gain.setValueAtTime(.0001,t);g.gain.exponentialRampToValueAtTime(v,t+at);g.gain.exponentialRampToValueAtTime(.0001,t+d);o.connect(f).connect(g).connect(out);o.start(t);o.stop(t+d+.05)}
function kick(t,v){const o=ac.createOscillator(),g=ac.createGain();o.frequency.setValueAtTime(150,t);o.frequency.exponentialRampToValueAtTime(44,t+.11);g.gain.setValueAtTime(v*.75,t);g.gain.exponentialRampToValueAtTime(.001,t+.3);o.connect(g).connect(out);o.start(t);o.stop(t+.32)}
function hat(t,v){const s=ac.createBufferSource(),g=ac.createGain(),f=ac.createBiquadFilter();s.buffer=nz;f.type="highpass";f.frequency.value=7500;g.gain.setValueAtTime(v,t);g.gain.exponentialRampToValueAtTime(.001,t+.05);s.connect(f).connect(g).connect(out);s.start(t,Math.random());s.stop(t+.06)}
function initAudio(){ac=new(window.AudioContext||window.webkitAudioContext)();const c=ac.createDynamicsCompressor(),m=ac.createGain();m.gain.value=.5;out=ac.createGain();out.connect(c).connect(m).connect(ac.destination);
  const dl=ac.createDelay(1),fb=ac.createGain(),wt=ac.createGain();dl.delayTime.value=S16*3;fb.gain.value=.34;wt.gain.value=.2;out.connect(dl);dl.connect(fb).connect(dl);dl.connect(wt).connect(c);
  nz=ac.createBuffer(1,ac.sampleRate*2,ac.sampleRate);const d=nz.getChannelData(0);for(let i=0;i<d.length;i++)d[i]=Math.random()*2-1;
  const s=ac.createBufferSource(),f=ac.createBiquadFilter();s.buffer=nz;s.loop=true;f.type="bandpass";f.Q.value=2.5;f.frequency.value=900;scr=ac.createGain();scr.gain.value=0;scr.f=f;s.connect(f).connect(scr).connect(c);s.start();
  t0=nextT=ac.currentTime+.06;step=0;setInterval(sched,25)}
function sched(){if(!on||ac.state!=="running")return;if(nextT<ac.currentTime-.2){const k=Math.ceil((ac.currentTime-nextT)/S16);nextT+=k*S16;step+=k}
  while(nextT<ac.currentTime+.12){const t=nextT,s=step%16,bar=Math.floor(step/16),c=CH[bar%4],[k,h,b,r,p,tr]=MX();
    const M=Y.th;if(M=="candy"){if(k&&s%4==0)kick(t,k);if(h&&s%4==2)hat(t,.16*h);if(h>.6&&s%2)hat(t,.05*h);if(b&&[0,3,6,10,11,14].includes(s))tone(c[0]+tr-(c[0]>44?12:0),t,.26,.34*b,"sawtooth",620);
     if(r&&RIFF[s]>=0&&(bar%4!=3||s<10))tone(PENT[RIFF[s]+(bar%2&&s>8?1:0)]+tr,t,.34,.12*r,"triangle",4200);if(p&&s==0)c.slice(1).forEach(n=>tone(n+tr,t,S16*17,.05*p,"sawtooth",1300,.35))}
    else if(M=="wool"){if(k&&(s==0||s==8))kick(t,k*.55);if(h&&s%2==0)hat(t,(s%4?.035:.06)*h);if(b&&s%8==0)tone(c[0]+tr,t,.7,.40*b,"triangle",700,.01);if(s%2==0&&RIFF[s]>=0)tone(PENT[(RIFF[s]+bar%2*2)%15]+tr,t,.9,.10*(.5+r),"triangle",2600,.004);if(s%4==2)c.slice(1).forEach((n,i)=>tone(n+tr,t+i*.016,.5,.045*(.4+p),"triangle",2200,.004))}
    else if(M=="chrome"){if(k&&s%4==0)kick(t,k*1.15);if(h&&s%4==2)hat(t,.24*h);if(h)hat(t,.04*h);if(b&&s%4)tone(c[0]+tr+(s==7||s==14?12:0),t,.12,.36*b,"sawtooth",420+900*(.5+.5*Math.sin(step*.049)),.003);if(r&&RIFF[s]>=0&&bar%2)tone(PENT[RIFF[s]]+tr,t,.10,.10*r,"square",2400,.002);if(p&&(s==3||s==11))c.slice(1).forEach(n=>tone(n+tr,t,.16,.045*p,"sawtooth",1900,.003))}
    else{if(k&&(s==0||s==10))kick(t,k*.6);if(h&&s==8)hat(t,.14*h);if(h&&s%4==2)hat(t,.03*h);if(b&&(s==0||s==6||s==10))tone(c[0]+tr,t,.55,.42*b,"sine",500,.02);if(RIFF[s]>=0)tone(PENT[(RIFF[s]+bar*2)%15]+tr,t,1.8,.075*(.4+r),"sine",5200,.004);if(p&&s==0)c.slice(1).forEach(n=>tone(n+tr,t,S16*19,.06*p,"triangle",900,.8))}
    step++;nextT+=S16}}
function whoosh(){if(!on)return;const t=ac.currentTime,s=ac.createBufferSource(),g=ac.createGain(),f=ac.createBiquadFilter();s.buffer=nz;f.type="bandpass";f.Q.value=1.2;f.frequency.setValueAtTime(260,t);f.frequency.exponentialRampToValueAtTime(5200,t+.8);g.gain.setValueAtTime(.001,t);g.gain.exponentialRampToValueAtTime(.2,t+.45);g.gain.exponentialRampToValueAtTime(.001,t+1.1);s.connect(f).connect(g).connect(out);s.start(t);s.stop(t+1.2)}
let extSound=false;
function setExternalSound(v){extSound=!!v;if(ac&&on)extSound?ac.suspend():(!(typeof storyPaused!="undefined"&&storyPaused)&&ac.resume())}
function pauseSound(p){if(ac&&on)p?ac.suspend():(!extSound&&ac.resume())}
function sound(v){if(v&&typeof Y!="undefined"&&Y&&Y.ids)tell("scenes",Y.ids.map(i=>CAT[i]?.s||"quirk").join(","));if(v!=on)tell("sound",v?"on":"off");on=v;if(v&&!ac)initAudio();if(ac)v&&!extSound&&!(typeof storyPaused!="undefined"&&storyPaused)?ac.resume():ac.suspend();$("#snd").textContent=v?"Sound on":"Sound off";$("#snd").setAttribute("aria-pressed",v)}
document.addEventListener("visibilitychange",()=>{if(ac&&on)document.hidden?ac.suspend():(!extSound&&!(typeof storyPaused!="undefined"&&storyPaused)&&ac.resume())});
