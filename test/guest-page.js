// Opens the guests' page as a phone would and sends a video through the server of the test "guest".
const { chromium, devices } = require('playwright');
(async () => {
  const [, , base, secret] = process.argv, out = __dirname + '/out/';
  const b = await chromium.launch();
  const c = await b.newContext({ ...devices['iPhone 13'], permissions: ['clipboard-read', 'clipboard-write', 'geolocation'], geolocation: { latitude: 26.2, longitude: 50.5, accuracy: 20 } });
  const p = await c.newPage(), wrong = [];
  p.on('pageerror', e => wrong.push(e.message));
  p.on('console', m => console.log('page says: ' + m.text()));
  // Pictures come from the internet, which a test doesn't need.
  await c.route('https://i.ytimg.com/**', r => r.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 320 180"><rect width="320" height="180" fill="#345a80"/><path d="M135 60l60 30-60 30z" fill="#fff"/></svg>' }));
  let key = 'TEST-key-0123456789abcdef', asks = [], full = false;
  await c.route('**/search.json', r => r.fulfill({ json: { key } }));
  await c.route('https://www.googleapis.com/**', r => { asks.push(r.request()); return full ? r.fulfill({ status: 403, headers: { 'access-control-allow-origin': '*' }, json: {} }) : r.fulfill({ headers: { 'access-control-allow-origin': '*' }, json: { items: [{ id: { videoId: 'EEEEEEEEEE5' }, snippet: { title: 'Rain &amp; road &lt;b&gt;4K&lt;/b&gt;, a very long name that needs two lines on a small phone', channelTitle: 'x' } }, { id: { videoId: 'bad' }, snippet: { title: 'no' } }, { id: { videoId: 'FFFFFFFFFF6' }, snippet: { title: 'أغنية هادئة' } }] } }); });
  let places = 'ok', sought = [];
  const cors = { 'access-control-allow-origin': '*' };
  await c.route('https://photon.komoot.io/**', r => { sought.push(r.request()); return places !== 'ok' ? r.fulfill({ status: 503, headers: cors, body: '' }) : r.fulfill({ headers: cors, json: { features: [{ properties: { name: 'Bahrain Fort', street: 'Avenue 44', district: 'Seef', city: 'Manama', country: 'Bahrain' }, geometry: { coordinates: [50.52, 26.2333452] } }, { properties: { street: 'Road 12', housenumber: '5', city: 'Manama', country: 'Bahrain' }, geometry: { coordinates: [50.55, 26.21] } }, { properties: { name: 'Odd' }, geometry: { coordinates: [50, 126] } }] } }); });
  await c.route('https://nominatim.openstreetmap.org/**', r => places === 'off' ? r.fulfill({ status: 503, headers: cors, body: '' }) : r.fulfill({ headers: cors, json: places === 'none' ? [] : [{ name: 'Arad Fort', display_name: 'Arad Fort, Muharraq, Bahrain', lat: '26.25', lon: '50.62' }] }));
  await p.goto(base + 'page?s=' + base.replace('http', 'ws') + 'mqtt' + '#' + secret);
  await p.getByText('Connected to the car').waitFor({ timeout: 20000 });
  await p.fill('#link', 'https://example.com/watch?v=dQw4w9WgXcQ');
  if (!await p.isDisabled('#play')) throw new Error('takes any link');
  for (const [s, v, t] of [['https://youtu.be/AAAAAAAAAA1?si=x&t=1m5s', 'AAAAAAAAAA1', 65], ['https://m.youtube.com/watch?app=desktop&v=BBBBBBBBB_-', 'BBBBBBBBB_-', 0], ['youtube.com/shorts/CCCCCCCCCC3?feature=share', 'CCCCCCCCCC3', 0], ['https://www.youtube.com/live/DDDDDDDDDD4', 'DDDDDDDDDD4', 0]]) {
    await p.fill('#link', s);
    if (await p.isDisabled('#play')) throw new Error('refuses ' + s);
    if (!(await p.getAttribute('#shot', 'src')).includes(v)) throw new Error('wrong video of ' + s);
  }
  await p.fill('#link', 'https://youtu.be/AAAAAAAAAA1?si=x&t=1m5s');
  await p.fill('#name', 'Sara');
  // Back from another app, the lines are new and everything goes on.
  await p.evaluate(() => document.dispatchEvent(new Event('visibilitychange')));
  await p.screenshot({ path: out + '500-guest-phone.png' });
  await p.click('#play');
  await p.getByText('Playing in the car').waitFor({ timeout: 30000 });
  await p.click('#tab1');
  await p.fill('#words', 'rain & road');
  await p.click('#look');
  await p.getByText('Rain & road <b>4K</b>').waitFor();
  if (await p.locator('#results li').count() !== 2) throw new Error('odd results');
  if (!asks[0].url().includes('q=rain%20%26%20road')) throw new Error('wrong words');
  if (new URL((await asks[0].allHeaders()).referer || 'http://none').hash) throw new Error('tells the code');
  await p.locator('#results .star').first().click();
  await p.screenshot({ path: out + '504-guest-phone-search.png' });
  await p.locator('#results li button', { hasText: 'Send' }).first().click();
  await p.locator('#results li button', { hasText: 'Send' }).last().click();
  await p.click('#tab2');
  if (await p.locator('#kept li').count() !== 1) throw new Error('not kept');
  await p.getByText('In the car\'s playlist').first().waitFor({ timeout: 40000 });
  await p.screenshot({ path: out + '505-guest-phone-favorites.png' });
  // The same words again cost nothing. When the key has had enough, the car searches.
  await p.click('#tab1');
  await p.fill('#words', ' Rain &  road');
  await p.click('#look');
  await p.getByText('Rain & road <b>4K</b>').first().waitFor();
  if (asks.length !== 1) throw new Error('asks twice');
  full = true;
  await p.fill('#words', 'calm piano');
  await p.click('#look');
  await p.getByText('so the search went to the car').waitFor();
  if (await p.isVisible('#look')) throw new Error('still offers a search here');
  await p.locator('#sent li', { hasText: 'calm piano' }).getByText('Waiting for the driver').waitFor({ timeout: 30000 });
  await p.screenshot({ path: out + '506-guest-phone-incar.png', fullPage: true });
  // A place: where the guest is, a map link, or an address.
  await p.click('#tab3');
  for (const [s, ok] of [['https://example.com/@1,2', false], ['http://192.168.1.1/', false], ['Bahrain Fort https://maps.app.goo.gl/Ab1', true], ['https://maps.apple.com/place?name=Fort&coordinate=26.2,50.5', true], ['https://maps.apple/p/x', false], ['geo:26.2,50.5?q=x', true], ['26.2, 50.5', true], ['99.2, 50.5', true], ['Road 12: Block 5', true]]) {
    await p.fill('#place', s);
    if (await p.isDisabled('#placeSend') === ok) throw new Error('wrong place ' + s);
  }
  // A destination by name. Nothing is sent before it is picked.
  await p.fill('#place', 'bahrain fort');
  await p.click('#placeSend');
  await p.locator('#places li', { hasText: 'Avenue 44, Seef, Manama, Bahrain' }).waitFor();
  if (await p.locator('#places li').count() !== 3) throw new Error('odd places');
  if ((await sought[sought.length - 1].allHeaders()).referer.includes('#')) throw new Error('tells the code');
  await p.screenshot({ path: out + '508-guest-phone-destination.png', fullPage: true });
  await p.locator('#places li', { hasText: 'Avenue 44' }).getByText('Send').click();
  await p.locator('#sent li', { hasText: 'Bahrain Fort' }).getByText('Waiting for the driver').waitFor({ timeout: 30000 });
  for (const [how, seen] of [['down', 'Arad Fort'], ['none', 'Nothing found'], ['off', "isn't answering"]]) {
    places = how;
    await p.fill('#place', 'Road 12: Block 5');
    await p.click('#placeSend');
    await p.locator('#pane3').getByText(seen).first().waitFor();
  }
  await p.locator('#places li', { hasText: 'As you typed it' }).getByText('Send', { exact: true }).click();
  await p.locator('#sent li', { hasText: 'Road 12' }).getByText('Waiting for the driver').waitFor({ timeout: 30000 });
  await p.click('#where');
  await p.locator('#sent li', { hasText: 'Where I am' }).getByText('Waiting for the driver').waitFor({ timeout: 30000 });
  await p.screenshot({ path: out + '507-guest-phone-place.png' });
  await c.clearPermissions();
  await p.click('#where');
  await p.getByText("Your phone didn't share your location").waitFor();
  await p.reload();
  await p.click('#tab2');
  if (await p.locator('#kept li').count() !== 1) throw new Error('forgets favorites');
  await p.screenshot({ path: out + '501-guest-phone-playing.png' });
  const a = await b.newContext({ ...devices['Pixel 5'], locale: 'ar' }), q = await a.newPage();
  await q.goto(base + 'page?s=' + base.replace('http', 'ws') + 'mqtt');
  await q.getByText('امسح الرمز').waitFor();
  await q.goto(base + 'page?s=' + base.replace('http', 'ws') + 'mqtt' + '#' + secret);
  await q.locator('#form').waitFor();
  await q.click('#tab3');
  await q.fill('#place', 'قلعة');
  places = 'ok';
  await q.route('https://photon.komoot.io/**', r => r.fulfill({ headers: cors, json: { features: [{ properties: { name: 'قلعة البحرين', street: 'شارع 44', city: 'المنامة', country: 'البحرين' }, geometry: { coordinates: [50.52, 26.23] } }] } }));
  await q.click('#placeSend');
  await q.getByText('قلعة البحرين').waitFor();
  await q.screenshot({ path: out + '503-guest-phone-ar.png' });
  await p.getByText('Guest mode has ended').waitFor({ timeout: 30000 });
  await p.screenshot({ path: out + '502-guest-phone-ended.png' });
  if (wrong.length) throw new Error(wrong.join());
  console.log('page ok');
  await b.close();
})().catch(e => { console.log('page failed: ' + e.message); process.exit(1); });
