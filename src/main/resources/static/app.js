const $ = id => document.getElementById(id);

function activateTab(tab) {
  document.querySelectorAll('nav button').forEach(b => b.classList.remove('active'));
  document.querySelectorAll('.tab').forEach(t => t.classList.remove('active'));
  document.querySelector(`nav button[data-tab="${tab}"]`).classList.add('active');
  $(tab).classList.add('active');
  if (tab === 'customers') loadCustomers();
  if (tab === 'classrooms') { loadClassrooms(); loadEquipmentCatalog(); }
  if (tab === 'search') loadEquipmentCatalog();
  if (tab === 'schedule') scopeChanged();
  if (tab === 'accounts' && isAdmin()) loadStaffAccounts();
  document.querySelectorAll('nav button').forEach(button => {
    button.setAttribute('aria-current', button.dataset.tab === tab ? 'page' : 'false');
  });
}
document.querySelectorAll('nav button').forEach(btn =>
  btn.addEventListener('click', () => activateTab(btn.dataset.tab)));

function show(id, text, ok) {
  const el = $(id);
  el.textContent = text;
  el.className = 'msg ' + (ok ? 'ok' : 'err');
  el.setAttribute('role', ok ? 'status' : 'alert');
  if (!ok) el.focus();
}
function hide(id) { $(id).className = 'msg'; }

let csrfPromise;
async function csrfToken() {
  if (!csrfPromise) {
    csrfPromise = fetch('/api/auth/csrf').then(response => {
      if (!response.ok) throw new Error('Could not prepare a secure request. Reload and try again.');
      return response.json();
    }).catch(error => { csrfPromise = null; throw error; });
  }
  return csrfPromise;
}

async function logout() {
  try {
    const csrf = await csrfToken();
    const form = $('logout-form');
    const input = $('logout-csrf');
    input.name = csrf.parameterName;
    input.value = csrf.token;
    form.submit();
  } catch (error) { show('session-msg', error.message, false); }
}

async function api(url, options = {}) {
  const headers = {'Content-Type':'application/json', ...options.headers};
  if (!['GET', 'HEAD', 'OPTIONS'].includes((options.method || 'GET').toUpperCase())) {
    const csrf = await csrfToken();
    headers[csrf.headerName] = csrf.token;
  }
  const res = await fetch(url, {...options, headers});
  // An expired session can fail CSRF validation before authentication is checked.
  const expired = res.status === 401 || (res.status === 403
    && (await fetch('/api/auth/me')).status === 401);
  if (expired) {
    window.location.assign('/login');
    throw new Error('Your session has ended. Please sign in again.');
  }
  if (!res.ok) {
    let msg = res.statusText;
    try { const body = await res.json(); if (body.error) msg = body.error; } catch (_) {}
    throw new Error(msg);
  }
  if (res.status === 204) return null;
  return res.json();
}
const stockholmParts = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Europe/Stockholm', year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23'
});
function localParts(instant) {
  const parts = Object.fromEntries(stockholmParts.formatToParts(new Date(instant))
    .filter(part => part.type !== 'literal').map(part => [part.type, part.value]));
  return `${parts.year}-${parts.month}-${parts.day}T${parts.hour}:${parts.minute}`;
}
function iso(localValue) {
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(localValue)) {
    throw new Error('Enter a valid date and time in Europe/Stockholm.');
  }
  const nominal = Date.parse(localValue + ':00Z');
  if (!Number.isFinite(nominal) || new Date(nominal).toISOString().slice(0, 16) !== localValue) {
    throw new Error('Enter a valid calendar date and time.');
  }
  // Probe both sides of any nearby clock change to find every valid offset.
  const offsets = new Set([-36, 0, 36].map(hours => {
    const sample = nominal + hours * 3600000;
    return Date.parse(localParts(sample) + ':00Z') - sample;
  }));
  const candidates = [...offsets].map(offset => nominal - offset)
    .filter(instant => localParts(instant) === localValue);
  if (!candidates.length) throw new Error('That time does not exist in Europe/Stockholm because the clocks change. Choose another time.');
  if (candidates.length > 1) throw new Error('That time occurs twice in Europe/Stockholm because the clocks change. Choose another time.');
  return new Date(candidates[0]).toISOString();
}

function requireFutureBookingStart(startsAt) {
  if (Date.parse(startsAt) < Date.now()) {
    throw new Error('Choose a start time that is not in the past (Europe/Stockholm).');
  }
}

