package com.evcharging.reservation.dto;

public record AdminUserResponse(Integer userId, String username, String userName, long noShowCount) {
}
