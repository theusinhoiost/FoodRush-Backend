package com.foodrush.api.service;

import com.foodrush.api.dto.request.OperatingHourDTO;
import com.foodrush.api.dto.request.RestaurantClosureRequestDTO;
import com.foodrush.api.dto.request.RestaurantScheduleRequestDTO;
import com.foodrush.api.dto.response.RestaurantClosureResponseDTO;
import com.foodrush.api.dto.response.RestaurantScheduleResponseDTO;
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
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RestaurantScheduleService {

  public static final ZoneId DEFAULT_ZONE = ZoneId.of("America/Sao_Paulo");
  private static final DateTimeFormatter BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
  private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

  private final RestaurantRepository restaurantRepository;
  private final RestaurantOperatingHourRepository operatingHourRepository;
  private final RestaurantClosureRepository closureRepository;

  public record OpenStatusEvaluation(boolean open, String closedReason) {}

  @Transactional(readOnly = true)
  public OpenStatusEvaluation evaluateOpenStatus(Restaurant restaurant) {
    return evaluateOpenStatus(restaurant, ZonedDateTime.now(DEFAULT_ZONE));
  }

  @Transactional(readOnly = true)
  public OpenStatusEvaluation evaluateOpenStatus(Restaurant restaurant, ZonedDateTime now) {
    if (restaurant == null) {
      return new OpenStatusEvaluation(false, "Restaurante indisponível");
    }

    LocalDate today = now.toLocalDate();
    LocalTime currentTime = now.toLocalTime();

    List<RestaurantClosure> closures = restaurant.getId() != null
        ? closureRepository.findAllByRestaurantIdOrderByStartDateAsc(restaurant.getId())
        : List.of();

    // 1. Scheduled date-range closures always take precedence
    for (RestaurantClosure closure : closures) {
      if (!today.isBefore(closure.getStartDate()) && !today.isAfter(closure.getEndDate())) {
        String dateRange = closure.getStartDate().equals(closure.getEndDate())
            ? "em " + closure.getStartDate().format(BR_DATE)
            : "de " + closure.getStartDate().format(BR_DATE) + " até " + closure.getEndDate().format(BR_DATE);
        String reasonSuffix = (closure.getReason() != null && !closure.getReason().isBlank())
            ? " (" + closure.getReason().trim() + ")"
            : "";
        return new OpenStatusEvaluation(false, "Fechado " + dateRange + reasonSuffix);
      }
    }

    // 2. Automatic weekly schedule when enabled
    if (Boolean.TRUE.equals(restaurant.getAutoScheduleEnabled())) {
      if (!restaurant.isMercadoPagoConnected()) {
        return new OpenStatusEvaluation(false, "Aguardando conexão com Mercado Pago");
      }

      List<RestaurantOperatingHour> hours = restaurant.getId() != null
          ? operatingHourRepository.findAllByRestaurantId(restaurant.getId())
          : List.of();

      DayOfWeek todayDow = today.getDayOfWeek();
      RestaurantOperatingHour todayHour = hours.stream()
          .filter(h -> h.getDayOfWeek() == todayDow)
          .findFirst()
          .orElse(null);

      if (todayHour == null || !Boolean.TRUE.equals(todayHour.getEnabled())) {
        return new OpenStatusEvaluation(false, "Fechado hoje (sem expediente)");
      }

      LocalTime openTime = todayHour.getOpenTime();
      LocalTime closeTime = todayHour.getCloseTime();
      boolean withinHours = isTimeWithinRange(currentTime, openTime, closeTime);

      if (!withinHours) {
        return new OpenStatusEvaluation(
            false,
            "Fora do horário de funcionamento (" + openTime.format(HH_MM) + " às " + closeTime.format(HH_MM) + ")"
        );
      }

      return new OpenStatusEvaluation(true, null);
    }

    // 3. Fallback to manual open/closed toggle
    boolean manualOpen = Boolean.TRUE.equals(restaurant.getIsOpen());
    return new OpenStatusEvaluation(manualOpen, manualOpen ? null : "Fechado no momento");
  }

  public boolean isTimeWithinRange(LocalTime current, LocalTime open, LocalTime close) {
    if (open == null || close == null) return false;
    if (open.equals(close)) return true; // 24h
    if (open.isBefore(close)) {
      return !current.isBefore(open) && !current.isAfter(close);
    }
    // Overnight shift (e.g. 18:00 -> 02:00)
    return !current.isBefore(open) || !current.isAfter(close);
  }

  @Transactional(readOnly = true)
  public RestaurantScheduleResponseDTO getSchedule(UUID restaurantId) {
    Restaurant restaurant = restaurantRepository
        .findById(restaurantId)
        .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    List<OperatingHourDTO> hours = resolveNormalizedHours(restaurantId);
    List<RestaurantClosureResponseDTO> closures = closureRepository
        .findAllByRestaurantIdOrderByStartDateAsc(restaurantId)
        .stream()
        .map(RestaurantClosureResponseDTO::fromEntity)
        .toList();

    OpenStatusEvaluation eval = evaluateOpenStatus(restaurant);

    return new RestaurantScheduleResponseDTO(
        restaurantId,
        Boolean.TRUE.equals(restaurant.getAutoScheduleEnabled()),
        eval.open(),
        eval.closedReason(),
        hours,
        closures
    );
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantScheduleResponseDTO updateSchedule(
      UUID restaurantId,
      RestaurantScheduleRequestDTO dto,
      String authenticatedEmail
  ) {
    Restaurant restaurant = restaurantRepository
        .findById(restaurantId)
        .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    validateOwnership(restaurant, authenticatedEmail);

    if (Boolean.TRUE.equals(dto.autoScheduleEnabled()) && !restaurant.isMercadoPagoConnected()) {
      throw new BusinessException(
          "Conecte sua conta do Mercado Pago antes de ativar a abertura automática por horário."
      );
    }

    restaurant.setAutoScheduleEnabled(Boolean.TRUE.equals(dto.autoScheduleEnabled()));
    restaurantRepository.save(restaurant);

    Map<DayOfWeek, RestaurantOperatingHour> existingByDay = new EnumMap<>(DayOfWeek.class);
    for (RestaurantOperatingHour existing : operatingHourRepository.findAllByRestaurantId(restaurantId)) {
      existingByDay.put(existing.getDayOfWeek(), existing);
    }

    for (OperatingHourDTO h : dto.hours()) {
      RestaurantOperatingHour entity = existingByDay.getOrDefault(
          h.dayOfWeek(),
          RestaurantOperatingHour.builder()
              .restaurant(restaurant)
              .dayOfWeek(h.dayOfWeek())
              .build()
      );
      entity.setEnabled(Boolean.TRUE.equals(h.enabled()));
      entity.setOpenTime(h.openTime());
      entity.setCloseTime(h.closeTime());
      operatingHourRepository.save(entity);
    }

    return getSchedule(restaurantId);
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantClosureResponseDTO addClosure(
      UUID restaurantId,
      RestaurantClosureRequestDTO dto,
      String authenticatedEmail
  ) {
    Restaurant restaurant = restaurantRepository
        .findById(restaurantId)
        .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    validateOwnership(restaurant, authenticatedEmail);

    if (dto.endDate().isBefore(dto.startDate())) {
      throw new BusinessException("A data final do fechamento não pode ser anterior à data inicial.");
    }

    RestaurantClosure closure = RestaurantClosure.builder()
        .restaurant(restaurant)
        .startDate(dto.startDate())
        .endDate(dto.endDate())
        .reason(dto.reason() != null && !dto.reason().isBlank() ? dto.reason().trim() : null)
        .build();

    RestaurantClosure saved = closureRepository.save(closure);
    return RestaurantClosureResponseDTO.fromEntity(saved);
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public void deleteClosure(
      UUID restaurantId,
      UUID closureId,
      String authenticatedEmail
  ) {
    Restaurant restaurant = restaurantRepository
        .findById(restaurantId)
        .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    validateOwnership(restaurant, authenticatedEmail);

    RestaurantClosure closure = closureRepository
        .findByIdAndRestaurantId(closureId, restaurantId)
        .orElseThrow(() -> new BusinessException("Período de fechamento não encontrado."));

    closureRepository.delete(closure);
  }

  private List<OperatingHourDTO> resolveNormalizedHours(UUID restaurantId) {
    Map<DayOfWeek, RestaurantOperatingHour> byDay = new EnumMap<>(DayOfWeek.class);
    for (RestaurantOperatingHour row : operatingHourRepository.findAllByRestaurantId(restaurantId)) {
      byDay.put(row.getDayOfWeek(), row);
    }

    return List.of(DayOfWeek.values()).stream()
        .sorted(Comparator.comparingInt(DayOfWeek::getValue))
        .map(day -> {
          RestaurantOperatingHour existing = byDay.get(day);
          if (existing != null) {
            return new OperatingHourDTO(
                day,
                Boolean.TRUE.equals(existing.getEnabled()),
                existing.getOpenTime(),
                existing.getCloseTime()
            );
          }
          return new OperatingHourDTO(day, true, LocalTime.of(11, 0), LocalTime.of(23, 0));
        })
        .toList();
  }

  private void validateOwnership(Restaurant restaurant, String authenticatedEmail) {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    boolean isAdmin = auth != null && auth.getAuthorities().stream()
        .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    if (isAdmin) return;

    if (authenticatedEmail == null || authenticatedEmail.isBlank()) {
      throw new AccessDeniedException("Você não possui permissão para alterar horários deste restaurante.");
    }

    User owner = restaurant.getOwner();
    boolean isOwner = owner != null
        && owner.getEmail() != null
        && owner.getEmail().equalsIgnoreCase(authenticatedEmail);

    if (!isOwner) {
      throw new AccessDeniedException("Você não possui permissão para alterar horários deste restaurante.");
    }
  }
}
