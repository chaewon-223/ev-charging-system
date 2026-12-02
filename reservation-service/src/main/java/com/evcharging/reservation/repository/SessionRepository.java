package com.evcharging.reservation.repository;

import com.evcharging.reservation.domain.UserSession;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SessionRepository extends JpaRepository<UserSession, String> {
    @Modifying
    @Query("delete from UserSession s where s.expiresAt <= :now")
    int deleteExpired(@Param("now") Instant now);
}
