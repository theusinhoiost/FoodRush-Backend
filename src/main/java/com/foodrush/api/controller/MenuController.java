package com.foodrush.api.controller;

import com.foodrush.api.dto.request.MenuItemRequestDTO;
import com.foodrush.api.dto.request.MenuItemSizeStockUpdateRequestDTO;
import com.foodrush.api.dto.response.MenuItemResponseDTO;
import com.foodrush.api.dto.response.MenuItemSizeDetailDTO;
import com.foodrush.api.service.MenuService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping
@RequiredArgsConstructor
@Tag(
    name = "Menu",
    description = "Endpoints for exploring restaurant menus, managing dishes, sizes, and complement customization options"
)
public class MenuController {

  private final MenuService menuService;

  @GetMapping("/restaurants/{restaurantId}/menu")
  @Operation(
      summary = "Get full restaurant menu",
      description = "Retrieves the complete catalog of active dishes for a restaurant, including available sizes, stock inventory, and complement groups."
  )
  @ApiResponses(
      value = {
          @ApiResponse(
              responseCode = "200",
              description = "Menu retrieved successfully",
              content = @Content(
                  mediaType = "application/json",
                  array = @ArraySchema(schema = @Schema(implementation = MenuItemResponseDTO.class))
              )
          ),
          @ApiResponse(
              responseCode = "422",
              description = "Restaurant not found with the specified ID",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
      }
  )
  public ResponseEntity<List<MenuItemResponseDTO>> getRestaurantMenu(
      @Parameter(description = "Unique UUID of the restaurant", required = true)
      @PathVariable UUID restaurantId
  ) {
    List<MenuItemResponseDTO> menu = menuService.findMenuByRestaurant(restaurantId);
    return ResponseEntity.ok(menu);
  }

  @GetMapping("/menu-items/{id}")
  @Operation(
      summary = "Get menu item by ID",
      description = "Retrieves individual dish details, size variations, and complement groups."
  )
  @ApiResponses(
      value = {
          @ApiResponse(
              responseCode = "200",
              description = "Menu item found",
              content = @Content(
                  mediaType = "application/json",
                  schema = @Schema(implementation = MenuItemResponseDTO.class)
              )
          ),
          @ApiResponse(
              responseCode = "422",
              description = "Menu item not found with the specified ID",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
      }
  )
  public ResponseEntity<MenuItemResponseDTO> getMenuItemById(
      @Parameter(description = "Unique UUID of the menu item", required = true)
      @PathVariable UUID id
  ) {
    MenuItemResponseDTO item = menuService.findById(id);
    return ResponseEntity.ok(item);
  }

  @PostMapping("/restaurants/{restaurantId}/menu-items")
  @Operation(
      summary = "Add a new dish to restaurant menu",
      description = "Creates a new menu item belonging to the specified restaurant along with sizes and complement groups.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(
      value = {
          @ApiResponse(
              responseCode = "201",
              description = "Menu item created successfully",
              content = @Content(
                  mediaType = "application/json",
                  schema = @Schema(implementation = MenuItemResponseDTO.class)
              )
          ),
          @ApiResponse(
              responseCode = "400",
              description = "Validation error on payload",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
          @ApiResponse(
              responseCode = "401",
              description = "Missing or invalid JWT Bearer token",
              content = @Content
          ),
          @ApiResponse(
              responseCode = "422",
              description = "Restaurant not found with the specified ID",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
      }
  )
  public ResponseEntity<MenuItemResponseDTO> createMenuItem(
      @Parameter(description = "Unique UUID of the restaurant", required = true)
      @PathVariable UUID restaurantId,
      @RequestBody @Valid MenuItemRequestDTO dto,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    MenuItemResponseDTO created = menuService.create(restaurantId, dto, email);
    return ResponseEntity.status(HttpStatus.CREATED).body(created);
  }

  @PatchMapping("/menu-items/{id}/toggle-available")
  @Operation(
      summary = "Toggle dish availability",
      description = "Enables or disables visibility of a dish on the public menu.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(
      value = {
          @ApiResponse(
              responseCode = "200",
              description = "Availability toggled successfully",
              content = @Content(
                  mediaType = "application/json",
                  schema = @Schema(implementation = MenuItemResponseDTO.class)
              )
          ),
          @ApiResponse(
              responseCode = "401",
              description = "Missing or invalid JWT Bearer token",
              content = @Content
          ),
          @ApiResponse(
              responseCode = "422",
              description = "Menu item not found with the specified ID",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
      }
  )
  public ResponseEntity<MenuItemResponseDTO> toggleAvailable(
      @Parameter(description = "Unique UUID of the menu item", required = true)
      @PathVariable UUID id,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    MenuItemResponseDTO updated = menuService.toggleAvailability(id, email);
    return ResponseEntity.ok(updated);
  }

  @DeleteMapping("/menu-items/{id}")
  @Operation(
      summary = "Delete menu item",
      description = "Permanently removes a menu item from the restaurant catalog.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(
      value = {
          @ApiResponse(
              responseCode = "204",
              description = "Menu item deleted successfully"
          ),
          @ApiResponse(
              responseCode = "401",
              description = "Missing or invalid JWT Bearer token",
              content = @Content
          ),
          @ApiResponse(
              responseCode = "422",
              description = "Menu item not found with the specified ID",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
      }
  )
  public ResponseEntity<Void> deleteMenuItem(
      @Parameter(description = "Unique UUID of the menu item", required = true)
      @PathVariable UUID id,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    menuService.delete(id, email);
    return ResponseEntity.noContent().build();
  }

  @PatchMapping(value = "/menu-items/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(
      summary = "Upload or replace dish image",
      description = "Uploads a JPEG, PNG, or WebP image (max 5 MB) for a menu item to S3/Railway Bucket, replaces any previous image, and returns the updated dish with a temporary presigned image URL.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(
      value = {
          @ApiResponse(
              responseCode = "200",
              description = "Dish image uploaded successfully",
              content = @Content(
                  mediaType = "application/json",
                  schema = @Schema(implementation = MenuItemResponseDTO.class)
              )
          ),
          @ApiResponse(
              responseCode = "400",
              description = "Missing file part in multipart request",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
          @ApiResponse(responseCode = "401", description = "Missing or invalid JWT Bearer token", content = @Content),
          @ApiResponse(
              responseCode = "403",
              description = "Access denied: authenticated user is not the restaurant owner or admin",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
          @ApiResponse(
              responseCode = "413",
              description = "Uploaded file exceeds maximum allowed size",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
          @ApiResponse(
              responseCode = "422",
              description = "Menu item not found or invalid image format",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
      }
  )
  public ResponseEntity<MenuItemResponseDTO> uploadMenuItemImage(
      @Parameter(description = "Unique UUID of the menu item", required = true)
      @PathVariable UUID id,
      @Parameter(description = "Image file (JPEG, PNG, or WebP, max 5 MB)", required = true)
      @RequestParam("file") MultipartFile file,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    MenuItemResponseDTO updated = menuService.uploadImage(id, file, email);
    return ResponseEntity.ok(updated);
  }

  @DeleteMapping("/menu-items/{id}/image")
  @Operation(
      summary = "Remove dish image",
      description = "Removes the dish's image reference and deletes the corresponding object from S3/Railway Bucket.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(
      value = {
          @ApiResponse(responseCode = "204", description = "Dish image removed successfully"),
          @ApiResponse(responseCode = "401", description = "Missing or invalid JWT Bearer token", content = @Content),
          @ApiResponse(
              responseCode = "403",
              description = "Access denied: authenticated user is not the restaurant owner or admin",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
          @ApiResponse(
              responseCode = "422",
              description = "Menu item not found with the specified ID",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
      }
  )
  public ResponseEntity<Void> deleteMenuItemImage(
      @Parameter(description = "Unique UUID of the menu item", required = true)
      @PathVariable UUID id,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    menuService.deleteImage(id, email);
    return ResponseEntity.noContent().build();
  }

  @PatchMapping("/menu-items/sizes/{sizeId}/stock")
  @Operation(
      summary = "Update menu item size stock and low-stock alert threshold",
      description = "Updates available stock, reference initial stock, and low-stock alert percentage for a menu item size.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<MenuItemSizeDetailDTO> updateSizeStock(
      @PathVariable UUID sizeId,
      @RequestBody @Valid MenuItemSizeStockUpdateRequestDTO dto,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    MenuItemSizeDetailDTO updated = menuService.updateSizeStock(sizeId, dto, email);
    return ResponseEntity.ok(updated);
  }
}