/* ---------- Equipment catalog ---------- */
let equipmentCatalog = [];
let equipmentCatalogVersion = 0;
function renderEquipmentCatalog() {
  const names = equipmentCatalog.map(item => item.name).sort((a, b) => a.localeCompare(b));
  $('equipment-options').innerHTML = names.map(name => `<option value="${esc(name)}"></option>`).join('');
  const hint = names.length ? 'Available: ' + names.join(', ') + '. Separate multiple items with commas.'
    : 'No equipment registered. Leave this field empty.';
  $('r-equipment-hint').textContent = hint;
  $('s-equipment-hint').textContent = hint;
}
async function loadEquipmentCatalog() {
  const version = ++equipmentCatalogVersion;
  $('equipment-retry').hidden = true;
  try {
    const items = await api('/api/equipment');
    if (version !== equipmentCatalogVersion) return false;
    equipmentCatalog = items;
    renderEquipmentCatalog();
    return true;
  } catch (_) {
    if (version !== equipmentCatalogVersion) return false;
    $('r-equipment-hint').textContent = 'Equipment list unavailable. Use Reload equipment list to retry.';
    $('s-equipment-hint').textContent = $('r-equipment-hint').textContent;
    $('equipment-retry').hidden = false;
    return false;
  }
}
async function createEquipment() {
  if (!isAdmin() || $('eq-submit').disabled || !$('equipment-form').reportValidity()) return;
  $('eq-submit').disabled = true;
  hide('eq-msg');
  try {
    const created = await api('/api/equipment', {method:'POST', body:JSON.stringify({name:$('eq-name').value.trim()})});
    ++equipmentCatalogVersion;
    equipmentCatalog = [...equipmentCatalog.filter(item => item.id !== created.id), created];
    renderEquipmentCatalog();
    $('eq-name').value = '';
    const refreshed = await loadEquipmentCatalog();
    show('eq-msg', `Equipment ${created.name} added. ` + (refreshed
      ? 'Assign it to a classroom to make it available for bookings.'
      : 'Use Reload equipment list to refresh suggestions.'), true);
  } catch (error) { show('eq-msg', error.message, false); }
  finally { $('eq-submit').disabled = false; }
}

/* ---------- Customers ---------- */
let customerListVersion = 0;
let returnToBooking = false;
async function loadCustomers() {
  const version = ++customerListVersion;
  $('c-list').innerHTML = tableMessage(5, 'Loading customers…');
  try {
    const rows = numberCustomers(await api('/api/customers'));
    window.customerRows = rows;
    if (version !== customerListVersion) return;
    $('c-list').innerHTML = rows.length
      ? rows.map((c, i) => `<tr><td>${c.displayNumber}</td><td>${esc(c.name)}</td><td>${esc(c.email)}</td><td><span class="badge">${esc(c.type)}</span></td><td>${isAdmin() ? `<div class="actions"><button type="button" onclick="editCustomer(${i})">Edit</button><button type="button" class="delete" onclick="deleteCustomer('${esc(c.id)}')">Delete</button></div>` : ''}</td></tr>`).join('')
      : tableMessage(5, 'No customers yet. Register your first customer above.');
  } catch (e) {
    if (version !== customerListVersion) return;
    $('c-list').innerHTML = tableMessage(5, 'Customers could not be loaded. Open this tab again to retry.');
    show('c-msg', e.message, false);
  }
}
async function registerCustomer() {
  if ($('c-submit').disabled || !$('customer-form').reportValidity()) return;
  hide('c-msg');
  $('c-submit').disabled = true;
  try {
    const id = $('c-id').value;
    const customer = await api('/api/customers' + (id ? '/' + encodeURIComponent(id) : ''), { method:id ? 'PUT' : 'POST', body: JSON.stringify({
      type: $('c-type').value, name: $('c-name').value.trim(), email: $('c-email').value.trim() }) });
    resetCustomerForm();
    show('c-msg', id ? 'Customer updated.' : 'Customer registered.', true);
    await loadCustomers();
    if (returnToBooking) {
      returnToBooking = false;
      activateTab('search');
      if (searchedCriteria && $('b-room-id').value) {
        await loadBookingCustomers(customer.id);
        $('b-name').focus();
      }
    }
  } catch (e) { show('c-msg', e.message, false); }
  finally { $('c-submit').disabled = false; }
}
function editCustomer(index) {
  const customer = (window.customerRows || [])[index];
  if (!customer) return;
  $('c-id').value = customer.id;
  $('c-type').value = customer.type;
  $('c-name').value = customer.name;
  $('c-email').value = customer.email;
  $('c-heading').textContent = 'Edit customer';
  $('c-submit').textContent = 'Save changes';
  $('c-cancel').hidden = false;
  $('c-name').focus();
}
function resetCustomerForm() {
  $('c-id').value = '';
  $('c-type').value = 'INDIVIDUAL';
  $('c-name').value = ''; $('c-email').value = '';
  $('c-heading').textContent = 'Register customer';
  $('c-submit').textContent = 'Register';
  $('c-cancel').hidden = true;
}
async function deleteCustomer(id) {
  if (!confirm('Delete this customer? Customers with bookings cannot be deleted.')) return;
  try {
    await api('/api/customers/' + encodeURIComponent(id), {method:'DELETE'});
    if ($('c-id').value === id) resetCustomerForm();
    show('c-msg', 'Customer deleted.', true);
    await loadCustomers();
  } catch (error) { show('c-msg', error.message, false); }
}

