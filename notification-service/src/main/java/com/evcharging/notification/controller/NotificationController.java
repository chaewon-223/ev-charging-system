package com.evcharging.notification.controller;

import com.evcharging.notification.dto.*;
import com.evcharging.notification.service.NotificationService;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class NotificationController {
    private static final String USER_HEADER = "X-User-Id";
    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    /** 사용자는 nginx가 로그인 확인 후 넣어 주는 X-User-Id 로만 정한다. */
    @GetMapping("/api/notifications")
    public ApiResponse<NotificationListResponse> list(@RequestHeader(USER_HEADER) Integer userId) {
        return ApiResponse.ok("알림을 조회했습니다.", service.list(userId));
    }

    @PostMapping("/api/notifications/{notificationId}/read")
    public ApiResponse<NotificationResponse> read(@RequestHeader(USER_HEADER) Integer userId,
                                                  @PathVariable("notificationId") Integer notificationId) {
        return ApiResponse.ok("알림을 읽음 처리했습니다.", service.markRead(notificationId, userId));
    }

    @PostMapping("/api/notifications/read-all")
    public ApiResponse<Map<String, Integer>> readAll(@RequestHeader(USER_HEADER) Integer userId) {
        return ApiResponse.ok("모든 알림을 읽음 처리했습니다.",
                Map.of("updated_count", service.markAllRead(userId)));
    }

    /** 서비스끼리만 호출한다. 손님 화면(nginx)에는 연결하지 않는다. */
    @PostMapping("/internal/notifications")
    public ResponseEntity<ApiResponse<NotificationResponse>> create(@RequestBody NotificationRequest request) {
        NotificationService.Created created = service.create(request);
        return ResponseEntity.status(created.isNew() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(ApiResponse.ok(created.isNew() ? "알림이 생성되었습니다." : "이미 받은 알림입니다.",
                        created.notification()));
    }
}
