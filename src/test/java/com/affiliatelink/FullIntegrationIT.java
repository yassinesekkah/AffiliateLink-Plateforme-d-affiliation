package com.affiliatelink;

import com.affiliatelink.common.BudgetEpuise;
import com.affiliatelink.offer.CampaignStopped;
import com.jayway.jsonpath.JsonPath;
import com.affiliatelink.security.authentication.CustomUserDetailsService.ProfileUser;
import com.affiliatelink.security.authentication.JwtService;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import com.affiliatelink.security.refresh.RefreshTokenService;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.security.authentication.BadCredentialsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.Instant;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "affiliate.postback.requests-per-minute=5",
                "management.endpoints.web.exposure.include=health,info,metrics"})
@ActiveProfiles("test")
@TestPropertySource(locations = "classpath:/affiliate-test-fixtures.properties")
@Testcontainers
@RecordApplicationEvents
class FullIntegrationIT {
    private static final String TEST_PASSWORD = "registration-test-password";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("affiliatelink_full_test").withUsername("test").withPassword("test");

    @Autowired WebApplicationContext webContext;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired RefreshTokenService refreshTokens;
    @Autowired JwtService jwtTokens;
    @Autowired ApplicationEventPublisher eventPublisher;
    @Autowired TransactionTemplate transactions;
    @Autowired MeterRegistry meters;
    @Value("${local.server.port}") int port;
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    MockMvc mockMvc;

