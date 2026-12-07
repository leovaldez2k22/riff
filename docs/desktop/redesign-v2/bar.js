// The app's current player bar (desktop/ui/shell/PlayerBar.kt, RiffPlayerBarTokens.kt), kept as it is (owner, 7 Dec):
// a floating liquid-glass card 12 from the window's edges, 72 high; previous, play, next and the time on the left;
// cover, title, artist and album, like and menu in the middle; lyrics, output, volume, repeat, shuffle and open on the
// right; the seek line along its top edge.
(function () {
  const css = `
  .pbar { position: absolute; left: 12px; right: 12px; bottom: 12px; height: 72px; border-radius: 16px; z-index: 6; display: flex; align-items: center; padding: 0 16px;
    background: rgba(20,22,28,.46); backdrop-filter: blur(22px) saturate(1.7); -webkit-backdrop-filter: blur(22px) saturate(1.7);
    box-shadow: inset 0 0 0 1px rgba(255,255,255,.10), inset 0 1px 0 rgba(255,255,255,.14), 0 18px 40px rgba(0,0,0,.35); }
  .pbar .seek { position: absolute; left: 20px; right: 20px; top: -1px; height: 3px; border-radius: 2px; background: rgba(255,255,255,.18); }
  .pbar .seek i { display: block; width: 34%; height: 100%; border-radius: 2px; background: #F9F8FC; }
  .pbar .left { width: 270px; display: flex; align-items: center; gap: 6px; flex: none; }
  .pbar .ib { width: 40px; height: 48px; display: grid; place-items: center; color: #F9F8FC; flex: none; }
  .pbar .ib svg { width: 24px; height: 24px; }
  .pbar .ib.play svg { width: 30px; height: 30px; }
  .pbar .time { font-size: 13px; color: #ADB0BF; font-feature-settings: "tnum"; margin-left: 8px; }
  .pbar .mid { position: absolute; left: 50%; transform: translateX(-50%); max-width: 560px; display: flex; align-items: center; gap: 12px; }
  .pbar .mid .cv { width: 52px; height: 52px; border-radius: 8px; flex: none; }
  .pbar .mid .tx { max-width: 360px; min-width: 0; }
  .pbar .mid b { display: block; font-size: 17px; font-weight: 600; letter-spacing: -.3px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .pbar .mid em { display: block; font-style: normal; font-size: 13px; color: #ADB0BF; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .pbar .mid .ib { width: 36px; }
  .pbar .mid .ib svg { width: 22px; height: 22px; }
  .pbar .right { margin-left: auto; display: flex; align-items: center; gap: 4px; }
  .pbar .right .ib svg { width: 22px; height: 22px; }`;
  const I = {
    prev: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M11.5 6v12L3 12zM21 6v12l-8.5-6z"/></svg>',
    pause: '<svg viewBox="0 0 24 24" fill="currentColor"><rect x="6.5" y="5" width="4" height="14" rx="1.2"/><rect x="13.5" y="5" width="4" height="14" rx="1.2"/></svg>',
    next: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M12.5 6v12L21 12zM3 6v12l8.5-6z"/></svg>',
    heart: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round"><path d="M12 20s-7.5-4.6-7.5-10A4.3 4.3 0 0 1 12 7.4 4.3 4.3 0 0 1 19.5 10c0 5.4-7.5 10-7.5 10z"/></svg>',
    vmore: '<svg viewBox="0 0 24 24" fill="currentColor"><circle cx="12" cy="5.5" r="1.8"/><circle cx="12" cy="12" r="1.8"/><circle cx="12" cy="18.5" r="1.8"/></svg>',
    lyrics: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 5h11v9H8l-4 3z"/><path d="M8 9h4M17 5l3 3-3 3"/></svg>',
    output: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="5" width="16" height="11" rx="1.5"/><path d="M2.5 19h19"/></svg>',
    volume: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 9.5h3.5L12 6v12l-4.5-3.5H4z" fill="currentColor"/><path d="M15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11"/></svg>',
    repeat: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M5 11V9a2 2 0 0 1 2-2h12l-3-3M19 13v2a2 2 0 0 1-2 2H5l3 3"/></svg>',
    shuffle: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h3c4 0 6 10 10 10h3M4 17h3c1.6 0 2.8-1.6 3.8-3.5M13.2 9.5C14.2 8 15.4 7 17 7h3M18 4l3 3-3 3M18 14l3 3-3 3"/></svg>',
    up: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="m6 15 6-6 6 6"/></svg>'
  };
  window.playerBar = function (now, paintArt) {
    if (!document.getElementById("pbar-css")) { const s = document.createElement("style"); s.id = "pbar-css"; s.textContent = css; document.head.appendChild(s); }
    document.body.insertAdjacentHTML("beforeend", `<div class="pbar"><div class="seek"><i></i></div>
      <div class="left"><div class="ib">${I.prev}</div><div class="ib play">${I.pause}</div><div class="ib">${I.next}</div><span class="time">1:18 / 3:48</span></div>
      <div class="mid"><div class="cv" data-art="${now.art}"></div><div class="tx"><b>${now.title}</b><em>${now.artist} · ${now.album}</em></div><div class="ib">${I.heart}</div><div class="ib">${I.vmore}</div></div>
      <div class="right">${["lyrics","output","volume","repeat","shuffle","up"].map(k => `<div class="ib">${I[k]}</div>`).join("")}</div></div>`);
  };
})();
