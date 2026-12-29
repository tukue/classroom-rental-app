// Run with: node scripts/test-web-booking.cjs
// Executes the shipped page script with a small DOM/fetch adapter; no database needed.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const script = readFileSync(path.join(__dirname, '../src/main/resources/static/app.js'), 'utf8');
const room = {id: 'room-1', name: 'Room A', seatingCapacity: 20, accessible: true, equipment: []};
const alice = {id: 'alice-1', name: 'Alice', email: 'alice@example.test', customerNumber: 1};

async function setup({customers = [alice], booking, search, onRequest, roles = ['ADMIN']} = {}) {
  const elements = new Map();
  function element(id) {
    if (!elements.has(id)) elements.set(id, {
      value: '', style: {}, disabled: false, hidden: false, textContent: '', className: '',
      classList: {add() {}, remove() {}}, listeners: {},
      addEventListener(event, callback) { this.listeners[event] = callback; },
      reportValidity() { return true; }, focus() {}, scrollIntoView() {}, setAttribute() {},
      set innerHTML(value) {
        this.markup = value;
        if (id === 'b-customer' || id === 'sc-id') this.value = value.match(/value="([^"]*)"/)?.[1] || '';
      },
      get innerHTML() { return this.markup || ''; }
    });
    return elements.get(id);
  }
  const calls = [];
  const redirects = [];
  let currentTime = Date.parse('2026-12-17T12:00:00Z');
  class TestDate extends Date {
    constructor(...args) { super(...(args.length ? args : [currentTime])); }
    static now() { return currentTime; }
  }
  const context = vm.createContext({URLSearchParams, console, Date: TestDate,
    window: {location: {assign: url => redirects.push(url)}},
    document: {
      getElementById: element,
      querySelectorAll: () => [],
      querySelector: element
    },
    fetch: async (url, options = {}) => {
      calls.push({url, options});
      if (onRequest) {
        const response = await onRequest(url, options);
        if (response) return response;
      }
      let body;
      if (url === '/api/auth/me') body = {username:'operator@example.test', roles};
      else if (url === '/api/auth/csrf') body = {headerName:'X-CSRF-TOKEN', parameterName:'_csrf', token:'test-csrf'};
      else if (url === '/api/customers') body = customers;
      else if (url === '/api/classrooms') body = [room];
      else if (url === '/api/equipment') body = [];
      else if (url.startsWith('/api/bookings/upcoming')) body = [{classroomId: room.id, customerId: alice.id, startsAt:'2027-01-04T09:00:00Z', endsAt:'2027-01-04T10:00:00Z', comments:''}];
      else if (url.startsWith('/api/rooms/search?')) body = search ? await search() : [room];
      else if (url === '/api/bookings') {
        if (booking) return booking(url, options);
        body = {id: 'booking-123', startsAt: '2027-01-04T09:00:00Z', endsAt: '2027-01-04T10:00:00Z'};
      } else throw new Error('Unexpected request: ' + url);
      return {ok: true, status: 200, json: async () => body};
    }
  });
  vm.runInContext(script, context);
  element('sc-scope').value = 'all';
  element('c-type').value = 'INDIVIDUAL';
  element('s-cap').value = '10';
  element('s-acc').value = 'false';
  element('s-start').value = '2027-01-04T09:00';
  element('s-end').value = '2027-01-04T10:00';
  element('b-name').value = 'Alice';
  element('b-email').value = alice.email;
  await tick();
  return {context, element, calls, redirects, setNow: value => { currentTime = Date.parse(value); }};
}
const tick = () => new Promise(resolve => setImmediate(resolve));
async function selectRoom(app) {
  await app.context.searchRooms();
  app.context.pickRoom(0);
  await tick();
}

