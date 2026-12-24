package by.ilyatr.msaccountreservation.security;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

public class KeycloakRealmRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

  private static final String REALM_ACCESS_CLAIM = "realm_access";
  private static final String ROLES_KEY = "roles";
  private static final String ROLE_PREFIX = "ROLE_";

  @Override
  public Collection<GrantedAuthority> convert(Jwt jwt) {
    Map<String, Object> realmAccess = jwt.getClaimAsMap(REALM_ACCESS_CLAIM);
    if (realmAccess == null){
      return List.of();
    }

    Object rolesObj = realmAccess.get(ROLES_KEY);

    if (!(rolesObj instanceof Collection<?> roles)){
      return List.of();
    }

    return roles.stream()
        .filter(Objects::nonNull)
        .map(Object::toString)
        .map(String::trim)
        .filter(role -> !role.isEmpty())
        .map(this::toRoleAuthority)
        .map(SimpleGrantedAuthority::new)
        .map(GrantedAuthority.class::cast)
        .toList();
  }

  private String toRoleAuthority(String role) {
    String normalized = role.toUpperCase();
    return normalized.startsWith(ROLE_PREFIX) ? normalized : ROLE_PREFIX + normalized;
  }

}
