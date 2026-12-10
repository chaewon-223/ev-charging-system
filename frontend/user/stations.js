// 충전기 예약: 충전소(지도·목록·필터·즐겨찾기) → 충전기 → 오늘 시간 선택 → 예약 / 다른 충전기 예약 / 대기 신청
// 대기는 '같은 충전소의 같은 종류 충전기'가 모두 찼을 때만 가능하다.

let openCharger = null;
let selectedSlot = null;
let currentSlots = [];
let policy = null;
let quota = null;
let favorites = new Set();
let allStations = [];
const filters = { type: 'ALL', availableOnly: false, favoritesOnly: false };
const stationCards = new Map(); // station_id → { card, open() }

async function refreshQuota() {
  quota = await api('/api/reservations/quota');
  el('quota').textContent = `오늘 남은 예약 ${quota.remaining_reservations}/${quota.max_daily_reservations}회 · 급속 ${formatMinutes(quota.remaining_fast_minutes)} · 완속 ${formatMinutes(quota.remaining_slow_minutes)}`;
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
  el('duration-box').hidden = true;
  el('slot-confirm').textContent = '예약하기';
  el('slot-confirm').disabled = true;
  try {
    const slots = await api(`/api/reservations/availability?charger_id=${charger.charger_id}`);
    if (charger !== openCharger) return;
    if (slots.length === 0) {
      el('slot-list').replaceChildren(createElement('span', 'empty', '오늘 남은 예약 시간이 없어요.'));
      return;
    }
    currentSlots = slots;
    el('slot-list').replaceChildren(...groupSlots(slots));
  } catch (error) {
    el('slot-list').replaceChildren();
    showMessage(el('slot-message'), error.message, 'error');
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

/** 한국 시각의 시(0~23) */
function slotHour(slot) {
  return Number(new Date(slot.start_time).toLocaleString('en-US', { timeZone: 'Asia/Seoul', hour: '2-digit', hourCycle: 'h23' }));
}

const SLOT_PERIODS = [['오전', 0, 12], ['오후', 12, 18], ['저녁', 18, 24]];

/** 칸을 오전·오후·저녁으로 나누고, 그 안에서 한 시간을 한 줄로 묶는다 (30분 칸이면 한 줄에 2개, 15분이면 4개) */
function groupSlots(slots) {
  return SLOT_PERIODS.map(([name, from, to]) => {
    const inPeriod = slots.filter((s) => slotHour(s) >= from && slotHour(s) < to);
    if (inPeriod.length === 0) return null;
    const free = inPeriod.filter((s) => slotAction(s) === 'book').length;
    const section = createElement('section', 'slot-period');
    section.appendChild(createElement('h3', 'slot-period-title', `${name} · 예약 가능 ${free}칸`));
    const hours = [...new Set(inPeriod.map(slotHour))];
    hours.forEach((hour) => {
      const row = createElement('div', 'slot-row');
      const cells = createElement('div', 'slot-cells');
      cells.append(...inPeriod.filter((s) => slotHour(s) === hour).map(createSlotButton));
      row.append(createElement('span', 'slot-hour', `${hour}시`), cells);
      section.appendChild(row);
    });
    return section;
  }).filter(Boolean);
}

// 칸 모양: 색과 기호를 함께 써서 색만으로 구분하지 않는다
const SLOT_LOOK = { book: ['slot', '○'], other: ['slot other', '↪'], wait: ['slot reserved', '⏳'] };

function createSlotButton(slot) {
  const action = slotAction(slot);
  const [cls, mark] = SLOT_LOOK[action] || ['slot', slot.slot_status === 'MINE' ? '★' : '✕'];
  const button = createElement('button', cls);
  button.title = `${formatTime(slot.start_time)} ${slotText(slot)}`;
  button.type = 'button';
  button.disabled = !action;
  button.setAttribute('aria-pressed', 'false');
  button.append(createElement('span', 'slot-time', `${mark} ${formatTime(slot.start_time)}`), createElement('small', '', slotText(slot)));
  button.addEventListener('click', () => {
    el('slot-list').querySelectorAll('.slot').forEach((other) => other.setAttribute('aria-pressed', String(other === button)));
    selectedSlot = slot;
    showDurations(slot, action);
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
      charger_id: chargerId, start_time: selectedSlot.start_time, duration_minutes: Number(el('duration-select').value),
    });
    el('slot-dialog').close();
    showMessage(el('message'), action === 'wait'
      ? `${waitingLabel(saved)} 대기 ${saved.waiting_position}번으로 신청됐어요. 같은 종류 충전기 중 하나라도 비면 자동으로 배정돼요.`
      : `${slotLabel(saved)} 예약이 완료됐어요. '내 예약'에서 확인할 수 있어요.`, 'success');
    // 곧 시작하는 예약이면 충전 화면으로 바로 갈 수 있게 (1시간 안)
    el('go-charging').hidden = action === 'wait' || new Date(saved.start_time) - Date.now() > 3600000;
    if (!el('go-charging').hidden) el('go-charging').scrollIntoView({ behavior: 'smooth', block: 'center' });
  } catch (error) {
    showMessage(el('slot-message'), error.message, 'error');
    await loadSlots();
  }
  await refreshQuota().catch(() => { /* 다음 주기에 갱신 */ });
}

/* ---- 이용 시간 ---- */
// 고를 수 있는 이용 시간: 종류별 최대, 오늘 남은 시간, (이 충전기 예약이면) 이어서 비어 있는 칸까지
function durationLimit(slot, action) {
  const step = policy.slot_minutes;
  let limit = openCharger.charger_type === 'FAST' ? policy.max_fast_minutes : policy.max_slow_minutes;
  if (quota) {
    limit = Math.min(limit, openCharger.charger_type === 'FAST' ? quota.remaining_fast_minutes : quota.remaining_slow_minutes);
  }
  if (action === 'book') {
    // 오늘 칸 중 이어서 비어 있는 만큼. 오늘 마지막 칸까지 비어 있으면 자정 넘어서도 가능 (서버가 다시 확인)
    let free = 0;
    let reachedEnd = true;
    for (let i = currentSlots.indexOf(slot); i < currentSlots.length; i += 1) {
      const s = currentSlots[i];
      if (s.slot_status !== 'AVAILABLE' || s.has_my_reservation) { reachedEnd = false; break; }
      free += step;
    }
    if (!reachedEnd) limit = Math.min(limit, free);
  }
  return Math.floor(limit / step) * step;
}

function showDurations(slot, action) {
  const step = policy.slot_minutes;
  const limit = durationLimit(slot, action);
  const select = el('duration-select');
  const options = [];
  for (let m = step; m <= limit; m += step) options.push(m);
  select.replaceChildren(...options.map((m) => {
    const o = createElement('option', '', formatMinutes(m));
    o.value = m;
    return o;
  }));
  el('duration-box').hidden = options.length === 0;
  if (options.length === 0) {
    showMessage(el('slot-message'), '오늘 남은 이용 시간이 없어요.');
    el('slot-confirm').disabled = true;
    return;
  }
  showMessage(el('slot-message'), '');
  recommend();
}

// 지금 배터리 → 목표까지 걸리는 시간을 충전기 속도로 계산해 추천
function recommend() {
  if (!openCharger || el('duration-box').hidden) return;
  const step = policy.slot_minutes;
  const now = Math.min(95, Math.max(0, Number(el('calc-now').value) || 0));
  const target = Math.min(100, Math.max(now + 5, Number(el('calc-target').value) || 80));
  const minutes = Math.ceil(((target - now) / 100) * (openCharger.full_charge_seconds / 60));
  const wanted = Math.max(step, Math.ceil(minutes / step) * step);
  const select = el('duration-select');
  const max = Number(select.options[select.options.length - 1].value);
  select.value = String(Math.min(wanted, max));
  el('calc-result').textContent = wanted > max
    ? `약 ${minutes}분 필요 → 지금은 최대 ${max}분 (충전 중 연장 가능)`
    : `약 ${minutes}분 필요 → ${wanted}분 추천`;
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
    showMessage(el('message'), '신고가 접수됐어요. 관리자가 확인하면 알림으로 알려드릴게요.', 'success');
  } catch (error) {
    showMessage(el('report-message'), error.message, 'error');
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
    showMessage(el('message'), error.message, 'error');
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
  const report = createElement('button', 'link-button', '고장 신고');
  report.type = 'button';
  report.title = '고장·케이블 손상·주차 방해 신고';
  report.addEventListener('click', () => openReport(charger));
  const actions = createElement('span', 'charger-actions');
  actions.append(report, book);
  item.append(
    createElement('span', 'charger-name', charger.charger_name),
    createElement('span', 'charger-type', `${chargerTypeLabel(charger)} · ${charger.price_per_kwh}원/kWh`),
    createStatusBadge(charger.charger_status),
    actions,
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
  // 지금 비어 있는 수를 칩으로 강조 (0이면 회색). 글자에도 '지금 빈 곳'을 적어 색만으로 구분하지 않는다
  const chip = (label, list) => createElement('span', free(list) > 0 ? 'chip' : 'chip none',
    `${label} ${free(list)}/${list.length}`);
  const counts = createElement('span', 'station-chips');
  counts.append(createElement('span', 'chips-label', '지금 빈 곳'), chip('급속', fast), chip('완속', slow));
  const title = createElement('span', 'station-title');
  title.append(createElement('span', 'station-name', station.station_name), createElement('span', 'chevron', '▾'));
  button.append(title, createElement('span', 'station-address', station.station_address), counts);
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

/** 충전기 상태를 다시 읽어, 바뀌었을 때만 목록을 다시 그린다 (펼친 충전소·필터는 그대로) */
async function refreshStations() {
  if (allStations.length === 0) return; // 처음 불러오기 전
  const fresh = await loadChargerNames();
  if (JSON.stringify(fresh) === JSON.stringify(allStations)) return;
  allStations = fresh;
  renderStations();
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
  el('calc-now').addEventListener('input', recommend);
  el('calc-target').addEventListener('input', recommend);
  el('report-form').addEventListener('submit', submitReport);
  setupFilters();
  const me = await startPage(() => Promise.all([refreshQuota(), refreshStations()]));
  if (!me) return;
  try {
    const [stations, favs, rules] = await Promise.all([
      loadChargerNames(),
      api('/api/reservations/favorites').catch(() => []),
      api('/api/reservations/policy'),
    ]);
    policy = rules;
    el('extend-minutes').textContent = formatMinutes(policy.slot_minutes); // 연장 단위 = 예약 칸 (시연 모드면 짧아진다)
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
    showMessage(el('message'), `충전소를 불러오지 못했어요: ${error.message}`, 'error');
  }
})();
