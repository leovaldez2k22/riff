// The locked shell (LOCKED.md): drawn covers, icons, the rail, the Search button and the mini player.
const hues = [[330,265],[200,250],[20,340],[160,210],[45,10],[280,200],[100,170],[350,30],[220,300],[180,120],[10,280],[260,330],[50,190],[140,80],[300,240],[190,20]];
function art(seed) {
  const [a,b] = hues[seed % hues.length]; const k = seed % 5;
  const c1 = `hsl(${a} 70% ${38 + (seed*7)%18}%)`, c2 = `hsl(${b} 65% ${18 + (seed*5)%14}%)`, c3 = `hsl(${(a+40)%360} 85% 70%)`;
  const shape = [
    `radial-gradient(circle at 30% 35%, ${c3} 0 18%, transparent 19%)`,
    `repeating-linear-gradient(${(seed*37)%180}deg, rgba(255,255,255,.14) 0 6%, transparent 6% 14%)`,
    `radial-gradient(ellipse 60% 40% at 70% 70%, ${c3}, transparent 70%)`,
    `conic-gradient(from ${(seed*53)%360}deg at 50% 55%, ${c3}, transparent 25%, transparent 75%, ${c3})`,
    `linear-gradient(${(seed*29)%360}deg, transparent 45%, rgba(255,255,255,.22) 46% 52%, transparent 53%)`][k];
  return `${shape}, linear-gradient(${(seed*41)%360}deg, ${c1}, ${c2})`;
}
const paint = root => root.querySelectorAll("[data-art]").forEach(e => { e.style.background = art(+e.dataset.art); e.style.backgroundSize = "cover"; });

const ICON = {
  home: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M12 3.2 3 10.4V20a1 1 0 0 0 1 1h5v-6h6v6h5a1 1 0 0 0 1-1v-9.6z"/></svg>',
  podcasts: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><rect x="9" y="3" width="6" height="11" rx="3" fill="currentColor"/><path d="M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21"/></svg>',
  radio: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="12" cy="12" r="2.4" fill="currentColor"/><path d="M7.8 7.8a6 6 0 0 0 0 8.4M16.2 7.8a6 6 0 0 1 0 8.4M4.9 4.9a10 10 0 0 0 0 14.2M19.1 4.9a10 10 0 0 1 0 14.2"/></svg>',
  library: '<svg viewBox="0 0 24 24" fill="currentColor"><rect x="3.5" y="4" width="3.5" height="16" rx="1.2"/><rect x="9" y="4" width="3.5" height="16" rx="1.2"/><rect x="14" y="5" width="3.5" height="15.5" rx="1.2" transform="rotate(-14 15.75 12.75)"/></svg>',
  search: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><circle cx="10.5" cy="10.5" r="6.5"/><path d="M15.5 15.5 20 20"/></svg>',
  play: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 5.5v13a1 1 0 0 0 1.5.86l10.4-6.5a1 1 0 0 0 0-1.72L9.5 4.64A1 1 0 0 0 8 5.5z"/></svg>',
  shuffle: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h3c4 0 6 10 10 10h3M4 17h3c1.6 0 2.8-1.6 3.8-3.5M13.2 9.5C14.2 8 15.4 7 17 7h3M18 4l3 3-3 3M18 14l3 3-3 3"/></svg>',
  close: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M7 7l10 10M17 7 7 17"/></svg>',
  clock: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/></svg>',
  arrow: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M7 17 17 7M9 7h8v8"/></svg>',
  more: '<svg viewBox="0 0 24 24" fill="currentColor"><circle cx="5.5" cy="12" r="1.8"/><circle cx="12" cy="12" r="1.8"/><circle cx="18.5" cy="12" r="1.8"/></svg>',
  chevron: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 6 6 6-6 6"/></svg>'
};

// opts.bar false: a full player (a radio room) is open in the player's place, so the bar is not drawn.
function shell(active, now = { art: 20, title: "Glass Harbour", artist: "Nova Ferreira", album: "Coastline" }, opts = {}) {
  document.body.insertAdjacentHTML("beforeend", `
  <nav class="rail glass">${[["home","Home"],["podcasts","Podcasts"],["radio","Radio"],["library","Library"]].map(([k,n]) => `<div class="tab${k===active?" on":""}">${ICON[k]}${n}</div>`).join("")}</nav>
  <div class="searchbtn glass${active==="search"?" on":""}">${ICON.search}</div>`);
  if (opts.bar !== false) playerBar(now);
}
const head = (t, extra = "") => `<div class="head"><h3>${t}</h3>${extra}</div>`;
const cards = (list, off, w, h, cls = "") => `<div class="covers">${list.map((x,i)=>`<div class="card ${typeof cls=="function"?cls(i):cls}" style="width:${w}px"><div class="c" data-art="${i+off}" style="width:${w}px;height:${h}px"></div><b>${x[0]}</b><em>${x[1]}</em></div>`).join("")}</div>`;
