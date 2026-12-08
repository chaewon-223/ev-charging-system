package com.evcharging.reservation.service;

import com.evcharging.reservation.domain.Reservation;
import com.evcharging.reservation.domain.ReservationStatus;
import com.evcharging.reservation.domain.User;
import com.evcharging.reservation.domain.Waiting;
import com.evcharging.reservation.domain.WaitingStatus;
import com.evcharging.reservation.dto.*;
import com.evcharging.reservation.repository.ReservationRepository;
import com.evcharging.reservation.repository.UserRepository;
import com.evcharging.reservation.repository.WaitingRepository;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AdminQueryService {
    private final UserRepository users;
    private final ReservationRepository reservations;
    private final WaitingRepository waitings;
    private final SlotPolicy slots;

    public AdminQueryService(UserRepository users, ReservationRepository reservations,
                             WaitingRepository waitings, SlotPolicy slots) {
        this.users = users;
        this.reservations = reservations;
        this.waitings = waitings;
        this.slots = slots;
    }

    public List<AdminUserResponse> users() {
        Map<Integer, Long> noShows = noShowCounts();
        return users.findAll().stream()
                .map(u -> new AdminUserResponse(u.getUserId(), u.getLoginId(), u.getUserName(),
                        noShows.getOrDefault(u.getUserId(), 0L)))
                .toList();
    }

    public List<AdminReservationResponse> todayReservations() {
        return withUsers(reservations.findByStartTimeGreaterThanEqualAndStartTimeLessThanOrderByStartTimeAscChargerIdAsc(
                slots.dayStart(), slots.dayEnd()));
    }

    public List<AdminReservationResponse> noShows() {
        return withUsers(reservations.findTop50ByReservationStatusOrderByStartTimeDesc(ReservationStatus.NO_SHOW));
    }

    public List<AdminWaitingResponse> todayWaitings() {
        List<Waiting> list = waitings.findByStartTimeGreaterThanEqualAndStartTimeLessThanOrderByStartTimeAscWaitingIdAsc(
                slots.dayStart(), slots.dayEnd());
        Map<Integer, User> byId = userMap(list.stream().map(Waiting::getUserId).toList());
        return list.stream().map(w -> new AdminWaitingResponse(w.getWaitingId(), w.getUserId(),
                name(byId, w.getUserId()), w.getChargerId(), w.getStationId(), w.getChargerType(),
                SlotPolicy.kst(w.getStartTime()), w.getWaitingStatus(),
                w.getWaitingStatus() == WaitingStatus.WAITING
                        ? (int) waitings.countByStationIdAndChargerTypeAndStartTimeAndWaitingStatusAndWaitingIdLessThanEqual(
                                w.getStationId(), w.getChargerType(), w.getStartTime(), WaitingStatus.WAITING, w.getWaitingId())
                        : null,
                w.getAssignedReservationId())).toList();
    }

    public AdminSummaryResponse summary() {
        List<Reservation> today = reservations.findByStartTimeGreaterThanEqualAndStartTimeLessThanOrderByStartTimeAscChargerIdAsc(
                slots.dayStart(), slots.dayEnd());
        long booked = today.stream().filter(r -> r.getReservationStatus() != ReservationStatus.CANCELLED).count();
        long noShow = today.stream().filter(r -> r.getReservationStatus() == ReservationStatus.NO_SHOW).count();
        long here = today.stream().filter(r -> r.getReservationStatus() == ReservationStatus.CHECKED_IN
                || r.getReservationStatus() == ReservationStatus.IN_PROGRESS).count();
        return new AdminSummaryResponse(booked, waitings.countByWaitingStatus(WaitingStatus.WAITING), noShow, here);
    }

    private List<AdminReservationResponse> withUsers(List<Reservation> list) {
        Map<Integer, User> byId = userMap(list.stream().map(Reservation::getUserId).toList());
        return list.stream().map(r -> {
            User u = byId.get(r.getUserId());
            return new AdminReservationResponse(r.getReservationId(), r.getUserId(),
                    u == null ? null : u.getLoginId(), u == null ? null : u.getUserName(), r.getChargerId(),
                    SlotPolicy.kst(r.getStartTime()), SlotPolicy.kst(r.getEndTime()), r.getReservationStatus(),
                    r.getCheckedInAt() == null ? null : SlotPolicy.kst(r.getCheckedInAt()));
        }).toList();
    }

    private Map<Integer, User> userMap(List<Integer> ids) {
        return users.findAllById(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(User::getUserId, Function.identity()));
    }

    private static String name(Map<Integer, User> byId, Integer id) {
        User u = byId.get(id);
        return u == null ? null : u.getUserName();
    }

    private Map<Integer, Long> noShowCounts() {
        return reservations.countByUser(ReservationStatus.NO_SHOW).stream()
                .collect(Collectors.toMap(row -> (Integer) row[0], row -> (Long) row[1]));
    }
}
