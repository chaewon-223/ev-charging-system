// 손님 화면: 사용자 선택, 충전소 조회, 오늘 예약·취소, 대기
// 규칙: JavaScript 변수는 camelCase, API JSON 키는 snake_case 그대로 사용한다.

const RESERVATION_LABELS = {
  CONFIRMED: '예약 확정',
  CHECKED_IN: '방문 확인',
  IN_PROGRESS: '이용 중',
  COMPLETED: '이용 완료',
  CANCELLED: '취소됨',
  NO_SHOW: '미방문',
};

const WAITING_LABELS = {
  WAITING: '대기 중',
  ASSIGNED: '자동 배정됨',
  CANCELLED: '취소됨',
  EXPIRED: '만료됨',
};
const REFRESH_MS = 5000;

const el = (id) => document.getElementById(id);
const chargerNames = new Map(); // charger_id → "충전소 A-01"
let userId = null;
let openCharger = null;
let selectedSlot = null;
let lastRendered = '';
let previousWaitings = null; // 자동 배정을 알아채기 위한 직전 대기 상태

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
  // 알림 서비스가 멈춰도 예약 화면은 그대로 쓸 수 있게 알림만 실패를 허용한다
  const [quota, reservations, waitings, notices] = await Promise.all([
    fetchApi(`/api/reservations/quota?user_id=${requestedId}`),
    fetchApi(`/api/reservations?user_id=${requestedId}`),
    fetchApi(`/api/reservations/waiting-list?user_id=${requestedId}`),
    fetchApi(`/api/notifications?user_id=${requestedId}`).catch(() => null),
  ]);
  if (requestedId !== userId) return; // 그 사이 사용자를 바꿨으면 버린다
  notifyAssigned(waitings);
  // 바뀐 게 없으면 다시 그리지 않는다 (누르려던 버튼이 사라지지 않게)
  const minute = Math.floor(Date.now() / 60000);
  const snapshot = JSON.stringify([requestedId, minute, quota, reservations, waitings, notices]);
  if (snapshot === lastRendered) return;
  lastRendered = snapshot;
  el('quota').textContent = `오늘 남은 예약 ${quota.remaining_reservations} / ${quota.max_daily_reservations}회`;
  renderReservations(reservations);
  renderWaitings(waitings);
  renderNotices(notices);
}

/* ---- 알림 ---- */
function renderNotices(notices) {
  const list = el('notice-list');
  const count = el('notice-count');
  if (!notices) {
    count.textContent = '알림';
    el('read-all').hidden = true;
    list.replaceChildren(createElement('li', 'reservation-item empty', '알림을 불러오지 못했어요. 잠시 후 다시 확인할게요.'));
    return;
  }
  count.textContent = notices.unread_count > 0 ? `알림 ${notices.unread_count}` : '알림';
  count.classList.toggle('has-unread', notices.unread_count > 0);
  el('read-all').hidden = notices.unread_count === 0;
  if (notices.notifications.length === 0) {
    list.replaceChildren(createElement('li', 'reservation-item empty', '알림이 없어요.'));
    return;
  }
  list.replaceChildren(...notices.notifications.map((notice) => {
    const item = createElement('li', notice.is_read ? 'reservation-item notice' : 'reservation-item notice unread');
    const body = createElement('div', 'reservation-info');
    body.append(createElement('strong', '', notice.title), createElement('span', 'notice-message', notice.message));
    item.append(body, createElement('span', 'notice-time', formatTime(notice.created_at)));
    if (!notice.is_read) {
      const button = createElement('button', 'button', '읽음');
      button.type = 'button';
      button.addEventListener('click', () => readNotices(`/api/notifications/${notice.notification_id}/read`, button));
      item.appendChild(button);
    }
    return item;
  }));
}

async function readNotices(path, button) {
  button.disabled = true;
  try {
    await postApi(path, { user_id: userId });
  } catch (error) {
    showMessage(el('message'), error.message);
    button.disabled = false;
  }
  await refreshUser().catch((error) => showMessage(el('message'), error.message));
}

function notifyAssigned(waitings) {
  const assigned = waitings.find((w) => w.waiting_status === 'ASSIGNED'
    && previousWaitings && previousWaitings.get(w.waiting_id) === 'WAITING');
  previousWaitings = new Map(waitings.map((w) => [w.waiting_id, w.waiting_status]));
  if (assigned) {
    showMessage(el('message'), `대기하던 ${slotLabel(assigned)} 예약이 자동 배정됐어요!`);
  }
}

