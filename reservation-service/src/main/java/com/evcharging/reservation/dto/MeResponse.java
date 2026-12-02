package com.evcharging.reservation.dto;

import com.evcharging.reservation.domain.User;

public record MeResponse(Integer userId, String username, String userName) {
    public static MeResponse of(User u) {
        return new MeResponse(u.getUserId(), u.getLoginId(), u.getUserName());
    }
}
