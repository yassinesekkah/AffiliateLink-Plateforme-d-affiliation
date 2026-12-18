package com.affiliatelink;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationProfilesTest {

    @ParameterizedTest
    @CsvSource({"dev, true, DEBUG", "test, false, INFO", "prod, false, INFO"})
    void loadsConfigurationForTheActiveProfile(String profile, boolean composeEnabled, String offerLogLevel) {
        new ApplicationContextRunner()
                .withPropertyValues("spring.profiles.active=" + profile)
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> {
                    var environment = context.getEnvironment();
                    assertThat(environment.getActiveProfiles()).containsExactly(profile);
                    assertThat(environment.getProperty("spring.docker.compose.enabled", Boolean.class))
                            .isEqualTo(composeEnabled);
                    assertThat(environment.getProperty("logging.level.com.affiliatelink.offer"))
                            .isEqualTo(offerLogLevel);

                    String configImport = environment.getProperty("spring.config.import");
                    if (profile.equals("dev")) {
                        assertThat(configImport).isEqualTo("optional:file:./.env[.properties]");
                    } else {
                        assertThat(configImport).isNull();
                    }
                });
    }
}
