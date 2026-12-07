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
const scenes = {
  france: {bounds: [[-5.2,41.3],[9.65,51.15]], padding:{left:8,top:110,right:8,bottom:110}, mastered},
  paris: {center:[2.35,48.86], zoom:9.5, mastered},
  answer: {city: ch, guess, mastered, bounds: [[Math.min(minLon,guess[1]),Math.min(minLat,guess[0])],[Math.max(maxLon,guess[1]),Math.max(maxLat,guess[0])]], padding:{left:80,top:200,right:80,bottom:200}},
  zoomed: {center:[1.4875,48.4478], zoom:15},
};
(async () => {
  const browser = await chromium.launch({args:['--use-gl=angle','--use-angle=swiftshader','--ignore-gpu-blocklist']});
  for (const [name, scene] of Object.entries(scenes)) {
    const page = await browser.newPage({viewport:{width:393,height:792}, deviceScaleFactor:3});
    page.on('console', m => { if (m.type()==='error') console.log(name, 'console:', m.text()); });
    await page.goto('file://' + dir + '/render.html');
    await page.evaluate(s => window.render(s), scene);
    await page.waitForFunction(() => window.done, null, {timeout: 90000});
    await page.screenshot({path: `${out}/map_${name}.png`});
    console.log('ok', name);
    await page.close();
  }
  await browser.close();
})();
