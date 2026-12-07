// 충전기 예약: 충전소(지도·목록·필터·즐겨찾기) → 충전기 → 오늘 시간 선택 → 예약 / 다른 충전기 예약 / 대기 신청
// 대기는 '같은 충전소의 같은 종류 충전기'가 모두 찼을 때만 가능하다.

let openCharger = null;
let selectedSlot = null;
let favorites = new Set();
let allStations = [];
const filters = { type: 'ALL', availableOnly: false, favoritesOnly: false };
const stationCards = new Map(); // station_id → { card, open() }

async function refreshQuota() {
  const quota = await api('/api/reservations/quota');
  el('quota').textContent = `오늘 남은 예약 ${quota.remaining_reservations} / ${quota.max_daily_reservations}회`;
}

/* ---- 시간 선택 ---- */
async function openSlots(charger) {
  openCharger = charger;
  el('slot-title').textContent = `${chargerNames.get(charger.charger_id)} (${chargerTypeLabel(charger)} ${charger.price_per_kwh}원/kWh)`;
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
    const slots = await api(`/api/reservations/availability?charger_id=${charger.charger_id}`);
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

// 칸을 눌렀을 때 할 일: book(이 충전기 예약) / other(비어 있는 같은 종류 충전기 예약) / wait(대기) / null(불가)
function slotAction(slot) {
  if (slot.slot_status === 'AVAILABLE' && !slot.has_my_reservation) return 'book';
  if (slot.slot_status === 'RESERVED' && slot.alternative_charger_id && !slot.has_my_reservation) return 'other';
  if (slot.can_wait) return 'wait';
  return null;
}

function slotText(slot) {
  if (slot.slot_status === 'MINE') return '내 예약';
  if (slot.has_my_reservation) return '이 시간 내 예약 있음';
  if (slot.is_waiting) return '대기 중';
  if (slot.slot_status === 'AVAILABLE') return '예약 가능';
  if (slot.alternative_charger_id) return `${slot.alternative_charger_name} 비어 있음`;
  return slot.waiting_count > 0 ? `모두 찼음 · 대기 ${slot.waiting_count}명` : '모두 찼음 · 대기 가능';
}

function createSlotButton(slot) {
  const action = slotAction(slot);
  const cls = { other: 'slot other', wait: 'slot reserved' }[action] || 'slot';
  const button = createElement('button', cls);
  button.type = 'button';
  button.disabled = !action;
  button.setAttribute('aria-pressed', 'false');
  button.append(createElement('span', '', formatTime(slot.start_time)), createElement('small', '', slotText(slot)));
  button.addEventListener('click', () => {
    el('slot-list').querySelectorAll('.slot').forEach((other) => other.setAttribute('aria-pressed', String(other === button)));
    selectedSlot = slot;
    el('slot-confirm').textContent = {
      book: '예약하기', other: `${slot.alternative_charger_name}(으)로 예약`, wait: '대기 신청',
    }[action];
    el('slot-confirm').disabled = false;
  });
  return button;
}

async function confirmSlot() {
  const action = slotAction(selectedSlot);
  el('slot-confirm').disabled = true;
  showMessage(el('slot-message'), '');
  try {
    const chargerId = action === 'other' ? selectedSlot.alternative_charger_id : openCharger.charger_id;
    const saved = await apiPost(action === 'wait' ? '/api/reservations/waiting-list' : '/api/reservations', {
      charger_id: chargerId, start_time: selectedSlot.start_time,
    });
    el('slot-dialog').close();
    showMessage(el('message'), action === 'wait'
      ? `${waitingLabel(saved)} 대기 ${saved.waiting_position}번으로 신청됐어요. 같은 종류 충전기 중 하나라도 비면 자동으로 배정돼요.`
      : `${slotLabel(saved)} 예약이 완료됐어요. '내 예약'에서 확인할 수 있어요.`);
  } catch (error) {
    showMessage(el('slot-message'), error.message);
    await loadSlots();
  }
  await refreshQuota().catch(() => { /* 다음 주기에 갱신 */ });
}

/* ---- 고장 신고 ---- */
function openReport(charger) {
  el('report-title').textContent = `${chargerNames.get(charger.charger_id)} 고장 신고`;
  el('report-form').reset();
  el('report-form').dataset.chargerId = charger.charger_id;
  showMessage(el('report-message'), '');
  el('report-dialog').showModal();
}

async function submitReport(event) {
  event.preventDefault();
  const form = event.target;
  const button = form.querySelector('button[type="submit"]');
  button.disabled = true;
  try {
    const data = Object.fromEntries(new FormData(form));
    await apiPost('/api/charger-reports', {
      charger_id: Number(form.dataset.chargerId), report_type: data.report_type, message: data.message,
    });
    el('report-dialog').close();
    showMessage(el('message'), '신고가 접수됐어요. 관리자가 확인하면 알림으로 알려드릴게요.');
  } catch (error) {
    showMessage(el('report-message'), error.message);
  }
  button.disabled = false;
}

/* ---- 즐겨찾기 ---- */
async function toggleFavorite(stationId, button) {
  button.disabled = true;
  try {
    const on = favorites.has(stationId);
    const list = await api(`/api/reservations/favorites/${stationId}`, { method: on ? 'DELETE' : 'PUT' });
    favorites = new Set(list);
    renderStations();
  } catch (error) {
    showMessage(el('message'), error.message);
    button.disabled = false;
  }
}

/* ---- 충전소 목록 ---- */
function createChargerItem(charger) {
  const item = createElement('li', 'charger-item');
  const book = createElement('button', 'button primary', '시간 선택');
  book.type = 'button';
  book.disabled = charger.charger_status === 'MAINTENANCE';
  book.addEventListener('click', () => openSlots(charger));
  const report = createElement('button', 'button ghost', '신고');
  report.type = 'button';
  report.title = '고장·케이블 손상·주차 방해 신고';
  report.addEventListener('click', () => openReport(charger));
  item.append(
    createElement('span', 'charger-name', charger.charger_name),
    createElement('span', 'charger-type', `${chargerTypeLabel(charger)} · ${charger.price_per_kwh}원/kWh`),
    createStatusBadge(charger.charger_status),
    book,
    report,
  );
  return item;
}

function visibleChargers(chargers) {
  return chargers.filter((c) => (filters.type === 'ALL' || c.charger_type === filters.type)
    && (!filters.availableOnly || c.charger_status === 'AVAILABLE'));
}

function createStationCard({ station, chargers }, wasOpen) {
  const shown = visibleChargers(chargers);
  const card = createElement('li', 'station-card');
  const head = createElement('div', 'station-head');
  const button = createElement('button', 'station-button');
  button.type = 'button';
  button.setAttribute('aria-expanded', 'false');
  const fast = chargers.filter((c) => c.charger_type === 'FAST');
  const slow = chargers.filter((c) => c.charger_type !== 'FAST');
  const free = (list) => list.filter((c) => c.charger_status === 'AVAILABLE').length;
  button.append(
    createElement('span', 'station-name', station.station_name),
    createElement('span', 'station-address', station.station_address),
    createElement('span', 'station-count',
      `급속 ${free(fast)}/${fast.length} · 완속 ${free(slow)}/${slow.length} 이용 가능 · 눌러서 충전기 보기`),
  );
  const tools = createElement('div', 'station-tools');
  const isFavorite = favorites.has(station.station_id);
  const star = createElement('button', isFavorite ? 'icon-button on' : 'icon-button', isFavorite ? '★' : '☆');
  star.type = 'button';
  star.setAttribute('aria-label', isFavorite ? '즐겨찾기 해제' : '즐겨찾기');
  star.setAttribute('aria-pressed', String(isFavorite));
  star.addEventListener('click', () => toggleFavorite(station.station_id, star));
  tools.appendChild(star);
  if (station.latitude != null) {
    // 카카오맵 길찾기 (이름의 쉼표는 주소 형식을 깨므로 뺀다)
    const route = createElement('a', 'button ghost', '길찾기');
    route.href = `https://map.kakao.com/link/to/${encodeURIComponent(station.station_name.replaceAll(',', ' '))},${station.latitude},${station.longitude}`;
    route.target = '_blank';
    route.rel = 'noopener noreferrer';
    tools.appendChild(route);
  }
  head.append(button, tools);
  const chargerList = createElement('ul', 'charger-list');
  chargerList.append(...(shown.length ? shown.map(createChargerItem)
    : [createElement('li', 'charger-item empty', '조건에 맞는 충전기가 없어요.')]));
  const setOpen = (open) => {
    chargerList.hidden = !open;
    button.setAttribute('aria-expanded', String(open));
  };
  setOpen(Boolean(wasOpen));
  button.addEventListener('click', () => setOpen(chargerList.hidden));
  card.append(head, chargerList);
  stationCards.set(station.station_id, { card, open: () => setOpen(true), isOpen: () => !chargerList.hidden });
  return card;
}

/** 필터·즐겨찾기를 적용해 다시 그린다 (펼쳐 둔 충전소는 그대로) */
function renderStations() {
  const opened = new Set([...stationCards].filter(([, v]) => v.isOpen()).map(([id]) => id));
  const list = allStations
    .filter((s) => !filters.favoritesOnly || favorites.has(s.station.station_id))
    .filter((s) => visibleChargers(s.chargers).length > 0 || (!filters.availableOnly && filters.type === 'ALL'))
    .sort((a, b) => Number(favorites.has(b.station.station_id)) - Number(favorites.has(a.station.station_id)));
  stationCards.clear();
  el('station-list').replaceChildren(...(list.length ? list.map((s) => createStationCard(s, opened.has(s.station.station_id)))
    : [createElement('li', 'station-card empty-card', filters.favoritesOnly ? '즐겨찾기한 충전소가 없어요. ☆를 눌러 추가하세요.' : '조건에 맞는 충전소가 없어요.')]));
}

function setupFilters() {
  try {
    Object.assign(filters, JSON.parse(localStorage.getItem('stationFilters') || '{}'));
  } catch { /* 저장소를 못 써도 기본값으로 */ }
  el('filter-type').value = filters.type;
  el('filter-available').checked = filters.availableOnly;
  el('filter-favorite').checked = filters.favoritesOnly;
  const apply = () => {
    filters.type = el('filter-type').value;
    filters.availableOnly = el('filter-available').checked;
    filters.favoritesOnly = el('filter-favorite').checked;
    try { localStorage.setItem('stationFilters', JSON.stringify(filters)); } catch { /* 무시 */ }
    renderStations();
  };
  ['filter-type', 'filter-available', 'filter-favorite'].forEach((id) => el(id).addEventListener('change', apply));
}

/* ---- 지도 (오픈스트리트맵). 인터넷이 없어 지도를 못 불러와도 목록은 그대로 쓸 수 있다 ---- */
function renderMap(stations) {
  const located = stations.filter(({ station }) => station.latitude != null && station.longitude != null);
  if (!window.L || located.length === 0) return;
  el('map').hidden = false;
  el('map-hint').hidden = false;
  const map = L.map('map', { scrollWheelZoom: false });
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
  }).addTo(map);
  const bounds = [];
  located.forEach(({ station }) => {
    const point = [station.latitude, station.longitude];
    bounds.push(point);
    const free = station.available_chargers > 0;
    const marker = L.circleMarker(point, {
      radius: 12, weight: 3, color: '#ffffff', fillColor: free ? '#1a7f5a' : '#a12626', fillOpacity: 0.95,
    }).addTo(map);
    // textContent로 만든 요소를 넘겨 이름에 HTML이 있어도 안전하게
    const label = createElement('span', '', `${station.station_name} · ${station.available_chargers}/${station.total_chargers}`);
    marker.bindTooltip(label, { permanent: true, direction: 'top', offset: [0, -12] });
    marker.on('click', () => {
      const entry = stationCards.get(station.station_id);
      if (!entry) return;
      entry.open();
      entry.card.scrollIntoView({ behavior: 'smooth', block: 'start' });
    });
  });
  map.fitBounds(bounds, { padding: [40, 40], maxZoom: 15 });
}

