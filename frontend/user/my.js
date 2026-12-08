// 내 예약·대기: 목록, 예약 취소, 대기 취소

let lastRendered = '';

/** 빈 목록 안내. link: [글자, 주소]를 주면 바로가기 버튼을 붙인다 */
function emptyItem(text, link) {
  const item = createElement('li', 'reservation-item empty', text);
  if (link) {
    const a = createElement('a', 'button primary', link[0]);
    a.href = link[1];
    item.appendChild(a);
  }
  return item;
}

function isOpenReservation(r) {
  return ['CONFIRMED', 'CHECKED_IN', 'IN_PROGRESS'].includes(r.reservation_status) && new Date(r.end_time) > new Date();
}

function renderReservations(reservations) {
  const list = el('my-reservations');
  if (reservations.length === 0) {
    list.replaceChildren(emptyItem('예약이 없어요.', ['예약하러 가기', '/user/stations.html']));
    return;
  }
  // 이용할 예약(가까운 순)을 위에, 지난·취소된 예약은 아래에 나눠 보여 준다
  const upcoming = reservations.filter(isOpenReservation)
    .sort((a, b) => new Date(a.start_time) - new Date(b.start_time));
  const past = reservations.filter((r) => !isOpenReservation(r));
  const items = [createElement('li', 'list-heading', `이용할 예약 ${upcoming.length}건`)];
  items.push(...(upcoming.length ? upcoming.map(reservationItem)
    : [emptyItem('남은 예약이 없어요.', ['예약하러 가기', '/user/stations.html'])]));
  if (past.length) {
    items.push(createElement('li', 'list-heading', `지난 예약·취소 ${past.length}건`));
    items.push(...past.map(reservationItem));
  }
  list.replaceChildren(...items);
}

function reservationItem(reservation) {
  const item = createElement('li', 'reservation-item');
  item.append(
    createElement('span', 'reservation-info', slotLabel(reservation)),
    createElement('span', `status-badge status-${reservation.reservation_status.toLowerCase()}`,
      RESERVATION_LABELS[reservation.reservation_status] || reservation.reservation_status),
  );
  if (isOpenReservation(reservation) && new Date(reservation.start_time) - new Date() < 3600000) {
    const go = createElement('a', 'button primary', '충전 화면');
    go.href = '/user/charging.html';
    item.appendChild(go);
  }
  if (reservation.reservation_status === 'CONFIRMED' && new Date(reservation.start_time) > new Date()) {
    const button = createElement('button', 'button danger-outline', '취소');
    button.type = 'button';
    button.addEventListener('click', () => cancel(`/api/reservations/${reservation.reservation_id}/cancel`,
      '이 예약을 취소할까요?', '예약을 취소했어요.', button));
    item.appendChild(button);
  }
  return item;
}

function renderWaitings(waitings) {
  const list = el('my-waitings');
  if (waitings.length === 0) {
    list.replaceChildren(emptyItem('대기 신청이 없어요. 예약이 찬 시간을 고르면 대기할 수 있어요.'));
    return;
  }
  list.replaceChildren(...waitings.map((waiting) => {
    const item = createElement('li', 'reservation-item');
    const isWaiting = waiting.waiting_status === 'WAITING';
    item.append(
      createElement('span', 'reservation-info', waitingLabel(waiting)),
      createElement('span', `status-badge status-${waiting.waiting_status.toLowerCase()}`,
        isWaiting ? `대기 ${waiting.waiting_position}번` : WAITING_LABELS[waiting.waiting_status]),
    );
    if (isWaiting) {
      const button = createElement('button', 'button danger-outline', '대기 취소');
      button.type = 'button';
      button.addEventListener('click', () => cancel(`/api/reservations/waiting-list/${waiting.waiting_id}/cancel`,
        '대기 신청을 취소할까요?', '대기 신청을 취소했어요.', button));
      item.appendChild(button);
    }
    return item;
  }));
}

