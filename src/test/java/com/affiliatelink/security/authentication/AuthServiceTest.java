package com.affiliatelink.security.authentication;

import com.affiliatelink.profile.AccountForLogin;
import com.affiliatelink.profile.ProfileApi;
import com.affiliatelink.security.refresh.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    private final AuthenticationManager manager = mock(AuthenticationManager.class);
    private final JwtTokenService jwt = mock(JwtTokenService.class);
    private final ProfileApi profiles = mock(ProfileApi.class);
    private final RefreshTokenService refresh = mock(RefreshTokenService.class);
    private final AuthService service = new AuthService(manager, jwt, profiles, refresh);
    private final String email = "publisher@example.test";

    @Test
    void activeAccountReceivesBothTokens() {
        authenticatedAccount(true);
        when(jwt.issueAccessToken(12L, List.of("ROLE_PUBLISHER"))).thenReturn("access");
        when(refresh.issueFor(12L)).thenReturn("refresh");

        assertEquals(new LoginResponse("access", "refresh"), service.login(email, "password"));
    }

    @Test
    void inactiveAccountReceivesNoTokens() {
        authenticatedAccount(false);
        assertThrows(BadCredentialsException.class, () -> service.login(email, "password"));
        verifyNoInteractions(jwt, refresh);
    }

    @Test
    void rejectedCredentialsProduceNoTokens() {
        when(manager.authenticate(any())).thenThrow(new BadCredentialsException("Rejected"));
        assertThrows(BadCredentialsException.class, () -> service.login(email, "invalid"));
        verifyNoInteractions(profiles, jwt, refresh);
    }

    private void authenticatedAccount(boolean active) {
        var authentication = UsernamePasswordAuthenticationToken.authenticated(email, null,
                List.of(new SimpleGrantedAuthority("ROLE_PUBLISHER")));
        when(manager.authenticate(any())).thenReturn(authentication);
        when(profiles.findAccountByEmail(email)).thenReturn(Optional.of(new AccountForLogin(12L, email, active)));
    }
}
