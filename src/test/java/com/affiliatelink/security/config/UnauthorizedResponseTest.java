package com.affiliatelink.security.config;

import com.affiliatelink.security.authentication.ActiveAccountJwtValidator;
import com.affiliatelink.security.authentication.AuthController;
import com.affiliatelink.security.authentication.AuthService;
import com.affiliatelink.security.authentication.LoginResponse;
import com.affiliatelink.security.refresh.RefreshTokenService;
import org.springframework.security.authentication.BadCredentialsException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;
import javax.crypto.KeyGenerator;

import static org.hamcrest.Matchers.startsWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = AuthController.class,
        properties = "AFFILIATELINK_JWT_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@Import(SecurityConfiguration.class)
@EnableWebSecurity
class UnauthorizedResponseTest {
    private static final String PATH = "/api/advertisers";
    @Autowired MockMvc mvc;
    @Autowired JwtEncoder encoder;
    @Autowired JwtAuthenticationConverter converter;
    @MockitoBean AuthService authService;
    @MockitoBean RefreshTokenService refreshTokens;
    @MockitoBean UserDetailsService users;
    @MockitoBean ActiveAccountJwtValidator activeAccounts;

    @Test
    void jwtRolesAreMappedWithoutAddingAnotherPrefix() {
        var jwt = Jwt.withTokenValue("test-token").header("alg", "HS256").subject("1")
                .claim("roles", List.of("ROLE_ADMIN", "ROLE_ADVERTISER", "ROLE_PUBLISHER"))
                .build();

        assertThat(converter.convert(jwt).getAuthorities())
                .extracting(authority -> authority.getAuthority())
                .contains("ROLE_ADMIN", "ROLE_ADVERTISER", "ROLE_PUBLISHER")
                .doesNotContain("ROLE_ROLE_ADMIN", "ROLE_ROLE_ADVERTISER", "ROLE_ROLE_PUBLISHER");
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
        expectUnauthorized(get(PATH).header("Authorization", "Bearer " + token(encoder, Instant.now().minusSeconds(600))));
    }

    @Test
    void wrongSignature() throws Exception {
        var generator = KeyGenerator.getInstance("HmacSHA256");
        generator.init(256);
        var otherEncoder = NimbusJwtEncoder.withSecretKey(generator.generateKey()).algorithm(MacAlgorithm.HS256).build();
        expectUnauthorized(get(PATH).header("Authorization", "Bearer " + token(otherEncoder, Instant.now().plusSeconds(600))));
    }

    private String token(JwtEncoder signer, Instant expiry) {
        var claims = JwtClaimsSet.builder().issuer("affiliatelink").subject("1")
                .issuedAt(expiry.minusSeconds(900)).expiresAt(expiry).build();
        return signer.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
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
