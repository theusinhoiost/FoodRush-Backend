package com.foodrush.api.controller;

import com.foodrush.api.dto.request.ForgotPasswordRequestDTO;
import com.foodrush.api.dto.request.LoginRequestDTO;
import com.foodrush.api.dto.request.RefreshTokenRequestDTO;
import com.foodrush.api.dto.request.ResetPasswordRequestDTO;
import com.foodrush.api.dto.request.UserRequestDTO;
import com.foodrush.api.dto.response.AuthResponseDTO;
import com.foodrush.api.dto.response.UserResponseDTO;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.security.JwtTokenProvider;
import com.foodrush.api.security.RefreshTokenRevocationService;
import com.foodrush.api.service.PasswordResetService;
import com.foodrush.api.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@Tag(
  name = "Authentication",
  description = "Public endpoints for user registration, credential authentication, and JWT token renewal"
)
public class AuthController {

  private final AuthenticationManager authenticationManager;
  private final JwtTokenProvider tokenProvider;
  private final UserService userService;
  private final PasswordResetService passwordResetService;
  private final RefreshTokenRevocationService refreshTokenRevocationService;

  @Autowired
  public AuthController(
    AuthenticationManager authenticationManager,
    JwtTokenProvider tokenProvider,
    UserService userService,
    PasswordResetService passwordResetService,
    RefreshTokenRevocationService refreshTokenRevocationService
  ) {
    this.authenticationManager = authenticationManager;
    this.tokenProvider = tokenProvider;
    this.userService = userService;
    this.passwordResetService = passwordResetService;
    this.refreshTokenRevocationService = refreshTokenRevocationService;
  }

  public AuthController(
    AuthenticationManager authenticationManager,
    JwtTokenProvider tokenProvider,
    UserService userService
  ) {
    this(authenticationManager, tokenProvider, userService, null, null);
  }

