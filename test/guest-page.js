// Opens the guests' page as a phone would and sends a video through the server of the test "guest".
const { chromium, devices } = require('playwright');
(async () => {
  const [, , base, secret] = process.argv, out = __dirname + '/out/';
  const b = await chromium.launch();
  const c = await b.newContext({ ...devices['iPhone 13'], permissions: ['clipboard-read', 'clipboard-write'] });
  const p = await c.newPage(), wrong = [];
  p.on('pageerror', e => wrong.push(e.message));
  p.on('console', m => console.log('page says: ' + m.text()));
  // Pictures come from the internet, which a test doesn't need.
  await c.route('https://i.ytimg.com/**', r => r.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 320 180"><rect width="320" height="180" fill="#345a80"/><path d="M135 60l60 30-60 30z" fill="#fff"/></svg>' }));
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
  await p.screenshot({ path: out + '501-guest-phone-playing.png' });
  const a = await b.newContext({ ...devices['Pixel 5'], locale: 'ar' }), q = await a.newPage();
  await q.goto(base + 'page?s=' + base.replace('http', 'ws') + 'mqtt');
  await q.getByText('امسح الرمز').waitFor();
  await q.goto(base + 'page?s=' + base.replace('http', 'ws') + 'mqtt' + '#' + secret);
  await q.locator('#form').waitFor();
  await q.screenshot({ path: out + '503-guest-phone-ar.png' });
  await p.getByText('Guest mode has ended').waitFor({ timeout: 30000 });
  await p.screenshot({ path: out + '502-guest-phone-ended.png' });
  if (wrong.length) throw new Error(wrong.join());
  console.log('page ok');
  await b.close();
})().catch(e => { console.log('page failed: ' + e.message); process.exit(1); });
