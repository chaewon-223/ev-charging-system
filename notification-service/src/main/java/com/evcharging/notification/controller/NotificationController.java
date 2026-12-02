package com.evcharging.notification.controller;

import com.evcharging.notification.dto.*;
import com.evcharging.notification.exception.ApiException;
import com.evcharging.notification.service.NotificationService;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class NotificationController {
    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping("/api/notifications")
    public ApiResponse<NotificationListResponse> list(@RequestParam("user_id") Integer userId) {
        return ApiResponse.ok("알림을 조회했습니다.", service.list(userId));
    }

    @PostMapping("/api/notifications/{notificationId}/read")
    public ApiResponse<NotificationResponse> read(@PathVariable("notificationId") Integer notificationId,
                                                  @RequestBody UserRequest request) {
        return ApiResponse.ok("알림을 읽음 처리했습니다.", service.markRead(notificationId, requireUser(request)));
    }

    @PostMapping("/api/notifications/read-all")
    public ApiResponse<Map<String, Integer>> readAll(@RequestBody UserRequest request) {
        return ApiResponse.ok("모든 알림을 읽음 처리했습니다.",
                Map.of("updated_count", service.markAllRead(requireUser(request))));
    }

    /** 서비스끼리만 호출한다. 손님 화면(nginx)에는 연결하지 않는다. */
    @PostMapping("/internal/notifications")
    public ResponseEntity<ApiResponse<NotificationResponse>> create(@RequestBody NotificationRequest request) {
        NotificationService.Created created = service.create(request);
        return ResponseEntity.status(created.isNew() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(ApiResponse.ok(created.isNew() ? "알림이 생성되었습니다." : "이미 받은 알림입니다.",
                        created.notification()));
    }

    private Integer requireUser(UserRequest request) {
        if (request.userId() == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT", "user_id 를 입력하세요.");
        }
        return request.userId();
    }
}