/* ---------- Classrooms ---------- */
let classroomOptions = [];
let classroomListVersion = 0;
const deletingRooms = new Set();
async function loadClassrooms() {
  const version = ++classroomListVersion;
  $('r-list').innerHTML = tableMessage(6, 'Loading classrooms…');
  try {
    const rows = await api('/api/classrooms');
    if (version !== classroomListVersion) return;
    classroomOptions = numberDirectory(rows);
    renderClassrooms();
  } catch (e) {
    if (version !== classroomListVersion) return;
    $('r-list').innerHTML = tableMessage(6, 'Classrooms could not be loaded. Open this tab again to retry.');
    show('r-msg', e.message, false);
  }
}
function renderClassrooms() {
  $('r-list').innerHTML = classroomOptions.length
    ? classroomOptions.map((r, i) => `<tr><td>${r.displayNumber}</td><td>${esc(r.name)}</td><td>${r.seatingCapacity}</td>
        <td>${r.accessible ? 'Yes' : 'No'}</td>
        <td>${r.equipment.map(e => esc(e.name)).join(', ')}</td>
        <td><div class="actions">
        <button type="button" onclick="bookClassroom(${i})" aria-label="Book ${esc(r.name)}">Book</button>
        ${isAdmin() ? `<button type="button" onclick="editClassroom(${i})" aria-label="Edit ${esc(r.name)}">Edit</button>
        <button type="button" class="delete" onclick="deleteClassroom('${esc(r.id)}')"
          aria-label="Delete ${esc(r.name)}" ${deletingRooms.has(r.id) ? 'disabled' : ''}>Delete</button>` : ''}
        </div></td></tr>`).join('')
    : tableMessage(6, 'No classrooms yet. Create one above.');
}
function editClassroom(index) {
  if ($('r-submit').disabled) return;
  const room = classroomOptions[index];
  if (!room) return;
  $('r-id').value = room.id;
  $('r-name').value = room.name;
  $('r-cap').value = room.seatingCapacity;
  $('r-eq').value = room.equipment.map(e => e.name).join(', ');
  $('r-acc').value = String(room.accessible);
  $('r-heading').textContent = 'Edit classroom';
  $('r-submit').textContent = 'Save changes';
  $('r-cancel').hidden = false;
  hide('r-msg');
  $('r-name').focus();
}
function resetClassroomForm() {
  $('r-id').value = '';
  $('r-name').value = '';
  $('r-cap').value = '20';
  $('r-eq').value = '';
  $('r-acc').value = 'false';
  $('r-heading').textContent = 'Create classroom';
  $('r-submit').textContent = 'Create';
  $('r-cancel').hidden = true;
}
async function createClassroom() {
  if ($('r-submit').disabled || !$('classroom-form').reportValidity()) return;
  hide('r-msg');
  const id = $('r-id').value;
  $('r-submit').disabled = true;
  $('r-cancel').disabled = true;
  try {
    await api('/api/classrooms' + (id ? '/' + encodeURIComponent(id) : ''), {
      method: id ? 'PUT' : 'POST', body: JSON.stringify({
        name: $('r-name').value.trim(), seatingCapacity: Number($('r-cap').value),
        equipment: splitList($('r-eq').value), accessible: $('r-acc').value === 'true' }) });
    resetClassroomForm();
    invalidateRoomSearch();
    show('r-msg', id ? 'Classroom updated.' : 'Classroom created.', true);
    await loadClassrooms();
  } catch (e) { show('r-msg', e.message, false); }
  finally { $('r-submit').disabled = false; $('r-cancel').disabled = false; }
}
async function deleteClassroom(id) {
  if (deletingRooms.has(id)) return;
  deletingRooms.add(id);
  renderClassrooms();
  hide('r-msg');
  try {
    await api('/api/classrooms/' + encodeURIComponent(id), { method:'DELETE' });
    if ($('r-id').value === id) resetClassroomForm();
    invalidateRoomSearch();
    show('r-msg', 'Classroom deleted.', true);
    await loadClassrooms();
  } catch (e) { show('r-msg', e.message, false); }
  finally { deletingRooms.delete(id); renderClassrooms(); }
}

