package com.foodrush.api.security;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.foodrush.api.enums.RoleType;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.RestaurantRepository;
import com.foodrush.api.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * End-to-end Spring Security integration test suite demonstrating all 3 layers of security testing:
 * 1. RBAC / Access Control via spring-security-test (@WithMockUser, @WithAnonymousUser, user())
 * 2. Real JwtAuthenticationFilter & JwtTokenProvider validation (ACCESS vs REFRESH, tampered JWT)
 * 3. Security business rules: Privilege Escalation prevention (/auth/register) & IDOR/BOLA protection
 */
@SpringBootTest(properties = "spring.cache.type=simple")
@Transactional
class SecurityIntegrationTest {

  @Autowired
  private WebApplicationContext webApplicationContext;

  @Autowired
  private JwtTokenProvider jwtTokenProvider;

  @Autowired
  private UserRepository userRepository;

  @Autowired
  private RestaurantRepository restaurantRepository;

  @Autowired
  private PasswordEncoder passwordEncoder;

  @Autowired
  private DataEncryptionService dataEncryptionService;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
        .apply(springSecurity())
        .build();
  }

  // =========================================================================
  // CAMADA 1: spring-security-test (@WithMockUser, @WithAnonymousUser, user())
  // Testa regras de acesso (401 vs 403 vs 200) sem precisar gerar JWT real.
  // =========================================================================
  @Nested
  @DisplayName("Layer 1 — spring-security-test RBAC & Public Routes")
  class RbacMockSecurityTests {

    @Test
    @WithAnonymousUser
    @DisplayName("Anonymous user receives 401 RFC 7807 ProblemDetail on protected endpoint")
    void anonymousUserGets401OnProtectedEndpoint() throws Exception {
      mockMvc.perform(get("/users/me"))
          .andExpect(status().isUnauthorized())
          .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
          .andExpect(jsonPath("$.type").value("https://api.foodrush.com/errors/unauthorized"))
          .andExpect(jsonPath("$.title").value("Não Autorizado"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("Public endpoints remain accessible without authentication")
    void publicEndpointsRemainAccessible() throws Exception {
      mockMvc.perform(get("/payments/config"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.allowQuickConnect").exists());

      mockMvc.perform(get("/restaurants"))
          .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "cliente@foodrush.com", roles = "CLIENT")
    @DisplayName("CLIENT role receives 403 Forbidden on /admin/** endpoints")
    void clientRoleGets403OnAdminEndpoint() throws Exception {
      mockMvc.perform(get("/admin/restaurants"))
          .andExpect(status().isForbidden())
          .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
          .andExpect(jsonPath("$.type").value("https://api.foodrush.com/errors/forbidden"))
          .andExpect(jsonPath("$.title").value("Acesso Negado"));
    }

    @Test
    @WithMockUser(username = "admin@foodrush.com", roles = "ADMIN")
    @DisplayName("ADMIN role can access /admin/** endpoints")
    void adminRoleCanAccessAdminEndpoint() throws Exception {
      mockMvc.perform(get("/admin/restaurants"))
          .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Fluent RequestPostProcessor user() blocks CLIENT from deleting restaurants")
    void clientCannotDeleteRestaurantUsingRequestPostProcessor() throws Exception {
      mockMvc.perform(delete("/restaurants/{id}", UUID.randomUUID())
              .with(user("cliente@foodrush.com").roles("CLIENT")))
          .andExpect(status().isForbidden());
    }
  }

  // =========================================================================
  // CAMADA 2: Filtro JWT real (JwtAuthenticationFilter + JwtTokenProvider)
  // Sem @WithMockUser — valida assinatura HS512, token_type e rejeição real.
  // =========================================================================
  @Nested
  @DisplayName("Layer 2 — Real JWT Filter & Token Type Enforcement")
  class RealJwtFilterTests {

    @Test
    @DisplayName("Valid ACCESS JWT authenticates request and decrypts user CPF on /users/me")
    void validAccessTokenGrantsAccessToUsersMe() throws Exception {
      User saved = persistUser("jwt.client@foodrush.com", "52998224725", "11991112233", RoleType.CLIENT);
      String accessToken = jwtTokenProvider.generateAccessTokenFromUsername(saved.getEmail());

      mockMvc.perform(get("/users/me")
              .header("Authorization", "Bearer " + accessToken))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.email").value("jwt.client@foodrush.com"))
          .andExpect(jsonPath("$.cpf").value("52998224725"));
    }

    @Test
    @DisplayName("REFRESH JWT must be rejected (401) when sent as Authorization Bearer access token")
    void refreshTokenIsRejectedAsAccessToken() throws Exception {
      User saved = persistUser("refresh.abuse@foodrush.com", "11144477735", "11992223344", RoleType.CLIENT);
      org.springframework.security.core.userdetails.User principal =
          new org.springframework.security.core.userdetails.User(
              saved.getEmail(),
              saved.getPassword(),
              List.of(new SimpleGrantedAuthority("ROLE_CLIENT"))
          );
      UsernamePasswordAuthenticationToken auth =
          new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());

      String refreshToken = jwtTokenProvider.generateRefreshToken(auth);

      mockMvc.perform(get("/users/me")
              .header("Authorization", "Bearer " + refreshToken))
          .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Tampered JWT signature is rejected with 401 Unauthorized")
    void tamperedJwtSignatureIsRejected() throws Exception {
      User saved = persistUser("tampered@foodrush.com", "39053344705", "11993334455", RoleType.CLIENT);
      String validToken = jwtTokenProvider.generateAccessTokenFromUsername(saved.getEmail());
      String tamperedToken = validToken.substring(0, validToken.length() - 6) + "AAAAAA";

      mockMvc.perform(get("/users/me")
              .header("Authorization", "Bearer " + tamperedToken))
          .andExpect(status().isUnauthorized());
    }
  }

  // =========================================================================
  // CAMADA 3: Regras de Segurança de Negócio (Escalação de Privilégio & IDOR)
  // =========================================================================
  @Nested
  @DisplayName("Layer 3 — Privilege Escalation & IDOR / BOLA Protection")
  class BusinessSecurityTests {

    @Test
    @WithAnonymousUser
    @DisplayName("Public /auth/register blocks self-assignment of ADMIN role")
    void publicRegisterBlocksAdminSelfAssignment() throws Exception {
      String payload = """
          {
            "name": "Atacante Admin",
            "email": "attacker@foodrush.com",
            "password": "Password123!",
            "phone": "11998887766",
            "cpf": "52998224725",
            "role": "ADMIN"
          }
          """;

      mockMvc.perform(post("/auth/register")
              .contentType(MediaType.APPLICATION_JSON)
              .content(payload))
          .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("IDOR/BOLA: Burger owner cannot toggle open status of Pizza owner's restaurant")
    void restaurantOwnerCannotModifyAnotherOwnersRestaurant() throws Exception {
      User burgerOwner = persistUser("burger.owner@foodrush.com", "52998224725", "11994445566", RoleType.RESTAURANT);
      User pizzaOwner = persistUser("pizza.owner@foodrush.com", "11144477735", "11995556677", RoleType.RESTAURANT);

      Restaurant pizzaShop = new Restaurant();
      pizzaShop.setOwner(pizzaOwner);
      pizzaShop.setTradeName("Pizzaria Protegida");
      pizzaShop.setCnpj("11222333000181");
      pizzaShop.setPhone("11988882222");
      pizzaShop.setBaseDeliveryFee(new BigDecimal("8.50"));
      pizzaShop.setLatitude(new BigDecimal("-23.558272"));
      pizzaShop.setLongitude(new BigDecimal("-46.660246"));
      pizzaShop.setMpCollectorId("MP_TEST_PIZZA");
      pizzaShop.setMpConnected(true);
      pizzaShop.setIsOpen(false);
      pizzaShop = restaurantRepository.saveAndFlush(pizzaShop);

      String burgerJwt = jwtTokenProvider.generateAccessTokenFromUsername(burgerOwner.getEmail());

      mockMvc.perform(patch("/restaurants/{id}/toggle-open", pizzaShop.getId())
              .header("Authorization", "Bearer " + burgerJwt))
          .andExpect(status().isForbidden());
    }
  }

  private User persistUser(String email, String cpf, String phone, RoleType role) {
    User user = new User();
    user.setName("Security Test User");
    user.setEmail(email);
    user.setPassword(passwordEncoder.encode("123456"));
    user.setPhone(phone);
    user.setCpf(cpf);
    user.setCpfHash(dataEncryptionService.hashCpf(cpf));
    user.setRole(role);
    user.setActive(true);
    return userRepository.saveAndFlush(user);
  }
}
