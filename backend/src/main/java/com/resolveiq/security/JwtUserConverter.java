package com.resolveiq.security;

import com.resolveiq.enums.RoleName;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class JwtUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Set<RoleName> roles = jwt.getClaimAsStringList("roles").stream()
                .map(RoleName::valueOf)
                .collect(Collectors.toUnmodifiableSet());
        AuthenticatedUser user = new AuthenticatedUser(UUID.fromString(jwt.getSubject()),
                jwt.getClaimAsString("email"), jwt.getClaimAsString("name"), roles);
        var authorities = roles.stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
        return UsernamePasswordAuthenticationToken.authenticated(user, jwt.getTokenValue(), authorities);
    }
}