test('classroom inventory offers Book and opens availability for that room', async () => {
  const app = await setup();
  await app.context.loadClassrooms();
  assert.match(app.element('r-list').innerHTML, /bookClassroom\(0\).*Book/);
  app.context.bookClassroom(0);
  assert.match(app.element('s-target').textContent, /Room A/);
  await selectRoom(app);
  assert.equal(app.element('b-room').textContent, '1 — Room A');
  assert.equal(app.element('b-customer').value, alice.id);
  assert.equal(app.element('b-submit').disabled, false);
});

test('booking posts Alice and searched criteria once, then keeps confirmation visible with room name instead of UUID', async () => {
  let finish;
  const pending = new Promise(resolve => { finish = resolve; });
  const app = await setup({booking: () => pending});
  await selectRoom(app);
  const first = app.context.createBooking();
  await app.context.createBooking();
  await tick();
  const posts = app.calls.filter(c => c.url === '/api/bookings');
  assert.equal(posts.length, 1);
  const payload = JSON.parse(posts[0].options.body);
  assert.equal(payload.customerId, alice.id);
  assert.equal(payload.classroomId, room.id);
  assert.equal(payload.bookingUserEmail, alice.email);
  assert.equal(payload.minCapacity, 10);
  assert.equal(payload.startsAt, '2027-01-04T08:00:00.000Z');
  finish({ok: true, status: 201, json: async () => ({id: 'booking-123', startsAt: payload.startsAt, endsAt: payload.endsAt})});
  await first;
  assert.match(app.element('booking-confirmation').textContent, /Classroom nr: 1 — Room A/);
  assert.match(app.element('booking-confirmation').textContent, /Customer nr: 1 — Alice/);
  assert.doesNotMatch(app.element('booking-confirmation').textContent, /booking-123|room-1|alice-1/);
  assert.equal(app.element('booking-confirmation').className, 'msg ok');
  assert.equal(app.element('book-card').style.display, 'none');
  assert.equal(app.element('b-submit').disabled, true);
});

test('changing search dates invalidates room selection before booking', async () => {
  const app = await setup();
  await selectRoom(app);
  app.element('s-start').value = '2027-01-05T09:00';
  app.element('search-form').listeners.input();
  await app.context.createBooking();
  assert.equal(app.calls.filter(c => c.url === '/api/bookings').length, 0);
  assert.equal(app.element('b-room-id').value, '');
});

test('booking conflict preserves contact values and displays server error', async () => {
  const app = await setup({booking: async () => ({ok: false, status: 409,
    json: async () => ({error: 'The selected classroom is already booked for that time.'})})});
  await selectRoom(app);
  await app.context.createBooking();
  assert.match(app.element('b-msg').textContent, /already booked/);
  assert.equal(app.element('b-name').value, 'Alice');
  assert.equal(app.element('b-email').value, alice.email);
  assert.equal(app.element('b-submit').disabled, false);
});

test('no registered customers prevents confirmation and explains registration', async () => {
  const app = await setup({customers: []});
  await selectRoom(app);
  assert.equal(app.element('b-submit').disabled, true);
  assert.match(app.element('b-msg').textContent, /Register a customer/);
});

test('end before start prevents availability request', async () => {
  const app = await setup();
  app.element('s-end').value = '2027-01-04T08:00';
  await app.context.searchRooms();
  assert.equal(app.calls.filter(c => c.url.startsWith('/api/rooms/search?')).length, 0);
  assert.match(app.element('s-msg').textContent, /end time after/);
});

test('outdated search response cannot restore invalidated room choices', async () => {
  let finish;
  const app = await setup({search: () => new Promise(resolve => { finish = resolve; })});
  const pending = app.context.searchRooms();
  app.element('search-form').listeners.input();
  finish([room]);
  await pending;
  assert.doesNotMatch(app.element('s-list').innerHTML, /pickRoom/);
});