function slotLabel(item) {
  const name = chargerNames.get(item.charger_id) || `충전기 ${item.charger_id}`;
  return `${name} · ${formatDate(item.start_time)} ${formatTime(item.start_time)}~${formatTime(item.end_time)}`;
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
    item.append(
      createElement('span', 'reservation-info', slotLabel(reservation)),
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

/* ---- 내 대기 ---- */
function renderWaitings(waitings) {
  const list = el('my-waitings');
  if (waitings.length === 0) {
    list.replaceChildren(createElement('li', 'reservation-item empty', '대기 신청이 없어요.'));
    return;
  }
  list.replaceChildren(...waitings.map((waiting) => {
    const item = createElement('li', 'reservation-item');
    const isWaiting = waiting.waiting_status === 'WAITING';
    item.append(
      createElement('span', 'reservation-info', slotLabel(waiting)),
      createElement('span', `status-badge status-${waiting.waiting_status.toLowerCase()}`,
        isWaiting ? `대기 ${waiting.waiting_position}번` : WAITING_LABELS[waiting.waiting_status]),
    );
    if (isWaiting) {
      const button = createElement('button', 'button', '대기 취소');
      button.type = 'button';
      button.addEventListener('click', () => cancelWaiting(waiting, button));
      item.appendChild(button);
    }
    return item;
  }));
}

async function cancelWaiting(waiting, button) {
  if (!window.confirm('대기 신청을 취소할까요?')) return;
  button.disabled = true;
  try {
    await postApi(`/api/reservations/waiting-list/${waiting.waiting_id}/cancel`, { user_id: waiting.user_id });
    showMessage(el('message'), '대기 신청을 취소했어요.');
  } catch (error) {
    showMessage(el('message'), error.message);
  }
  button.disabled = false;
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
  selectedSlot = null;
  el('slot-confirm').textContent = '예약하기';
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

function slotText(slot) {
  if (slot.slot_status === 'MINE') return '내 예약';
  if (slot.is_waiting) return '대기 중';
  if (slot.slot_status === 'AVAILABLE') return '예약 가능';
  return slot.waiting_count > 0 ? `대기 ${slot.waiting_count}명` : '대기 가능';
}

function createSlotButton(slot) {
  const isReserved = slot.slot_status === 'RESERVED';
  const button = createElement('button', isReserved ? 'slot reserved' : 'slot');
  button.type = 'button';
  button.disabled = slot.slot_status === 'MINE' || (isReserved && slot.is_waiting);
  button.setAttribute('aria-pressed', 'false');
  button.append(createElement('span', '', formatTime(slot.start_time)), createElement('small', '', slotText(slot)));
  button.addEventListener('click', () => {
    el('slot-list').querySelectorAll('.slot').forEach((other) => other.setAttribute('aria-pressed', String(other === button)));
    selectedSlot = slot;
    el('slot-confirm').textContent = isReserved ? '대기 신청' : '예약하기';
    el('slot-confirm').disabled = false;
  });
  return button;
}

async function confirmSlot() {
  const isWaiting = selectedSlot.slot_status === 'RESERVED';
  el('slot-confirm').disabled = true;
  showMessage(el('slot-message'), '');
  try {
    const saved = await postApi(isWaiting ? '/api/reservations/waiting-list' : '/api/reservations', {
      user_id: userId, charger_id: openCharger.charger_id, start_time: selectedSlot.start_time,
    });
    el('slot-dialog').close();
    showMessage(el('message'), isWaiting
      ? `${slotLabel(saved)} 대기 ${saved.waiting_position}번으로 신청됐어요.`
      : `${slotLabel(saved)} 예약이 완료됐어요.`);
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
    previousWaitings = null;
    await refreshUser().catch((error) => showMessage(el('message'), error.message));
  });
  el('read-all').addEventListener('click', () => readNotices('/api/notifications/read-all', el('read-all')));
  el('slot-close').addEventListener('click', () => el('slot-dialog').close());
  el('slot-confirm').addEventListener('click', confirmSlot);
  try {
    await loadStations();
    await loadUsers();
    await refreshUser();
    // 다른 사람이 취소해 자동 배정되면 새로고침 없이 보이게 한다
    setInterval(() => {
      if (!document.hidden) refreshUser().catch(() => { /* 다음 주기에 다시 시도 */ });
    }, REFRESH_MS);
  } catch (error) {
    showMessage(el('message'), `화면을 불러오지 못했어요: ${error.message}`);
  }
}

start();
