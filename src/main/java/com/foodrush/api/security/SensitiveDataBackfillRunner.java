package com.foodrush.api.security;

import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.RestaurantRepository;
import com.foodrush.api.repository.UserRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * One-time transparent backfill that encrypts legacy plaintext CPF and Mercado Pago OAuth tokens
 * and populates missing cpf_hash blind indexes on application startup.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SensitiveDataBackfillRunner implements ApplicationRunner {

  private final UserRepository userRepository;
  private final RestaurantRepository restaurantRepository;
  private final DataEncryptionService dataEncryptionService;

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    int updatedUsers = 0;
    List<User> users = userRepository.findAll();
    for (User user : users) {
      if (user.getCpf() != null && !user.getCpf().isBlank() && user.getCpfHash() == null) {
        String cleanCpf = user.getCpf().replaceAll("\\D", "");
        user.setCpf(cleanCpf);
        user.setCpfHash(dataEncryptionService.hashCpf(cleanCpf));
        userRepository.save(user);
        updatedUsers++;
      }
    }

    int updatedRestaurants = 0;
    List<Restaurant> restaurants = restaurantRepository.findAll();
    for (Restaurant restaurant : restaurants) {
      boolean hasTokens = (restaurant.getMpAccessToken() != null && !restaurant.getMpAccessToken().isBlank())
          || (restaurant.getMpRefreshToken() != null && !restaurant.getMpRefreshToken().isBlank());
      if (hasTokens) {
        restaurantRepository.save(restaurant);
        updatedRestaurants++;
      }
    }

    if (updatedUsers > 0 || updatedRestaurants > 0) {
      log.info("Sensitive data encryption backfill completed: {} user(s), {} restaurant(s) verified/migrated.",
          updatedUsers, updatedRestaurants);
    }
  }
}