  @PostMapping("/register")
  @Operation(
    summary = "Register a new user account",
    description = "Creates a new user account with BCrypt-hashed password, validates CPF/phone/email uniqueness, and optionally resolves the user's address and coordinates via CEP."
  )
  @ApiResponses(
    value = {
      @ApiResponse(
        responseCode = "201",
        description = "User registered successfully",
        content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = UserResponseDTO.class)
        )
      ),
      @ApiResponse(
        responseCode = "400",
        description = "Invalid request payload or field validation error",
        content = @Content(
          mediaType = "application/problem+json",
          schema = @Schema(implementation = ProblemDetail.class)
        )
      ),
      @ApiResponse(
        responseCode = "422",
        description = "Business rule violation (e.g., email, phone, or CPF already registered)",
        content = @Content(
          mediaType = "application/problem+json",
          schema = @Schema(implementation = ProblemDetail.class)
        )
      ),
    }
  )
  public ResponseEntity<UserResponseDTO> register(
    @RequestBody @Valid UserRequestDTO dto
  ) {
    UserResponseDTO createdUser = userService.create(dto);
    return ResponseEntity.status(HttpStatus.CREATED).body(createdUser);
  }

  @PostMapping("/login")
  @Operation(
    summary = "Authenticate user and issue JWT tokens",
    description = "Validates user credentials (email and password) and returns a signed HS512 JWT `accessToken` and `refreshToken`."
  )
  @ApiResponses(
    value = {
      @ApiResponse(
        responseCode = "200",
        description = "Authenticated successfully",
        content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = AuthResponseDTO.class)
        )
      ),
      @ApiResponse(
        responseCode = "400",
        description = "Missing or invalid login fields",
        content = @Content(
          mediaType = "application/problem+json",
          schema = @Schema(implementation = ProblemDetail.class)
        )
      ),
      @ApiResponse(
        responseCode = "401",
        description = "Invalid email or password",
        content = @Content(
          mediaType = "application/problem+json",
          schema = @Schema(implementation = ProblemDetail.class)
        )
      ),
    }
  )
  public ResponseEntity<AuthResponseDTO> login(
    @RequestBody @Valid LoginRequestDTO loginDTO
  ) {
    Authentication authentication = authenticationManager.authenticate(
      new UsernamePasswordAuthenticationToken(
        loginDTO.email(),
        loginDTO.password()
      )
    );

    String accessToken = tokenProvider.generateAccessToken(authentication);
    String refreshToken = tokenProvider.generateRefreshToken(authentication);

    return ResponseEntity.ok(new AuthResponseDTO(accessToken, refreshToken));
  }

  @PostMapping("/refresh")
  @Operation(
    summary = "Refresh JWT access token",
    description = "Validates a non-expired `refreshToken` and issues a new short-lived `accessToken`."
  )
  @ApiResponses(
    value = {
      @ApiResponse(
        responseCode = "200",
        description = "New access token issued successfully",
        content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = AuthResponseDTO.class)
        )
      ),
      @ApiResponse(
        responseCode = "422",
        description = "Invalid or expired refresh token",
        content = @Content(
          mediaType = "application/problem+json",
          schema = @Schema(implementation = ProblemDetail.class)
        )
      ),
    }
  )
  public ResponseEntity<AuthResponseDTO> refreshToken(
    @RequestBody @Valid RefreshTokenRequestDTO requestDTO
  ) {
    String incomingRefreshToken = requestDTO.refreshToken();
    if (
      !tokenProvider.validateToken(incomingRefreshToken) ||
      tokenProvider.isAccessToken(incomingRefreshToken) ||
      (refreshTokenRevocationService != null &&
        refreshTokenRevocationService.isRevoked(incomingRefreshToken))
    ) {
      throw new BusinessException("Refresh token inválido ou expirado.");
    }

    if (refreshTokenRevocationService != null) {
      refreshTokenRevocationService.revoke(incomingRefreshToken);
    }

    String username = tokenProvider.getUsernameFromJWT(incomingRefreshToken);
    String newAccessToken = tokenProvider.generateAccessTokenFromUsername(
      username
    );
    String rotatedRefreshToken = tokenProvider.generateRefreshTokenFromUsername(
      username
    );

    return ResponseEntity.ok(
      new AuthResponseDTO(
        newAccessToken,
        rotatedRefreshToken != null ? rotatedRefreshToken : incomingRefreshToken
      )
    );
  }

  @PostMapping("/logout")
  @Operation(
    summary = "Revoke a JWT refresh token on logout",
    description = "Invalidates the provided `refreshToken` so it can no longer be used to obtain new access tokens."
  )
  @ApiResponses(
    value = {
      @ApiResponse(responseCode = "204", description = "Refresh token revoked successfully"),
    }
  )
  public ResponseEntity<Void> logout(
    @RequestBody(required = false) RefreshTokenRequestDTO requestDTO
  ) {
    if (
      refreshTokenRevocationService != null &&
      requestDTO != null &&
      requestDTO.refreshToken() != null &&
      !requestDTO.refreshToken().isBlank() &&
      tokenProvider.validateToken(requestDTO.refreshToken()) &&
      !tokenProvider.isAccessToken(requestDTO.refreshToken())
    ) {
      refreshTokenRevocationService.revoke(requestDTO.refreshToken());
    }
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/forgot-password")
  @Operation(
    summary = "Request a 6-digit password recovery code via WhatsApp",
    description = "Generates a temporary 6-digit OTP code (valid for 10 minutes) and sends it to the user's registered WhatsApp number. Always returns a generic confirmation message to prevent account enumeration."
  )
  public ResponseEntity<Map<String, String>> forgotPassword(
    @RequestBody @Valid ForgotPasswordRequestDTO dto
  ) {
    String message = passwordResetService.requestReset(dto.identifier());
    return ResponseEntity.ok(Map.of("message", message));
  }

  @PostMapping("/reset-password")
  @Operation(
    summary = "Reset password using the 6-digit WhatsApp OTP code",
    description = "Validates the 6-digit code sent via WhatsApp and updates the user's password."
  )
  public ResponseEntity<Map<String, String>> resetPassword(
    @RequestBody @Valid ResetPasswordRequestDTO dto
  ) {
    passwordResetService.confirmReset(dto.identifier(), dto.code(), dto.newPassword());
    return ResponseEntity.ok(
      Map.of("message", "Senha redefinida com sucesso! Você já pode fazer login.")
    );
  }
}