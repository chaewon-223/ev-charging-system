// 내 예약·대기: 목록, 예약 취소, 대기 취소

let lastRendered = '';

function emptyItem(text) {
  return createElement('li', 'reservation-item empty', text);
}

function renderReservations(reservations) {
  const list = el('my-reservations');
  if (reservations.length === 0) {
    list.replaceChildren(emptyItem('예약이 없어요. 상단의 [예약하기]에서 예약해 보세요.'));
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
      button.addEventListener('click', () => cancel(`/api/reservations/${reservation.reservation_id}/cancel`,
        '이 예약을 취소할까요?', '예약을 취소했어요.', button));
      item.appendChild(button);
    }
    return item;
  }));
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
      createElement('span', 'reservation-info', slotLabel(waiting)),
      createElement('span', `status-badge status-${waiting.waiting_status.toLowerCase()}`,
        isWaiting ? `대기 ${waiting.waiting_position}번` : WAITING_LABELS[waiting.waiting_status]),
    );
    if (isWaiting) {
      const button = createElement('button', 'button', '대기 취소');
      button.type = 'button';
      button.addEventListener('click', () => cancel(`/api/reservations/waiting-list/${waiting.waiting_id}/cancel`,
        '대기 신청을 취소할까요?', '대기 신청을 취소했어요.', button));
      item.appendChild(button);
    }
    return item;
  }));
}

async function cancel(path, question, done, button) {
  if (!(await askConfirm(question, '네, 취소할게요'))) return;
  button.disabled = true;
  try {
    await apiPost(path);
    showMessage(el('message'), done);
  } catch (error) {
    showMessage(el('message'), error.message);
    button.disabled = false;
  }
  await refreshMine().catch((error) => showMessage(el('message'), error.message));
}

async function refreshMine() {
  const [reservations, waitings] = await Promise.all([
    api('/api/reservations'),
    api('/api/reservations/waiting-list'),
  ]);
  // 바뀐 게 없으면 다시 그리지 않는다 (누르려던 버튼이 사라지지 않게). 분이 바뀌면 취소 버튼을 다시 계산한다.
  const snapshot = JSON.stringify([Math.floor(Date.now() / 60000), reservations, waitings]);
  if (snapshot === lastRendered) return;
  lastRendered = snapshot;
  renderReservations(reservations);
  renderWaitings(waitings);
}

(async () => {
  await loadChargerNames().catch(() => { /* 이름 대신 번호로 표시 */ });
  await startPage(refreshMine);
})();
