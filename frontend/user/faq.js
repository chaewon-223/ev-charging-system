// 도움말(FAQ): 글은 faq.html에 있고, 시간·요금 숫자만 서버 설정값으로 채운다.
// 정책 값은 환경변수라 시연 모드에서 바뀌므로 화면에 숫자를 직접 쓰지 않는다.

/** 600 → "10분", 45 → "45초", 32400 → "9시간" */
function formatSeconds(sec) {
  if (sec < 60) return `${sec}초`;
  if (sec % 60 !== 0) return `${Math.floor(sec / 60)}분 ${sec % 60}초`;
  return formatMinutes(sec / 60);
}

const FORMATS = {
  sec: formatSeconds,
  min: formatMinutes,
  won: (v) => formatWon(v),
  num: (v) => String(v),
};

function fillPolicy(policy) {
  document.querySelectorAll('[data-p]').forEach((node) => {
    const value = policy[node.dataset.p];
    if (value == null) return; // 못 받은 값은 '-'로 둔다
    node.textContent = FORMATS[node.dataset.unit](value);
  });
}

(async () => {
  const me = await startPage();
  if (!me) return;
  // 예약 규칙(reservation-service)과 충전 규칙(charger-service)을 합친다. 하나가 꺼져도 나머지는 채운다.
  const [booking, charging] = await Promise.all([
    api('/api/reservations/policy').catch(() => null),
    fetchApi('/api/chargers/policy').catch(() => null),
  ]);
  fillPolicy({ ...booking, ...charging });
  if (!booking || !charging) {
    showMessage(el('message'), '일부 설정값을 불러오지 못했어요. 숫자 대신 -로 보이는 곳이 있어요.');
  }
})();
