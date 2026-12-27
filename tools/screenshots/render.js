const { chromium } = require('playwright');
const fs = require('fs');
const dir = process.argv[2], out = process.argv[3];
const all = JSON.parse(fs.readFileSync(dir + '/../../data/cities.json')).cities;
const sel = Object.fromEntries(all.filter(c => c.name === 'Chartres').map(c => [c.name, c]));
// Même progression fictive que ScreenshotTest : villes maîtrisées parmi les 150 premières.
const mastered = all.slice(0, 150).filter((c, i) => !(i % 7 === 3) && !(i % 11 === 5) && c.name !== 'Chartres');
const ch = sel['Chartres'];
let minLon=1e9,maxLon=-1e9,minLat=1e9,maxLat=-1e9;
for (const p of ch.polys) for (const r of p) for (let i=0;i<r.length;i+=2){minLon=Math.min(minLon,r[i]);maxLon=Math.max(maxLon,r[i]);minLat=Math.min(minLat,r[i+1]);maxLat=Math.max(maxLat,r[i+1]);}
const guess = [48.475, 1.545];
const agg = JSON.parse(fs.readFileSync(dir + '/../../data/agglos.json')).cities;
const lyon = agg.find(c => c.name === 'Lyon');
const aggMastered = agg.slice(0, 60).filter((c, i) => !(i % 7 === 3) && !(i % 11 === 5) && c.name !== 'Lyon');
const bbox = (c, g) => { let a=[g[1],g[0]], b=[g[1],g[0]]; for (const p of c.polys) for (const r of p) for (let i=0;i<r.length;i+=2){a=[Math.min(a[0],r[i]),Math.min(a[1],r[i+1])];b=[Math.max(b[0],r[i]),Math.max(b[1],r[i+1])];} return [a,b]; };
const lyonGuess = [45.62, 4.70];
// Géographie physique : même progression fictive (60 premiers éléments).
const geo = JSON.parse(fs.readFileSync(dir + '/../../data/geo.json')).cities;
const geoMastered = name => geo.slice(0, 60).filter((c, i) => !(i % 7 === 3) && !(i % 11 === 5) && c.name !== name);
const geoScene = (code, guess) => {
  const c = geo.find(c => c.code === code), d = c.kind === 'SUMMIT' ? c.tol / 111 : 0;
  const all = [guess[1], guess[0], c.lon - d * 1.5, c.lat - d, c.lon + d * 1.5, c.lat + d, ...(c.polys || []).flat(2), ...(c.lines || []).flat()];
  const lon = all.filter((_, i) => i % 2 === 0), lat = all.filter((_, i) => i % 2);
  return {city: c, guess, mastered: geoMastered(c.name), bounds: [[Math.min(...lon), Math.min(...lat)], [Math.max(...lon), Math.max(...lat)]], padding: {left:80,top:200,right:80,bottom:200}};
};
const scenes = {
  geo_river: geoScene('geo:river:yonne', [48.05, 2.75]),
  geo_region: geoScene('geo:historic:champagne', [48.9, 4.6]),
  geo_summit: geoScene('geo:summit:ballon-d-alsace', [47.95, 6.95]),
  france_mix: {bounds: [[-5.2,41.3],[9.65,51.15]], padding:{left:8,top:110,right:8,bottom:110}, mastered: [...aggMastered, ...geoMastered('Morvan')]},
  france_agglos: {bounds: [[-5.2,41.3],[9.65,51.15]], padding:{left:8,top:110,right:8,bottom:110}, mastered: aggMastered},
  agglo_answer: {city: lyon, guess: lyonGuess, bounds: bbox(lyon, lyonGuess), padding:{left:80,top:200,right:80,bottom:200}, mastered: aggMastered},
  agglo_paris: {city: agg[0], guess: [48.8584, 2.2945], bounds: bbox(agg[0], [48.8584, 2.2945]), padding:{left:20,top:150,right:20,bottom:150}},
  france: {bounds: [[-5.2,41.3],[9.65,51.15]], padding:{left:8,top:110,right:8,bottom:110}, mastered},
  paris: {center:[2.35,48.86], zoom:9.5, mastered},
  paris11: {center:[2.30,48.86], zoom:11.5, mastered},
  answer: {city: ch, guess, mastered, bounds: [[Math.min(minLon,guess[1]),Math.min(minLat,guess[0])],[Math.max(maxLon,guess[1]),Math.max(maxLat,guess[0])]], padding:{left:80,top:200,right:80,bottom:200}},
  zoomed: {center:[1.4875,48.4478], zoom:15},
};
(async () => {
  const browser = await chromium.launch({args:['--use-gl=angle','--use-angle=swiftshader','--ignore-gpu-blocklist']});
  const only = process.argv.slice(4); // noms de scènes facultatifs
  await Promise.all(Object.entries(scenes).filter(([n]) => !only.length || only.includes(n)).map(async ([name, scene]) => {
    const page = await browser.newPage({viewport:{width:393,height:792}, deviceScaleFactor:3});
    page.on('console', m => { if (m.type()==='error') console.log(name, 'console:', m.text()); });
    await page.goto('file://' + dir + '/render.html');
    await page.evaluate(s => window.render(s), scene);
    await page.waitForFunction(() => window.done, null, {timeout: 90000});
    await page.screenshot({path: `${out}/map_${name}.png`});
    console.log('ok', name);
    await page.close();
  }));
  await browser.close();
})();
