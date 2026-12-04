package com.foodrush.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.foodrush.api.dto.request.RestaurantClosureRequestDTO;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.RestaurantClosure;
import com.foodrush.api.model.RestaurantOperatingHour;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.RestaurantClosureRepository;
import com.foodrush.api.repository.RestaurantOperatingHourRepository;
import com.foodrush.api.repository.RestaurantRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RestaurantScheduleServiceTest {

  @Mock
  private RestaurantRepository restaurantRepository;

  @Mock
  private RestaurantOperatingHourRepository operatingHourRepository;

  @Mock
  private RestaurantClosureRepository closureRepository;

  @InjectMocks
  private RestaurantScheduleService scheduleService;

  @Test
  void shouldBeOpenWithinConfiguredWeeklyHours() {
    UUID restId = UUID.randomUUID();
    Restaurant rest = Restaurant.builder()
        .id(restId)
        .isOpen(false)
        .autoScheduleEnabled(true)
        .mpConnected(true)
        .build();

    // Monday 2026-12-07 at 14:30
    ZonedDateTime mondayAfternoon = ZonedDateTime.of(
        LocalDate.of(2026, 12, 7),
        LocalTime.of(14, 30),
        RestaurantScheduleService.DEFAULT_ZONE
    );

    when(closureRepository.findAllByRestaurantIdOrderByStartDateAsc(restId)).thenReturn(List.of());
    when(operatingHourRepository.findAllByRestaurantId(restId)).thenReturn(List.of(
        RestaurantOperatingHour.builder()
            .dayOfWeek(DayOfWeek.MONDAY)
            .enabled(true)
            .openTime(LocalTime.of(11, 0))
            .closeTime(LocalTime.of(23, 0))
            .build()
    ));

    var eval = scheduleService.evaluateOpenStatus(rest, mondayAfternoon);
    assertThat(eval.open()).isTrue();
    assertThat(eval.closedReason()).isNull();
  }

  @Test
  void shouldBeClosedOutsideConfiguredHoursAndOnDisabledDay() {
    UUID restId = UUID.randomUUID();
    Restaurant rest = Restaurant.builder()
        .id(restId)
        .isOpen(true)
        .autoScheduleEnabled(true)
        .mpConnected(true)
        .build();

    ZonedDateTime mondayMorning = ZonedDateTime.of(
        LocalDate.of(2026, 12, 7),
        LocalTime.of(9, 0),
        RestaurantScheduleService.DEFAULT_ZONE
    );

    when(closureRepository.findAllByRestaurantIdOrderByStartDateAsc(restId)).thenReturn(List.of());
    when(operatingHourRepository.findAllByRestaurantId(restId)).thenReturn(List.of(
        RestaurantOperatingHour.builder()
            .dayOfWeek(DayOfWeek.MONDAY)
            .enabled(true)
            .openTime(LocalTime.of(11, 0))
            .closeTime(LocalTime.of(23, 0))
            .build()
    ));

    var outsideEval = scheduleService.evaluateOpenStatus(rest, mondayMorning);
    assertThat(outsideEval.open()).isFalse();
    assertThat(outsideEval.closedReason()).contains("11:00 às 23:00");

    // Disabled day
    when(operatingHourRepository.findAllByRestaurantId(restId)).thenReturn(List.of(
        RestaurantOperatingHour.builder()
            .dayOfWeek(DayOfWeek.MONDAY)
            .enabled(false)
            .openTime(LocalTime.of(11, 0))
            .closeTime(LocalTime.of(23, 0))
            .build()
    ));
    var disabledEval = scheduleService.evaluateOpenStatus(rest, mondayMorning);
    assertThat(disabledEval.open()).isFalse();
    assertThat(disabledEval.closedReason()).contains("sem expediente");
  }

  @Test
  void shouldSupportOvernightOperatingHours() {
    assertThat(scheduleService.isTimeWithinRange(
        LocalTime.of(1, 0), LocalTime.of(18, 0), LocalTime.of(2, 0)
    )).isTrue();
    assertThat(scheduleService.isTimeWithinRange(
        LocalTime.of(15, 0), LocalTime.of(18, 0), LocalTime.of(2, 0)
    )).isFalse();
  }

  @Test
  void shouldForceClosedDuringScheduledClosureDateRange() {
    UUID restId = UUID.randomUUID();
    Restaurant rest = Restaurant.builder()
        .id(restId)
        .isOpen(true)
        .autoScheduleEnabled(false)
        .mpConnected(true)
        .build();

    ZonedDateTime christmasDay = ZonedDateTime.of(
        LocalDate.of(2026, 12, 25),
        LocalTime.of(19, 0),
        RestaurantScheduleService.DEFAULT_ZONE
    );

    when(closureRepository.findAllByRestaurantIdOrderByStartDateAsc(restId)).thenReturn(List.of(
        RestaurantClosure.builder()
            .id(UUID.randomUUID())
            .startDate(LocalDate.of(2026, 12, 24))
            .endDate(LocalDate.of(2026, 12, 26))
            .reason("Recesso de Natal")
            .build()
    ));

    var eval = scheduleService.evaluateOpenStatus(rest, christmasDay);
    assertThat(eval.open()).isFalse();
    assertThat(eval.closedReason()).contains("24/12/2026").contains("26/12/2026").contains("Recesso de Natal");
  }

  @Test
  void shouldRejectClosureWhenEndDateIsBeforeStartDate() {
    UUID restId = UUID.randomUUID();
    User owner = new User();
    owner.setEmail("owner@foodrush.com");
    Restaurant rest = Restaurant.builder().id(restId).owner(owner).build();

    when(restaurantRepository.findById(restId)).thenReturn(Optional.of(rest));

    var invalidDto = new RestaurantClosureRequestDTO(
        LocalDate.of(2026, 12, 26),
        LocalDate.of(2026, 12, 24),
        "Datas invertidas"
    );

    assertThatThrownBy(() -> scheduleService.addClosure(restId, invalidDto, "owner@foodrush.com"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("data final");
  }

  @Test
  void shouldSaveValidClosureDateRange() {
    UUID restId = UUID.randomUUID();
    User owner = new User();
    owner.setEmail("owner@foodrush.com");
    Restaurant rest = Restaurant.builder().id(restId).owner(owner).build();

    when(restaurantRepository.findById(restId)).thenReturn(Optional.of(rest));
    when(closureRepository.save(any(RestaurantClosure.class))).thenAnswer(inv -> {
      RestaurantClosure c = inv.getArgument(0);
      c.setId(UUID.randomUUID());
      return c;
    });

    var dto = new RestaurantClosureRequestDTO(
        LocalDate.of(2026, 12, 24),
        LocalDate.of(2026, 12, 26),
        "Recesso de Natal"
    );

    var saved = scheduleService.addClosure(restId, dto, "owner@foodrush.com");
    assertThat(saved.id()).isNotNull();
    assertThat(saved.startDate()).isEqualTo(LocalDate.of(2026, 12, 24));
    assertThat(saved.endDate()).isEqualTo(LocalDate.of(2026, 12, 26));
    assertThat(saved.reason()).isEqualTo("Recesso de Natal");
  }
}
