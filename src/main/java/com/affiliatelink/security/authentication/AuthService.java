package com.affiliatelink.security.authentication;

import com.affiliatelink.security.authentication.CustomUserDetailsService.ProfileUser;
import com.affiliatelink.security.refresh.RefreshTokenService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokens;

    public AuthService(AuthenticationManager authenticationManager, JwtService jwtService,
                       RefreshTokenService refreshTokens) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.refreshTokens = refreshTokens;
    }

    public LoginResponse login(String email, String password) {
        var request = new UsernamePasswordAuthenticationToken(email, password);
        var result = authenticationManager.authenticate(request);
        var user = (ProfileUser) result.getPrincipal();
        return new LoginResponse(jwtService.generateToken(result), refreshTokens.issueFor(user.getProfileId()));
    }
}
