package com.foodrush.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class RefreshTokenRevocationServiceTest {

  private JwtTokenProvider jwtTokenProvider;
  private RefreshTokenRevocationService revocationService;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    jwtTokenProvider = new JwtTokenProvider();
    ReflectionTestUtils.setField(
        jwtTokenProvider,
        "jwtSecret",
        "minhasenhasecretasuperseguraparajwtfoodrushapi2026jwtkeyhs512secretkey512bitsminimo"
    );
    ReflectionTestUtils.setField(jwtTokenProvider, "jwtAccessExpirationInMs", 900_000L);
    ReflectionTestUtils.setField(jwtTokenProvider, "jwtRefreshExpirationInMs", 604_800_000L);

    ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
    when(provider.getIfAvailable()).thenReturn(null);
    revocationService = new RefreshTokenRevocationService(provider, jwtTokenProvider);
  }

  @Test
  @DisplayName("Should revoke refresh token by unique jti without affecting newly rotated refresh tokens")
  void shouldRevokeTokenByUniqueJti() {
    String token1 = jwtTokenProvider.generateRefreshTokenFromUsername("cliente@foodrush.com");
    String token2 = jwtTokenProvider.generateRefreshTokenFromUsername("cliente@foodrush.com");

    assertThat(jwtTokenProvider.getTokenId(token1))
        .isNotBlank()
        .isNotEqualTo(jwtTokenProvider.getTokenId(token2));

    assertThat(revocationService.isRevoked(token1)).isFalse();
    revocationService.revoke(token1);

    assertThat(revocationService.isRevoked(token1)).isTrue();
    assertThat(revocationService.isRevoked(token2)).isFalse();
  }
}
