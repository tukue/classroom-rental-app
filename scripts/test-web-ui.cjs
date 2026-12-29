// Real Chromium smoke test. Run through verify-web-ui.sh against isolated PostgreSQL.
const assert = require('node:assert/strict');
const {spawn} = require('node:child_process');
const {mkdtempSync, readFileSync, rmSync, writeFileSync} = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const base = process.env.WEB_SMOKE_URL;
if (!base || !['127.0.0.1', 'localhost'].includes(new URL(base).hostname)) {
  throw new Error('Set WEB_SMOKE_URL to the isolated test app on localhost.');
}
const executable = process.env.WEB_BROWSER_BIN;
if (!executable) throw new Error('Set WEB_BROWSER_BIN to a Chromium executable.');
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
async function until(check, label, timeout = 15000) {
  const timeoutAt = Date.now() + timeout;
  while (Date.now() < timeoutAt) {
    if (await check()) return;
    await delay(80);
  }
  throw new Error('Timed out: ' + label);
}
const profile = mkdtempSync(path.join(os.tmpdir(), 'classroom-ui-browser-'));
const chrome = spawn(executable, ['--headless', '--no-sandbox', '--disable-gpu', '--disable-dev-shm-usage',
  '--remote-debugging-port=0', '--user-data-dir=' + profile, 'about:blank'], {stdio:['ignore','ignore','pipe']});
