package com.evcharging.reservation.dto;

import com.evcharging.reservation.domain.User;

public record UserResponse(Integer userId, String userName) {
    public static UserResponse of(User u) {
        return new UserResponse(u.getUserId(), u.getUserName());
    }
}
