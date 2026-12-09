package com.foodrush.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

class AuthRateLimitFilterTest {

  @SuppressWarnings("unchecked")
  private AuthRateLimitFilter createFilter(int maxRequests, long windowSeconds) {
    ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
    when(provider.getIfAvailable()).thenReturn(null); // exercises in-memory fallback cleanly
    return new AuthRateLimitFilter(provider, new ObjectMapper(), true, maxRequests, windowSeconds);
  }

  @Test
  @DisplayName("Should allow requests up to threshold and return 429 ProblemDetail with Retry-After on overflow")
  void shouldBlockAfterMaxRequestsPerIp() throws Exception {
    AuthRateLimitFilter filter = createFilter(3, 60);
    FilterChain chain = (req, res) -> ((MockHttpServletResponse) res).setStatus(200);

    for (int i = 0; i < 3; i++) {
      MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/auth/login");
      req.setServletPath("/auth/login");
      req.addHeader("X-Forwarded-For", "203.0.113.10, 10.0.0.1");
      MockHttpServletResponse res = new MockHttpServletResponse();

      filter.doFilter(req, res, chain);
      assertThat(res.getStatus()).isEqualTo(200);
    }

    MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/api/v1/auth/login");
    blockedReq.setServletPath("/auth/login");
    blockedReq.addHeader("X-Forwarded-For", "203.0.113.10, 10.0.0.1");
    MockHttpServletResponse blockedRes = new MockHttpServletResponse();

    filter.doFilter(blockedReq, blockedRes, chain);

    assertThat(blockedRes.getStatus()).isEqualTo(429);
    assertThat(blockedRes.getHeader("Retry-After")).isEqualTo("60");
    assertThat(blockedRes.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    assertThat(blockedRes.getContentAsString()).contains("too-many-requests");
  }

  @Test
  @DisplayName("Should isolate rate limit buckets per client IP and skip non-auth endpoints")
  void shouldIsolateByIpAndIgnoreNonAuthEndpoints() throws Exception {
    AuthRateLimitFilter filter = createFilter(1, 60);
    FilterChain chain = (req, res) -> ((MockHttpServletResponse) res).setStatus(200);

    MockHttpServletRequest ip1Req1 = new MockHttpServletRequest("POST", "/auth/forgot-password");
    ip1Req1.setServletPath("/auth/forgot-password");
    ip1Req1.setRemoteAddr("198.51.100.1");
    MockHttpServletResponse ip1Res1 = new MockHttpServletResponse();
    filter.doFilter(ip1Req1, ip1Res1, chain);
    assertThat(ip1Res1.getStatus()).isEqualTo(200);

    MockHttpServletRequest ip2Req = new MockHttpServletRequest("POST", "/auth/forgot-password");
    ip2Req.setServletPath("/auth/forgot-password");
    ip2Req.setRemoteAddr("198.51.100.2");
    MockHttpServletResponse ip2Res = new MockHttpServletResponse();
    filter.doFilter(ip2Req, ip2Res, chain);
    assertThat(ip2Res.getStatus()).isEqualTo(200);

    for (int i = 0; i < 5; i++) {
      MockHttpServletRequest nonAuthReq = new MockHttpServletRequest("GET", "/restaurants");
      nonAuthReq.setServletPath("/restaurants");
      nonAuthReq.setRemoteAddr("198.51.100.1");
      MockHttpServletResponse nonAuthRes = new MockHttpServletResponse();
      filter.doFilter(nonAuthReq, nonAuthRes, chain);
      assertThat(nonAuthRes.getStatus()).isEqualTo(200);
    }
  }
}