/* ---------- Search & Book ---------- */
let searchResults = [];
let searchedCriteria = null;
let targetRoom = null;
let bookingInFlight = false;
let searchVersion = 0;
let customerVersion = 0;
let bookingCustomers = [];

function cancelRoomBooking() {
  customerVersion++;
  $('book-card').style.display = 'none';
  $('b-room-id').value = '';
  $('b-submit').disabled = true;
}
function invalidateRoomSearch() {
  searchVersion++;
  $('s-submit').disabled = false;
  searchResults = [];
  searchedCriteria = null;
  cancelRoomBooking();
  $('s-list').innerHTML = '<tr><td colspan="6" class="muted">Run a search to see results.</td></tr>';
}
$('search-form').addEventListener('input', invalidateRoomSearch);
$('search-form').addEventListener('change', invalidateRoomSearch);

function startRoomBooking(room = null) {
  targetRoom = room;
  invalidateRoomSearch();
  hide('s-msg');
  hide('booking-confirmation');
  $('booking-next').hidden = true;
  $('s-target').textContent = room ? 'Check availability for classroom ' + numberedLabel(room) + '.' : '';
  $('s-any-room').hidden = !room;
  // Start with the room's capacity so a small room is not excluded by the default.
  if (room) $('s-cap').value = room.seatingCapacity;
  activateTab('search');
  $('s-start').focus();
}
function bookClassroom(index) {
  const room = classroomOptions[index];
  if (room) startRoomBooking(room);
}

