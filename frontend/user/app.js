// 손님 화면: 사용자 선택, 충전소 조회, 오늘 예약·취소
// 규칙: JavaScript 변수는 camelCase, API JSON 키는 snake_case 그대로 사용한다.

const RESERVATION_LABELS = {
  CONFIRMED: '예약 확정',
  CHECKED_IN: '방문 확인',
  IN_PROGRESS: '이용 중',
  COMPLETED: '이용 완료',
  CANCELLED: '취소됨',
  NO_SHOW: '미방문',
};

const el = (id) => document.getElementById(id);
const chargerNames = new Map(); // charger_id → "충전소 A-01"
let userId = null;
let openCharger = null;
let selectedStart = null;

function showMessage(target, text) {
  target.textContent = text;
  target.hidden = !text;
}

function formatTime(iso) {
  return new Date(iso).toLocaleTimeString('ko-KR', { timeZone: 'Asia/Seoul', hour: '2-digit', minute: '2-digit', hour12: false });
}

function formatDate(date) {
  return new Date(date).toLocaleDateString('ko-KR', { timeZone: 'Asia/Seoul', month: 'long', day: 'numeric', weekday: 'short' });
}

function postApi(path, body) {
  return fetchApi(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
}

/* ---- 사용자 ---- */
async function loadUsers() {
  const users = await fetchApi('/api/reservations/users');
  el('user-select').replaceChildren(...users.map((user) => {
    const option = createElement('option', '', user.user_name);
    option.value = user.user_id;
    return option;
  }));
  let saved = null;
  try { saved = localStorage.getItem('userId'); } catch { /* 저장소를 못 써도 동작 */ }
  if (users.some((user) => String(user.user_id) === saved)) el('user-select').value = saved;
  userId = Number(el('user-select').value);
}

async function refreshUser() {
  const requestedId = userId;
  const [quota, reservations] = await Promise.all([
    fetchApi(`/api/reservations/quota?user_id=${requestedId}`),
    fetchApi(`/api/reservations?user_id=${requestedId}`),
  ]);
  if (requestedId !== userId) return; // 그 사이 사용자를 바꿨으면 버린다
  el('quota').textContent = `오늘 남은 예약 ${quota.remaining_reservations} / ${quota.max_daily_reservations}회`;
  renderReservations(reservations);
}

/* ---- 내 예약 ---- */
function renderReservations(reservations) {
  const list = el('my-reservations');
  if (reservations.length === 0) {
    list.replaceChildren(createElement('li', 'reservation-item empty', '예약이 없어요.'));
    return;
  }
  list.replaceChildren(...reservations.map((reservation) => {
    const item = createElement('li', 'reservation-item');
    const name = chargerNames.get(reservation.charger_id) || `충전기 ${reservation.charger_id}`;
    item.append(
      createElement('span', 'reservation-info',
        `${name} · ${formatDate(reservation.start_time)} ${formatTime(reservation.start_time)}~${formatTime(reservation.end_time)}`),
      createElement('span', `status-badge status-${reservation.reservation_status.toLowerCase()}`,
        RESERVATION_LABELS[reservation.reservation_status] || reservation.reservation_status),
    );
    if (reservation.reservation_status === 'CONFIRMED' && new Date(reservation.start_time) > new Date()) {
      const button = createElement('button', 'button', '취소');
      button.type = 'button';
      button.addEventListener('click', () => cancelReservation(reservation, button));
      item.appendChild(button);
    }
    return item;
  }));
}

async function cancelReservation(reservation, button) {
  if (!window.confirm('이 예약을 취소할까요?')) return;
  button.disabled = true;
  try {
    await postApi(`/api/reservations/${reservation.reservation_id}/cancel`, { user_id: reservation.user_id });
    showMessage(el('message'), '예약을 취소했어요.');
  } catch (error) {
    showMessage(el('message'), error.message);
  }
  await refreshUser().catch((error) => showMessage(el('message'), error.message));
}

/* ---- 시간 선택 ---- */
async function openSlots(charger) {
  openCharger = charger;
  el('slot-title').textContent = chargerNames.get(charger.charger_id);
  el('slot-list').replaceChildren(createElement('span', 'empty', '불러오는 중…'));
  showMessage(el('slot-message'), '');
  if (!el('slot-dialog').open) el('slot-dialog').showModal();
  await loadSlots();
}

async function loadSlots() {
  const charger = openCharger;
  selectedStart = null;
  el('slot-confirm').disabled = true;
  try {
    const slots = await fetchApi(`/api/reservations/availability?charger_id=${charger.charger_id}&user_id=${userId}`);
    if (charger !== openCharger) return;
    if (slots.length === 0) {
      el('slot-list').replaceChildren(createElement('span', 'empty', '오늘 남은 예약 시간이 없어요.'));
      return;
    }
    el('slot-list').replaceChildren(...slots.map(createSlotButton));
  } catch (error) {
    el('slot-list').replaceChildren();
    showMessage(el('slot-message'), error.message);
  }
}

function createSlotButton(slot) {
  const labels = { AVAILABLE: '예약 가능', RESERVED: '예약됨', MINE: '내 예약' };
  const button = createElement('button', 'slot');
  button.type = 'button';
  button.disabled = slot.slot_status !== 'AVAILABLE';
  button.setAttribute('aria-pressed', 'false');
  button.append(createElement('span', '', formatTime(slot.start_time)), createElement('small', '', labels[slot.slot_status]));
  button.addEventListener('click', () => {
    el('slot-list').querySelectorAll('.slot').forEach((other) => other.setAttribute('aria-pressed', String(other === button)));
    selectedStart = slot.start_time;
    el('slot-confirm').disabled = false;
  });
  return button;
}

async function confirmSlot() {
  el('slot-confirm').disabled = true;
  showMessage(el('slot-message'), '');
  try {
    const saved = await postApi('/api/reservations', {
      user_id: userId, charger_id: openCharger.charger_id, start_time: selectedStart,
    });
    el('slot-dialog').close();
    showMessage(el('message'), `${chargerNames.get(saved.charger_id)} ${formatTime(saved.start_time)} 예약이 완료됐어요.`);
  } catch (error) {
    showMessage(el('slot-message'), error.message);
    await loadSlots();
  }
  await refreshUser().catch((error) => showMessage(el('message'), error.message));
}

/* ---- 충전소 ---- */
function createChargerItem(charger) {
  const item = createElement('li', 'charger-item');
  const button = createElement('button', 'button primary', '예약');
  button.type = 'button';
  button.disabled = charger.charger_status === 'MAINTENANCE';
  button.addEventListener('click', () => openSlots(charger));
  item.append(
    createElement('span', 'charger-name', charger.charger_name),
    createElement('span', 'charger-type', chargerTypeLabel(charger)),
    createStatusBadge(charger.charger_status),
    button,
  );
  return item;
}

function createStationCard(station, chargers) {
  const card = createElement('li', 'station-card');
  const button = createElement('button', 'station-button');
  button.type = 'button';
  button.setAttribute('aria-expanded', 'false');
  button.append(
    createElement('span', 'station-name', station.station_name),
    createElement('span', 'station-address', station.station_address),
    createElement('span', 'station-count', `이용 가능 ${station.available_chargers} / 전체 ${station.total_chargers}`),
  );
  const chargerList = createElement('ul', 'charger-list');
  chargerList.hidden = true;
  chargerList.append(...chargers.map(createChargerItem));
  button.addEventListener('click', () => {
    chargerList.hidden = !chargerList.hidden;
    button.setAttribute('aria-expanded', String(!chargerList.hidden));
  });
  card.append(button, chargerList);
  return card;
}

async function loadStations() {
  const stations = await fetchApi('/api/stations');
  const cards = await Promise.all(stations.map(async (station) => {
    const chargers = await fetchApi(`/api/stations/${station.station_id}/chargers`);
    chargers.forEach((c) => chargerNames.set(c.charger_id, `${station.station_name} ${c.charger_name}`));
    return createStationCard(station, chargers);
  }));
  el('station-list').replaceChildren(...cards);
}

async function start() {
  el('today').textContent = `오늘 ${formatDate(new Date())}`;
  el('user-select').addEventListener('change', async () => {
    userId = Number(el('user-select').value);
    try { localStorage.setItem('userId', userId); } catch { /* 무시 */ }
    showMessage(el('message'), '');
    await refreshUser().catch((error) => showMessage(el('message'), error.message));
  });
  el('slot-close').addEventListener('click', () => el('slot-dialog').close());
  el('slot-confirm').addEventListener('click', confirmSlot);
  try {
    await loadStations();
    await loadUsers();
    await refreshUser();
  } catch (error) {
    showMessage(el('message'), `화면을 불러오지 못했어요: ${error.message}`);
  }
}

start();