test('Stockholm conversion handles winter/summer and rejects skipped/repeated times', async () => {
  const {context} = await setup();
  assert.equal(context.iso('2027-01-04T09:00'), '2027-01-04T08:00:00.000Z');
  assert.equal(context.iso('2027-07-10T09:00'), '2027-07-10T07:00:00.000Z');
  assert.throws(() => context.iso('2027-03-28T02:30'), /does not exist/);
  assert.throws(() => context.iso('2027-10-31T02:30'), /occurs twice/);
  assert.throws(() => context.iso('2027-02-30T09:00'), /valid calendar/);
  assert.throws(() => context.iso('bad'), /valid date/);
  assert.match(context.fmt('2027-07-10T07:00:00Z'), /09:00/);
});

test('failed customer registration preserves values and allows retry', async () => {
  const app = await setup({onRequest: async (url, options) => {
    if (url === '/api/customers' && options.method === 'POST') return {ok:false, json:async () => ({error:'Email already exists.'})};
  }});
  app.element('c-name').value = 'Alice';
  app.element('c-email').value = alice.email;
  await app.context.registerCustomer();
  assert.equal(app.element('c-name').value, 'Alice');
  assert.equal(app.element('c-email').value, alice.email);
  assert.equal(app.element('c-submit').disabled, false);
  assert.match(app.element('c-msg').textContent, /Email already exists/);
});

test('repeated registration clicks post only once while pending', async () => {
  let finish;
  const pending = new Promise(resolve => { finish = resolve; });
  const app = await setup({onRequest: (url, options) => {
    if (url === '/api/customers' && options.method === 'POST') return pending;
  }});
  const first = app.context.registerCustomer();
  await app.context.registerCustomer();
  await tick();
  assert.equal(app.calls.filter(c => c.options.method === 'POST').length, 1);
  finish({ok:true,status:201,json:async () => alice});
  await first;
});

test('classroom editing sends PUT and keeps edited values after a failure', async () => {
  const app = await setup({onRequest: async (url, options) => {
    if (options.method === 'PUT') return {ok:false,json:async () => ({error:'Classroom not found.'})};
  }});
  await app.context.loadClassrooms();
  app.context.editClassroom(0);
  app.element('r-name').value = 'Room A revised';
  await app.context.createClassroom();
  const update = app.calls.find(c => c.options.method === 'PUT');
  assert.equal(update.url, '/api/classrooms/' + room.id);
  assert.equal(JSON.parse(update.options.body).name, 'Room A revised');
  assert.equal(app.element('r-name').value, 'Room A revised');
  assert.equal(app.element('r-id').value, room.id);
  assert.match(app.element('r-msg').textContent, /not found/);
});

for (const scope of ['all', 'classroom', 'customer']) {
  test('schedule scope ' + scope + ' uses names and selects IDs internally', async () => {
    const app = await setup();
    app.element('sc-scope').value = scope;
    await app.context.scopeChanged();
    const query = app.calls.find(c => c.url.startsWith('/api/bookings/upcoming')).url;
    assert.match(query, new RegExp('scope=' + scope));
    if (scope !== 'all') assert.match(query, new RegExp('id=' + (scope === 'classroom' ? room.id : alice.id)));
    assert.match(app.element('sc-list').innerHTML, /Room A/);
    assert.match(app.element('sc-list').innerHTML, /Alice/);
    assert.doesNotMatch(app.element('sc-list').innerHTML, /room-1|alice-1/);
  });
}


test('registering during booking returns to the selected room with new customer selected', async () => {
  const customers = [];
  const app = await setup({customers, onRequest: async (url, options) => {
    if (url === '/api/customers' && options.method === 'POST') {
      customers.push(alice);
      return {ok:true,status:201,json:async () => alice};
    }
  }});
  await selectRoom(app);
  app.context.registerForBooking();
  app.element('c-name').value = 'Alice';
  app.element('c-email').value = alice.email;
  await app.context.registerCustomer();
  assert.equal(app.element('b-room-id').value, room.id);
  assert.equal(app.element('b-customer').value, alice.id);
  assert.equal(app.element('b-submit').disabled, false);
});

