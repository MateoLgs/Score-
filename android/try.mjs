// Looks inside the app while it runs on the simulated phone, and plays online against a normal browser.
import { execSync } from "node:child_process";
import { writeFileSync } from "node:fs";
const out = process.argv[2], nap = ms => new Promise(r => setTimeout(r, ms)), sh = c => execSync(c).toString();
async function page(port, match) {
  const l = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
  const t = l.find(q => q.type === "page" && q.url.includes(match)) || l[0], ws = new WebSocket(t.webSocketDebuggerUrl);
  await new Promise((ok, no) => { ws.onopen = ok; ws.onerror = no; });
  let n = 0; const w = new Map();
  ws.onmessage = m => { const d = JSON.parse(m.data); if (d.method === "Runtime.exceptionThrown") console.log("  error on", port, d.params.exceptionDetails.exception?.description?.slice(0, 200)); w.get(d.id)?.(d.result ?? d.error); w.delete(d.id); };
  const send = (method, params = {}) => new Promise(r => { w.set(++n, r); ws.send(JSON.stringify({ id: n, method, params })); });
  await send("Runtime.enable");
  return { send, js: async e => (await send("Runtime.evaluate", { expression: e, awaitPromise: true, returnByValue: true })).result?.value };
}
const UI = `(()=>{const u=document.querySelector('#ui');return u.hidden?'(play) '+['#hint','#big','#olc'].map(q=>{const e=document.querySelector(q);return e.hidden?'':e.textContent}).join(' / '):u.innerText.replace(/\\s+/g,' ').slice(0,130)})()`;
const btn = t => `(()=>{const b=[...document.querySelectorAll('#ui button')].find(b=>b.textContent.includes(${JSON.stringify(t)})&&!b.disabled);if(!b)return 0;b.click();return 1})()`;
const A = await page(9222, "appassets");
console.log("app shows:", await A.js(UI));
console.log("bridge, sharing, vibration, direct connections, storage:", await A.js(`JSON.stringify([typeof LMWApp.share,typeof LMWApp.save,typeof navigator.share,typeof navigator.vibrate,typeof RTCPeerConnection,(()=>{try{localStorage.setItem('t','1');return localStorage.getItem('t')}catch(e){return e.message}})(),isSecureContext,location.href])`));
console.log("margins:", await A.js(`JSON.stringify([getComputedStyle(document.documentElement).getPropertyValue('--top'),getComputedStyle(document.documentElement).getPropertyValue('--bot'),innerWidth,innerHeight,devicePixelRatio])`));
console.log("pictures per second here:", await A.js(`new Promise(r=>{let n=0,t=performance.now();const f=()=>{n++;const d=performance.now()-t;d>6000?r((n/d*1000).toFixed(1)):requestAnimationFrame(f)};requestAnimationFrame(f)})`));
const wait = async (f, s) => { for (let i = 0; i < s * 2; i++) { if (await f()) return true; await nap(500); } return false; };
// the shop: prices, a pretend purchase, an ad from Google's samples
await A.js(btn("Play goals")); await nap(2500); await A.js("document.querySelector('#hc').click()"); await nap(6000);
console.log("shop:", await A.js("document.querySelector('#ui').innerText.replace(/\\s+/g,' ').slice(0,520)")); sh(`adb exec-out screencap -p > ${out}/5-shop.png`);
console.log("ad ready:", await wait(async () => await A.js("LMWApp.adReady()"), 40));
await A.js("LMWApp.buy('coins_250')"); await nap(6000); sh(`adb exec-out screencap -p > ${out}/5-shopbuy.png`);
sh("adb shell input keyevent TAB"); sh("adb shell input keyevent TAB"); sh("adb shell input keyevent ENTER"); await nap(6000); console.log("after buying:", await A.js(UI));
if (await A.js("LMWApp.adReady()")) { await A.js("LMWApp.ad()"); await nap(25000); sh(`adb exec-out screencap -p > ${out}/5-shopz-ad.png`); sh("adb shell input keyevent BACK"); await nap(8000); console.log("after the ad closed early:", await A.js(UI)); }
for (let i = 0; i < 5 && !(await A.js(UI)).startsWith("Last Minute"); i++) { await A.js("window.appBack()"); await nap(800); }
await A.js(`window.__ev=[];for(const k of['pointerdown','pointerup','pointercancel','click','contextmenu'])addEventListener(k,e=>__ev.push(k+' '+Math.round(e.clientX)+','+Math.round(e.clientY)),true)`);
sh("adb shell input tap 281 828"); await nap(9000);
console.log("a finger on the first goal:", await A.js("JSON.stringify(__ev)"), "->", await A.js(UI));
if (!(await A.js(UI)).includes("Kick off")) await A.js(btn("Start here"));
await nap(3000); sh(`adb exec-out screencap -p > ${out}/3-card.png`); await A.js(btn("Kick off"));
// swipes of a real finger, at the points where the page asks for them
await wait(async () => /Pass|Swipe|pass/.test(await A.js(UI)), 40); await nap(4000);
console.log("kick-off:", await A.js(UI)); sh(`adb exec-out screencap -p > ${out}/4-kick.png`);
await A.js("__ev=[]");
sh("adb shell input swipe 270 876 270 657 700"); await nap(9000); console.log("after the pass:", await A.js("__ev.length"), "touches,", await A.js(UI));
sh(`adb exec-out screencap -p > ${out}/5-pass.png`);
await wait(async () => /Now|again|Shoot|shoot/.test(await A.js(UI)), 60); await nap(3000);
sh("adb shell input swipe 271 876 282 605 700");
let goal = ""; for (let i = 0; i < 70; i++) { const t = await A.js(UI); if (t !== goal) console.log("  ", t); goal = t; if (i === 12) sh(`adb exec-out screencap -p > ${out}/5-shot.png`); await nap(500); }
console.log("back button x5:"); for (let i = 0; i < 5; i++) { if ((await A.js(UI)).startsWith("Last Minute")) break; console.log("  ", await A.js("window.appBack()"), await A.js(UI)); await nap(800); }
// online: the app starts a shootout, a browser joins with the code on the website
await A.js(btn("Multiplayer")); await nap(1500); await A.js(btn("Play online")); await nap(1500); console.log("online:", await A.js(UI));
await A.js(btn("Start a shootout"));
const code = (await wait(async () => await A.js("!!document.querySelector('#olk')"), 40)) && await A.js("document.querySelector('#olk').textContent");
console.log("code:", code || "none", "|", await A.js(UI));
if (code) {
  const B = await page(9333, "about:blank"); await B.send("Page.enable");
  await B.send("Page.navigate", { url: "https://mateolgs.github.io/Score-/play/#join-" + code.toLowerCase() });
  const met = await wait(async () => (await A.js(UI)).includes("against"), 90);
  console.log("friend joined:", met, "\n   app:", await A.js(UI), "\n   browser:", await B.js(UI));
  if (met) { await A.js(btn("ready")); await B.js(btn("ready")); await nap(12000); console.log("started\n   app:", await A.js(UI), "\n   browser:", await B.js(UI)); sh(`adb exec-out screencap -p > ${out}/5-zonline.png`); }
}
process.exit(0);
