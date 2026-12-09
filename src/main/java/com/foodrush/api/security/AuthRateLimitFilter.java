package com.foodrush.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * Application-level IP rate limiter for sensitive authentication endpoints (/auth/login,
 * /auth/register, /auth/forgot-password, /auth/reset-password).
 * Uses Redis INCR + EXPIRE for distributed enforcement (e.g., Railway) with automatic in-memory
 * fixed-window fallback when Redis is unavailable.
 */
@Slf4j
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

  private static final String REDIS_KEY_PREFIX = "ratelimit:auth:";
  private static final Set<String> PROTECTED_AUTH_PATHS = Set.of(
      "/auth/login",
      "/auth/register",
      "/auth/forgot-password",
      "/auth/reset-password"
  );

  private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
  private final ObjectMapper objectMapper;
  private final boolean enabled;
  private final int maxRequests;
  private final long windowSeconds;
  private final ConcurrentHashMap<String, FixedWindow> inMemoryWindows = new ConcurrentHashMap<>();

  public AuthRateLimitFilter(
      ObjectProvider<StringRedisTemplate> redisTemplateProvider,
      ObjectMapper objectMapper,
      @Value("${security.rate-limit.enabled:true}") boolean enabled,
      @Value("${security.rate-limit.auth-max-requests:15}") int maxRequests,
      @Value("${security.rate-limit.auth-window-seconds:60}") long windowSeconds
  ) {
    this.redisTemplateProvider = redisTemplateProvider;
    this.objectMapper = objectMapper;
    this.enabled = enabled;
    this.maxRequests = Math.max(1, maxRequests);
    this.windowSeconds = Math.max(1, windowSeconds);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request,
      HttpServletResponse response,
      FilterChain filterChain
  ) throws ServletException, IOException {
    if (!enabled || !HttpMethod.POST.matches(request.getMethod())) {
      filterChain.doFilter(request, response);
      return;
    }

    String normalizedPath = normalizeAuthPath(request);
    if (normalizedPath == null) {
      filterChain.doFilter(request, response);
      return;
    }

    String clientIp = extractClientIp(request);
    String bucketKey = normalizedPath + ":" + clientIp;
    long count = incrementAndGetCount(bucketKey);

    if (count > maxRequests) {
      log.warn("Rate limit exceeded on {} for IP {} ({}/{} in {}s)",
          normalizedPath, clientIp, count, maxRequests, windowSeconds);
      writeTooManyRequests(response, request.getRequestURI());
      return;
    }

    filterChain.doFilter(request, response);
  }

  private String normalizeAuthPath(HttpServletRequest request) {
    String path = request.getServletPath();
    if (path == null || path.isBlank()) {
      path = request.getRequestURI();
    }
    if (path == null) {
      return null;
    }
    if (path.startsWith("/api/v1")) {
      path = path.substring("/api/v1".length());
    }
    return PROTECTED_AUTH_PATHS.contains(path) ? path : null;
  }

  private String extractClientIp(HttpServletRequest request) {
    String forwarded = request.getHeader("X-Forwarded-For");
    if (forwarded != null && !forwarded.isBlank()) {
      int commaIdx = forwarded.indexOf(',');
      String firstHop = (commaIdx > 0 ? forwarded.substring(0, commaIdx) : forwarded).trim();
      if (!firstHop.isBlank()) {
        return firstHop;
      }
    }
    String realIp = request.getHeader("X-Real-IP");
    if (realIp != null && !realIp.isBlank()) {
      return realIp.trim();
    }
    return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
  }

  private long incrementAndGetCount(String bucketKey) {
    StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
    if (redis != null) {
      try {
        String redisKey = REDIS_KEY_PREFIX + bucketKey;
        Long current = redis.opsForValue().increment(redisKey);
        if (current != null) {
          if (current == 1L) {
            redis.expire(redisKey, Duration.ofSeconds(windowSeconds));
          }
          return current;
        }
      } catch (Exception ex) {
        log.debug("Redis unavailable for rate limiting; using in-memory fallback: {}", ex.getMessage());
      }
    }

    long nowMs = System.currentTimeMillis();
    long windowMs = windowSeconds * 1000L;
    if (inMemoryWindows.size() > 5000) {
      inMemoryWindows.entrySet().removeIf(e -> nowMs - e.getValue().windowStartMs >= windowMs);
    }

    FixedWindow window = inMemoryWindows.compute(bucketKey, (k, existing) -> {
      if (existing == null || nowMs - existing.windowStartMs >= windowMs) {
        return new FixedWindow(nowMs);
      }
      existing.count.incrementAndGet();
      return existing;
    });
    return window.count.get();
  }

  private void writeTooManyRequests(HttpServletResponse response, String instancePath) throws IOException {
    response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
    response.setHeader("Retry-After", String.valueOf(windowSeconds));
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setCharacterEncoding("UTF-8");

    ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
        HttpStatus.TOO_MANY_REQUESTS,
        "Muitas tentativas em pouco tempo. Aguarde " + windowSeconds + " segundos antes de tentar novamente."
    );
    problemDetail.setTitle("Muitas Requisições");
    problemDetail.setType(URI.create("https://api.foodrush.com/errors/too-many-requests"));
    if (instancePath != null && !instancePath.isBlank()) {
      problemDetail.setInstance(URI.create(instancePath));
    }

    objectMapper.writeValue(response.getOutputStream(), problemDetail);
  }

  private static final class FixedWindow {
    final long windowStartMs;
    final AtomicInteger count = new AtomicInteger(1);

    FixedWindow(long windowStartMs) {
      this.windowStartMs = windowStartMs;
    }
  }
}