test('schedule directory failure enables Load for recovery', async () => {
  const app = await setup({onRequest: async url => {
    if (url === '/api/classrooms') return {ok:false,json:async () => ({error:'Temporarily unavailable.'})};
  }});
  await app.context.scopeChanged();
  assert.equal(app.element('sc-load').disabled, false);
  assert.match(app.element('sc-msg').textContent, /Temporarily unavailable/);
});


test('filtered availability keeps full-directory classroom number in confirmation', async () => {
  const firstRoom = {...room, id:'room-other', name:'Room 01'};
  const app = await setup({onRequest: async url => {
    if (url === '/api/classrooms') return {ok:true,status:200,json:async () => [firstRoom, room]};
  }});
  await selectRoom(app);
  assert.equal(app.element('b-room').textContent, '2 — Room A');
  await app.context.createBooking();
  assert.match(app.element('booking-confirmation').textContent, /Classroom nr: 2 — Room A/);
  assert.match(app.element('booking-confirmation').textContent, /Customer nr: 1 — Alice/);
});

test('equipment suggestions expose whiteboard and match both form hints', async () => {
  const app = await setup({onRequest: async url => {
    if (url === '/api/equipment') return {ok:true,status:200,json:async () => [
      {id:'whiteboard',name:'WHITEBOARD'}, {id:'projector',name:'PROJECTOR'}]};
  }});
  await tick();
  assert.match(app.element('equipment-options').innerHTML, /value="WHITEBOARD"/);
  assert.match(app.element('r-equipment-hint').textContent, /PROJECTOR, WHITEBOARD/);
  assert.equal(app.element('r-equipment-hint').textContent, app.element('s-equipment-hint').textContent);
});

test('equipment catalog failure offers a working retry', async () => {
  let requests = 0;
  const app = await setup({onRequest: async url => {
    if (url === '/api/equipment') {
      if (++requests === 1) return {ok:false,json:async () => ({error:'Unavailable'})};
      return {ok:true,status:200,json:async () => [{id:'whiteboard',name:'WHITEBOARD'}]};
    }
  }});
  await tick();
  assert.equal(app.element('equipment-retry').hidden, false);
  await app.context.loadEquipmentCatalog();
  assert.equal(app.element('equipment-retry').hidden, true);
  assert.match(app.element('s-equipment-hint').textContent, /WHITEBOARD/);
});

test('empty availability leaves no room selected for booking', async () => {
  const app = await setup({search: async () => []});
  await app.context.searchRooms();
  assert.match(app.element('s-list').innerHTML, /No available rooms/);
  assert.equal(app.element('b-room-id').value, '');
  assert.equal(app.element('b-submit').disabled, true);
});

test('repeated classroom save clicks post only once while pending', async () => {
  let finish;
  const pending = new Promise(resolve => { finish = resolve; });
  const app = await setup({onRequest: (url, options) => {
    if (url === '/api/classrooms' && options.method === 'POST') return pending;
  }});
  const first = app.context.createClassroom();
  await app.context.createClassroom();
  await tick();
  assert.equal(app.calls.filter(c => c.options.method === 'POST').length, 1);
  finish({ok:true,status:201,json:async () => room});
  await first;
  assert.equal(app.element('r-submit').disabled, false);
});


test('writes send the server CSRF token while reads do not request one', async () => {
  const app = await setup();
  await tick();
  assert.equal(app.calls.some(c => c.url === '/api/auth/csrf'), false);
  await app.context.api('/api/customers', {method:'POST', body:'{}'});
  const write = app.calls.find(c => c.options.method === 'POST');
  assert.equal(write.options.headers['X-CSRF-TOKEN'], 'test-csrf');
});

test('failed CSRF loading prevents a write and allows a later retry', async () => {
  let fail = true;
  const app = await setup({onRequest: url => {
    if (url === '/api/auth/csrf' && fail) return {ok:false, status:503};
  }});
  await assert.rejects(app.context.api('/api/customers', {method:'POST'}), /secure request/);
  assert.equal(app.calls.some(c => c.options.method === 'POST'), false);
  fail = false;
  await app.context.api('/api/customers', {method:'POST'});
  assert.equal(app.calls.filter(c => c.options.method === 'POST').length, 1);
});

