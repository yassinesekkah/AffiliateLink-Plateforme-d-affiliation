package com.affiliatelink.security.config;

import com.affiliatelink.security.authentication.AuthController;
import com.affiliatelink.security.authentication.AuthService;
import com.affiliatelink.security.authentication.JwtService;
import com.affiliatelink.security.authentication.CustomUserDetailsService;
import com.affiliatelink.security.authentication.LoginResponse;
import com.affiliatelink.security.refresh.RefreshTokenService;
import com.affiliatelink.security.postback.PostbackTokenService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import io.jsonwebtoken.Jwts;
import javax.crypto.SecretKey;
import java.util.Date;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import javax.crypto.KeyGenerator;

import static org.hamcrest.Matchers.startsWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = AuthController.class)
@Import({SecurityConfig.class, JwtService.class})
@EnableWebSecurity
class UnauthorizedResponseTest {
    private static final String PATH = "/api/advertisers";
    @Autowired MockMvc mvc;
    @Autowired JwtService jwtService;
    @MockitoBean AuthService authService;
    @MockitoBean RefreshTokenService refreshTokens;
    @MockitoBean PostbackTokenService postbackTokens;
    private static final SecretKey SIGNING_KEY = Jwts.SIG.HS256.key().build();

    @DynamicPropertySource
    static void configureJwtSecret(DynamicPropertyRegistry properties) {
        properties.add("JWT_SECRET", () -> Base64.getEncoder().encodeToString(SIGNING_KEY.getEncoded()));
    }
    @MockitoBean CustomUserDetailsService users;

    @Test
    void generatedAccessTokenHasEmailSubjectAndFifteenMinuteLifetime() {
        String email = "advertiser@example.test";
        var authentication = new UsernamePasswordAuthenticationToken(
                email, null, List.of(new SimpleGrantedAuthority("ROLE_ADVERTISER")));

        String token = jwtService.generateToken(authentication);
        var claims = Jwts.parser().verifyWith(SIGNING_KEY).build().parseSignedClaims(token).getPayload();

        assertThat(claims.getSubject()).isEqualTo(email);
        assertThat(claims.getExpiration().getTime() - claims.getIssuedAt().getTime()).isEqualTo(900_000L);
        assertThat(claims).doesNotContainKeys("roles", "password");
    }

    @Test
    void validRefreshReturnsBothTokensWithoutBearer() throws Exception {
        when(refreshTokens.refresh("current")).thenReturn(new LoginResponse("newAccess", "newRefresh"));
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"current\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("newAccess"))
                .andExpect(jsonPath("$.refreshToken").value("newRefresh"));
    }

    @Test
    void rejectedRefreshReturnsProblemDetail() throws Exception {
        when(refreshTokens.refresh("old")).thenThrow(new BadCredentialsException("Rejected"));
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"old\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Renouvellement refusé"));
    }

    @Test
    void missingRefreshFieldReturnsBadRequest() throws Exception {
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void logoutRevokesTokenAndReturnsNoContentWithoutBearer() throws Exception {
        mvc.perform(post("/api/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"current\"}"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(refreshTokens).revoke("current");
    }

    @Test
    void logoutWithoutRefreshTokenReturnsBadRequest() throws Exception {
        mvc.perform(post("/api/auth/logout").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void missingToken() throws Exception {
        expectUnauthorized(get(PATH));
    }

    @Test
    void expiredToken() throws Exception {
        expectUnauthorized(get(PATH).header("Authorization", "Bearer " + token(SIGNING_KEY, Instant.now().minusSeconds(600))));
    }

    @Test
    void missingExpirationIsRefused() throws Exception {
        String token = Jwts.builder().issuer("affiliatelink").subject("advertiser@example.test")
                .signWith(SIGNING_KEY, Jwts.SIG.HS256).compact();
        expectUnauthorized(get(PATH).header("Authorization", "Bearer " + token));
        verifyNoInteractions(users);
    }

    @Test
    void wrongSignature() throws Exception {
        var generator = KeyGenerator.getInstance("HmacSHA256");
        generator.init(256);
        var otherKey = generator.generateKey();
        expectUnauthorized(get(PATH).header("Authorization", "Bearer " + token(otherKey, Instant.now().plusSeconds(600))));
    }

    private String token(SecretKey key, Instant expiry) {
        return Jwts.builder().issuer("affiliatelink").subject("advertiser@example.test")
                .issuedAt(Date.from(expiry.minusSeconds(900))).expiration(Date.from(expiry))
                .signWith(key, Jwts.SIG.HS256).compact();
    }

    private void expectUnauthorized(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request).andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", startsWith("Bearer")))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Authentification requise"))
                .andExpect(jsonPath("$.instance").value(PATH));
    }
}