(async () => {
  el('today').textContent = `오늘 ${formatDate(new Date())}`;
  el('slot-close').addEventListener('click', () => el('slot-dialog').close());
  el('slot-confirm').addEventListener('click', confirmSlot);
  el('report-close').addEventListener('click', () => el('report-dialog').close());
  el('report-form').addEventListener('submit', submitReport);
  setupFilters();
  const me = await startPage(refreshQuota);
  if (!me) return;
  try {
    const [stations, favs] = await Promise.all([
      loadChargerNames(),
      api('/api/reservations/favorites').catch(() => []),
    ]);
    allStations = stations;
    favorites = new Set(favs);
    const fast = stations.flatMap((s) => s.chargers).find((c) => c.charger_type === 'FAST');
    const slow = stations.flatMap((s) => s.chargers).find((c) => c.charger_type !== 'FAST');
    el('price-info').textContent = [fast && `급속 ${fast.price_per_kwh}원/kWh`, slow && `완속 ${slow.price_per_kwh}원/kWh`]
      .filter(Boolean).join(' · ');
    renderStations();
    try {
      renderMap(stations);
    } catch {
      el('map').hidden = true; // 지도는 보조 기능이라 실패해도 넘어간다
      el('map-hint').hidden = true;
    }
  } catch (error) {
    showMessage(el('message'), `충전소를 불러오지 못했어요: ${error.message}`);
  }
})();
