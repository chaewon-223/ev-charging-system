// 충전기 예약: 충전소 → 충전기 → 오늘 시간 선택 → 예약 또는 대기 신청

let openCharger = null;
let selectedSlot = null;

async function refreshQuota() {
  const quota = await api('/api/reservations/quota');
  el('quota').textContent = `오늘 남은 예약 ${quota.remaining_reservations} / ${quota.max_daily_reservations}회`;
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
    const saved = await apiPost(isWaiting ? '/api/reservations/waiting-list' : '/api/reservations', {
      charger_id: openCharger.charger_id, start_time: selectedSlot.start_time,
    });
    el('slot-dialog').close();
    showMessage(el('message'), isWaiting
      ? `${slotLabel(saved)} 대기 ${saved.waiting_position}번으로 신청됐어요. '내 예약'에서 확인할 수 있어요.`
      : `${slotLabel(saved)} 예약이 완료됐어요. '내 예약'에서 확인할 수 있어요.`);
  } catch (error) {
    showMessage(el('slot-message'), error.message);
    await loadSlots();
  }
  await refreshQuota().catch(() => { /* 다음 주기에 갱신 */ });
}

/* ---- 충전소 ---- */
function createChargerItem(charger) {
  const item = createElement('li', 'charger-item');
  const button = createElement('button', 'button primary', '시간 선택');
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

const stationCards = new Map(); // station_id → { card, open() }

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

function createStationCard({ station, chargers }) {
  const card = createElement('li', 'station-card');
  const button = createElement('button', 'station-button');
  button.type = 'button';
  button.setAttribute('aria-expanded', 'false');
  button.append(
    createElement('span', 'station-name', station.station_name),
    createElement('span', 'station-address', station.station_address),
    createElement('span', 'station-count', `이용 가능 ${station.available_chargers} / 전체 ${station.total_chargers} · 눌러서 충전기 보기`),
  );
  const chargerList = createElement('ul', 'charger-list');
  chargerList.hidden = true;
  chargerList.append(...chargers.map(createChargerItem));
  const setOpen = (open) => {
    chargerList.hidden = !open;
    button.setAttribute('aria-expanded', String(open));
  };
  button.addEventListener('click', () => setOpen(chargerList.hidden));
  card.append(button, chargerList);
  stationCards.set(station.station_id, { card, open: () => setOpen(true) });
  return card;
}

(async () => {
  el('today').textContent = `오늘 ${formatDate(new Date())}`;
  el('slot-close').addEventListener('click', () => el('slot-dialog').close());
  el('slot-confirm').addEventListener('click', confirmSlot);
  const me = await startPage(refreshQuota);
  if (!me) return;
  try {
    const stations = await loadChargerNames();
    el('station-list').replaceChildren(...stations.map(createStationCard));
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