async function searchRooms() {
  if (!$('search-form').reportValidity()) return;
  hide('s-msg');
  invalidateRoomSearch();
  const version = searchVersion;
  try {
    const criteria = {
      minCapacity: Number($('s-cap').value),
      accessible: $('s-acc').value === 'true',
      equipment: splitList($('s-eq').value),
      startsAt: iso($('s-start').value),
      endsAt: iso($('s-end').value)
    };
    requireFutureBookingStart(criteria.startsAt);
    if (criteria.startsAt >= criteria.endsAt) {
      throw new Error('Choose an end time after the start time.');
    }
    $('s-submit').disabled = true;
    const params = new URLSearchParams({
      minCapacity: criteria.minCapacity,
      accessible: criteria.accessible,
      startsAt: criteria.startsAt,
      endsAt: criteria.endsAt
    });
    if (criteria.equipment.length) params.set('equipment', criteria.equipment.join(','));
    $('s-list').innerHTML = tableMessage(6, 'Checking availability…');
    const [available, directory] = await Promise.all([
      api('/api/rooms/search?' + params), api('/api/classrooms')
    ]);
    if (version !== searchVersion) return;
    const numberedRooms = numberDirectory(directory);
    const rooms = available.map(room => ({...room,
      displayNumber: numberedRooms.find(entry => entry.id === room.id)?.displayNumber}));
    searchResults = targetRoom ? rooms.filter(r => r.id === targetRoom.id) : rooms;
    searchedCriteria = criteria;
    $('s-list').innerHTML = searchResults.length
      ? searchResults.map((r, i) => `<tr><td>${r.displayNumber ?? "—"}</td><td>${esc(r.name)}</td><td>${r.seatingCapacity}</td>
          <td>${r.accessible ? 'Yes' : 'No'}</td><td>${r.equipment.map(esc).join(', ')}</td>
          <td><button class="action" style="margin:0;padding:.35rem .8rem" onclick="pickRoom(${i})">Book</button></td></tr>`).join('')
      : '<tr><td colspan="6" class="muted">No available rooms for those dates and requirements. Try another time or room.</td></tr>';
  } catch (e) {
    if (version === searchVersion) {
      $('s-list').innerHTML = tableMessage(6, 'Search could not be completed. Check your inputs and try again.');
      show('s-msg', e.message, false);
    }
  } finally { if (version === searchVersion) $('s-submit').disabled = false; }
}
function pickRoom(index) {
  const room = searchResults[index];
  if (!room || !searchedCriteria || bookingInFlight) return;
  $('book-card').style.display = 'block';
  $('b-room-id').value = room.id;
  $('b-room').textContent = numberedLabel(room);
  $('b-slot').textContent = fmt(searchedCriteria.startsAt) + ' – ' + fmt(searchedCriteria.endsAt);
  hide('b-msg');
  loadBookingCustomers();
  $('book-card').scrollIntoView({behavior: 'smooth', block: 'start'});
  $('b-name').focus();
}
function registerForBooking() {
  returnToBooking = true;
  activateTab('customers');
  $('c-name').focus();
}
async function loadBookingCustomers(preferredCustomer) {
  const version = ++customerVersion;
  const previousCustomer = preferredCustomer || $('b-customer').value;
  $('b-submit').disabled = true;
  $('b-customer').innerHTML = '<option value="">Loading customers…</option>';
  try {
    const customers = await api('/api/customers');
    if (version !== customerVersion) return;
    bookingCustomers = numberCustomers(customers);
    $('b-customer').innerHTML = customers.length
      ? bookingCustomers.map(c => `<option value="${esc(c.id)}">${esc(numberedLabel(c))} (${esc(c.email)})</option>`).join('')
      : '<option value="">No customers — register one in Customers first</option>';
    if (customers.some(c => c.id === previousCustomer)) $('b-customer').value = previousCustomer;
    $('b-submit').disabled = !customers.length || bookingInFlight;
    if (!customers.length) show('b-msg', 'Register a customer below to continue with this room and time.', false);
  } catch (e) {
    if (version === customerVersion) show('b-msg', e.message, false);
  }
}
async function createBooking() {
  if (bookingInFlight || !$('booking-form').reportValidity()) return;
  const room = searchResults.find(r => r.id === $('b-room-id').value);
  if (!room || !searchedCriteria) {
    show('b-msg', 'Search for availability and select a room first.', false);
    return;
  }
  hide('b-msg');
  hide('booking-confirmation');
  $('booking-next').hidden = true;
  const customerId = $('b-customer').value;
  const customer = bookingCustomers.find(c => c.id === customerId);
  const comments = $('b-comments').value.trim();
  bookingInFlight = true;
  $('b-submit').disabled = true;
  try {
    // Recheck because the selected start may have passed while filling in the form.
    requireFutureBookingStart(searchedCriteria.startsAt);
    const booking = await api('/api/bookings', { method:'POST', body: JSON.stringify({
      ...searchedCriteria,
      customerId,
      classroomId: room.id,
      bookingUserName: $('b-name').value.trim(),
      bookingUserEmail: $('b-email').value.trim(),
      comments
    })});
    show('booking-confirmation', 'Booking confirmed\nClassroom nr: ' + numberedLabel(room)
      + '\nCustomer nr: ' + (customer ? numberedLabel(customer) + ' (' + customer.email + ')' : 'Selected customer')
      + '\nStart: ' + fmt(booking.startsAt) + '\nEnd: ' + fmt(booking.endsAt)
      + '\nTimezone: Europe/Stockholm' + (comments ? '\nComments: ' + comments : ''), true);
    $('booking-next').hidden = false;
    $('booking-confirmation').focus();
    invalidateRoomSearch();
    $('booking-confirmation').scrollIntoView({behavior: 'smooth', block: 'center'});
  } catch (e) { show('b-msg', e.message, false); }
  finally {
    bookingInFlight = false;
    $('b-submit').disabled = !$('b-room-id').value || !$('b-customer').value;
  }
}

