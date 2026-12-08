package com.affiliatelink.security.authentication;

import com.affiliatelink.security.authentication.CustomUserDetailsService.ProfileUser;
import com.affiliatelink.security.refresh.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    private static final String EMAIL = "publisher@example.test";
    private static final String PASSWORD = "test-password";
    private final CustomUserDetailsService users = mock();
    private final JwtService jwt = mock();
    private final RefreshTokenService refresh = mock();
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final AuthService service = new AuthService(manager(), jwt, refresh);

    @Test
    void validPasswordReturnsBothTokens() {
        when(users.loadUserByUsername(EMAIL)).thenReturn(account(true));
        when(jwt.generateToken(argThat(auth -> auth.isAuthenticated() && EMAIL.equals(auth.getName()))))
                .thenReturn("access");
        when(refresh.issueFor(12L)).thenReturn("refresh");

        assertEquals(new LoginResponse("access", "refresh"), service.login(EMAIL, PASSWORD));
    }

    @Test
    void disabledAccountReceivesNoTokens() {
        when(users.loadUserByUsername(EMAIL)).thenReturn(account(false));

        assertThrows(DisabledException.class, () -> service.login(EMAIL, PASSWORD));
        verifyNoInteractions(jwt, refresh);
    }

    @Test
    void wrongPasswordReceivesNoTokens() {
        when(users.loadUserByUsername(EMAIL)).thenReturn(account(true));

        assertThrows(BadCredentialsException.class, () -> service.login(EMAIL, "invalid"));
        verifyNoInteractions(jwt, refresh);
    }

    private ProviderManager manager() {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    private ProfileUser account(boolean enabled) {
        return new ProfileUser(12L, EMAIL, encoder.encode(PASSWORD), enabled, "PUBLISHER");
    }
}