let endpoint, browserLog = '', socket, startupFailure;
chrome.on('error', error => { startupFailure = error; });
chrome.on('exit', code => { startupFailure ||= new Error('Chromium exited: ' + code + '\n' + browserLog); });
chrome.stderr.on('data', data => {
  browserLog += data;
  endpoint ||= browserLog.match(/DevTools listening on (ws:\/\/\S+)/)?.[1];
});
const errors = [];
const navigationTrace = [];
async function run() {
  try {
    await until(() => {
      if (startupFailure) throw startupFailure;
      if (!endpoint) {
        try {
          const [port, browserPath] = readFileSync(path.join(profile, 'DevToolsActivePort'), 'utf8').trim().split('\n');
          if (/^\d+$/.test(port) && browserPath?.startsWith('/devtools/browser/')) {
            endpoint = `ws://127.0.0.1:${port}${browserPath}`;
          }
        } catch (error) {
          if (error.code !== 'ENOENT') throw error;
        }
      }
      return endpoint;
    }, 'Chromium debugger startup', 30000);
  } catch (error) {
    throw new Error(`${error.message}\nBrowser: ${executable}\nChromium output:\n${browserLog || '(no stderr output)'}`);
  }
  socket = new WebSocket(endpoint);
  await new Promise((resolve, reject) => {
    socket.addEventListener('open', resolve, {once:true});
    socket.addEventListener('error', reject, {once:true});
  });
  let nextId = 0;
  const pending = new Map();
  socket.addEventListener('message', ({data}) => {
    const message = JSON.parse(data);
    if (message.method === 'Runtime.exceptionThrown') errors.push(message.params.exceptionDetails.text);
    if (message.method === 'Network.requestWillBeSent' && message.params.type === 'Document') {
      const target = new URL(message.params.request.url);
      navigationTrace.push({method: message.params.request.method, path: target.pathname,
        query: target.search, redirectedFromStatus: message.params.redirectResponse?.status});
    }
    const request = pending.get(message.id);
    if (request) {
      pending.delete(message.id);
      clearTimeout(request.timer);
      message.error ? request.reject(new Error(JSON.stringify(message.error))) : request.resolve(message.result);
    }
  });
  const send = (method, params = {}, sessionId) => new Promise((resolve, reject) => {
    const id = ++nextId;
    const timer = setTimeout(() => { pending.delete(id); reject(new Error('CDP timeout: ' + method)); }, 15000);
    pending.set(id, {resolve, reject, timer});
    socket.send(JSON.stringify({id, method, params, ...(sessionId ? {sessionId} : {})}));
  });
  const {targetId} = await send('Target.createTarget', {url:'about:blank'});
  const {sessionId} = await send('Target.attachToTarget', {targetId, flatten:true});
  const command = (method, params) => send(method, params, sessionId);
  await command('Runtime.enable');
  await command('Page.enable');
  await command('Network.enable');
  await command('Emulation.setTimezoneOverride', {timezoneId:'America/Los_Angeles'});
  await command('Emulation.setDeviceMetricsOverride', {width:1280, height:900, deviceScaleFactor:1, mobile:false});
  async function evaluate(fn, ...args) {
    const response = await command('Runtime.evaluate', {
      expression:`(${fn.toString()})(...${JSON.stringify(args)})`, awaitPromise:true, returnByValue:true
    });
    if (response.exceptionDetails) throw new Error(response.exceptionDetails.exception?.description || response.exceptionDetails.text);
    return response.result.value;
  }
  const text = selector => evaluate(selector => document.querySelector(selector)?.textContent || '', selector);
  const waitText = (selector, phrase) => until(async () => (await text(selector)).includes(phrase), selector + ': ' + phrase);
  const click = selector => evaluate(selector => {
    const el = document.querySelector(selector);
    if (!el || el.disabled) throw new Error('Missing/disabled action: ' + selector);
    el.click();
  }, selector);
  const fill = (selector, value) => evaluate((selector, value) => {
    const el = document.querySelector(selector);
    el.value = value;
    el.dispatchEvent(new Event('input', {bubbles:true}));
    el.dispatchEvent(new Event('change', {bubbles:true}));
  }, selector, value);
  const nav = tab => click(`nav button[data-tab="${tab}"]`);
  async function press(key, code, windowsVirtualKeyCode, modifiers = 0) {
    await command('Input.dispatchKeyEvent', {type:'keyDown', key, code, windowsVirtualKeyCode, modifiers,
      ...(key === 'Enter' ? {text:'\r', unmodifiedText:'\r'} : {})});
    await command('Input.dispatchKeyEvent', {type:'keyUp', key, code, windowsVirtualKeyCode, modifiers});
  }
  await command('Page.navigate', {url:base});
  await until(() => evaluate(() => location.pathname === '/login'), 'redirect to login');
  await until(() => evaluate(() => document.readyState === 'complete' && !!document.querySelector('#username')), 'built-in login form');
  await fill('#username', process.env.BOOTSTRAP_ADMIN_EMAIL);
  await fill('#password', 'incorrect-password');
  await click('button[type="submit"]');
  try {
    await until(() => evaluate(() => location.search === '?error' && document.readyState === 'complete'
      && document.querySelector('.alert-danger')?.textContent.includes('Invalid credentials')), 'generic failed login');
  } catch (error) {
    const state = await evaluate(() => ({path: location.pathname, query: location.search}));
    throw new Error(error.message + ': ' + JSON.stringify({state, navigationTrace}));
  }
  await fill('#username', process.env.BOOTSTRAP_ADMIN_EMAIL);
  await fill('#password', process.env.BOOTSTRAP_ADMIN_PASSWORD);
  await click('button[type="submit"]');
  await waitText('#c-list', 'No customers');
  assert.equal(await evaluate(async () => (await fetch('/api/auth/me')).status), 200);
  console.log('PASS built-in login page, failed login, successful login, and current user');
  // Use native keyboard events for navigation and form submission, not DOM clicks alone.
  await evaluate(() => document.querySelector('nav button[data-tab="customers"]').focus());
  await press('Tab', 'Tab', 9);
  assert.equal(await evaluate(() => document.activeElement.dataset.tab), 'classrooms');
  await press('Enter', 'Enter', 13);
  await waitText('#r-list', 'Training Room 01');
  assert.equal(await evaluate(() => document.querySelector('#classrooms').classList.contains('active')), true);
  await press('Tab', 'Tab', 9, 8);
  await press('Enter', 'Enter', 13);
  assert.equal(await evaluate(() => document.querySelector('#customers').classList.contains('active')), true);
  await nav('schedule');
  await waitText('#sc-list', 'No upcoming bookings.');
  await fill('#sc-scope', 'customer');
  await waitText('#sc-list', 'No customers available');
  assert.equal(await evaluate(() => document.querySelector('#sc-id').disabled), true);
  await nav('customers');
  await fill('#c-name', 'Alice');
  await fill('#c-email', 'alice@example.test');
  await evaluate(() => document.querySelector('#c-email').focus());
  await press('Enter', 'Enter', 13);
  await waitText('#c-list', 'alice@example.test');
  // Duplicate customer: server validation leaves values and focus available for recovery.
  await fill('#c-name', 'Alice');
  await fill('#c-email', 'alice@example.test');
  await click('#c-submit');
  await waitText('#c-msg', 'already exists');
  assert.equal(await evaluate(() => document.querySelector('#c-name').value), 'Alice');
  assert.equal(await evaluate(() => document.activeElement.id), 'c-msg');
  console.log('PASS keyboard navigation/submission, empty schedules, customer registration and validation recovery');

  await nav('classrooms');
  await waitText('#r-list', 'Training Room 01');
  await waitText('#r-equipment-hint', 'WHITEBOARD');
  assert.equal(await evaluate(() => document.querySelector('#equipment-admin').hidden), false);
  await fill('#eq-name', 'Video conferencing');
  await click('#eq-submit');
  await waitText('#eq-msg', 'VIDEO CONFERENCING added');
  await waitText('#r-equipment-hint', 'VIDEO CONFERENCING');
  await waitText('#s-equipment-hint', 'VIDEO CONFERENCING');
  assert.equal(await evaluate(() => [...document.querySelectorAll('#equipment-options option')]
    .some(option => option.value === 'VIDEO CONFERENCING')), true);
  await fill('#eq-name', 'video conferencing');
  await click('#eq-submit');
  await waitText('#eq-msg', 'already exists');
  assert.equal(await evaluate(() => document.querySelector('#eq-name').value), 'video conferencing');
  assert.equal(await evaluate(() => document.activeElement.id), 'eq-msg');
  console.log('PASS admin equipment creation, duplicate recovery, and refreshed suggestions');

  await fill('#r-name', 'Training Room 21');
  await fill('#r-cap', '16');
  await fill('#r-eq', 'PROJECTOR, WHITEBOARD, VIDEO CONFERENCING');
  await fill('#r-acc', 'true');
  await click('#r-submit');
  await waitText('#r-list', 'Training Room 21');
  await click('[aria-label="Edit Training Room 21"]');
  await fill('#r-cap', '18');
  await click('#r-submit');
  await waitText('#r-msg', 'updated');
  await until(async () => await evaluate(() => [...document.querySelectorAll('#r-list tr')]
    .some(row => row.textContent.includes('Training Room 21') && row.cells[2].textContent === '18')), 'updated classroom capacity');
  // Create/delete an unbooked room to exercise the other inventory action.
  await fill('#r-name', 'Training Room 22');
  await click('#r-submit');
  await waitText('#r-list', 'Training Room 22');
  await click('[aria-label="Delete Training Room 22"]');
  await waitText('#r-msg', 'deleted');
  await until(async () => !(await text('#r-list')).includes('Training Room 22'), 'deleted classroom');
  await waitText('#r-list', 'Training Room 21');
  console.log('PASS classroom create/edit/delete');

  await nav('accounts');
  await waitText('#account-list', process.env.BOOTSTRAP_ADMIN_EMAIL);
  const managedAccount = `managed-${Date.now()}@example.test`;
  await fill('#account-email', managedAccount);
  await fill('#account-password', 'initial account password');
  await fill('#account-role', 'STAFF');
  await click('#account-create-submit');
  await waitText('#account-create-msg', 'created');
  await waitText('#account-list', managedAccount);
  await evaluate(email => {
    const row = [...document.querySelectorAll('#account-list tr')].find(item => item.textContent.includes(email));
    row.querySelector('button').click();
  }, managedAccount);
  await fill('#account-reset-password', 'replacement account password');
  await click('#account-reset-submit');
  await waitText('#account-reset-msg', 'active sessions were revoked');
  await evaluate(email => {
    const row = [...document.querySelectorAll('#account-list tr')].find(item => item.textContent.includes(email));
    [...row.querySelectorAll('button')].find(button => button.textContent === 'Disable').click();
  }, managedAccount);
  await waitText('#account-list-msg', 'Account disabled');
  await evaluate(email => {
    const row = [...document.querySelectorAll('#account-list tr')].find(item => item.textContent.includes(email));
    [...row.querySelectorAll('button')].find(button => button.textContent === 'Enable').click();
  }, managedAccount);
  await waitText('#account-list-msg', 'Account enabled');
  console.log('PASS admin account creation, password reset, and enable/disable lifecycle');

  await click('[aria-label="Book Training Room 21"]');
  await fill('#s-eq', 'WHITEBOARD');
  await fill('#s-start', '2027-01-04T09:00');
  await fill('#s-end', '2027-01-04T10:00');
  await click('#s-submit');
  await waitText('#s-list', 'Training Room 21');
  await click('#s-list button');
  await until(async () => await evaluate(() => !document.querySelector('#b-submit').disabled), 'customer selection');
  await click('#b-register');
  await fill('#c-name', 'Bob');
  await fill('#c-email', 'bob@example.test');
  await click('#c-submit');
  await until(async () => await evaluate(() => document.querySelector('#search').classList.contains('active')
    && document.querySelector('#b-customer').selectedOptions[0]?.textContent.includes('Bob')), 'return from customer registration');
  assert.match(await text('#b-room'), /21 — Training Room 21/);
  // A new name sorting before Alice must not take over her permanent number.
  await click('#b-register');
  await fill('#c-name', 'Aaron');
  await fill('#c-email', 'aaron@example.test');
  await click('#c-submit');
  await until(async () => await evaluate(() => document.querySelector('#search').classList.contains('active')
    && document.querySelector('#b-customer').selectedOptions[0]?.textContent.includes('Aaron')), 'new customer after Alice');
  await nav('customers');
  await waitText('#c-list', 'aaron@example.test');
  const aliceNumber = await evaluate(() => [...document.querySelectorAll('#c-list tr')]
    .find(row => row.textContent.includes('alice@example.test')).querySelector('td').textContent);
  assert.equal(aliceNumber, '1');
  await nav('search');
  console.log('PASS new alphabetically earlier customer preserves Alice number in the directory and booking');
  await evaluate(() => {
    const select = document.querySelector('#b-customer');
    select.value = [...select.options].find(option => option.textContent.includes('alice@example.test')).value;
  });
  console.log('PASS register a customer during booking and retain selected room/time');
  await fill('#b-name', 'Alice');
  await fill('#b-email', 'alice@example.test');
  await fill('#b-comments', 'Morning training');
  // Another request books the selected slot after availability was checked.
  await evaluate(async () => {
    const customers = await fetch('/api/customers').then(r => r.json());
    const rooms = await fetch('/api/classrooms').then(r => r.json());
    const room = rooms.find(r => r.name === 'Training Room 21');
    const body = {customerId:customers[0].id, classroomId:room.id, bookingUserName:'Alex',
      bookingUserEmail:'alex@example.test', startsAt:'2027-01-04T08:00:00Z', endsAt:'2027-01-04T09:00:00Z'};
    const csrf = await fetch('/api/auth/csrf').then(r => r.json());
    const response = await fetch('/api/bookings', {method:'POST', headers:{'Content-Type':'application/json', [csrf.headerName]:csrf.token}, body:JSON.stringify(body)});
    if (response.status !== 201) throw new Error('Conflict fixture failed');
    return (await response.json()).id;
  });
  await click('#b-submit');
  await waitText('#b-msg', 'already booked');
  assert.equal(await evaluate(() => document.querySelector('#b-name').value), 'Alice');
  await fill('#s-start', '2027-01-04T10:00');
  await fill('#s-end', '2027-01-04T11:00');
  await click('#s-submit');
  await waitText('#s-list', 'Training Room 21');
  await click('#s-list button');
  await until(async () => await evaluate(() => !document.querySelector('#b-submit').disabled), 'customer reload');
  await click('#b-submit');
  await waitText('#booking-confirmation', 'Booking confirmed');
  const confirmation = await text('#booking-confirmation');
  assert.match(confirmation, /Classroom nr: 21 — Training Room 21/);
  assert.match(confirmation, /Customer nr: 1 — Alice/);
  assert.match(confirmation, /2027-01-04 10:00/);
  assert.doesNotMatch(confirmation, /[a-f0-9]{8}-[a-f0-9]{4}-/i);
  console.log('PASS search, conflict recovery, booking, classroom confirmation without UUIDs');

  await nav('schedule');
  await waitText('#sc-list', 'Morning training');
  assert.doesNotMatch(await text('#sc-list'), /[a-f0-9]{8}-[a-f0-9]{4}-/i);
  assert.match(await text('#sc-list'), /21 — Training Room 21/);
  assert.match(await text('#sc-list'), /1 — Alice/);
  for (const scope of ['classroom','customer']) {
    await fill('#sc-scope', scope);
    await until(async () => await evaluate(() => !document.querySelector('#sc-id').disabled), 'schedule choices');
    if (scope === 'classroom') {
      await evaluate(() => {
        const select = document.querySelector('#sc-id');
        select.value = [...select.options].find(o => o.textContent === '21 — Training Room 21').value;
        select.dispatchEvent(new Event('change', {bubbles:true}));
      });
    }
    await waitText('#sc-list', 'Morning training');
  }
  await command('Page.reload', {ignoreCache:true});
  await waitText('#c-list', 'Alice');
  await nav('schedule');
  await waitText('#sc-list', 'Morning training');
  await nav('classrooms');
  await waitText('#r-list', 'Training Room 21');
  await click('[aria-label="Delete Training Room 21"]');
  await waitText('#r-msg', 'bookings cannot be deleted');
  assert.match(await text('#r-list'), /Training Room 21/);
  console.log('PASS all schedule scopes, reload persistence, booked-room deletion feedback');

  await nav('search');
  await fill('#s-start', '2027-03-28T02:30');
  await fill('#s-end', '2027-03-28T04:00');
  await click('#s-submit');
  await waitText('#s-msg', 'does not exist');
  await fill('#s-start', '2027-10-31T02:30');
  await fill('#s-end', '2027-10-31T04:00');
  await click('#s-submit');
  await waitText('#s-msg', 'occurs twice');
  await command('Emulation.setDeviceMetricsOverride', {width:375,height:812,deviceScaleFactor:1,mobile:false});
  for (const tab of ['customers','classrooms','search','schedule','accounts']) {
    await nav(tab);
    assert.equal(await evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true, 'Horizontal page overflow: ' + tab);
    assert.deepEqual(await evaluate(() => [...document.querySelectorAll('.tab.active input:not([type="hidden"]), .tab.active select')]
      .filter(el => !document.querySelector(`label[for="${el.id}"]`)).map(el => el.id)), []);
  }
  assert.deepEqual(errors, [], 'Browser script errors');
  console.log('PASS Stockholm DST handling, mobile layout, and labelled controls');
  if (process.env.WEB_SMOKE_SCREENSHOT) {
    await nav('schedule');
    await waitText('#sc-list', 'Morning training');
    const shot = await command('Page.captureScreenshot', {format:'png'});
    writeFileSync(process.env.WEB_SMOKE_SCREENSHOT, Buffer.from(shot.data, 'base64'));
  }
  await click('#logout-form button');
  await until(() => evaluate(() => location.pathname === '/login'), 'logout returns to login');
  assert.equal(await evaluate(async () => (await fetch('/api/auth/me')).status), 401);
  await command('Page.navigate', {url:base});
  await until(() => evaluate(() => location.pathname === '/login'), 'logged-out app is protected');
  console.log('PASS logout revokes session and protects the app');

  await until(() => evaluate(() => document.readyState === 'complete' && !!document.querySelector('#username')), 'staff login form');
  await fill('#username', process.env.WEB_SMOKE_STAFF_EMAIL);
  await fill('#password', process.env.BOOTSTRAP_ADMIN_PASSWORD);
  await click('button[type="submit"]');
  await waitText('#c-list', 'Alice');
  assert.equal(await evaluate(() => document.querySelector('#accounts-tab').hidden), true);
  await nav('classrooms');
  await waitText('#r-list', 'Training Room 01');
  assert.equal(await evaluate(() => document.querySelector('#classroom-admin').hidden), true);
  assert.equal(await evaluate(() => document.querySelector('#equipment-admin').hidden), true);
  assert.equal(await evaluate(() => getComputedStyle(document.querySelector('#classroom-admin')).display), 'none');
  assert.equal(await evaluate(() => document.querySelectorAll('#r-list [onclick^="editClassroom"], #r-list [onclick^="deleteClassroom"]').length), 0);
  const denied = await evaluate(async () => {
    const before = await fetch('/api/classrooms').then(r => r.json());
    const csrf = await fetch('/api/auth/csrf').then(r => r.json());
    const body = JSON.stringify({name:'Denied staff room', seatingCapacity:5, equipment:[], accessible:false});
    const statuses = [];
    for (const method of ['POST', 'PUT', 'DELETE']) {
      const path = '/api/classrooms' + (method === 'POST' ? '' : '/' + before[0].id);
      statuses.push((await fetch(path, {method, headers:{'Content-Type':'application/json', [csrf.headerName]:csrf.token}, body})).status);
    }
    const equipmentStatus = (await fetch('/api/equipment', {method:'POST', headers:{'Content-Type':'application/json', [csrf.headerName]:csrf.token}, body:JSON.stringify({name:'Denied staff equipment'})})).status;
    const after = await fetch('/api/classrooms').then(r => r.json());
    return {statuses, equipmentStatus, unchanged: JSON.stringify(before) === JSON.stringify(after)};
  });
  assert.deepEqual(denied, {statuses:[403,403,403], equipmentStatus:403, unchanged:true});
  await nav('customers');
  await fill('#c-name', 'Casey');
  await fill('#c-email', 'casey@example.test');
  await click('#c-submit');
  await waitText('#c-msg', 'Customer registered');
  await nav('search');
  await fill('#s-cap', '1');
  await fill('#s-eq', '');
  await fill('#s-acc', 'false');
  await fill('#s-start', '2027-01-04T14:00');
  await fill('#s-end', '2027-01-04T15:00');
  await click('#s-submit');
  await waitText('#s-list', 'Training Room 01');
  await click('#s-list button');
  await until(() => evaluate(() => !document.querySelector('#b-submit').disabled), 'staff booking customers');
  await evaluate(() => {
    const select = document.querySelector('#b-customer');
    select.value = [...select.options].find(option => option.textContent.includes('casey@example.test')).value;
  });
  await fill('#b-name', 'Casey');
  await fill('#b-email', 'casey@example.test');
  await fill('#b-comments', 'Staff booking');
  await click('#b-submit');
  await waitText('#booking-confirmation', 'Booking confirmed');
  await nav('schedule');
  await waitText('#sc-list', 'Staff booking');
  const lifecycle = await evaluate(async () => {
    const upcoming = await fetch('/api/bookings/upcoming').then(r => r.json());
    const booking = upcoming.find(b => b.comments === 'Staff booking');
    const path = '/api/bookings/' + booking.id;
    const csrf = await fetch('/api/auth/csrf').then(r => r.json());
    const headers = {'Content-Type':'application/json', [csrf.headerName]:csrf.token};
    const initial = await fetch(path).then(r => r.json());
    const body = {version:initial.version, classroomId:booking.classroomId,
      startsAt:new Date(Date.parse(booking.startsAt) + 7 * 86400000).toISOString(),
      endsAt:new Date(Date.parse(booking.endsAt) + 7 * 86400000).toISOString()};
    const move = await fetch(path + '/reschedule', {method:'POST', headers, body:JSON.stringify(body)});
    const moved = await move.json();
    const stale = await fetch(path + '/cancel', {method:'POST', headers, body:JSON.stringify({version:initial.version})});
    const cancel = await fetch(path + '/cancel', {method:'POST', headers, body:JSON.stringify({version:moved.version})});
    const cancelled = await cancel.json();
    const history = await fetch(path + '/history').then(r => r.json());
    const after = await fetch('/api/bookings/upcoming').then(r => r.json());
    const retained = await fetch(path).then(r => r.json());
    return {move:move.status, stale:stale.status, cancel:cancel.status, cancelled:cancelled.status,
      retained:retained.booking.id === booking.id, scheduled:after.some(b => b.id === booking.id),
      events:history.map(h => h.event), versions:history.map(h => h.version),
      originalStart:history[0].booking.startsAt === booking.startsAt,
      actors:history.map(h => h.changedByUsername)};
  });
  assert.equal(lifecycle.move, 200);
  assert.equal(lifecycle.stale, 409);
  assert.equal(lifecycle.cancel, 200);
  assert.equal(lifecycle.cancelled, 'CANCELLED');
  assert.equal(lifecycle.retained, true);
  assert.equal(lifecycle.scheduled, false);
  assert.equal(lifecycle.originalStart, true);
  assert.deepEqual(lifecycle.events, ['CREATED', 'RESCHEDULED', 'CANCELLED']);
  assert.deepEqual(lifecycle.versions, [0, 1, 2]);
  assert.deepEqual(lifecycle.actors, Array(3).fill(process.env.WEB_SMOKE_STAFF_EMAIL));
  console.log('PASS staff rescheduling, stale-write rejection, cancellation and preserved history');

  await click('#logout-form button');
  await until(() => evaluate(() => location.pathname === '/login'), 'staff logout');
  assert.equal(await evaluate(async () => (await fetch('/api/auth/me')).status), 401);
  console.log('PASS staff read/book/register permissions, hidden admin controls, denied direct writes, and logout');
}
run().catch(error => { console.error(error); process.exitCode = 1; }).finally(async () => {
  socket?.close();
  chrome.kill('SIGTERM');
  await delay(200);
  rmSync(profile, {recursive:true, force:true});
});
