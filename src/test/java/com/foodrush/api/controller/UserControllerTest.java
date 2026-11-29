package com.foodrush.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.foodrush.api.dto.response.UserResponseDTO;
import com.foodrush.api.service.UserService;
import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class UserControllerTest {

  @Mock
  private UserService userService;

  @InjectMocks
  private UserController userController;

  private UserResponseDTO sampleUser(String imageUrl) {
    return new UserResponseDTO(
        UUID.randomUUID(),
        "Matheus",
        "matheus@foodrush.com",
        "11991112222",
        "52998224725",
        "CLIENT",
        true,
        null,
        OffsetDateTime.now(),
        imageUrl
    );
  }

  @Test
  @DisplayName("GET /users/me deve retornar o perfil do usuário autenticado")
  void shouldReturnCurrentUserProfile() {
    Principal principal = () -> "matheus@foodrush.com";
    UserResponseDTO dto = sampleUser("https://storage.railway.app/presigned-avatar");
    when(userService.findByEmail("matheus@foodrush.com")).thenReturn(dto);

    ResponseEntity<UserResponseDTO> response = userController.getProfile(principal);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody()).isEqualTo(dto);
    verify(userService).findByEmail("matheus@foodrush.com");
  }

  @Test
  @DisplayName("PATCH /users/me/image deve fazer upload do avatar e retornar 200 OK")
  void shouldUploadAvatar() {
    Principal principal = () -> "matheus@foodrush.com";
    MockMultipartFile file = new MockMultipartFile("file", "avatar.jpg", "image/jpeg", new byte[] { 1, 2, 3 });
    UserResponseDTO dto = sampleUser("https://storage.railway.app/new-avatar");
    when(userService.uploadImageByEmail("matheus@foodrush.com", file)).thenReturn(dto);

    ResponseEntity<UserResponseDTO> response = userController.uploadAvatar(file, principal);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody().imageUrl()).isEqualTo("https://storage.railway.app/new-avatar");
    verify(userService).uploadImageByEmail("matheus@foodrush.com", file);
  }

  @Test
  @DisplayName("DELETE /users/me/image deve remover o avatar e retornar 204 No Content")
  void shouldDeleteAvatar() {
    Principal principal = () -> "matheus@foodrush.com";

    ResponseEntity<Void> response = userController.deleteAvatar(principal);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    verify(userService).deleteImageByEmail("matheus@foodrush.com");
  }
}
