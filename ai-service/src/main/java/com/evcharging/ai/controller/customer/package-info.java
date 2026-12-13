/**
 * 고객 AI 도우미 컨트롤러 자리 (팀원 담당).
 *
 * <ul>
 *   <li>주소는 {@code /api/ai/...} 로 만든다. 손님 nginx가 로그인 확인 후 {@code X-User-Id} 헤더를 넣어 준다
 *       ({@code @RequestHeader("X-User-Id") Integer userId}).</li>
 *   <li>Gemma 호출: {@link com.evcharging.ai.client.GemmaClient#chat(String, String, double, int)}.
 *       연결이 안 되면 AI_UNAVAILABLE(503)이 나므로 화면에서 안내만 한다.</li>
 *   <li>빈 충전기·요금·남은 예약 시간 등은 손님이 쓰는 공개 API(charger-service {@code /api/stations},
 *       reservation-service {@code /api/reservations/...})를 이 서비스에서 불러 모아 AI에 넘긴다.
 *       숫자는 코드가 정하고 AI는 설명·추천만 하게 하면 틀린 숫자가 나오지 않는다
 *       (관리자 쪽 {@code service/admin/AdminAnalysisService} 참고).</li>
 *   <li>서비스 코드는 {@code service/customer}, 요청·응답은 {@code dto/customer} 아래에 둔다.</li>
 * </ul>
 */
package com.evcharging.ai.controller.customer;
