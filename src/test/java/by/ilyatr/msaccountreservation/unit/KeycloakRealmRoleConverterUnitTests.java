package by.ilyatr.msaccountreservation.unit;

import static org.assertj.core.api.Assertions.assertThat;

import by.ilyatr.msaccountreservation.security.KeycloakRealmRoleConverter;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class KeycloakRealmRoleConverterUnitTests {

  private final KeycloakRealmRoleConverter converter = new KeycloakRealmRoleConverter();

  @Test
  void extractsAndNormalizesRealmRoles() {
    Jwt jwt = Jwt.withTokenValue("test-value")
        .header("alg", "none")
        .claim("realm_access", Map.of("roles", Arrays.asList("user", "ROLE_ADMIN", " ", null)))
        .build();

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertThat(authorities)
        .extracting(GrantedAuthority::getAuthority)
        .containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
  }

  @Test
  void returnsEmptyCollectionWhenRealmAccessIsMissing() {
    Jwt jwt = Jwt.withTokenValue("test-value")
        .header("alg", "none")
        .claim("sub", "test-subject")
        .build();

    Collection<GrantedAuthority> authorities = converter.convert(jwt);

    assertThat(authorities).isEmpty();
  }
}
