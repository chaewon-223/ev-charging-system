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
// 실패하면 error.status(HTTP 코드)와 error.code(error_code)를 담아 던진다.
async function fetchApi(path, options) {
  const response = await fetch(path, options);
  let body = null;
  try {
    body = await response.json();
  } catch {
    // 서비스가 꺼져 nginx가 HTML 오류 페이지를 준 경우
  }
  if (!response.ok || !body || !body.success) {
    const error = new Error((body && body.message) || '서버에 연결할 수 없어요. 잠시 후 다시 시도하세요.');
    error.status = response.status;
    error.code = body && body.error_code;
    throw error;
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
