package com.evcharging.charger;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evcharging.charger.controller.ChargerController;
import com.evcharging.charger.controller.ChargingPolicyController;
import com.evcharging.charger.controller.StationController;
import com.evcharging.charger.domain.Charger;
import com.evcharging.charger.domain.ChargerStatus;
import com.evcharging.charger.domain.Station;
import com.evcharging.charger.repository.ChargerRepository;
import com.evcharging.charger.repository.StationRepository;
import com.evcharging.charger.service.ChargerQueryService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {StationController.class, ChargerController.class, ChargingPolicyController.class},
        properties = {"app.price-fast-per-kwh=350", "app.price-slow-per-kwh=250", "app.battery-kwh=64",
                "app.full-charge-seconds=60", "app.move-grace-seconds=30", "app.next-move-grace-seconds=20"})
@Import({ChargerQueryService.class, com.evcharging.charger.service.Pricing.class})
class ChargerApiTest {
    @Autowired MockMvc mvc;
    @MockitoBean StationRepository stations;
    @MockitoBean ChargerRepository chargers;

    private final Station station = new Station(1, "한국공학대 충전소", "시흥시");
    private final Charger a01 = new Charger(101, 1, "A-01", "FAST", ChargerStatus.AVAILABLE);
    private final Charger a03 = new Charger(103, 1, "A-03", "SLOW", ChargerStatus.MAINTENANCE);

    @Test
    void 목록은_충전기_수와_snake_case_키로_응답한다() throws Exception {
        given(stations.findAllByOrderByStationIdAsc())
                .willReturn(List.of(station, new Station(2, "배곧 충전소", "시흥시")));
        given(chargers.findAll()).willReturn(List.of(a01, a03));

        mvc.perform(get("/api/stations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.error_code").doesNotExist())
                .andExpect(jsonPath("$.data[0].total_chargers").value(2))
                .andExpect(jsonPath("$.data[0].available_chargers").value(1))
                .andExpect(jsonPath("$.data[1].total_chargers").value(0));
    }

    @Test
    void 충전소의_충전기_목록을_조회한다() throws Exception {
        given(stations.findById(1)).willReturn(Optional.of(station));
        given(chargers.findByStationIdOrderByChargerIdAsc(1)).willReturn(List.of(a01, a03));

        mvc.perform(get("/api/stations/1/chargers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].charger_id").value(101))
                .andExpect(jsonPath("$.data[1].charger_status").value("MAINTENANCE"));
    }

    @Test
    void 없는_데이터는_404_공통_형식이다() throws Exception {
        mvc.perform(get("/api/chargers/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error_code").value("CHARGER_NOT_FOUND"));
    }

    @Test
    void 충전_규칙은_환경변수_값을_snake_case로_준다() throws Exception {
        mvc.perform(get("/api/chargers/policy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fast_price_per_kwh").value(350))
                .andExpect(jsonPath("$.data.fast_full_charge_seconds").value(60))
                .andExpect(jsonPath("$.data.slow_full_charge_seconds").value(32400))
                .andExpect(jsonPath("$.data.move_grace_seconds").value(30))
                .andExpect(jsonPath("$.data.next_move_grace_seconds").value(20));
    }

    @Test
    void 숫자가_아닌_ID는_422이다() throws Exception {
        mvc.perform(get("/api/stations/abc"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.error_code").value("INVALID_INPUT"));
    }
}
