/* ---------- palettes: ground, deep ground, five string colours, text ---------- */
const P={
 mark:["#FF5CAB","#FF2E88",["#FFF1DC","#FFC400","#FF3D1F","#5B0B4B","#FFB3DB"],"#2B0324"],
 tunnel:["#2716F5","#1609A8",["#6A5CFF","#FF5CAB","#FFE14A","#2BE3FF","#3D2EFF"],"#FFFFFF"],
 wheel:["#FFD51F","#FFB800",["#E0115F","#FF3D1F","#2716F5","#0B7A53","#3B0A45"],"#2B0A2E"],
 disc:["#FF5426","#F03A12",["#2A0610","#4A0A22","#6B0D33","#FF9BD3","#1C040C"],"#1E0309"],
 race:["#12CC88","#00A56C",["#FFF1DC","#FF2E88","#FFE14A","#2716F5","#06382A"],"#04251A"],
 knot:["#7B2BFF","#5312D6",["#FFD51F","#FF5CAB","#FF7A1A","#FFF1DC","#37E6C0"],"#FFFFFF"],
 worlds:["#FFC2E2","#FF9BD3",["#2716F5","#E8270B","#08724D","#7B2BFF","#B3005E"],"#2B0324"],
 hour:["#1A1266","#0A0A33",["#FFE9A8","#FF8A3C","#FF4F8B","#5B3BFF","#2BB8FF"],"#FFFFFF"],
 eyes:["#14102B","#0A0818",["#FF8A00","#FFD51F","#FF3D1F","#8A6BFF","#4A3A9E"],"#FFE9C9"],
 harp:["#2BE0EC","#06BFDC",["#3B0A45","#E0115F","#2716F5","#FF3D1F","#FFF1DC"],"#06222B"],
 cut:["#B30F4C","#7A0A34",["#6E0830","#9E0E45","#D01258","#FF3F7F","#FFD51F"],"#FFF1DC"],
 cal:["#FF8A1F","#FF6A00",["#2B0324","#6B0A4A","#B0003A","#FFF1DC","#FFC48A"],"#2B0324"],
 vase:["#BFA4FF","#9D7BFF",["#E8270B","#0A8A5C","#2716F5","#D0105A","#FFF1DC"],"#1D0B3F"],
 align:["#C9F53A","#A6DB12",["#2716F5","#7B2BFF","#E0115F","#FF5426","#FFF1DC"],"#14210A"],
 gift:["#FFF1DC","#FFDDB0",["#2716F5","#1C0FC4","#FF2E88","#FF5CAB","#FFC400"],"#2B0324"],
 seal:["#FF5CAB","#FF2E88",["#2B0324","#2716F5","#FFF1DC","#B0003A","#FFD51F"],"#2B0324"]};