for (const status of [401, 403]) {
  test('expired session returns to login after HTTP ' + status, async () => {
    let expired = false;
    const app = await setup({onRequest: url => {
      if (expired && url === '/api/auth/me') return {ok:false, status:401};
      if (url === '/api/expired') return {ok:false, status};
    }});
    expired = true;
    await assert.rejects(app.context.api('/api/expired', {method:'POST'}), /session has ended/);
    assert.deepEqual(app.redirects, ['/login']);
  });
}

test('new customers keep existing permanent numbers in the directory, booking and schedule', async () => {
  const customers = [{...alice, customerNumber: 6}];
  const app = await setup({customers});
  await app.context.loadCustomers();
  assert.match(app.element('c-list').innerHTML, /<td>6<\/td><td>Alice<\/td>/);
  customers.push({id:'aaron-2', name:'Aaron', email:'aaron@example.test', customerNumber:7});
  await app.context.loadCustomers();
  assert.match(app.element('c-list').innerHTML, /<td>6<\/td><td>Alice<\/td>/);
  assert.match(app.element('c-list').innerHTML, /<td>7<\/td><td>Aaron<\/td>/);
  await selectRoom(app);
  assert.match(app.element('b-customer').innerHTML, /6 — Alice/);
  assert.match(app.element('b-customer').innerHTML, /7 — Aaron/);
  await app.context.createBooking();
  assert.match(app.element('booking-confirmation').textContent, /Customer nr: 6 — Alice/);
  await app.context.scopeChanged();
  await app.context.loadSchedule();
  assert.match(app.element('sc-list').innerHTML, /6 — Alice/);
});


test('staff can book classrooms but cannot see inventory management controls', async () => {
  const app = await setup({roles:['STAFF']});
  await tick();
  await app.context.loadClassrooms();
  assert.equal(app.element('classroom-admin').hidden, true);
  assert.match(app.element('r-list').innerHTML, /bookClassroom/);
  assert.doesNotMatch(app.element('r-list').innerHTML, /editClassroom|deleteClassroom/);
});

test('administrators see classroom management after identity loads', async () => {
  const app = await setup();
  await tick();
  await app.context.loadClassrooms();
  assert.equal(app.element('classroom-admin').hidden, false);
  assert.match(app.element('r-list').innerHTML, /editClassroom/);
  assert.match(app.element('r-list').innerHTML, /deleteClassroom/);
});

test('identity lookup failure keeps management controls hidden', async () => {
  const app = await setup({onRequest: url => {
    if (url === '/api/auth/me') return {ok:false, status:503, json:async () => ({error:'Unavailable'})};
  }});
  await tick();
  assert.equal(app.element('classroom-admin').hidden, true);
  assert.match(app.element('session-msg').textContent, /Unavailable/);
});


test('past Stockholm start is rejected before searching or selecting a room', async () => {
  const app = await setup();
  app.setNow('2027-01-04T08:00:01Z');
  // 09:00 Stockholm is 08:00 UTC in January.
  await app.context.searchRooms();
  assert.match(app.element('s-msg').textContent, /not in the past/);
  assert.equal(app.calls.filter(c => c.url.startsWith('/api/rooms/search?')).length, 0);
  assert.equal(app.element('b-room-id').value, '');
});

test('start that passes while completing the form is rejected before posting', async () => {
  const app = await setup();
  await selectRoom(app);
  app.setNow('2027-01-04T08:00:01Z');
  await app.context.createBooking();
  assert.match(app.element('b-msg').textContent, /not in the past/);
  assert.equal(app.calls.filter(c => c.url === '/api/bookings').length, 0);
  assert.equal(app.element('b-submit').disabled, false);
});