/* ---------- Schedule ---------- */
let scheduleVersion = 0;
let scheduleLookups = {classrooms: [], customers: []};
async function scopeChanged() {
  const version = ++scheduleVersion;
  const scope = $('sc-scope').value;
  hide('sc-msg');
  $('sc-id-wrap').style.display = scope === 'all' ? 'none' : 'block';
  $('sc-id-label').textContent = scope === 'classroom' ? 'Classroom' : 'Customer';
  $('sc-load').disabled = true;
  $('sc-id').disabled = true;
  $('sc-list').innerHTML = tableMessage(5, 'Loading schedule choices…');
  try {
    const [classrooms, customers] = await Promise.all([api('/api/classrooms'), api('/api/customers')]);
    if (version !== scheduleVersion) return;
    scheduleLookups = {classrooms: numberDirectory(classrooms), customers: numberCustomers(customers)};
    if (scope !== 'all') {
      const options = scope === 'classroom' ? scheduleLookups.classrooms : scheduleLookups.customers;
      const previous = $('sc-id').value;
      $('sc-id').innerHTML = options.length
        ? options.map(item => `<option value="${esc(item.id)}">${esc(numberedLabel(item))}${scope === 'customer' ? ' (' + esc(item.email) + ')' : ''}</option>`).join('')
        : '<option value="">No ' + (scope === 'classroom' ? 'classrooms' : 'customers') + ' available</option>';
      if (options.some(item => item.id === previous)) $('sc-id').value = previous;
      $('sc-id').disabled = !options.length;
      if (!options.length) {
        $('sc-list').innerHTML = tableMessage(5, 'No ' + (scope === 'classroom' ? 'classrooms' : 'customers') + ' available for this schedule.');
        return;
      }
    }
    await loadSchedule();
  } catch (e) {
    if (version === scheduleVersion) {
      $('sc-list').innerHTML = tableMessage(5, 'Schedule choices could not be loaded. Select Load to retry.');
      show('sc-msg', e.message, false);
      $('sc-load').disabled = false;
    }
  }
}
async function loadSchedule() {
  const version = ++scheduleVersion;
  hide('sc-msg');
  const scope = $('sc-scope').value;
  if (scope !== 'all' && !$('sc-id').value) return;
  $('sc-load').disabled = true;
  $('sc-list').innerHTML = tableMessage(5, 'Loading bookings…');
  try {
    let url = '/api/bookings/upcoming?scope=' + scope;
    if (scope !== 'all') url += '&id=' + encodeURIComponent($('sc-id').value);
    const rows = await api(url);
    if (version !== scheduleVersion) return;
    const roomName = id => numberedLabel(scheduleLookups.classrooms.find(room => room.id === id), 'Unavailable classroom');
    const customerName = id => numberedLabel(scheduleLookups.customers.find(customer => customer.id === id), 'Unavailable customer');
    $('sc-list').innerHTML = rows.length
      ? rows.map(b => `<tr><td>${esc(fmt(b.startsAt))}</td><td>${esc(fmt(b.endsAt))}</td>
          <td>${esc(roomName(b.classroomId))}</td><td>${esc(customerName(b.customerId))}</td><td>${esc(b.comments)}</td></tr>`).join('')
      : tableMessage(5, 'No upcoming bookings.');
  } catch (e) {
    if (version === scheduleVersion) {
      $('sc-list').innerHTML = tableMessage(5, 'Bookings could not be loaded. Select Load to retry.');
      show('sc-msg', e.message, false);
    }
  } finally { if (version === scheduleVersion) $('sc-load').disabled = false; }
}

/* ---------- helpers ---------- */
// Display numbers refer to the current complete directory, never a filtered result's position.
// UUIDs remain the values submitted to the API.
function numberDirectory(entries) {
  return [...entries].sort((a, b) => a.name.localeCompare(b.name, 'sv-SE', {numeric:true})
    || a.id.localeCompare(b.id)).map((entry, index) => ({...entry, displayNumber: index + 1}));
}
// Customer numbers come from PostgreSQL and never depend on list position or name.
function numberCustomers(entries) {
  return entries.map(entry => ({...entry, displayNumber: entry.customerNumber}))
    .sort((a, b) => a.displayNumber - b.displayNumber);
}
function numberedLabel(entry, fallback = 'Unavailable') {
  return entry ? `${entry.displayNumber ?? '—'} — ${entry.name}` : fallback;
}

function esc(v) { return String(v ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])); }
function splitList(v) { return v.split(',').map(s => s.trim()).filter(Boolean); }
function fmt(v) { return v ? new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Europe/Stockholm', year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23'
}).format(new Date(v)) : ''; }
function tableMessage(columns, message) {
  return `<tr><td colspan="${columns}" class="muted">${esc(message)}</td></tr>`;
}

let currentAccount = null;
function isAdmin() {
  return currentAccount?.roles?.includes('ADMIN') === true;
}

