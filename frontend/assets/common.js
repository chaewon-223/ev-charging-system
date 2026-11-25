// 공통 함수

const STATUS_LABELS = {
  AVAILABLE: '이용 가능',
  RESERVED: '예약됨',
  CHARGING: '충전 중',
  COMPLETED: '이동 대기',
  OVERSTAYED: '차량 미이동',
  MAINTENANCE: '점검 중',
};

// API 호출 공통 함수: {"success": true, "data": ...} 형식에서 data만 꺼낸다.
async function fetchApi(path, options) {
  const response = await fetch(path, options);
  const body = await response.json();
  if (!response.ok || !body.success) {
    throw new Error(body.message || '요청에 실패했어요.');
  }
  return body.data;
}

function createElement(tag, className, text) {
  const el = document.createElement(tag);
  if (className) el.className = className;
  if (text !== undefined) el.textContent = text;  // textContent 사용: 값에 HTML이 있어도 안전
  return el;
}

function chargerTypeLabel(charger) {
  return charger.charger_type === 'FAST' ? '급속' : '완속';
}

function createStatusBadge(status) {
  return createElement('span', `status-badge status-${status.toLowerCase()}`, STATUS_LABELS[status] || status);
}