test('future Stockholm start is accepted independently of browser timezone', async () => {
  const app = await setup();
  app.setNow('2027-01-04T07:59:59Z');
  await selectRoom(app);
  await app.context.createBooking();
  assert.equal(app.calls.filter(c => c.url === '/api/bookings').length, 1);
});

for (const [label, start, end] of [
  ['yesterday', '2027-01-03T09:00', '2027-01-03T10:00'],
  ['earlier today', '2027-01-04T08:00', '2027-01-04T10:00']
]) {
  test(`${label} is rejected without fetching availability`, async () => {
    const app = await setup();
    app.setNow('2027-01-04T08:00:00Z');
    app.element('s-start').value = start;
    app.element('s-end').value = end;
    await app.context.searchRooms();
    assert.match(app.element('s-msg').textContent, /not in the past/);
    assert.equal(app.calls.filter(c => c.url.startsWith('/api/rooms/search?')).length, 0);
    assert.equal(app.element('s-submit').disabled, false);
  });
}

test('start at the exact current instant passes both UI checks', async () => {
  const app = await setup();
  app.setNow('2027-01-04T08:00:00Z');
  await selectRoom(app);
  await app.context.createBooking();
  const post = app.calls.find(c => c.url === '/api/bookings');
  assert.ok(post);
  assert.equal(JSON.parse(post.options.body).startsAt, '2027-01-04T08:00:00.000Z');
});

for (const [label, now, allowed] of [
  ['future', '2027-07-04T06:59:59Z', true],
  ['past', '2027-07-04T07:00:00.001Z', false]
]) {
  test(`summer Stockholm start is ${label} using the UTC+02 offset`, async () => {
    const app = await setup();
    app.setNow(now);
    app.element('s-start').value = '2027-07-04T09:00';
    app.element('s-end').value = '2027-07-04T10:00';
    await app.context.searchRooms();
    const searches = app.calls.filter(c => c.url.startsWith('/api/rooms/search?'));
    assert.equal(searches.length, allowed ? 1 : 0);
    if (allowed) {
      assert.equal(new URLSearchParams(searches[0].url.split('?')[1]).get('startsAt'),
        '2027-07-04T07:00:00.000Z');
    } else {
      assert.match(app.element('s-msg').textContent, /not in the past/);
    }
  });
}

test('a rejected past search clears a previously selected future room', async () => {
  const app = await setup();
  await selectRoom(app);
  assert.equal(app.element('b-room-id').value, room.id);
  app.setNow('2027-01-04T08:00:00.001Z');
  await app.context.searchRooms();
  assert.equal(app.element('b-room-id').value, '');
  await app.context.createBooking();
  assert.equal(app.calls.filter(c => c.url === '/api/bookings').length, 0);
});

test('admin adds an equipment type, refreshes both suggestion fields, and retains classroom input', async () => {
  let saved = false;
  const app = await setup({onRequest: async (url, options) => {
    if (url !== '/api/equipment') return;
    if (options.method === 'POST') {
      assert.deepEqual(JSON.parse(options.body), {name:'Video conferencing'});
      assert.equal(options.headers['X-CSRF-TOKEN'], 'test-csrf');
      saved = true;
      return {ok:true, status:201, json:async () => ({id:'video', name:'VIDEO CONFERENCING'})};
    }
    return {ok:true, status:200, json:async () => saved ? [{id:'video', name:'VIDEO CONFERENCING'}] : []};
  }});
  assert.equal(app.element('equipment-admin').hidden, false);
  app.element('r-name').value = 'Room in progress';
  app.element('s-eq').value = 'PROJECTOR';
  app.element('eq-name').value = '  Video conferencing  ';
  await app.context.createEquipment();
  assert.match(app.element('equipment-options').innerHTML, /VIDEO CONFERENCING/);
  assert.match(app.element('r-equipment-hint').textContent, /VIDEO CONFERENCING/);
  assert.match(app.element('s-equipment-hint').textContent, /VIDEO CONFERENCING/);
  assert.match(app.element('eq-msg').textContent, /added/);
  assert.equal(app.element('eq-name').value, '');
  assert.equal(app.element('r-name').value, 'Room in progress');
  assert.equal(app.element('s-eq').value, 'PROJECTOR');
  assert.equal(app.element('eq-submit').disabled, false);
});

