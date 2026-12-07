package com.evcharging.reservation.service;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** 즐겨찾는 충전소 (회원별). 단순 목록이라 JDBC로 바로 다룬다. */
@Service
public class FavoriteService {
    private final JdbcTemplate jdbc;

    public FavoriteService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Integer> list(Integer userId) {
        return jdbc.queryForList("select station_id from user_favorites where user_id = ? order by created_at",
                Integer.class, userId);
    }

    public List<Integer> add(Integer userId, Integer stationId) {
        jdbc.update("insert ignore into user_favorites (user_id, station_id) values (?, ?)", userId, stationId);
        return list(userId);
    }

    public List<Integer> remove(Integer userId, Integer stationId) {
        jdbc.update("delete from user_favorites where user_id = ? and station_id = ?", userId, stationId);
        return list(userId);
    }
}