/* ---------- administrator-managed staff accounts ---------- */
let staffAccounts = [];
let accountBeingReset = null;

async function loadStaffAccounts() {
  if (!isAdmin()) return;
  $('account-list').innerHTML = tableMessage(5, 'Loading staff accounts…');
  try {
    staffAccounts = await api('/api/admin/accounts');
    $('account-list').innerHTML = staffAccounts.length
      ? staffAccounts.map((account, index) => `<tr>
          <td>${esc(account.username)}</td><td><span class="badge">${esc(account.role)}</span></td>
          <td>${account.enabled ? 'Enabled' : 'Disabled'}</td><td>${esc(formatAccountDate(account.createdAt))}</td>
          <td><div class="actions">
            <button type="button" onclick="beginAccountPasswordReset(${index})">Reset password</button>
            <button type="button" class="${account.enabled ? 'delete' : ''}" onclick="toggleAccountEnabled(${index})">${account.enabled ? 'Disable' : 'Enable'}</button>
          </div></td></tr>`).join('')
      : tableMessage(5, 'No staff accounts found.');
  } catch (error) {
    $('account-list').innerHTML = tableMessage(5, 'Staff accounts could not be loaded. Select Refresh to retry.');
    show('account-list-msg', error.message, false);
  }
}

async function createAccount() {
  const form = $('account-create-form');
  const submit = $('account-create-submit');
  if (submit.disabled || !form.reportValidity()) return;
  hide('account-create-msg');
  submit.disabled = true;
  try {
    await api('/api/admin/accounts', {method:'POST', body:JSON.stringify({
      username:$('account-email').value.trim(), password:$('account-password').value,
      role:$('account-role').value
    })});
    form.reset();
    show('account-create-msg', 'Staff account created.', true);
    await loadStaffAccounts();
  } catch (error) { show('account-create-msg', error.message, false); }
  finally { submit.disabled = false; }
}

function beginAccountPasswordReset(index) {
  const account = staffAccounts[index];
  if (!account) return;
  accountBeingReset = account.username;
  $('account-reset-name').textContent = account.username;
  $('account-reset-panel').hidden = false;
  $('account-reset-form').reset();
  hide('account-reset-msg');
  $('account-reset-password').focus();
}

function cancelAccountPasswordReset() {
  accountBeingReset = null;
  $('account-reset-panel').hidden = true;
  $('account-reset-form').reset();
  hide('account-reset-msg');
}

async function resetAccountPassword() {
  const form = $('account-reset-form');
  const submit = $('account-reset-submit');
  if (!accountBeingReset || submit.disabled || !form.reportValidity()) return;
  submit.disabled = true;
  hide('account-reset-msg');
  try {
    await api('/api/admin/accounts/' + encodeURIComponent(accountBeingReset) + '/password', {
      method:'PUT', body:JSON.stringify({password:$('account-reset-password').value})
    });
    form.reset();
    accountBeingReset = null;
    await loadStaffAccounts();
    show('account-reset-msg', 'Password updated. The account’s active sessions were revoked.', true);
  } catch (error) { show('account-reset-msg', error.message, false); }
  finally { submit.disabled = false; }
}

async function toggleAccountEnabled(index) {
  const account = staffAccounts[index];
  if (!account) return;
  hide('account-list-msg');
  try {
    await api('/api/admin/accounts/' + encodeURIComponent(account.username) + '/enabled', {
      method:'PATCH', body:JSON.stringify({enabled:!account.enabled})
    });
    await loadStaffAccounts();
    show('account-list-msg', account.enabled
      ? 'Account disabled and active sessions revoked.' : 'Account enabled.', true);
  } catch (error) { show('account-list-msg', error.message, false); }
}

function formatAccountDate(value) {
  return value ? new Intl.DateTimeFormat(undefined, {dateStyle:'medium', timeStyle:'short'}).format(new Date(value)) : '';
}

async function initialize() {
  try {
    currentAccount = await api('/api/auth/me');
    $('classroom-admin').hidden = !isAdmin();
    $('equipment-admin').hidden = !isAdmin();
    $('accounts-tab').hidden = !isAdmin();
    await Promise.all([loadCustomers(), loadEquipmentCatalog()]);
  } catch (error) {
    $('classroom-admin').hidden = true;
    $('equipment-admin').hidden = true;
    show('session-msg', error.message, false);
  }
}
initialize();
