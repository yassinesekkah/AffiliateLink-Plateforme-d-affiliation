package com.affiliatelink.security.authentication;

import com.affiliatelink.profile.ProfileApi;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtTokenService jwtTokenService;
    private final ProfileApi profileApi;

    public AuthService(AuthenticationManager authenticationManager, JwtTokenService jwtTokenService, ProfileApi profileApi) {
        this.authenticationManager = authenticationManager;
        this.jwtTokenService = jwtTokenService;
        this.profileApi = profileApi;
    }

    public Authentication authenticate(String email, String password) {
        var attempt = UsernamePasswordAuthenticationToken.unauthenticated(
                email,
                password
        );

        return authenticationManager.authenticate(attempt);
    }

    public String login(String email, String password){
        Authentication authentication = this.authenticate(email, password);

        var account = profileApi.findAccountByEmail(authentication.getName())
                .filter(accountForLogin -> accountForLogin.active())
                .orElseThrow(() -> new BadCredentialsException("Connexion refusée"));

        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_"))
                .toList();

        return jwtTokenService.issueAccessToken(account.profileId(), roles);
    }
}
