package com.foodrush.api.service;

import com.foodrush.api.dto.request.AddressRequestDTO;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Address;
import com.opencagedata.jopencage.JOpenCageGeocoder;
import com.opencagedata.jopencage.model.JOpenCageForwardRequest;
import com.opencagedata.jopencage.model.JOpenCageLatLng;
import com.opencagedata.jopencage.model.JOpenCageResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class GeocodingService {

  private final RestClient restClient;
  private final JOpenCageGeocoder jOpenCageGeocoder;

  @Autowired
  public GeocodingService(
    @Value("${opencage.api.key:}") String openCageApiKey
  ) {
    this.restClient = RestClient.builder()
      .defaultHeader("User-Agent", "FoodRushAPI/1.0")
      .build();
    this.jOpenCageGeocoder = (openCageApiKey != null && !openCageApiKey.isBlank())
      ? new JOpenCageGeocoder(openCageApiKey)
      : null;
  }

  public GeocodingService() {
    this("");
  }

  public GeocodingService(RestClient restClient) {
    this(restClient, null);
  }

  public GeocodingService(
    RestClient restClient,
    JOpenCageGeocoder jOpenCageGeocoder
  ) {
    this.restClient = restClient;
    this.jOpenCageGeocoder = jOpenCageGeocoder;
  }

  public Address resolveAddress(AddressRequestDTO dto) {
    boolean hasCep = dto.cep() != null && !dto.cep().isBlank();

    if (hasCep) {
      String cleanCep = dto.cep().replaceAll("\\D", "");
      if (cleanCep.length() != 8) {
        throw new BusinessException("O CEP informado é inválido (use 8 dígitos): " + dto.cep());
      }

      BrasilApiCepResponse cepData = fetchCepFromBrasilApi(cleanCep);

      String street = isNotBlank(dto.street())
          ? dto.street().trim()
          : (isNotBlank(cepData.street()) ? cepData.street().trim() : "N/A");
      String neighborhood = isNotBlank(dto.neighborhood())
          ? dto.neighborhood().trim()
          : (isNotBlank(cepData.neighborhood()) ? cepData.neighborhood().trim() : "Centro");
      String city = isNotBlank(dto.city()) ? dto.city().trim() : cepData.city();
      String state = isNotBlank(dto.state()) ? dto.state().trim().toUpperCase() : cepData.state();

      BigDecimal latitude;
      BigDecimal longitude;

      // 1. Prioritize OpenCage Geocoder for exact street + number coordinate resolution when configured
      OpenCageResult openCageResult = fetchFromOpenCage(
          street,
          dto.number(),
          neighborhood,
          city,
          state,
          cleanCep
      );

      if (openCageResult != null) {
        latitude = openCageResult.latitude();
        longitude = openCageResult.longitude();
      } else if (
          cepData.location() != null &&
          cepData.location().coordinates() != null &&
          cepData.location().coordinates().latitude() != null &&
          cepData.location().coordinates().longitude() != null &&
          !cepData.location().coordinates().latitude().isBlank() &&
          !cepData.location().coordinates().longitude().isBlank()
      ) {
        // 2. Fallback to BrasilAPI CEP v2 coordinates
        latitude = new BigDecimal(
            cepData.location().coordinates().latitude()
        ).setScale(6, RoundingMode.HALF_UP);
        longitude = new BigDecimal(
            cepData.location().coordinates().longitude()
        ).setScale(6, RoundingMode.HALF_UP);
      } else {
        latitude = BigDecimal.ZERO.setScale(6, RoundingMode.HALF_UP);
        longitude = BigDecimal.ZERO.setScale(6, RoundingMode.HALF_UP);
      }

      return Address.builder()
          .cep(cleanCep)
          .street(street)
          .number(dto.number())
          .complement(dto.complement())
          .neighborhood(neighborhood)
          .city(city)
          .state(state)
          .latitude(latitude)
          .longitude(longitude)
          .build();
    }

    // Full street address without CEP
    if (!isNotBlank(dto.street()) || !isNotBlank(dto.city()) || !isNotBlank(dto.state())) {
      throw new BusinessException(
          "Informe um CEP válido ou o endereço completo (rua, cidade e UF)."
      );
    }

    String street = dto.street().trim();
    String neighborhood = isNotBlank(dto.neighborhood()) ? dto.neighborhood().trim() : "Centro";
    String city = dto.city().trim();
    String state = dto.state().trim().toUpperCase();

    OpenCageResult openCageResult = fetchFromOpenCage(
        street,
        dto.number(),
        neighborhood,
        city,
        state,
        null
    );

    BigDecimal latitude = openCageResult != null
        ? openCageResult.latitude()
        : BigDecimal.ZERO.setScale(6, RoundingMode.HALF_UP);
    BigDecimal longitude = openCageResult != null
        ? openCageResult.longitude()
        : BigDecimal.ZERO.setScale(6, RoundingMode.HALF_UP);
    String resolvedCep = openCageResult != null ? openCageResult.postcode() : null;

    return Address.builder()
        .cep(resolvedCep)
        .street(street)
        .number(dto.number())
        .complement(dto.complement())
        .neighborhood(neighborhood)
        .city(city)
        .state(state)
        .latitude(latitude)
        .longitude(longitude)
        .build();
  }

  private boolean isNotBlank(String value) {
    return value != null && !value.isBlank();
  }

  private BrasilApiCepResponse fetchCepFromBrasilApi(String cleanCep) {
    try {
      BrasilApiCepResponse response = restClient
        .get()
        .uri("https://brasilapi.com.br/api/cep/v2/{cep}", cleanCep)
        .retrieve()
        .body(BrasilApiCepResponse.class);

      if (response == null || response.city() == null) {
        throw new BusinessException(
          "CEP não encontrado ou inválido: " + cleanCep
        );
      }
      return response;
    } catch (RestClientException e) {
      throw new BusinessException(
        "Não foi possível localizar o CEP informado: " + cleanCep
      );
    }
  }

  private OpenCageResult fetchFromOpenCage(
    String street,
    String number,
    String neighborhood,
    String city,
    String state,
    String cep
  ) {
    if (jOpenCageGeocoder == null) {
      return null;
    }
    try {
      String query = String.format(
        "%s, %s, %s, %s - %s%s, Brazil",
        street != null ? street : "",
        number != null ? number : "",
        neighborhood != null ? neighborhood : "",
        city != null ? city : "",
        state != null ? state : "",
        isNotBlank(cep) ? ", " + cep : ""
      );

      JOpenCageForwardRequest request = new JOpenCageForwardRequest(query);
      request.setRestrictToCountryCode("br");
      request.setLanguage("pt");
      request.setLimit(1);
      request.setNoAnnotations(false);

      JOpenCageResponse response = jOpenCageGeocoder.forward(request);
      if (response != null) {
        JOpenCageLatLng firstPosition = response.getFirstPosition();
        if (
          firstPosition != null &&
          firstPosition.getLat() != null &&
          firstPosition.getLng() != null
        ) {
          String postcode = null;
          if (
            response.getResults() != null &&
            !response.getResults().isEmpty() &&
            response.getResults().get(0).getComponents() != null &&
            response.getResults().get(0).getComponents().getPostcode() != null
          ) {
            String digits = response.getResults().get(0).getComponents().getPostcode().replaceAll("\\D", "");
            if (digits.length() == 8) {
              postcode = digits;
            }
          }
          return new OpenCageResult(
            BigDecimal.valueOf(firstPosition.getLat()).setScale(6, RoundingMode.HALF_UP),
            BigDecimal.valueOf(firstPosition.getLng()).setScale(6, RoundingMode.HALF_UP),
            postcode
          );
        }
      }
    } catch (Exception ignored) {
      // Silent fallback to BrasilAPI coordinates if OpenCage is unavailable or quota is exceeded
    }
    return null;
  }

  public record OpenCageResult(BigDecimal latitude, BigDecimal longitude, String postcode) {}

  public record BrasilApiCepResponse(
    String cep,
    String state,
    String city,
    String neighborhood,
    String street,
    LocationData location
  ) {}

  public record LocationData(String type, CoordinatesData coordinates) {}

  public record CoordinatesData(String longitude, String latitude) {}
}

