package com.evcharging.reservation.repository;

import com.evcharging.reservation.domain.User;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Integer> {
    Optional<User> findByLoginId(String loginId);

    boolean existsByLoginId(String loginId);

    List<User> findByLoginIdInAndPasswordHashIsNull(List<String> loginIds);

    /** 같은 사용자의 동시 예약을 한 줄로 세운다 (하루 횟수 초과 방지). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.userId = :userId")
    Optional<User> findByIdForUpdate(@Param("userId") Integer userId);
}