test('equipment creation blocks duplicate submissions and retains the name on conflict', async () => {
  let complete;
  const waiting = new Promise(resolve => { complete = resolve; });
  const app = await setup({onRequest: (url, options) => url === '/api/equipment' && options.method === 'POST' ? waiting : undefined});
  app.element('eq-name').value = 'Camera';
  const first = app.context.createEquipment();
  await app.context.createEquipment();
  await tick();
  assert.equal(app.calls.filter(c => c.url === '/api/equipment' && c.options.method === 'POST').length, 1);
  complete({ok:false, status:409, json:async () => ({error:'That equipment already exists.'})});
  await first;
  assert.equal(app.element('eq-name').value, 'Camera');
  assert.equal(app.element('eq-submit').disabled, false);
  assert.match(app.element('eq-msg').textContent, /already exists/);
});

test('saved equipment remains successful and selectable if catalog refresh fails', async () => {
  let saved = false;
  const app = await setup({onRequest: (url, options) => {
    if (url !== '/api/equipment') return;
    if (options.method === 'POST') {
      saved = true;
      return {ok:true, status:201, json:async () => ({id:'camera', name:'CAMERA'})};
    }
    if (saved) return {ok:false, status:500, json:async () => ({error:'Unavailable'})};
  }});
  app.element('eq-name').value = 'Camera';
  await app.context.createEquipment();
  assert.match(app.element('equipment-options').innerHTML, /CAMERA/);
  assert.match(app.element('eq-msg').textContent, /added.*Reload equipment/);
  assert.equal(app.element('eq-name').value, '');
  assert.equal(app.element('equipment-retry').hidden, false);
});

test('staff cannot see or submit equipment creation', async () => {
  const app = await setup({roles:['STAFF']});
  assert.equal(app.element('equipment-admin').hidden, true);
  app.element('eq-name').value = 'Camera';
  await app.context.createEquipment();
  assert.equal(app.calls.filter(c => c.url === '/api/equipment' && c.options.method === 'POST').length, 0);
});

test('stale catalog responses cannot overwrite a newly created equipment suggestion', async () => {
  let complete;
  let gets = 0;
  const waiting = new Promise(resolve => { complete = resolve; });
  const app = await setup({onRequest: (url, options) => {
    if (url !== '/api/equipment') return;
    if (options.method === 'POST') return {ok:true, status:201, json:async () => ({id:'camera', name:'CAMERA'})};
    gets++;
    if (gets === 2) return waiting;
    return {ok:true, status:200, json:async () => gets > 2 ? [{id:'camera', name:'CAMERA'}] : []};
  }});
  const old = app.context.loadEquipmentCatalog();
  app.element('eq-name').value = 'Camera';
  await app.context.createEquipment();
  complete({ok:true, status:200, json:async () => []});
  await old;
  assert.match(app.element('equipment-options').innerHTML, /CAMERA/);
});

test('staff opening room search sees equipment added since the initial catalog load', async () => {
  let gets = 0;
  const app = await setup({roles:['STAFF'], onRequest: (url, options) => {
    if (url === '/api/equipment' && options.method !== 'POST') {
      gets++;
      return {ok:true, status:200, json:async () => gets === 1 ? [] : [{id:'camera', name:'CAMERA'}]};
    }
  }});
  assert.doesNotMatch(app.element('equipment-options').innerHTML, /CAMERA/);
  app.context.activateTab('search');
  await tick();
  assert.match(app.element('equipment-options').innerHTML, /CAMERA/);
  assert.match(app.element('s-equipment-hint').textContent, /CAMERA/);
  assert.equal(app.element('equipment-admin').hidden, true);
});
