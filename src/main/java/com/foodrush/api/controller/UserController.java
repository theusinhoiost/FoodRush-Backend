package com.foodrush.api.controller;

import com.foodrush.api.dto.response.UserResponseDTO;
import com.foodrush.api.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
@Tag(
    name = "Users",
    description = "Endpoints for authenticated user profile retrieval and avatar image management"
)
public class UserController {

  private final UserService userService;

  @GetMapping("/me")
  @Operation(
      summary = "Get current user profile",
      description = "Retrieves the authenticated user's profile including address and temporary presigned avatar image URL.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(
      value = {
          @ApiResponse(
              responseCode = "200",
              description = "User profile retrieved successfully",
              content = @Content(
                  mediaType = "application/json",
                  schema = @Schema(implementation = UserResponseDTO.class)
              )
          ),
          @ApiResponse(responseCode = "401", description = "Missing or invalid JWT Bearer token", content = @Content),
          @ApiResponse(
              responseCode = "422",
              description = "Authenticated user not found",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
      }
  )
  public ResponseEntity<UserResponseDTO> getProfile(Principal principal) {
    return ResponseEntity.ok(userService.findByEmail(principal.getName()));
  }

  @PatchMapping(value = "/me/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(
      summary = "Upload or replace user avatar image",
      description = "Uploads a JPEG, PNG, or WebP avatar image (max 5 MB) for the authenticated user to S3/Railway Bucket, replaces any previous avatar, and returns the updated profile with a temporary presigned image URL.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(
      value = {
          @ApiResponse(
              responseCode = "200",
              description = "Avatar image uploaded successfully",
              content = @Content(
                  mediaType = "application/json",
                  schema = @Schema(implementation = UserResponseDTO.class)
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
              responseCode = "413",
              description = "Uploaded file exceeds maximum allowed size",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
          @ApiResponse(
              responseCode = "422",
              description = "User not found or invalid image format",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
      }
  )
  public ResponseEntity<UserResponseDTO> uploadAvatar(
      @Parameter(description = "Avatar image file (JPEG, PNG, or WebP, max 5 MB)", required = true)
      @RequestParam("file") MultipartFile file,
      Principal principal
  ) {
    UserResponseDTO updated = userService.uploadImageByEmail(principal.getName(), file);
    return ResponseEntity.ok(updated);
  }

  @DeleteMapping("/me/image")
  @Operation(
      summary = "Remove user avatar image",
      description = "Removes the authenticated user's avatar image reference and deletes the corresponding object from S3/Railway Bucket.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(
      value = {
          @ApiResponse(responseCode = "204", description = "Avatar image removed successfully"),
          @ApiResponse(responseCode = "401", description = "Missing or invalid JWT Bearer token", content = @Content),
          @ApiResponse(
              responseCode = "422",
              description = "Authenticated user not found",
              content = @Content(
                  mediaType = "application/problem+json",
                  schema = @Schema(implementation = ProblemDetail.class)
              )
          ),
      }
  )
  public ResponseEntity<Void> deleteAvatar(Principal principal) {
    userService.deleteImageByEmail(principal.getName());
    return ResponseEntity.noContent().build();
  }
}