    @BeforeEach
    void cleanDatabase() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webContext).apply(springSecurity()).build();
        // Keep IDs unique across tests because the in-memory quota survives database cleanup.
        jdbc.execute("TRUNCATE TABLE affiliate_commissions, affiliate_conversions, affiliate_participations, offer_offer_tags, offer_tags, offer_campaigns, offer_offers, "
                + "security_credentials, profile_publishers, profile_advertisers, profile_profiles CASCADE");
    }

    @Test
    void actuatorProbesArePublicAndHealthAndBuildInfoRequireAdmin() throws Exception {
        long advertiser = activeAdvertiser("actuator-advertiser@example.test");
        long administrator = activeAdvertiser("actuator-admin@example.test");
        jdbc.update("UPDATE security_credentials SET role = 'ADMIN' WHERE profile_id = ?", administrator);
        String advertiserBearer = "Bearer " + accessTokenFor(advertiser);
        String adminBearer = "Bearer " + accessTokenFor(administrator);

        for (String probe : List.of("liveness", "readiness")) {
            mockMvc.perform(get("/actuator/health/{probe}", probe))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components").doesNotExist());
        }

        for (String endpoint : List.of("health", "info", "metrics", "metrics/jvm.memory.used")) {
            mockMvc.perform(get("/actuator/{endpoint}", endpoint))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/actuator/{endpoint}", endpoint).header("Authorization", advertiserBearer))
                    .andExpect(status().isForbidden());
        }

        mockMvc.perform(get("/actuator/health").header("Authorization", adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/info").header("Authorization", adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.app.name").value("AffiliateLink"))
                .andExpect(jsonPath("$.app.description").isNotEmpty())
                .andExpect(jsonPath("$.app.contact").isNotEmpty())
                .andExpect(jsonPath("$.app.developer").isNotEmpty())
                .andExpect(jsonPath("$.build.version").isNotEmpty());
        mockMvc.perform(get("/actuator/metrics/jvm.memory.used").header("Authorization", adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("jvm.memory.used"));
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void postbackDecisionsAreLoggedAsJsonWithoutRequestData(CapturedOutput output) throws Exception {
        long accepted = postbacks("accepte", "AUCUNE");
        long duplicate = postbacks("doublon", "AUCUNE");
        long expired = postbacks("refuse", "FENETRE_DEPASSEE");
        long missing = postbacks("refuse", "CLIC_INCONNU");
        long wrongType = postbacks("refuse", "TYPE_INCOMPATIBLE");
        long wrongOwner = postbacks("refuse", "AUTRE_MARQUE");
        double limited = counter("affiliate.postbacks.limites");
        double commissions = counter("affiliate.commissions", "modele", "CPA");
        String email = "private-postback-email@example.test";
        String orderId = "private-postback-order";
        long owner = activeAdvertiser(email);
        long other = activeAdvertiser("other-postback-owner@example.test");
        UUID click = seedConversionClick(owner, "0 minutes");
        UUID oldClick = seedConversionClick(owner, "31 days");
        String token = issuePostbackToken(owner);
        String otherToken = issuePostbackToken(other);

        mockMvc.perform(conversionPost(token, click, orderId, "SALE")).andExpect(status().isCreated());
        mockMvc.perform(conversionPost(token, click, orderId, "SALE")).andExpect(status().isOk());
        mockMvc.perform(conversionPost(token, oldClick, orderId + "-old", "SALE")).andExpect(status().isConflict());
        mockMvc.perform(conversionPost(token, UUID.randomUUID(), orderId + "-missing", "SALE"))
                .andExpect(status().isNotFound());
        mockMvc.perform(conversionPost(token, click, orderId + "-wrong-type", "SIGNUP"))
                .andExpect(status().isConflict());
        var limitedResponse = mockMvc.perform(conversionPost(token, click, orderId, "SALE"))
                .andExpect(status().isTooManyRequests()).andReturn().getResponse();
        mockMvc.perform(conversionPost(otherToken, click, orderId + "-other", "SALE"))
                .andExpect(status().isForbidden());

        var logs = postbackLogLines(output);
        assertThat(logs)
                .allSatisfy(line -> assertThat(line).doesNotContain(
                        token, otherToken, email, orderId, click.toString(), oldClick.toString(),
                        "127.0.0.1", "\"clickId\"", "\"orderId\"", "\"saleAmount\""))
                .extracting(line -> JsonPath.<String>read(line, "$.resultat"))
                .containsExactly("accepte", "doublon", "refuse", "refuse", "refuse", "limite", "refuse");
        assertThat(List.of(logs.get(2), logs.get(3), logs.get(4), logs.get(6)))
                .extracting(line -> JsonPath.<String>read(line, "$.raison"))
                .containsExactly("FENETRE_DEPASSEE", "CLIC_INCONNU", "TYPE_INCOMPATIBLE", "AUTRE_MARQUE");
        assertThat(JsonPath.<Number>read(logs.get(5), "$.retry_after_seconds").longValue())
                .isEqualTo(Long.parseLong(limitedResponse.getHeader("Retry-After")));
        assertThat(postbacks("accepte", "AUCUNE")).isEqualTo(accepted + 1);
        assertThat(postbacks("doublon", "AUCUNE")).isEqualTo(duplicate + 1);
        assertThat(postbacks("refuse", "FENETRE_DEPASSEE")).isEqualTo(expired + 1);
        assertThat(postbacks("refuse", "CLIC_INCONNU")).isEqualTo(missing + 1);
        assertThat(postbacks("refuse", "TYPE_INCOMPATIBLE")).isEqualTo(wrongType + 1);
        assertThat(postbacks("refuse", "AUTRE_MARQUE")).isEqualTo(wrongOwner + 1);
        assertThat(counter("affiliate.postbacks.limites")).isEqualTo(limited + 1);
        assertThat(counter("affiliate.commissions", "modele", "CPA")).isEqualTo(commissions + 1);
        assertThat(meters.get("affiliate.postbacks").tags("resultat", "accepte", "raison", "AUCUNE")
                .timer().totalTime(TimeUnit.NANOSECONDS)).isPositive();
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void postbackBudgetRejectionIsLoggedAfterTheDecision(CapturedOutput output) throws Exception {
        long budgetRefusals = postbacks("refuse", "BUDGET_EPUISE");
        double commissions = counter("affiliate.commissions", "modele", "CPA");
        long owner = activeAdvertiser("postback-log-budget@example.test");
        long campaign = seedCommissionCampaign(owner, "CPA_PERCENT", 20, 100);
        UUID click = seedClickForCampaign(campaign, "0 minutes");
        String token = issuePostbackToken(owner);
        String payload = """
                {"clickId":"%s","orderId":"budget-log-order","type":"SALE","saleAmount":600.00}
                """.formatted(click);

        mockMvc.perform(post("/api/v1/postbacks").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isConflict());

        assertThat(postbackLogLines(output)).singleElement().satisfies(line -> {
            assertThat(JsonPath.<String>read(line, "$.resultat")).isEqualTo("refuse");
            assertThat(JsonPath.<String>read(line, "$.raison")).isEqualTo("BUDGET_EPUISE");
            assertThat(line).doesNotContain(token, click.toString(), "budget-log-order", "600.00");
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_conversions", Long.class)).isZero();
        assertThat(postbacks("refuse", "BUDGET_EPUISE")).isEqualTo(budgetRefusals + 1);
        assertThat(counter("affiliate.commissions", "modele", "CPA")).isEqualTo(commissions);
    }

    private double counter(String name, String... tags) {
        var counter = meters.find(name).tags(tags).counter();
        return counter == null ? 0 : counter.count();
    }

    private long postbacks(String result, String reason) {
        var timer = meters.find("affiliate.postbacks").tags("resultat", result, "raison", reason).timer();
        return timer == null ? 0 : timer.count();
    }

    private List<String> postbackLogLines(CapturedOutput output) {
        return output.getOut().lines()
                .filter(line -> line.contains("\"event\":\"postback\""))
                .toList();
    }

    @Test
    void advertiserCanIssueAPostbackTokenForTheirOwnProfile() throws Exception {
        long advertiser = activeAdvertiser("postback-owner@example.test");
        long other = activeAdvertiser("postback-other@example.test");
        var result = mockMvc.perform(post("/api/advertisers/me/postback-tokens")
                        .header("Authorization", "Bearer " + accessTokenFor(advertiser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"advertiserId\":" + other + "}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.expiresAt").isNotEmpty())
                .andReturn();

        String json = result.getResponse().getContentAsString();
        UUID jti = UUID.fromString(JsonPath.read(json, "$.jti"));
        assertThat(jdbc.queryForObject("SELECT advertiser_id FROM security_postback_tokens WHERE jti = ?",
                Long.class, jti)).isEqualTo(advertiser);

        String technicalToken = JsonPath.read(json, "$.token");
        mockMvc.perform(post("/api/advertisers/me/postback-tokens")
                        .header("Authorization", "Bearer " + technicalToken))
                .andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM security_postback_tokens", Long.class)).isEqualTo(1L);
    }

    @Test
    void creatingAPostbackTokenRequiresAnAdvertiserLoginToken() throws Exception {
        long publisher = activePublisher("postback-publisher@example.test");
        mockMvc.perform(post("/api/advertisers/me/postback-tokens"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/advertisers/me/postback-tokens")
                        .header("Authorization", "Bearer " + accessTokenFor(publisher)))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM security_postback_tokens", Long.class)).isZero();
    }

    @Test
    void postbackRouteRequiresAnActiveStoredTechnicalToken() throws Exception {
        long advertiser = activeAdvertiser("postback-validation@example.test");
        String loginToken = accessTokenFor(advertiser);
        String issued = mockMvc.perform(post("/api/advertisers/me/postback-tokens")
                        .header("Authorization", "Bearer " + loginToken))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String technicalToken = JsonPath.read(issued, "$.token");
        UUID jti = UUID.fromString(JsonPath.<String>read(issued, "$.jti"));

        mockMvc.perform(post("/api/v1/postbacks")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/postbacks").header("Authorization", "Bearer " + loginToken))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/postbacks")
                        .header("Authorization", "Bearer " + technicalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clickId":"550e8400-e29b-41d4-a716-446655440000",
                                 "orderId":"CMD-1001","type":"SALE"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
        mockMvc.perform(post("/api/v1/postbacks")
                        .header("Authorization", "Bearer " + technicalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.clickId").exists())
                .andExpect(jsonPath("$.errors.orderId").exists())
                .andExpect(jsonPath("$.errors.type").exists());
        var invalidType = HttpRequest.newBuilder(localUri("/api/v1/postbacks"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + technicalToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"clickId":"550e8400-e29b-41d4-a716-446655440000",
                         "orderId":"CMD-1001","type":"CPC"}
                        """))
                .build();
        var invalidTypeResponse = client.send(invalidType, HttpResponse.BodyHandlers.ofString());
        assertThat(invalidTypeResponse.statusCode()).isEqualTo(400);
        assertThat(JsonPath.<String>read(invalidTypeResponse.body(), "$.instance")).isEqualTo("/api/v1/postbacks");

        assertThat(jdbc.update("UPDATE security_postback_tokens SET revoked_at = now() WHERE jti = ?", jti))
                .isEqualTo(1);
        mockMvc.perform(post("/api/v1/postbacks").header("Authorization", "Bearer " + technicalToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void conversionChecksOwnershipWindowAndTypeBeforeSaving() throws Exception {
        long owner = activeAdvertiser("conversion-owner@example.test");
        long other = activeAdvertiser("conversion-other@example.test");
        UUID clickId = seedConversionClick(owner, "0 minutes");
        UUID oldClick = seedConversionClick(owner, "31 days");
        String ownerToken = issuePostbackToken(owner);
        String otherToken = issuePostbackToken(other);

        mockMvc.perform(conversionPost(otherToken, clickId, "CMD-101", "SALE"))
                .andExpect(status().isForbidden());
        mockMvc.perform(conversionPost(ownerToken, oldClick, "CMD-101", "SALE"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("La fenêtre d'attribution est dépassée."));
        mockMvc.perform(conversionPost(ownerToken, clickId, "CMD-101", "SIGNUP"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Type de conversion incompatible avec la campagne."));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_conversions", Long.class)).isZero();
    }

    @Test
    void postbackQuotaIsSharedByOneAdvertisersTokensAndIsolatedFromOtherAdvertisers() throws Exception {
        long salma = activeAdvertiser("quota-salma@example.test");
        long karim = activeAdvertiser("quota-karim@example.test");
        UUID salmaClick = seedConversionClick(salma, "0 minutes");
        UUID karimClick = seedConversionClick(karim, "0 minutes");
        String salmaToken = issuePostbackToken(salma);
        String salmaSecondToken = issuePostbackToken(salma);
        String karimToken = issuePostbackToken(karim);

        var sale = budgetPostback(salmaToken, salmaClick, "QUOTA-SALMA");
        var created = client.send(sale, HttpResponse.BodyHandlers.ofString());
        assertThat(created.statusCode()).isEqualTo(201);
        String conversionId = JsonPath.read(created.body(), "$.id");
        for (int replay = 0; replay < 4; replay++) {
            var response = client.send(sale, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(JsonPath.<String>read(response.body(), "$.id")).isEqualTo(conversionId);
        }

        var denied = client.send(budgetPostback(salmaSecondToken, salmaClick, "QUOTA-REJECTED"),
                HttpResponse.BodyHandlers.ofString());
        assertThat(denied.statusCode()).isEqualTo(429);
        assertThat(denied.headers().firstValue("Content-Type")).hasValueSatisfying(
                value -> assertThat(MediaType.parseMediaType(value)).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON));
        assertThat(denied.headers().firstValue("Retry-After")).hasValueSatisfying(
                value -> assertThat(Long.parseLong(value)).isBetween(1L, 60L));
        assertThat(JsonPath.<Integer>read(denied.body(), "$.status")).isEqualTo(429);
        assertThat(JsonPath.<String>read(denied.body(), "$.instance")).isEqualTo("/api/v1/postbacks");

        var other = client.send(budgetPostback(karimToken, karimClick, "QUOTA-KARIM"),
                HttpResponse.BodyHandlers.ofString());
        assertThat(other.statusCode()).isEqualTo(201);
        assertThat(jdbc.queryForList("SELECT order_id FROM affiliate_conversions", String.class))
                .containsExactlyInAnyOrder("QUOTA-SALMA", "QUOTA-KARIM");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_commissions", Long.class)).isEqualTo(2L);
    }

    @Test
    void concurrentReplaysReturnTheSameConversion() throws Exception {
        long owner = activeAdvertiser("conversion-concurrent@example.test");
        UUID clickId = seedConversionClick(owner, "0 minutes");
        String token = issuePostbackToken(owner);
        var request = HttpRequest.newBuilder(localUri("/api/v1/postbacks"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(conversionJson(clickId, "CMD-102", "SALE")))
                .build();

        var first = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var second = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var responses = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(200, 201);
        String conversionId = JsonPath.read(responses.get(0).body(), "$.id");
        assertThat(JsonPath.<String>read(responses.get(1).body(), "$.id")).isEqualTo(conversionId);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_conversions WHERE advertiser_id = ?", Long.class, owner))
                .isEqualTo(1L);
        mockMvc.perform(conversionPost(token, UUID.randomUUID(), "CMD-102", "SALE"))
                .andExpect(status().isConflict());
    }

    @Test
    void cpcBudgetExhaustionPausesCampaignAndStopsRedirects(ApplicationEvents events) throws Exception {
        double billable = counter("affiliate.clics", "facturable", "true");
        double nonBillable = counter("affiliate.clics", "facturable", "false");
        double commissions = counter("affiliate.commissions", "modele", "CPC");
        double paused = counter("affiliate.campagnes.pauses", "cause", "budget_epuise");
        long owner = activeAdvertiser("cpc-budget@example.test");
        long publisher = activePublisher("cpc-publisher@example.test");
        long campaign = seedCommissionCampaign(owner, "CPC", 400, 1000);
        var participation = mockMvc.perform(joinRequest(campaign, publisher))
                .andExpect(status().isCreated()).andReturn();
        String link = JsonPath.read(participation.getResponse().getContentAsString(), "$.affiliateLink");
        String path = URI.create(link).getPath();

        mockMvc.perform(get(path).with(request -> { request.setRemoteAddr("192.0.2.1"); return request; }))
                .andExpect(status().isFound());
        mockMvc.perform(get(path).with(request -> { request.setRemoteAddr("192.0.2.1"); return request; }))
                .andExpect(status().isFound());
        assertThat(events.stream(BudgetEpuise.class)).isEmpty();
        mockMvc.perform(get(path).with(request -> { request.setRemoteAddr("192.0.2.2"); return request; }))
                .andExpect(status().isFound());
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(campaignStatus(campaign)).isEqualTo("PAUSED");
            assertThat(activeParticipations(campaign)).isZero();
        });
        mockMvc.perform(get(path).with(request -> { request.setRemoteAddr("192.0.2.3"); return request; }))
                .andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_clicks", Long.class)).isEqualTo(3L);
        assertThat(counter("affiliate.clics", "facturable", "true")).isEqualTo(billable + 2);
        assertThat(counter("affiliate.clics", "facturable", "false")).isEqualTo(nonBillable + 1);
        assertThat(counter("affiliate.commissions", "modele", "CPC")).isEqualTo(commissions + 2);
        assertThat(counter("affiliate.campagnes.pauses", "cause", "budget_epuise")).isEqualTo(paused + 1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM affiliate_commissions
                WHERE campaign_id = ? AND click_id IS NOT NULL AND status = 'EN_ATTENTE'
                """, Long.class, campaign)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("SELECT sum(amount) FROM affiliate_commissions WHERE campaign_id = ?",
                BigDecimal.class, campaign)).isEqualByComparingTo("800.00");
        assertThat(events.stream(BudgetEpuise.class).map(BudgetEpuise::campaignId)).containsExactly(campaign);
        mockMvc.perform(get("/api/publishers/me/dashboard")
                        .header("Authorization", "Bearer " + accessTokenFor(publisher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].pendingCommissions").value(800));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PAUSED", "ENDED"})
    void stoppingCampaignBlocksNewConversionsAndKeepsExistingCommissionDecisions(String stoppedStatus) throws Exception {
        double budgetPauses = counter("affiliate.campagnes.pauses", "cause", "budget_epuise");
        double suspensionPauses = counter("affiliate.campagnes.pauses", "cause", "advertiser_suspendu");
        long owner = activeAdvertiser("campaign-stop@example.test");
        long campaign = seedCommissionCampaign(owner, "CPA_FIXED", 50, 1000);
        UUID clickId = seedClickForCampaign(campaign, "0 minutes");
        String technicalToken = issuePostbackToken(owner);
        long commissionId = createPendingCommission(technicalToken, clickId, "BEFORE-STOP");
        String linkCode = jdbc.queryForObject("SELECT link_code FROM affiliate_participations WHERE campaign_id = ?",
                String.class, campaign);

        changeCampaignStatus(campaign, stoppedStatus, owner);
        assertThat(counter("affiliate.campagnes.pauses", "cause", "budget_epuise")).isEqualTo(budgetPauses);
        assertThat(counter("affiliate.campagnes.pauses", "cause", "advertiser_suspendu")).isEqualTo(suspensionPauses);
        mockMvc.perform(get("/r/{code}", linkCode)).andExpect(status().isNotFound());
        await().atMost(Duration.ofSeconds(10)).until(() -> activeParticipations(campaign) == 0);

        mockMvc.perform(conversionPost(technicalToken, clickId, "AFTER-STOP", "SALE"))
                .andExpect(status().isConflict());
        mockMvc.perform(conversionPost(technicalToken, clickId, "BEFORE-STOP", "SALE"))
                .andExpect(status().isOk());
        assertThat(client.send(commissionDecision(accessTokenFor(owner), commissionId, """
                {"status":"VALIDEE"}
                """), HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(204);
        assertThat(commissionStatus(commissionId)).isEqualTo("VALIDEE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_conversions", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_commissions", Long.class)).isEqualTo(1L);
    }

    @Test
    void delayedStopEventPreservesParticipationsCreatedAfterCampaignResumed() throws Exception {
        long owner = activeAdvertiser("campaign-resumed@example.test");
        long campaign = seedCommissionCampaign(owner, "CPA_FIXED", 50, 1000);
        long originalPublisher = activePublisher("before-stop@example.test");
        long laterPublisher = activePublisher("after-resume@example.test");
        long original = id(mockMvc.perform(joinRequest(campaign, originalPublisher)).andExpect(status().isCreated()));
        long later = id(mockMvc.perform(joinRequest(campaign, laterPublisher)).andExpect(status().isCreated()));
        jdbc.update("UPDATE affiliate_participations SET created_at = now() - interval '2 minutes' WHERE id = ?", original);
        Instant stoppedAt = Instant.now().minusSeconds(30);

        transactions.executeWithoutResult(status -> eventPublisher.publishEvent(new CampaignStopped(campaign, stoppedAt)));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(jdbc.queryForList("SELECT id FROM affiliate_participations WHERE campaign_id = ? AND active",
                    Long.class, campaign)).containsExactly(later);
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 10})
    void percentCommissionUsesStoredSaleAmountAndDoesNotChargeReplays(int payout) throws Exception {
        double commissions = counter("affiliate.commissions", "modele", "CPA");
        long otherRefusals = postbacks("refuse", "AUCUNE");
        long owner = activeAdvertiser("cpa-percent@example.test");
        long campaign = seedCommissionCampaign(owner, "CPA_PERCENT", payout, 100);
        UUID clickId = seedClickForCampaign(campaign, "0 minutes");
        String token = issuePostbackToken(owner);
        String body = """
                {"clickId":"%s","orderId":"PERCENT-1","type":"SALE","saleAmount":500.00}
                """.formatted(clickId);
        var request = post("/api/v1/postbacks").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON);
        mockMvc.perform(request.content(body)).andExpect(status().isCreated());
        mockMvc.perform(request.content(body.replace("500.00", "500"))).andExpect(status().isOk());
        mockMvc.perform(request.content(body.replace("500.00", "600"))).andExpect(status().isConflict());
        mockMvc.perform(conversionPost(token, clickId, "PERCENT-2", "SALE"))
                .andExpect(status().isConflict());

        assertThat(jdbc.queryForObject("SELECT sale_amount FROM affiliate_conversions WHERE order_id = 'PERCENT-1'",
                BigDecimal.class)).isEqualByComparingTo("500.00");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_conversions", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT amount FROM affiliate_commissions WHERE campaign_id = ?",
                BigDecimal.class, campaign)).isEqualByComparingTo(BigDecimal.valueOf(5L * payout));
        assertThat(counter("affiliate.commissions", "modele", "CPA")).isEqualTo(commissions + 1);
        assertThat(postbacks("refuse", "AUCUNE")).isEqualTo(otherRefusals + 2);
    }

    @Test
    void signupCommissionUsesCplTag() throws Exception {
        double commissions = counter("affiliate.commissions", "modele", "CPL");
        long owner = activeAdvertiser("cpl-metrics@example.test");
        long campaign = seedCommissionCampaign(owner, "CPL", 2, 100);
        UUID click = seedClickForCampaign(campaign, "0 minutes");
        mockMvc.perform(conversionPost(issuePostbackToken(owner), click, "CPL-METRICS", "SIGNUP"))
                .andExpect(status().isCreated());
        assertThat(counter("affiliate.commissions", "modele", "CPL")).isEqualTo(commissions + 1);
    }

    @Test
    void twoDifferentPostbacksCannotSpendTheSameRemainingBudget() throws Exception {
        long owner = activeAdvertiser("cpa-budget@example.test");
        long campaign = seedCommissionCampaign(owner, "CPA_FIXED", 50, 50);
        UUID clickId = seedClickForCampaign(campaign, "0 minutes");
        String token = issuePostbackToken(owner);
        var first = client.sendAsync(budgetPostback(token, clickId, "BUDGET-1"), HttpResponse.BodyHandlers.discarding());
        var second = client.sendAsync(budgetPostback(token, clickId, "BUDGET-2"), HttpResponse.BodyHandlers.discarding());

        assertThat(List.of(first.get(20, TimeUnit.SECONDS).statusCode(), second.get(20, TimeUnit.SECONDS).statusCode()))
                .containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_conversions", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT amount FROM affiliate_commissions WHERE campaign_id = ?",
                BigDecimal.class, campaign)).isEqualByComparingTo("50.00");
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(campaignStatus(campaign)).isEqualTo("PAUSED");
            assertThat(activeParticipations(campaign)).isZero();
        });
    }

    @Test
    void commissionDecisionsPersistAndOnlyRefusalReturnsBudget() throws Exception {
        double approvals = counter("affiliate.commissions.decisions", "decision", "validee");
        double refusals = counter("affiliate.commissions.decisions", "decision", "refusee");
        long owner = activeAdvertiser("commission-decisions@example.test");
        long campaign = seedCommissionCampaign(owner, "CPA_FIXED", 50, 1000);
        UUID clickId = seedClickForCampaign(campaign, "0 minutes");
        String postbackToken = issuePostbackToken(owner);
        long approved = createPendingCommission(postbackToken, clickId, "US5-APPROVE");
        long refused = createPendingCommission(postbackToken, clickId, "US5-REFUSE");
        String loginToken = accessTokenFor(owner);

        assertThat(availableCommissionBudget(campaign)).isEqualByComparingTo("900.00");
        var approval = client.send(commissionDecision(loginToken, approved, """
                {"status":"VALIDEE"}
                """), HttpResponse.BodyHandlers.discarding());
        assertThat(approval.statusCode()).isEqualTo(204);
        assertThat(commissionStatus(approved)).isEqualTo("VALIDEE");
        assertThat(availableCommissionBudget(campaign)).isEqualByComparingTo("900.00");

        var refusal = client.send(commissionDecision(loginToken, refused, """
                {"status":"REFUSEE","reason":"Commande annulée"}
                """), HttpResponse.BodyHandlers.discarding());
        assertThat(refusal.statusCode()).isEqualTo(204);
        assertThat(counter("affiliate.commissions.decisions", "decision", "validee")).isEqualTo(approvals + 1);
        assertThat(counter("affiliate.commissions.decisions", "decision", "refusee")).isEqualTo(refusals + 1);
        assertThat(commissionStatus(refused)).isEqualTo("REFUSEE");
        assertThat(jdbc.queryForObject("SELECT refusal_reason FROM affiliate_commissions WHERE id = ?",
                String.class, refused)).isEqualTo("Commande annulée");
        assertThat(availableCommissionBudget(campaign)).isEqualByComparingTo("950.00");

        var repeated = client.send(commissionDecision(loginToken, refused, """
                {"status":"VALIDEE"}
                """), HttpResponse.BodyHandlers.discarding());
        assertThat(repeated.statusCode()).isEqualTo(409);
        assertThat(commissionStatus(refused)).isEqualTo("REFUSEE");
        assertThat(availableCommissionBudget(campaign)).isEqualByComparingTo("950.00");
    }

    @Test
    void commissionDecisionRequiresOwnerLoginAndAReasonForRefusal() throws Exception {
        long owner = activeAdvertiser("commission-owner@example.test");
        long other = activeAdvertiser("commission-outsider@example.test");
        long publisher = activePublisher("commission-publisher@example.test");
        long campaign = seedCommissionCampaign(owner, "CPA_FIXED", 50, 1000);
        String technicalToken = issuePostbackToken(owner);
        long commission = createPendingCommission(technicalToken, seedClickForCampaign(campaign, "0 minutes"),
                "US5-RESTRICTED");
        String ownerToken = accessTokenFor(owner);
        String approval = """
                {"status":"VALIDEE"}
                """;

        assertThat(client.send(commissionDecision(accessTokenFor(other), commission, approval),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(403);
        assertThat(client.send(commissionDecision(accessTokenFor(publisher), commission, approval),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(403);
        assertThat(client.send(commissionDecision(technicalToken, commission, approval),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(401);
        assertThat(client.send(commissionDecision(ownerToken, commission, """
                {"status":"REFUSEE","reason":"   "}
                """), HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(400);
        assertThat(commissionStatus(commission)).isEqualTo("EN_ATTENTE");
        assertThat(availableCommissionBudget(campaign)).isEqualByComparingTo("950.00");
    }

    @Test
    void commissionCanOnlyBeDecidedOnceUnderConcurrency() throws Exception {
        long owner = activeAdvertiser("commission-concurrency@example.test");
        long campaign = seedCommissionCampaign(owner, "CPA_FIXED", 50, 1000);
        long commission = createPendingCommission(issuePostbackToken(owner), seedClickForCampaign(campaign, "0 minutes"),
                "US5-CONCURRENT");
        String token = accessTokenFor(owner);
        var first = client.sendAsync(commissionDecision(token, commission, """
                {"status":"VALIDEE"}
                """), HttpResponse.BodyHandlers.discarding());
        var second = client.sendAsync(commissionDecision(token, commission, """
                {"status":"REFUSEE","reason":"Commande annulée"}
                """), HttpResponse.BodyHandlers.discarding());

        int approvalStatus = first.get(20, TimeUnit.SECONDS).statusCode();
        assertThat(List.of(approvalStatus, second.get(20, TimeUnit.SECONDS).statusCode()))
                .containsExactlyInAnyOrder(204, 409);
        assertThat(commissionStatus(commission)).isEqualTo(approvalStatus == 204 ? "VALIDEE" : "REFUSEE");
        assertThat(availableCommissionBudget(campaign)).isEqualByComparingTo(approvalStatus == 204 ? "950.00" : "1000.00");
    }

    private HttpRequest commissionDecision(String token, long commissionId, String body) {
        return HttpRequest.newBuilder(localUri("/api/commissions/" + commissionId + "/status"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private long createPendingCommission(String postbackToken, UUID clickId, String orderId) throws Exception {
        var response = client.send(budgetPostback(postbackToken, clickId, orderId), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(201);
        UUID conversionId = UUID.fromString(JsonPath.<String>read(response.body(), "$.id"));
        return jdbc.queryForObject("""
                SELECT id FROM affiliate_commissions WHERE conversion_id = ? AND status = 'EN_ATTENTE'
                """, Long.class, conversionId);
    }

    private String commissionStatus(long commissionId) {
        return jdbc.queryForObject("SELECT status FROM affiliate_commissions WHERE id = ?", String.class, commissionId);
    }

    private BigDecimal availableCommissionBudget(long campaignId) {
        return jdbc.queryForObject("""
                SELECT campaign.budget - coalesce((
                    SELECT sum(amount) FROM affiliate_commissions
                    WHERE campaign_id = campaign.id AND status IN ('EN_ATTENTE', 'VALIDEE')
                ), 0)
                FROM offer_campaigns campaign
                WHERE campaign.id = ?
                """, BigDecimal.class, campaignId);
    }

    private HttpRequest budgetPostback(String token, UUID clickId, String orderId) {
        return HttpRequest.newBuilder(localUri("/api/v1/postbacks"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(conversionJson(clickId, orderId, "SALE")))
                .build();
    }

    private long seedCommissionCampaign(long owner, String payoutModel, int payout, int budget) throws Exception {
        long campaign = createCampaign(createOffer(owner, "Postback offer", "GAMING"), owner, "Commission campaign");
        jdbc.update("UPDATE offer_campaigns SET payout_model = ?, payout_value = ?, budget = ?, status = 'ACTIVE' WHERE id = ?",
                payoutModel, payout, budget, campaign);
        return campaign;
    }

    private UUID seedConversionClick(long owner, String age) throws Exception {
        return seedClickForCampaign(seedCommissionCampaign(owner, "CPA_FIXED", 2, 1000), age);
    }

    private UUID seedClickForCampaign(long campaign, String age) throws Exception {
        long publisher = activePublisher(UUID.randomUUID() + "@example.test");
        long participation = id(mockMvc.perform(joinRequest(campaign, publisher)).andExpect(status().isCreated()));
        UUID clickId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO affiliate_clicks (id, participation_id, ip_hash, billable, clicked_at)
                VALUES (?, ?, ?, true, now() - CAST(? AS interval))
                """, clickId, participation, "a".repeat(64), age);
        return clickId;
    }

    private String issuePostbackToken(long advertiserId) throws Exception {
        var result = mockMvc.perform(post("/api/advertisers/me/postback-tokens")
                        .header("Authorization", "Bearer " + accessTokenFor(advertiserId)))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.token");
    }

    private MockHttpServletRequestBuilder conversionPost(String token, UUID clickId, String orderId, String type) {
        return post("/api/v1/postbacks").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(conversionJson(clickId, orderId, type));
    }

    private String conversionJson(UUID clickId, String orderId, String type) {
        return """
                {"clickId":"%s","orderId":"%s","type":"%s"}
                """.formatted(clickId, orderId, type);
    }

    @Test
    void publishersJoinActiveCampaignWithDistinctLinksAndCannotJoinTwice() throws Exception {
        long advertiser = activeAdvertiser("participation-owner@example.test");
        long campaign = createCampaign(createOffer(advertiser, "Campaign offer", "GAMING"), advertiser, "Campaign");
        changeCampaignStatus(campaign, "ACTIVE", advertiser);
        long publisher = activePublisher("participation-first@example.test");
        long otherPublisher = activePublisher("participation-second@example.test");

        var first = mockMvc.perform(joinRequest(campaign, publisher).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"publisherId\":" + otherPublisher + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.campaignId").value(campaign));
        var second = mockMvc.perform(joinRequest(campaign, otherPublisher))
                .andExpect(status().isCreated());

        String firstLink = JsonPath.read(first.andReturn().getResponse().getContentAsString(), "$.affiliateLink");
        String secondLink = JsonPath.read(second.andReturn().getResponse().getContentAsString(), "$.affiliateLink");
        String code = jdbc.queryForObject("SELECT link_code FROM affiliate_participations WHERE publisher_id = ? AND campaign_id = ? AND active",
                String.class, publisher, campaign);
        assertThat(firstLink).endsWith("/r/" + code).isNotEqualTo(secondLink);
        mockMvc.perform(joinRequest(campaign, publisher))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_participations", Long.class)).isEqualTo(2L);
    }

    @Test
    void participationRejectsMissingTokenWrongRolePendingPublisherAndInactiveCampaign() throws Exception {
        long advertiser = activeAdvertiser("participation-owner@example.test");
        long campaign = createCampaign(createOffer(advertiser, "Campaign offer", "GAMING"), advertiser, "Campaign");
        changeCampaignStatus(campaign, "ACTIVE", advertiser);
        long publisher = activePublisher("participation-active@example.test");
        long pending = registerPublisher("participation-pending@example.test");

        mockMvc.perform(post("/api/campaigns/{id}/participations", campaign))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(joinRequest(campaign, advertiser))
                .andExpect(status().isForbidden());
        mockMvc.perform(joinRequest(campaign, pending))
                .andExpect(status().isUnauthorized());
        // Simulate an existing authenticated context to exercise the service's second status check.
        mockMvc.perform(post("/api/campaigns/{id}/participations", campaign)
                        .with(user(new ProfileUser(pending, "participation-pending@example.test", "unused", true, "PUBLISHER"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Seul un publisher actif peut participer."));
        changeCampaignStatus(campaign, "PAUSED", advertiser);
        mockMvc.perform(joinRequest(campaign, publisher))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("La campagne n'est pas active."));
        mockMvc.perform(joinRequest(Long.MAX_VALUE, publisher))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_participations", Long.class)).isZero();
    }

    @Test
    void concurrentParticipationRequestsCreateExactlyOneParticipation() throws Exception {
        long advertiser = activeAdvertiser("participation-owner@example.test");
        long campaign = createCampaign(createOffer(advertiser, "Campaign offer", "GAMING"), advertiser, "Campaign");
        changeCampaignStatus(campaign, "ACTIVE", advertiser);
        long publisher = activePublisher("participation-concurrent@example.test");
        var request = HttpRequest.newBuilder(localUri("/api/campaigns/" + campaign + "/participations"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + accessTokenFor(publisher))
                .POST(HttpRequest.BodyPublishers.noBody()).build();

        var first = client.sendAsync(request, HttpResponse.BodyHandlers.discarding());
        var second = client.sendAsync(request, HttpResponse.BodyHandlers.discarding());

        assertThat(List.of(first.get(20, TimeUnit.SECONDS).statusCode(), second.get(20, TimeUnit.SECONDS).statusCode()))
                .containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM affiliate_participations", Long.class)).isEqualTo(1L);
    }

    @Test
    void dashboardsShowScopedPaginatedMetricsAndExcludeRefusalsFromCommittedBudget() throws Exception {
        long advertiser = activeAdvertiser("dashboard-advertiser@example.test");
        long otherAdvertiser = activeAdvertiser("dashboard-other-advertiser@example.test");
        long publisher = activePublisher("dashboard-publisher@example.test");
        long otherPublisher = activePublisher("dashboard-other@example.test");
        long campaign = seedCommissionCampaign(advertiser, "CPA_FIXED", 50, 1000);
        long emptyCampaign = createCampaign(createOffer(advertiser, "Empty offer", "GAMING"), advertiser, "Empty campaign");
        long otherCampaign = seedCommissionCampaign(otherAdvertiser, "CPA_FIXED", 50, 500);
        long participation = id(mockMvc.perform(joinRequest(campaign, publisher)).andExpect(status().isCreated()));
        long otherParticipation = id(mockMvc.perform(joinRequest(campaign, otherPublisher)).andExpect(status().isCreated()));
        UUID clickId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO affiliate_clicks (id, participation_id, ip_hash, billable, clicked_at)
                VALUES (?, ?, ?, true, now()), (?, ?, ?, false, now()), (?, ?, ?, true, now())
                """, clickId, participation, "a".repeat(64), UUID.randomUUID(), participation, "a".repeat(64),
                UUID.randomUUID(), otherParticipation, "b".repeat(64));
        String technicalToken = issuePostbackToken(advertiser);
        long approved = createPendingCommission(technicalToken, clickId, "dashboard-approved");
        long refused = createPendingCommission(technicalToken, clickId, "dashboard-refused");
        String advertiserToken = accessTokenFor(advertiser);
        String publisherToken = accessTokenFor(publisher);
        String publisherPath = "/api/publishers/me/dashboard";
        String advertiserPath = "/api/advertisers/me/dashboard";

        mockMvc.perform(get(advertiserPath).param("size", "1").param("page", "1")
                        .header("Authorization", "Bearer " + advertiserToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].campaignId").value(campaign))
                .andExpect(jsonPath("$.content[0].pendingCommissions").value(100))
                .andExpect(jsonPath("$.content[0].committedBudget").value(100));

        assertThat(client.send(commissionDecision(advertiserToken, approved, """
                {"status":"VALIDEE"}
                """), HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(204);
        assertThat(client.send(commissionDecision(advertiserToken, refused, """
                {"status":"REFUSEE","reason":"Order cancelled"}
                """), HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(204);

        mockMvc.perform(get(publisherPath).header("Authorization", "Bearer " + publisherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].participationId").value(participation))
                .andExpect(jsonPath("$.content[0].billableClicks").value(1))
                .andExpect(jsonPath("$.content[0].nonBillableClicks").value(1))
                .andExpect(jsonPath("$.content[0].conversionCount").value(2))
                .andExpect(jsonPath("$.content[0].pendingCommissions").value(0))
                .andExpect(jsonPath("$.content[0].approvedCommissions").value(50))
                .andExpect(jsonPath("$.content[0].refusedCommissions").value(50))
                .andExpect(jsonPath("$.content[0].refusedCommissionDetails.length()").value(1))
                .andExpect(jsonPath("$.content[0].refusedCommissionDetails[0].commissionId").value(refused))
                .andExpect(jsonPath("$.content[0].refusedCommissionDetails[0].reason").value("Order cancelled"));

        mockMvc.perform(get(publisherPath).header("Authorization", "Bearer " + accessTokenFor(otherPublisher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].participationId").value(otherParticipation))
                .andExpect(jsonPath("$.content[0].conversionCount").value(0))
                .andExpect(jsonPath("$.content[0].approvedCommissions").value(0))
                .andExpect(jsonPath("$.content[0].refusedCommissionDetails").isEmpty());

        mockMvc.perform(get(advertiserPath).param("size", "1").param("page", "0")
                        .header("Authorization", "Bearer " + advertiserToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].campaignId").value(emptyCampaign))
                .andExpect(jsonPath("$.content[0].billableClicks").value(0))
                .andExpect(jsonPath("$.content[0].conversionCount").value(0))
                .andExpect(jsonPath("$.content[0].committedBudget").value(0));
        mockMvc.perform(get(advertiserPath).param("size", "1").param("page", "1")
                        .header("Authorization", "Bearer " + advertiserToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].campaignId").value(campaign))
                .andExpect(jsonPath("$.content[0].billableClicks").value(2))
                .andExpect(jsonPath("$.content[0].nonBillableClicks").value(1))
                .andExpect(jsonPath("$.content[0].conversionCount").value(2))
                .andExpect(jsonPath("$.content[0].approvedCommissions").value(50))
                .andExpect(jsonPath("$.content[0].refusedCommissions").value(50))
                .andExpect(jsonPath("$.content[0].totalBudget").value(1000))
                .andExpect(jsonPath("$.content[0].committedBudget").value(50));
        mockMvc.perform(get(advertiserPath).header("Authorization", "Bearer " + accessTokenFor(otherAdvertiser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].campaignId").value(otherCampaign));
        mockMvc.perform(get(advertiserPath).header("Authorization", "Bearer " + publisherToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(publisherPath).header("Authorization", "Bearer " + advertiserToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(advertiserPath)).andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder joinRequest(long campaign, long profileId) {
        return post("/api/campaigns/{id}/participations", campaign)
                .header("Authorization", "Bearer " + accessTokenFor(profileId));
    }

    @Test
    void expiredRefreshTokenIsRefusedOverHttp() throws Exception {
        String email = "expired@example.test";
        long id = activeAdvertiser(email);
        var request = refreshRequest(loginRefreshToken(email));
        assertThat(jdbc.update("UPDATE security_refresh_sessions SET expires_at = now() - interval '1 minute' WHERE profile_id = ?", id))
                .isEqualTo(1);
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertRefreshRefused(response);
    }

    @Test
    void concurrentRefreshRequestsRotateTheSameTokenOnlyOnce() throws Exception {
        String email = "concurrent@example.test";
        long id = activeAdvertiser(email);
        String original = loginRefreshToken(email);
        var request = refreshRequest(original);
        var first = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var second = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var responses = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(200, 401);
        for (var response : responses) {
            if (response.statusCode() == 401) {
                assertRefreshRefused(response);
                continue;
            }
            String access = JsonPath.read(response.body(), "$.accessToken");
            String replacement = JsonPath.read(response.body(), "$.refreshToken");
            assertThat(replacement).isNotBlank().isNotEqualTo(original);
            var protectedRequest = HttpRequest.newBuilder(localUri("/api/advertisers/" + id))
                    .header("Authorization", "Bearer " + access).GET().build();
            assertThat(client.send(protectedRequest, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);
            assertThat(client.send(refreshRequest(replacement), HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);
        }
    }

    private String loginRefreshToken(String email) throws Exception {
        var request = jsonPost("/api/auth/login", """
                {"email":"%s","password":"%s"}
                """.formatted(email, TEST_PASSWORD));
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return JsonPath.read(response.body(), "$.refreshToken");
    }

    private void assertRefreshRefused(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(JsonPath.<Integer>read(response.body(), "$.status")).isEqualTo(401);
        assertThat(JsonPath.<String>read(response.body(), "$.detail")).isEqualTo("Renouvellement refusé");
    }

    private HttpRequest refreshRequest(String token) {
        return jsonPost("/api/auth/refresh", """
                {"refreshToken":"%s"}
                """.formatted(token));
    }

    private HttpRequest jsonPost(String path, String json) {
        return HttpRequest.newBuilder(localUri(path)).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build();
    }

    private URI localUri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    @Test
    void logoutReturnsNoContentAndRevokesRefreshTokenOverHttp() throws Exception {
        String email = "logout@example.test";
        activeAdvertiser(email);
        String token = loginRefreshToken(email);
        var logout = jsonPost("/api/auth/logout", """
                {"refreshToken":"%s"}
                """.formatted(token));

        var response = client.send(logout, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.body()).isEmpty();

        var refresh = client.send(refreshRequest(token), HttpResponse.BodyHandlers.ofString());
        assertRefreshRefused(refresh);
    }

    @Test
    void revokingRefreshTokenDeletesOnlyItsSession() throws Exception {
        long id = activeAdvertiser("revocation@example.test");
        String token = refreshTokens.issueFor(id);
        String otherSessionToken = refreshTokens.issueFor(id);

        refreshTokens.revoke(token);
        refreshTokens.revoke(token);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM security_refresh_sessions WHERE profile_id = ?", Long.class, id))
                .isEqualTo(1L);
        assertThatThrownBy(() -> refreshTokens.refresh(token)).isInstanceOf(BadCredentialsException.class);
        assertThat(refreshTokens.refresh(otherSessionToken).refreshToken()).isNotBlank();
    }

    @Test
    void rotatingRefreshTokenPersistsReplacementAndRejectsReplay() throws Exception {
        long id = activeAdvertiser("rotation@example.test");
        String original = refreshTokens.issueFor(id);
        var first = refreshTokens.refresh(original);
        assertThat(first.refreshToken()).isNotEqualTo(original);
        assertThatThrownBy(() -> refreshTokens.refresh(original)).isInstanceOf(BadCredentialsException.class);
        var second = refreshTokens.refresh(first.refreshToken());
        assertThat(second.accessToken()).isNotEqualTo(first.accessToken());
        mockMvc.perform(get("/api/advertisers/{id}", id).header("Authorization", "Bearer " + second.accessToken()))
                .andExpect(status().isOk());
        changeProfileStatus(id, "SUSPENDED");
        assertThatThrownBy(() -> refreshTokens.refresh(second.refreshToken())).isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void advertiserCanCreateAndUpdateAnOffer() throws Exception {
        long advertiserId = activeAdvertiser("offer-owner@example.test");
        String bearer = "Bearer " + accessTokenFor(advertiserId);
        long offerId = id(mockMvc.perform(post("/api/offres").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(offerJson(advertiserId, "Original", "GAMING")))
                .andExpect(status().isCreated()));

        mockMvc.perform(put("/api/offres/{id}", offerId).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(offerJson(advertiserId, "Updated", "GAMING")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Updated"));
    }

    @Test
    void offerCreationUsesTheAdvertiserFromTheJwt() throws Exception {
        long advertiserId = activeAdvertiser("signed-owner@example.test");
        long otherAdvertiserId = activeAdvertiser("body-owner@example.test");
        String token = accessTokenFor(advertiserId);

        long offerId = id(mockMvc.perform(post("/api/offres").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson(otherAdvertiserId, "JWT-owned offer", "GAMING")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.advertiserId").value(advertiserId)));

        assertThat(jdbc.queryForObject("SELECT advertiser_id FROM offer_offers WHERE id = ?", Long.class, offerId))
                .isEqualTo(advertiserId);
    }

    @Test
    void advertiserCannotUpdateAnOfferOwnedByAnotherAdvertiser() throws Exception {
        long owner = activeAdvertiser("offer-owner@example.test");
        long otherAdvertiser = activeAdvertiser("other-advertiser@example.test");
        long offerId = createOffer(owner, "Original", "GAMING");
        String token = accessTokenFor(otherAdvertiser);

        assertForbiddenProblem(put("/api/offres/{id}", offerId).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson(owner, "Blocked", "GAMING")),
                "/api/offres/" + offerId);
        assertThat(jdbc.queryForObject("SELECT title FROM offer_offers WHERE id = ?", String.class, offerId))
                .isEqualTo("Original");
    }

    @Test
    void publisherCannotCreateOrUpdateAnOffer() throws Exception {
        long advertiserId = activeAdvertiser("offer-owner@example.test");
        long publisherId = activePublisher("offer-publisher@example.test");
        long offerId = createOffer(advertiserId, "Original", "GAMING");
        String bearer = "Bearer " + accessTokenFor(publisherId);
        String body = offerJson(advertiserId, "Blocked", "GAMING");

        mockMvc.perform(post("/api/offres").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/offres/{id}", offerId).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForList("SELECT title FROM offer_offers", String.class)).containsExactly("Original");
    }

    @Test
    void onlyCampaignOfferOwnerCanChangeCampaignStatus() throws Exception {
        long owner = activeAdvertiser("status-owner@example.test");
        long other = activeAdvertiser("status-other@example.test");
        long offer = createOffer(owner, "Campaign offer", "GAMING");
        long campaign = createCampaign(offer, owner, "Campaign");
        String token = accessTokenFor(other);

        assertForbiddenProblem(campaignStatusRequest(campaign, "ACTIVE").header("Authorization", "Bearer " + token),
                "/api/campaigns/" + campaign + "/status");
        assertThat(campaignStatus(campaign)).isEqualTo("DRAFT");

        changeCampaignStatus(campaign, "ACTIVE", owner);
        assertThat(campaignStatus(campaign)).isEqualTo("ACTIVE");
    }

    @Test
    void advertiserCanCreateAndActivateCampaign() throws Exception {
        long advertiser = activeAdvertiser("campaign-owner@example.test");
        long offer = createOffer(advertiser, "Campaign offer", "GAMING");
        String bearer = "Bearer " + accessTokenFor(advertiser);
        long campaign = id(mockMvc.perform(campaignCreationRequest(offer, "Allowed").header("Authorization", bearer))
                .andExpect(status().isCreated()));

        mockMvc.perform(campaignStatusRequest(campaign, "ACTIVE").header("Authorization", bearer))
                .andExpect(status().isNoContent());
        assertThat(campaignStatus(campaign)).isEqualTo("ACTIVE");
    }

    @Test
    void publisherReceivesProblemDetailForBothCampaignWrites() throws Exception {
        long advertiser = activeAdvertiser("campaign-owner@example.test");
        long publisher = activePublisher("campaign-publisher@example.test");
        long offer = createOffer(advertiser, "Campaign offer", "GAMING");
        long campaign = createCampaign(offer, advertiser, "Existing");
        String bearer = "Bearer " + accessTokenFor(publisher);

        assertForbiddenProblem(campaignCreationRequest(offer, "Blocked").header("Authorization", bearer),
                "/api/offres/" + offer + "/campaigns");
        assertForbiddenProblem(campaignStatusRequest(campaign, "ACTIVE").header("Authorization", bearer),
                "/api/campaigns/" + campaign + "/status");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM offer_campaigns", Long.class)).isEqualTo(1L);
        assertThat(campaignStatus(campaign)).isEqualTo("DRAFT");
    }

    private void assertForbiddenProblem(MockHttpServletRequestBuilder request, String path) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.detail").value("Accès refusé"))
                .andExpect(jsonPath("$.instance").value(path));
    }

    @Test
    void advertiserCannotCreateCampaignOnAnotherAdvertisersOffer() throws Exception {
        long owner = activeAdvertiser("campaign-owner@example.test");
        long other = activeAdvertiser("other-advertiser@example.test");
        long offer = createOffer(owner, "Campaign offer", "GAMING");
        String token = accessTokenFor(other);

        assertForbiddenProblem(campaignCreationRequest(offer, "Blocked").header("Authorization", "Bearer " + token),
                "/api/offres/" + offer + "/campaigns");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM offer_campaigns WHERE offer_id = ?", Long.class, offer))
                .isZero();
    }

    @Test
    void administratorCanSuspendAnAccount() throws Exception {
        long admin = activeAdvertiser("admin@example.test");
        jdbc.update("UPDATE security_credentials SET role = 'ADMIN' WHERE profile_id = ?", admin);
        long target = activeAdvertiser("target@example.test");
        String token = accessTokenFor(admin);

        mockMvc.perform(statusChangeRequest(target, "SUSPENDED").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        assertThat(profileStatus(target)).isEqualTo("SUSPENDED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADVERTISER", "PUBLISHER"})
    void nonAdministratorCannotSuspendAnAccount(String role) throws Exception {
        long caller = role.equals("PUBLISHER") ? activePublisher("caller@example.test")
                : activeAdvertiser("caller@example.test");
        long target = activeAdvertiser("target@example.test");
        String token = accessTokenFor(caller);

        mockMvc.perform(statusChangeRequest(target, "SUSPENDED").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        assertThat(profileStatus(target)).isEqualTo("ACTIVE");
    }

    @Test
    void missingAccessTokenCannotSuspendAnAccount() throws Exception {
        long target = activeAdvertiser("target@example.test");

        mockMvc.perform(statusChangeRequest(target, "SUSPENDED"))
                .andExpect(status().isUnauthorized());
        assertThat(profileStatus(target)).isEqualTo("ACTIVE");
    }

    private String accessTokenFor(long profileId) {
        String email = jdbc.queryForObject("SELECT email FROM profile_profiles WHERE id = ?", String.class, profileId);
        return jwtTokens.generateToken(UsernamePasswordAuthenticationToken.authenticated(email, null, List.of()));
    }

    private String profileStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM profile_profiles WHERE id = ?", String.class, id);
    }

    @Test
    void loginAcceptsLegacyBcryptHashAndIssuesEmailSubject() throws Exception {
        String email = "legacy-login@example.test";
        long id = activeAdvertiser(email);
        jdbc.update("UPDATE security_credentials SET password_hash = concat('{bcrypt}', password_hash) WHERE profile_id = ?", id);

        var login = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, TEST_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn();
        String token = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
        assertThat(jwtTokens.extractUsername(token)).isEqualTo(email);
        mockMvc.perform(get("/api/advertisers/{id}", id).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void loginRejectsWrongPassword() throws Exception {
        String email = "wrong-password@example.test";
        activeAdvertiser(email);

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"wrong-password"}
                                """.formatted(email)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
    }

    @Test
    void sameAccessTokenIsRejectedAfterAccountSuspension() throws Exception {
        String email = "suspension@example.test";
        long id = activeAdvertiser(email);
        var login = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, TEST_PASSWORD)))
                .andExpect(status().isOk()).andReturn();
        String token = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
        String bearer = "Bearer " + token;
        mockMvc.perform(get("/api/advertisers/{id}", id).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));

        changeProfileStatus(id, "SUSPENDED");

        mockMvc.perform(get("/api/advertisers/{id}", id).header("Authorization", bearer))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void advertiserRegistrationShouldPersistPendingProfileAndAllowConsultation() throws Exception {
        // Given / When
        long id = createAdvertiser("register@example.com");
        // Then
        mockMvc.perform(get("/api/advertisers/{id}", id).with(user("integration-admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.email").value("register@example.com"))
                .andExpect(jsonPath("$.companyName").value("Test Company"))
                .andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(jdbc.queryForObject("SELECT status FROM profile_profiles WHERE id = ?", String.class, id))
                .isEqualTo("PENDING");
        assertCredentials(id, "ADVERTISER");
    }

    @Test
    void publisherRegistrationShouldPersistPendingProfileAndHashedCredentials() throws Exception {
        long id = id(mockMvc.perform(post("/api/publishers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"publisher@example.com","password":"%s","firstName":"Test",
                                 "lastName":"Publisher","niche":"GAMING"}
                                """.formatted(TEST_PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist()));

        assertThat(jdbc.queryForObject("SELECT status FROM profile_profiles WHERE id = ?", String.class, id))
                .isEqualTo("PENDING");
        assertCredentials(id, "PUBLISHER");
    }

    @Test
    void registrationWithoutPasswordShouldReturn400ForBothRoles() throws Exception {
        mockMvc.perform(post("/api/advertisers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"advertiser@example.com","companyName":"Test Company"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());
        mockMvc.perform(post("/api/publishers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"publisher@example.com","firstName":"Test",
                                 "lastName":"Publisher","niche":"GAMING"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM profile_profiles", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM security_credentials", Long.class)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"aa", "\u00e9"})
    void registrationShouldRejectPasswordsExceeding72Utf8Bytes(String suffix) throws Exception {
        String password = "a".repeat(71) + suffix;
        mockMvc.perform(post("/api/advertisers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"advertiser@example.com","password":"%s","companyName":"Test Company"}
                                """.formatted(password)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.passwordWithinBcryptLimit").exists());
        mockMvc.perform(post("/api/publishers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"publisher@example.com","password":"%s","firstName":"Test",
                                 "lastName":"Publisher","niche":"GAMING"}
                                """.formatted(password)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.passwordWithinBcryptLimit").exists());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM profile_profiles", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM security_credentials", Long.class)).isZero();
    }

    @Test
    void registrationShouldAcceptPasswordOfExactly72Utf8Bytes() throws Exception {
        String password = "a".repeat(70) + "\u00e9";
        mockMvc.perform(post("/api/advertisers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"boundary-advertiser@example.com","password":"%s","companyName":"Test Company"}
                                """.formatted(password)))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/publishers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"boundary-publisher@example.com","password":"%s","firstName":"Test",
                                 "lastName":"Publisher","niche":"GAMING"}
                                """.formatted(password)))
                .andExpect(status().isCreated());
    }

    @Test
    void profileConsultationShouldRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/advertisers"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void duplicateRegistrationShouldReturn409WithoutCreatingAnotherProfile() throws Exception {
        // Given
        createAdvertiser("duplicate@example.com");
        // When / Then
        mockMvc.perform(post("/api/advertisers").contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson("duplicate@example.com")))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.instance").value("/api/advertisers"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM profile_profiles", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM profile_advertisers", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM security_credentials", Long.class)).isEqualTo(1);
    }

    @Test
    void successiveCampaignActivationsShouldPausePreviouslyActiveCampaign() throws Exception {
        // Given
        long advertiserId = activeAdvertiser("campaigns@example.com");
        long offerId = createOffer(advertiserId, "Campaign offer", "GAMING");
        long first = createCampaign(offerId, advertiserId, "First");
        long second = createCampaign(offerId, advertiserId, "Second");
        assertThat(campaignStatus(first)).isEqualTo("DRAFT");
        assertThat(campaignStatus(second)).isEqualTo("DRAFT");

        // When / Then
        changeCampaignStatus(first, "ACTIVE", advertiserId);
        assertThat(campaignStatus(first)).isEqualTo("ACTIVE");
        assertThat(campaignStatus(second)).isEqualTo("DRAFT");
        long publisher = activePublisher("auto-pause-publisher@example.test");
        mockMvc.perform(joinRequest(first, publisher)).andExpect(status().isCreated());
        changeCampaignStatus(second, "ACTIVE", advertiserId);
        assertThat(campaignStatus(first)).isEqualTo("PAUSED");
        assertThat(campaignStatus(second)).isEqualTo("ACTIVE");
        await().atMost(Duration.ofSeconds(10)).until(() -> activeParticipations(first) == 0);
        mockMvc.perform(get("/api/campaigns").with(user("integration-user")).param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(second));
    }

    @Test
    void offerSearchShouldFilterSortAndPaginatePersistedOffers() throws Exception {
        // Given
        long advertiserId = activeAdvertiser("search@example.com");
        long alpha = createOffer(advertiserId, "Alpha Gaming", "GAMING");
        long beta = createOffer(advertiserId, "Beta Gaming", "GAMING");
        createOffer(advertiserId, "Gamma Food", "FOOD");

        // When / Then
        searchPage(advertiserId, 0)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(alpha))
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        searchPage(advertiserId, 1)
                .andExpect(jsonPath("$.content[0].id").value(beta))
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void suspendingAdvertiserShouldPauseTheirActiveCampaignsAndPreserveOtherCampaigns() throws Exception {
        double paused = counter("affiliate.campagnes.pauses", "cause", "advertiser_suspendu");
        // Given
        long target = activeAdvertiser("suspended@example.com");
        long other = activeAdvertiser("other@example.com");
        long targetOffer = createOffer(target, "Target offer", "GAMING");
        long secondOffer = createOffer(target, "Second target offer", "GAMING");
        long otherOffer = createOffer(other, "Other advertiser offer", "GAMING");
        long first = createCampaign(targetOffer, target, "First active");
        long second = createCampaign(secondOffer, target, "Second active");
        long draft = createCampaign(targetOffer, target, "Draft");
        long otherActive = createCampaign(otherOffer, other, "Other active");
        changeCampaignStatus(first, "ACTIVE", target);
        changeCampaignStatus(second, "ACTIVE", target);
        changeCampaignStatus(otherActive, "ACTIVE", other);
        long publisher = activePublisher("suspension-publisher@example.test");
        var joined = mockMvc.perform(joinRequest(first, publisher)).andExpect(status().isCreated()).andReturn();
        String link = JsonPath.read(joined.getResponse().getContentAsString(), "$.affiliateLink");
        mockMvc.perform(joinRequest(second, publisher)).andExpect(status().isCreated());
        mockMvc.perform(joinRequest(otherActive, publisher)).andExpect(status().isCreated());

        // When: suspension publishes the real event after the HTTP transaction commits.
        changeProfileStatus(target, "SUSPENDED");

        // Then: wait for the asynchronous listener to persist both changes.
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(campaignStatus(first)).isEqualTo("PAUSED");
            assertThat(campaignStatus(second)).isEqualTo("PAUSED");
            assertThat(activeParticipations(first)).isZero();
            assertThat(activeParticipations(second)).isZero();
            assertThat(counter("affiliate.campagnes.pauses", "cause", "advertiser_suspendu")).isEqualTo(paused + 2);
        });
        assertThat(campaignStatus(draft)).isEqualTo("DRAFT");
        assertThat(campaignStatus(otherActive)).isEqualTo("ACTIVE");
        assertThat(activeParticipations(otherActive)).isEqualTo(1);
        mockMvc.perform(get(URI.create(link).getPath())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/advertisers/{id}", target).with(user("integration-admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUSPENDED"));
    }

    private long activeParticipations(long campaignId) {
        return jdbc.queryForObject("SELECT count(*) FROM affiliate_participations WHERE campaign_id = ? AND active",
                Long.class, campaignId);
    }

    private long createAdvertiser(String email) throws Exception {
        return id(mockMvc.perform(post("/api/advertisers").contentType(MediaType.APPLICATION_JSON)
                .content(advertiserJson(email))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist()));
    }

    private void assertCredentials(long profileId, String role) {
        assertThat(jdbc.queryForObject("SELECT role FROM security_credentials WHERE profile_id = ?",
                String.class, profileId)).isEqualTo(role);
        String hash = jdbc.queryForObject("SELECT password_hash FROM security_credentials WHERE profile_id = ?",
                String.class, profileId);
        assertThat(hash).isNotEqualTo(TEST_PASSWORD);
        assertThat(passwordEncoder.matches(TEST_PASSWORD, hash)).isTrue();
    }

    private String advertiserJson(String email) {
        return """
                {"email":"%s","password":"%s","companyName":"Test Company","sector":"Tech",
                 "website":"https://example.com"}
                """.formatted(email, TEST_PASSWORD);
    }

    private long activeAdvertiser(String email) throws Exception {
        long id = createAdvertiser(email);
        changeProfileStatus(id, "ACTIVE");
        return id;
    }

    private void changeProfileStatus(long id, String newStatus) throws Exception {
        mockMvc.perform(statusChangeRequest(id, newStatus).with(user("integration-user").roles("ADMIN")))
                .andExpect(status().isNoContent());
    }

    private long activePublisher(String email) throws Exception {
        long id = registerPublisher(email);
        changeProfileStatus(id, "ACTIVE");
        return id;
    }

    private long registerPublisher(String email) throws Exception {
        return id(mockMvc.perform(post("/api/publishers").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s","firstName":"Test","lastName":"Publisher","niche":"GAMING"}
                                """.formatted(email, TEST_PASSWORD)))
                .andExpect(status().isCreated()));
    }

    private MockHttpServletRequestBuilder statusChangeRequest(long id, String newStatus) {
        return patch("/api/admin/profiles/{id}/status", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + newStatus + "\"}");
    }

    private long createOffer(long advertiserId, String title, String niche) throws Exception {
        String token = accessTokenFor(advertiserId);
        return id(mockMvc.perform(post("/api/offres").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(offerJson(advertiserId, title, niche)))
                .andExpect(status().isCreated()));
    }

    private String offerJson(long advertiserId, String title, String niche) {
        return """
                {"advertiserId":%d,"title":"%s","description":"Description",
                 "landingUrl":"https://example.com","niche":"%s","tags":[" Featured "]}
                """.formatted(advertiserId, title, niche);
    }

    private long createCampaign(long offerId, long advertiserId, String name) throws Exception {
        String token = accessTokenFor(advertiserId);
        return id(mockMvc.perform(campaignCreationRequest(offerId, name).header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated()));
    }

    private MockHttpServletRequestBuilder campaignCreationRequest(long offerId, String name) {
        return post("/api/offres/{id}/campaigns", offerId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"%s","startDate":"2030-01-01","endDate":"2030-02-01",
                         "budget":1000,"payoutModel":"CPC","payoutValue":2}
                        """.formatted(name));
    }

    private void changeCampaignStatus(long id, String newStatus, long advertiserId) throws Exception {
        String token = accessTokenFor(advertiserId);
        mockMvc.perform(campaignStatusRequest(id, newStatus).header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    private MockHttpServletRequestBuilder campaignStatusRequest(long id, String newStatus) {
        return patch("/api/campaigns/{id}/status", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + newStatus + "\"}");
    }

    private String campaignStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM offer_campaigns WHERE id = ?", String.class, id);
    }

    private ResultActions searchPage(long advertiserId, int page) throws Exception {
        return mockMvc.perform(get("/api/offres").with(user("integration-user"))
                        .param("advertiserId", Long.toString(advertiserId))
                        .param("niche", "GAMING").param("tag", " FEATURED ").param("keyword", " gaming ")
                        .param("page", Integer.toString(page)).param("size", "1").param("sort", "title,asc"))
                .andExpect(status().isOk());
    }

    private long id(ResultActions result) throws Exception {
        Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }
}
