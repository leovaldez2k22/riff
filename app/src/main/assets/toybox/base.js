"use strict";
/* Small helpers every other file uses. */
const $=s=>document.querySelector(s),RM=matchMedia("(prefers-reduced-motion:reduce)").matches;
const TAU=Math.PI*2,clamp=(x,a,b)=>Math.min(b,Math.max(a,x)),fr=x=>x-Math.floor(x),mix=(a,b,t)=>a+(b-a)*t;
const WD=["Monday","Tuesday","Wednesday","Thursday","Friday","Saturday","Sunday"],nf=x=>x.toLocaleString("en-GB"),hm=m=>(m>=60?Math.floor(m/60)+" h ":"")+(m%60)+" min";
/* A title can hold anything, page code included. Every fact that reaches innerHTML goes through this. */
const esc=s=>String(s).replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"})[c]);
/* The only way out of the page: one word and, for "seen", the scenes. Riff checks both (ToyboxScreen.kt). */
const tell=(what,more="")=>{try{window.RiffToybox&&RiffToybox.say(what,more)}catch(e){}};
/* The solid letters the glyph atlas holds (letters.js). */
/* A heading can only be built from the letters there are solid shapes for. */
const solid=s=>[...String(s).toUpperCase()].filter(c=>c==" "||CH_.includes(c)).join("").replace(/ +/g," ").trim();
const CH_="ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789,:?%&'.!-",CELL=128,FSZ=84,COLS=8,ROWS=6;
