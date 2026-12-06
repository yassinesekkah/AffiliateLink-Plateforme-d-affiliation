package com.affiliatelink.security.refresh;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class RefreshTokenServiceTest {
    @Test
    void issuesIndependentTokensAndSavesTheirHashesForTheProfile() throws Exception {
        var repository = mock(RefreshSessionRepository.class);
        var service = new RefreshTokenService(repository, mock(), mock(), mock());
        var earliestExpiry = Instant.now().plus(Duration.ofDays(7));

        String first = service.issueFor(12L);
        String second = service.issueFor(12L);

        assertThat(first).isNotEqualTo(second);
        var sessions = ArgumentCaptor.forClass(RefreshSession.class);
        verify(repository, times(2)).save(sessions.capture());
        var latestExpiry = Instant.now().plus(Duration.ofDays(7));
        var tokens = java.util.List.of(first, second);
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            var session = sessions.getAllValues().get(i);
            assertThat(session).extracting("profileId", "tokenHash")
                    .containsExactly(12L, HexFormat.of().formatHex(digest));
            assertThat(session).extracting("expiresAt", org.assertj.core.api.InstanceOfAssertFactories.INSTANT)
                    .isBetween(earliestExpiry, latestExpiry);
        }
    }
}