const SESSION_LABELS = {
  CHARGING: '충전 중',
  COMPLETED: '이동 대기',
  OVERSTAYED: '차량 미이동',
  FINISHED: '이용 종료',
};

function renderSessions(sessions) {
  const list = el('my-sessions');
  if (!sessions) {
    list.replaceChildren(emptyItem('충전 기록을 불러오지 못했어요.'));
    return;
  }
  if (sessions.length === 0) {
    list.replaceChildren(emptyItem('충전 기록이 없어요.'));
    return;
  }
  list.replaceChildren(...sessions.map((s) => {
    const item = createElement('li', 'reservation-item');
    const name = chargerNames.get(s.charger_id) || s.charger_name;
    item.append(
      createElement('span', 'reservation-info',
        `${name} · ${formatDate(s.charging_started_at)} ${formatTime(s.charging_started_at)} · 배터리 ${s.initial_battery_level}% → ${s.battery_level}% · ${s.charged_kwh}kWh · ${formatWon(s.charge_cost)}`),
      createElement('span', `status-badge status-${s.charging_status.toLowerCase()}`, SESSION_LABELS[s.charging_status]),
    );
    if (s.has_warning) item.appendChild(createElement('span', 'status-badge status-overstayed', '미이동 경고'));
    return item;
  }));
}

const REPORT_LABELS = { BROKEN: '고장', CABLE: '케이블 손상', BLOCKED: '주차 방해', OTHER: '기타' };

function renderReports(reports) {
  const list = el('my-reports');
  if (!reports) {
    list.replaceChildren(emptyItem('신고 내역을 불러오지 못했어요.'));
    return;
  }
  if (reports.length === 0) {
    list.replaceChildren(emptyItem('신고한 내역이 없어요. 충전기에 문제가 있으면 [예약하기]에서 신고할 수 있어요.'));
    return;
  }
  list.replaceChildren(...reports.map((r) => {
    const item = createElement('li', 'reservation-item');
    item.append(
      createElement('span', 'reservation-info',
        `${chargerNames.get(r.charger_id) || r.charger_name} · ${REPORT_LABELS[r.report_type]}${r.message ? ` · ${r.message}` : ''} · ${formatDate(r.created_at)} ${formatTime(r.created_at)}`),
      createElement('span', `status-badge status-${r.report_status === 'OPEN' ? 'waiting' : 'finished'}`,
        r.report_status === 'OPEN' ? '확인 중' : '처리 완료'),
    );
    return item;
  }));
}

async function cancel(path, question, done, button) {
  if (!(await askConfirm(question, '네, 취소할게요'))) return;
  button.disabled = true;
  try {
    await apiPost(path);
    showMessage(el('message'), done, 'success');
  } catch (error) {
    showMessage(el('message'), error.message, 'error');
    button.disabled = false;
  }
  await refreshMine().catch((error) => showMessage(el('message'), error.message, 'error'));
}

async function refreshMine() {
  const [reservations, waitings, sessions, reports] = await Promise.all([
    api('/api/reservations'),
    api('/api/reservations/waiting-list'),
    api('/api/charging-sessions').catch(() => null),
    api('/api/charger-reports').catch(() => null),
  ]);
  // 바뀐 게 없으면 다시 그리지 않는다 (누르려던 버튼이 사라지지 않게). 분이 바뀌면 취소 버튼을 다시 계산한다.
  const snapshot = JSON.stringify([Math.floor(Date.now() / 60000), reservations, waitings, sessions, reports]);
  if (snapshot === lastRendered) return;
  lastRendered = snapshot;
  renderReservations(reservations);
  renderWaitings(waitings);
  renderSessions(sessions);
  renderReports(reports);
}

(async () => {
  await loadChargerNames().catch(() => { /* 이름 대신 번호로 표시 */ });
  await startPage(refreshMine);
})();
