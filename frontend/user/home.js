// 홈: 오늘 요약과 메뉴

async function refreshHome() {
  const [quota, reservations, waitings, sessions, current] = await Promise.all([
    api('/api/reservations/quota'),
    api('/api/reservations'),
    api('/api/reservations/waiting-list'),
    api('/api/charging-sessions').catch(() => null),
    api('/api/charging-sessions/current').catch(() => null),
  ]);
  renderChargeBox(current);
  // 패널티: 미방문 횟수 + 차량 미이동 경고 횟수
  const noShows = reservations.filter((r) => r.reservation_status === 'NO_SHOW').length;
  const warnings = sessions ? sessions.filter((s) => s.has_warning).length : '?';
  el('sum-penalty').replaceChildren(
    createElement('span', '', `미방문 ${noShows}회`),
    createElement('span', '', `차량 미이동 ${warnings}회`),
  );
  el('sum-quota').textContent = `${quota.remaining_reservations}/${quota.max_daily_reservations}회`;
  // 좁은 칸에서 어색하게 끊기지 않게 종류별로 한 줄씩
  el('sum-quota-detail').replaceChildren(
    createElement('span', '', `급속 ${formatMinutes(quota.remaining_fast_minutes)} 남음`),
    createElement('span', '', `완속 ${formatMinutes(quota.remaining_slow_minutes)} 남음`),
  );
  el('sum-waiting').textContent = `${waitings.filter((w) => w.waiting_status === 'WAITING').length}건`;

  const now = new Date();
  const next = reservations
    .filter((r) => ['CONFIRMED', 'CHECKED_IN', 'IN_PROGRESS'].includes(r.reservation_status) && new Date(r.end_time) > now)
    .sort((a, b) => new Date(a.start_time) - new Date(b.start_time))[0];
  const box = el('next-reservation');
  box.className = next ? 'next-text' : 'empty';
  box.textContent = next ? `${slotLabel(next)} · ${RESERVATION_LABELS[next.reservation_status]}` : '오늘 남은 예약이 없어요.';
  // 시작 1시간 전부터는 충전 화면으로 바로 가는 버튼
  el('next-go').hidden = !next || new Date(next.start_time) - now > 3600000;
}

/** 충전 중이거나 차를 빼야 할 때 홈 위쪽에 보여 준다 */
function renderChargeBox(s) {
  el('charge-box').hidden = !s;
  if (!s) return;
  const labels = { CHARGING: '충전 중', COMPLETED: '충전 완료 · 차량을 이동해 주세요', OVERSTAYED: '⚠ 차량 미이동' };
  el('charge-box').classList.toggle('danger', s.charging_status === 'OVERSTAYED');
  el('charge-box-title').textContent = `${labels[s.charging_status]} ${s.battery_level}% · ${formatWon(s.charge_cost)}`;
  el('charge-box-time').textContent = s.charging_status === 'CHARGING'
    ? `${chargingElapsed(s)} 경과 · ${remaining(s.estimated_completion_at) || '곧 완료'}`
    : `이동 마감 ${formatTime(s.move_deadline_at)}`;
  el('charge-box-bar').style.width = `${s.battery_level}%`;
}

document.addEventListener('notices', (event) => {
  el('sum-notices').textContent = `${event.detail.unread_count}개`;
});

(async () => {
  el('today').textContent = `오늘 ${formatDate(new Date())}`;
  await loadChargerNames().catch(() => { /* 이름 대신 번호로 표시 */ });
  const me = await startPage(refreshHome);
  if (me) el('greeting').textContent = `안녕하세요, ${me.user_name}님`;
})();
