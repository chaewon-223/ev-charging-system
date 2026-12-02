// 홈: 오늘 요약과 메뉴

async function refreshHome() {
  const [quota, reservations, waitings, sessions] = await Promise.all([
    api('/api/reservations/quota'),
    api('/api/reservations'),
    api('/api/reservations/waiting-list'),
    api('/api/charging-sessions').catch(() => null),
  ]);
  // 패널티: 미방문 횟수 + 차량 미이동 경고 횟수
  const noShows = reservations.filter((r) => r.reservation_status === 'NO_SHOW').length;
  const warnings = sessions ? sessions.filter((s) => s.has_warning).length : '?';
  el('sum-penalty').textContent = `미방문 ${noShows} · 미이동 ${warnings}`;
  el('sum-quota').textContent = `${quota.remaining_reservations} / ${quota.max_daily_reservations}회`;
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

document.addEventListener('notices', (event) => {
  el('sum-notices').textContent = `${event.detail.unread_count}개`;
});

(async () => {
  el('today').textContent = `오늘 ${formatDate(new Date())}`;
  await loadChargerNames().catch(() => { /* 이름 대신 번호로 표시 */ });
  const me = await startPage(refreshHome);
  if (me) el('greeting').textContent = `안녕하세요, ${me.user_name}님`;
})();
