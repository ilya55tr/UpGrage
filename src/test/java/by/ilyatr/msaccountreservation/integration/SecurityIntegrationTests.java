package by.ilyatr.msaccountreservation.integration;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(properties = {
    "management.server.port=",
    "management.health.redis.enabled=false"
})
@AutoConfigureMockMvc
@AutoConfigureObservability
class SecurityIntegrationTests {

  @Container
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired
  private MockMvc mockMvc;

  @MockitoBean
  private JwtDecoder jwtDecoder;

  @MockitoBean
  private KafkaAdmin kafkaAdmin;

  @MockitoBean
  private TaskScheduler taskScheduler;

  @Test
  void shouldReturn401WhenNoTokenProvided() throws Exception {
    mockMvc.perform(get("/api/v1/clients"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void shouldReturn401WhenTokenIsInvalid() throws Exception {
    when(jwtDecoder.decode("invalid"))
        .thenThrow(new BadJwtException("Invalid JWT"));

    mockMvc.perform(get("/api/v1/clients")
            .header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void shouldReturn200WhenValidUserJwtProvided() throws Exception {
    mockMvc.perform(get("/api/v1/clients")
            .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
        .andExpect(status().isOk());
  }

  @Test
  void shouldReturn403WhenUserCallsDeleteEndpoint() throws Exception {
    mockMvc.perform(delete("/api/v1/clients/{id}", UUID.randomUUID())
            .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void shouldAllowAdminToCallDeleteEndpoint() throws Exception {
    mockMvc.perform(delete("/api/v1/clients/{id}", UUID.randomUUID())
            .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isNotFound());
  }

  @Test
  void shouldAllowActuatorHealthAndPrometheusWithoutToken() throws Exception {
    mockMvc.perform(get("/actuator/health"))
        .andExpect(status().isOk());

    mockMvc.perform(get("/actuator/prometheus"))
        .andExpect(status().isOk());
  }

  @Test
  void shouldRequireAuthForActuatorThreaddump() throws Exception {
    mockMvc.perform(get("/actuator/threaddump"))
        .andExpect(status().isUnauthorized());
  }
}
