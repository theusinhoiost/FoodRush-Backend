package com.foodrush.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(
  description = "Hybrid address input payload: accepts either a Brazilian postal code (CEP) with number (auto-resolved), a CEP with manual street/neighborhood overrides (for single-CEP cities), or a full street address without CEP."
)
public record AddressRequestDTO(
  @Schema(
    description = "Brazilian postal code (CEP) with 8 digits (hyphen optional). Optional when street, city, and state are provided.",
    example = "01001-000"
  )
  String cep,

  @Schema(description = "Building or street number", example = "100")
  @NotBlank(message = "O número do endereço é obrigatório")
  @Size(max = 20, message = "O número deve ter no máximo 20 caracteres")
  String number,

  @Schema(
    description = "Optional address complement (apartment, suite, store number)",
    example = "Store 1"
  )
  @Size(max = 100, message = "O complemento deve ter no máximo 100 caracteres")
  String complement,

  @Schema(
    description = "Optional street name (used when CEP is unknown or for single-CEP cities)",
    example = "Avenida Paulista"
  )
  @Size(max = 150, message = "O logradouro deve ter no máximo 150 caracteres")
  String street,

  @Schema(
    description = "Optional neighborhood name",
    example = "Bela Vista"
  )
  @Size(max = 100, message = "O bairro deve ter no máximo 100 caracteres")
  String neighborhood,

  @Schema(
    description = "City name (required when CEP is omitted)",
    example = "São Paulo"
  )
  @Size(max = 100, message = "A cidade deve ter no máximo 100 caracteres")
  String city,

  @Schema(
    description = "2-letter Brazilian state code (UF, required when CEP is omitted)",
    example = "SP"
  )
  @Size(max = 2, message = "A UF deve ter 2 caracteres")
  String state
) {
  public AddressRequestDTO(String cep, String number, String complement) {
    this(cep, number, complement, null, null, null, null);
  }

  @AssertTrue(
    message = "Informe um CEP válido (8 dígitos) ou o endereço por extenso (rua, cidade e UF)."
  )
  public boolean isCepOrFullAddressValid() {
    boolean hasCep = cep != null && !cep.isBlank();
    if (hasCep) {
      return cep.trim().matches("^\\d{5}-?\\d{3}$");
    }
    return street != null && !street.isBlank()
        && city != null && !city.isBlank()
        && state != null && state.trim().length() == 2;
  }
}