/* ---------- looks: one per kind of music ---------- */
const THEME={
candy:{font:"Anybody",css:'"Anybody"',ro:.22,me:0,tw:0,sh:0,ir:0,l:[.12,0,2.6,.118],lc:[1,.93,.80],k:1,d:1,tr:0,bpm:112},
wool:{font:"Caprasimo",css:'"Caprasimo"',ro:.85,me:0,tw:1,sh:.8,ir:0,l:[.62,0,.8,.10],lc:[1,.80,.56],k:.6,d:1.15,tr:1,bpm:84},
chrome:{font:"Unbounded",css:'"Unbounded"',ro:.14,me:.93,tw:0,sh:0,ir:0,l:[.10,.95,1,.055],lc:[.90,.95,1],k:1.9,d:.75,tr:2,bpm:132},
pearl:{font:"Shrikhand",css:'"Shrikhand"',ro:.24,me:.15,tw:0,sh:.1,ir:1,l:[.14,.1,2.2,.118],lc:[.80,1,.94],k:.45,d:1.35,tr:3,bpm:96}};
const TP={
wool:[["#E9D8B4","#D9BF8C",["#B4431F","#2F5D4A","#D99A1C","#6B2A1B","#FFF4DC"],"#3A1B10"],["#3F6B4F","#2A4E3B",["#F2D9A0","#E2711D","#FFF4DC","#8C2F1B","#A9C27A"],"#FFF4DC"],["#D1582A","#B4431C",["#FFF1D6","#3B1A12","#F0B03A","#2F5D4A","#F7B58E"],"#FFF4DC"],["#33201A","#1E110D",["#FFC24A","#FF7A1F","#E63B12","#8A4B2A","#5A2E1B"],"#FFE9C4"],["#E3AE35","#C98A17",["#7A2417","#24503F","#FFF4DC","#C4481F","#3A1B10"],"#33150A"],["#8FB4C9","#6593AF",["#7A2417","#FFF4DC","#E3AE35","#24503F","#D1582A"],"#14252E"]],
chrome:[["#D7FF1F","#B4E600",["#F4F7FF","#9FA8BD","#2B2F3A","#FF3B00","#D8DEEC"],"#0C0E12"],["#15181F","#07080B",["#D7FF1F","#C9D2E3","#5B6475","#00E0FF","#FF3B00"],"#EAF0FF"],["#FF4A00","#DB3600",["#F4F7FF","#14161C","#B9C2D4","#FFD400","#3A4050"],"#FFFFFF"],["#0047FF","#0031BF",["#F4F7FF","#D7FF1F","#9FB4FF","#FF5A1F","#0A0C12"],"#FFFFFF"],["#E4E8F0","#C2C9D8",["#14161C","#FF3B00","#7C879C","#0047FF","#D7FF1F"],"#0C0E12"],["#FF2D6F","#E01B5A",["#F4F7FF","#14161C","#FFD0DD","#D7FF1F","#8B93A6"],"#FFFFFF"]],
pearl:[["#0A8A96","#05475C",["#FFE8C9","#FF7F6B","#FFC857","#0A3A4A","#BFF4E6"],"#FFFFFF"],["#0B6E99","#043A5E",["#FFB199","#FFF3DB","#FF6F91","#FFD166","#7BE0D6"],"#FFFFFF"],["#E8705A","#A83A5C",["#FFF3DB","#0B4F6C","#FFD166","#7B2D6B","#8EF0DD"],"#FFFFFF"],["#0E7C66","#064437",["#FFE39A","#C6F08A","#FF8C61","#F7FFF0","#1FBF98"],"#FFFFFF"],["#5B3FA8","#2A1B66",["#FFC7E8","#7CF5E0","#FF8FA3","#FFF3DB","#B79BFF"],"#FFFFFF"],["#062B4F","#020F26",["#7CF5E0","#FF9AD5","#9C8BFF","#3FA9FF","#FFE8C9"],"#EAFBFF"]]};
const FIXP={wool:{fire:3},chrome:{disco:1},pearl:{jelly:5,then:5}};
const CAP={mark:"#FFF1DC",mins:"#FFE14A",wheel:"#E0115F",cut:"#FFD51F",disc:"#FFF1DC",race:"#FFF1DC",guess:"#FFD51F",cal:"#FFF1DC",worlds:"#2716F5",vase:"#E8270B",hour:"#FFE9A8",eyes:"#FF8A00",align:"#2716F5",harp:"#E0115F",seal:"#FFF1DC",gift:"#FF2E88",home:"#FFF1DC"};
/* material of the strings: roughness, metal, twist of the yarn, how far the bulb reaches */
const MT={mark:[.25,0,0,1],mins:[.22,0,0,2.2],wheel:[.18,0,0,1],cut:[.38,0,1,1],disc:[.22,0,0,1.15],race:[.34,0,.8,1],guess:[.16,.75,0,1.1],flower:[.16,.75,0,1.1],cal:[.22,.35,0,1],worlds:[.75,0,1,1],vase:[.55,0,0,1],hour:[.25,0,0,1.5],eyes:[.6,0,.6,1.2],align:[.2,.55,0,1],harp:[.2,.12,0,1],seal:[.16,.65,0,1.1],gift:[.24,0,0,1]};
const matOf=k=>{if(TH===THEME.candy&&MT[k])return MT[k];const g={fire:1.4,hour:1.5,mins:2.2,disco:1.3,jelly:1.4,eyes:1.3}[k]||1;if(k=="fire")return[.9,0,0,g];if(k=="bubbles")return[.1,.1,0,g];if(k=="ghost")return[.85,0,.5,g];return[TH.ro,k=="disco"?.9:TH.me,TH.tw,g]};
const L=(a,b)=>({y:a,l:b});
const PAL={...P,mins:P.tunnel,guess:P.knot,home:P.mark};PAL.disc=[P.disc[0],P.disc[1],["#1C0610","#4A0A22","#6B0D33","#FF9BD3","#2E0A18"],P.disc[3]];const POOL=[P.race,P.vase,P.wheel,P.knot,P.cal,P.harp,P.mark,P.align];
const lumH=h=>{const c=[1,3,5].map(i=>(parseInt(h.slice(i,i+2),16)/255)**2.2);return c[0]*.21+c[1]*.72+c[2]*.07},ctr=(a,b)=>{a=lumH(a);b=lumH(b);return(Math.max(a,b)+.05)/(Math.min(a,b)+.05)};const capOf=(p,t)=>t=="chrome"?(p[0]=="#E4E8F0"?"#FF3B00":lumH(p[0])>.5?"#20242E":"#F4F7FF"):[...p[2]].sort((a,b)=>Math.min(ctr(b,p[0]),ctr(b,p[1]),6)-Math.min(ctr(a,p[0]),ctr(a,p[1]),6))[0];
/* what the hand does to each object */
const ACT={hglass:1,fire:1,speaker:1,tree:1,bird:1,jelly:1,tower:1,boom:1},SPIN={gyro:1.0,whirl:2.0,disco:.45},TURN={guess:1,seal:1,yarn:1,helix:1,speaker:.4,clam:.5,tree:1,anem:1,bird:.5,jelly:1,city:.5,shell:1,octo:1,egg:1,cracker:1,bottle:1,gift:1,chord:1,spike:1,star5:1,butter:.3,balloon:.6,boom:.6,hglass:0},HOLDY={speaker:0,bird:0,clam:0,city:0,octo:0,bottle:.15,cracker:0,tree:.3},FLOORS={cut:1,vase:1,harp:1,gift:1,hglass:0,fire:1,tree:1,tower:1,city:1,bird:1,speaker:1,egg:1,anem:1};
const PULLS=i=>i=="clam"||!!(CAT[i]&&CAT[i].pull);
