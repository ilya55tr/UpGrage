package by.ilyatr.msaccountreservation.unit;

import static org.assertj.core.api.Assertions.assertThat;

import by.ilyatr.msaccountreservation.aop.SensitiveDataMasker;
import by.ilyatr.msaccountreservation.config.AopProperties;
import by.ilyatr.msaccountreservation.model.CreateClientRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SensitiveDataMaskerUnitTests {

  private SensitiveDataMasker masker;

  @BeforeEach
  void setUp() {
    masker = new SensitiveDataMasker(new ObjectMapper(), new AopProperties());
  }

  @Test
  void shouldMaskSensitiveFieldsInsideDtoAndKeepNonSensitiveFields() {
    CreateClientRequest request = CreateClientRequest.builder()
        .fullName("Иван Иванов")
        .citizenship("BY")
        .clientType("INDIVIDUAL")
        .documentNumber("1234567")
        .documentSeries("MP")
        .documentType("PASSPORT")
        .mdmCode(100500L)
        .build();

    String masked = masker.maskArgument("request", request);

    assertThat(masked)
        .contains("\"fullName\":\"***\"")
        .contains("\"documentNumber\":\"***\"")
        .contains("\"documentSeries\":\"***\"")
        .contains("\"citizenship\":\"BY\"")
        .contains("\"mdmCode\":100500")
        .doesNotContain("Иван Иванов")
        .doesNotContain("1234567")
        .doesNotContain("\"MP\"");
  }

  @Test
  void shouldMaskSensitiveScalarArgumentByParameterName() {
    assertThat(masker.maskArgument("fullName", "Иван Иванов")).isEqualTo("***");
    assertThat(masker.maskArgument("document_number", "999888")).isEqualTo("***");
    assertThat(masker.maskArgument("clientId", UUID.fromString("00000000-0000-0000-0000-000000000001")))
        .isEqualTo("00000000-0000-0000-0000-000000000001");
    assertThat(masker.maskArgument("fullName", null)).isEqualTo("null");
  }
}
