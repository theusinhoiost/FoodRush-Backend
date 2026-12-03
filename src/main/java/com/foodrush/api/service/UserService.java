package com.foodrush.api.service;

import com.foodrush.api.dto.request.UserPatchRequestDTO;
import com.foodrush.api.dto.request.UserRequestDTO;
import com.foodrush.api.dto.response.UserResponseDTO;
import com.foodrush.api.enums.RoleType;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Address;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.UserRepository;
import com.foodrush.api.security.DataEncryptionService;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class UserService {

  private static final String STORAGE_FOLDER = "users";

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;
  private final GeocodingService geocodingService;
  private final StorageService storageService;
  private final DataEncryptionService dataEncryptionService;

  public UserService(
    UserRepository userRepository,
    PasswordEncoder passwordEncoder,
    GeocodingService geocodingService,
    StorageService storageService,
    DataEncryptionService dataEncryptionService
  ) {
    this.userRepository = userRepository;
    this.passwordEncoder = passwordEncoder;
    this.geocodingService = geocodingService;
    this.storageService = storageService;
    this.dataEncryptionService = dataEncryptionService;
  }

  @CacheEvict(value = "users", allEntries = true)
  @Transactional
  public UserResponseDTO create(UserRequestDTO dto) {
    if (userRepository.existsByPhone(dto.phone())) {
      throw new BusinessException("Já existe um usuário cadastrado com este telefone.");
    }
    if (userRepository.existsByEmail(dto.email())) {
      throw new BusinessException("Já existe um usuário cadastrado com este e-mail.");
    }
    String cleanCpf = normalizeCpf(dto.cpf());
    String cpfHash = computeCpfHash(cleanCpf);
    if (cleanCpf != null && cpfExists(cleanCpf, cpfHash)) {
      throw new BusinessException("Já existe um usuário cadastrado com este CPF.");
    }

    RoleType role = parseRole(dto.role());
    if (role == RoleType.ADMIN) {
      throw new BusinessException(
        "Não é permitido registrar contas com perfil ADMIN publicamente."
      );
    }
    String encodedPassword = passwordEncoder != null
      ? passwordEncoder.encode(dto.password())
      : dto.password();
    Address resolvedAddress = dto.address() != null
      ? geocodingService.resolveAddress(dto.address())
      : null;

    User user = User.builder()
      .name(dto.name())
      .email(dto.email())
      .password(encodedPassword)
      .phone(dto.phone())
      .cpf(cleanCpf)
      .cpfHash(cpfHash)
      .role(role)
      .active(true)
      .address(resolvedAddress)
      .build();

    User savedUser = userRepository.save(user);
    return toDTO(savedUser);
  }

  @Cacheable(value = "users")
  @Transactional(readOnly = true)
  public List<UserResponseDTO> findAll() {
    return userRepository
      .findAll()
      .stream()
      .map(this::toDTO)
      .collect(Collectors.toList());
  }

  @Cacheable(value = "users", key = "#id")
  @Transactional(readOnly = true)
  public UserResponseDTO findById(UUID id) {
    User user = userRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Usuário não encontrado."));
    return toDTO(user);
  }

  @Transactional(readOnly = true)
  public UserResponseDTO findByEmail(String email) {
    User user = userRepository
      .findByEmail(email)
      .orElseThrow(() -> new BusinessException("Usuário não encontrado."));
    return toDTO(user);
  }

  @CacheEvict(value = "users", allEntries = true)
  @Transactional
  public UserResponseDTO toggleActiveStatus(UUID id) {
    User user = userRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Usuário não encontrado."));

    user.setActive(!user.getActive());
    User updatedUser = userRepository.save(user);
    return toDTO(updatedUser);
  }

  @CacheEvict(value = "users", allEntries = true)
  @Transactional
  public UserResponseDTO update(UUID id, UserRequestDTO dto) {
    User user = userRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Usuário não encontrado."));

    if (
      !user.getEmail().equals(dto.email()) &&
      userRepository.existsByEmail(dto.email())
    ) {
      throw new BusinessException(
        "Já existe outro usuário cadastrado com este e-mail."
      );
    }

    if (
      !user.getPhone().equals(dto.phone()) &&
      userRepository.existsByPhone(dto.phone())
    ) {
      throw new BusinessException(
        "Já existe outro usuário cadastrado com este telefone."
      );
    }

    String cleanCpf = normalizeCpf(dto.cpf());
    String cpfHash = computeCpfHash(cleanCpf);
    if (
      cleanCpf != null &&
      !cleanCpf.equals(normalizeCpf(user.getCpf())) &&
      cpfExists(cleanCpf, cpfHash)
    ) {
      throw new BusinessException(
        "Já existe outro usuário cadastrado com este CPF."
      );
    }

    RoleType role = parseRole(dto.role());
    if (role == RoleType.ADMIN) {
      throw new BusinessException(
        "Não é permitido registrar contas com perfil ADMIN publicamente."
      );
    }
    String encodedPassword = passwordEncoder != null
      ? passwordEncoder.encode(dto.password())
      : dto.password();

    user.setName(dto.name());
    user.setEmail(dto.email());
    user.setPassword(encodedPassword);
    user.setPhone(dto.phone());
    user.setCpf(cleanCpf);
    user.setCpfHash(cpfHash);
    user.setRole(role);

    if (dto.address() != null) {
      user.setAddress(geocodingService.resolveAddress(dto.address()));
    }

    User updatedUser = userRepository.save(user);
    return toDTO(updatedUser);
  }

  @CacheEvict(value = "users", allEntries = true)
  @Transactional
  public UserResponseDTO patch(UUID id, UserPatchRequestDTO dto) {
    User user = userRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Usuário não encontrado."));

    if (dto.name() != null && !dto.name().isBlank()) {
      user.setName(dto.name());
    }

    if (dto.email() != null && !dto.email().isBlank()) {
      if (
        !user.getEmail().equals(dto.email()) &&
        userRepository.existsByEmail(dto.email())
      ) {
        throw new BusinessException(
          "Já existe outro usuário cadastrado com este e-mail."
        );
      }
      user.setEmail(dto.email());
    }

    if (dto.phone() != null && !dto.phone().isBlank()) {
      if (
        !user.getPhone().equals(dto.phone()) &&
        userRepository.existsByPhone(dto.phone())
      ) {
        throw new BusinessException(
          "Já existe outro usuário cadastrado com este telefone."
        );
      }
      user.setPhone(dto.phone());
    }

    if (dto.address() != null) {
      user.setAddress(geocodingService.resolveAddress(dto.address()));
    }

    User updatedUser = userRepository.save(user);
    return toDTO(updatedUser);
  }

  @CacheEvict(value = "users", allEntries = true)
  @Transactional
  public UserResponseDTO uploadImageByEmail(String email, MultipartFile file) {
    User user = userRepository
      .findByEmail(email)
      .orElseThrow(() -> new BusinessException("Usuário não encontrado."));

    String previousKey = user.getImageKey();
    String newKey = storageService.uploadImage(STORAGE_FOLDER, user.getId(), file);

    user.setImageKey(newKey);
    User updatedUser = userRepository.save(user);

    if (previousKey != null && !previousKey.isBlank()) {
      storageService.delete(previousKey);
    }

    return toDTO(updatedUser);
  }

  @CacheEvict(value = "users", allEntries = true)
  @Transactional
  public void deleteImageByEmail(String email) {
    User user = userRepository
      .findByEmail(email)
      .orElseThrow(() -> new BusinessException("Usuário não encontrado."));

    String previousKey = user.getImageKey();
    if (previousKey != null && !previousKey.isBlank()) {
      user.setImageKey(null);
      userRepository.save(user);
      storageService.delete(previousKey);
    }
  }

  private String normalizeCpf(String cpf) {
    if (cpf == null || cpf.isBlank()) {
      return null;
    }
    String digits = cpf.replaceAll("\\D", "");
    return digits.isEmpty() ? null : digits;
  }

  private String computeCpfHash(String cleanCpf) {
    if (cleanCpf == null || dataEncryptionService == null) {
      return null;
    }
    return dataEncryptionService.hashCpf(cleanCpf);
  }

  private boolean cpfExists(String cleanCpf, String cpfHash) {
    if (cpfHash != null && userRepository.existsByCpfHash(cpfHash)) {
      return true;
    }
    return userRepository.existsByCpf(cleanCpf);
  }

  private UserResponseDTO toDTO(User user) {
    String imageUrl = storageService != null
      ? storageService.generatePresignedUrl(user.getImageKey())
      : null;
    return UserResponseDTO.fromEntity(user, imageUrl);
  }

  private RoleType parseRole(String roleStr) {
    if (roleStr == null || roleStr.isBlank()) {
      return RoleType.CLIENT;
    }
    try {
      return RoleType.valueOf(roleStr.trim().toUpperCase());
    } catch (IllegalArgumentException e) {
      throw new BusinessException("Perfil (role) inválido: " + roleStr);
    }
  }
}
