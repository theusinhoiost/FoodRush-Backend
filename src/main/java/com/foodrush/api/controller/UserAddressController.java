package com.foodrush.api.controller;

import com.foodrush.api.dto.request.UserAddressRequestDTO;
import com.foodrush.api.dto.response.UserAddressResponseDTO;
import com.foodrush.api.service.UserAddressService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/users/me/addresses")
@RequiredArgsConstructor
@Tag(
    name = "User Addresses",
    description = "Manage multiple saved delivery addresses and default address for the authenticated user"
)
public class UserAddressController {

  private final UserAddressService userAddressService;

  @GetMapping
  @Operation(
      summary = "List authenticated user's saved addresses",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<List<UserAddressResponseDTO>> listMyAddresses(Principal principal) {
    String email = principal != null ? principal.getName() : null;
    return ResponseEntity.ok(userAddressService.listMyAddresses(email));
  }

  @PostMapping
  @Operation(
      summary = "Add a new saved address (supports CEP or manual address without CEP)",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<UserAddressResponseDTO> addMyAddress(
      @RequestBody @Valid UserAddressRequestDTO dto,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    return ResponseEntity.status(HttpStatus.CREATED).body(userAddressService.addMyAddress(email, dto));
  }

  @PatchMapping("/{addressId}/default")
  @Operation(
      summary = "Set a saved address as the default delivery address",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<UserAddressResponseDTO> setDefaultAddress(
      @PathVariable UUID addressId,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    return ResponseEntity.ok(userAddressService.setDefaultAddress(email, addressId));
  }

  @DeleteMapping("/{addressId}")
  @Operation(
      summary = "Delete a saved address",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<Void> deleteMyAddress(
      @PathVariable UUID addressId,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    userAddressService.deleteMyAddress(email, addressId);
    return ResponseEntity.noContent().build();
  }
}
