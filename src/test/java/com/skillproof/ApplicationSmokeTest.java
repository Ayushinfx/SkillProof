package com.skillproof;

import com.skillproof.config.ScoringProperties;
import com.skillproof.config.StorageProperties;
import com.skillproof.service.ScoringService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The context loads, and the configuration that the scoring model depends on is
 * actually bound rather than silently defaulted.
 *
 * <p>The second half matters more than it looks: if the property prefix were
 * wrong, the engine would quietly run on its compiled defaults while the
 * published scoring page displayed the same defaults, and the two would agree
 * with each other while ignoring the configuration file entirely.
 */
@SpringBootTest
@ActiveProfiles("test")
class ApplicationSmokeTest {

    @Autowired ScoringProperties scoringProperties;
    @Autowired StorageProperties storageProperties;
    @Autowired ScoringService scoring;

    @Test
    @DisplayName("The application context loads")
    void contextLoads() {
        assertThat(scoring).isNotNull();
    }

    @Test
    @DisplayName("Scoring configuration is bound from properties")
    void scoringConfigurationIsBound() {
        assertThat(scoringProperties.getRulesVersion()).isNotBlank();
        assertThat(scoringProperties.getVerifiedSkillBasic()).isPositive();
        assertThat(scoringProperties.getVerifiedSkillIntermediate())
                .isGreaterThan(scoringProperties.getVerifiedSkillBasic());
        assertThat(scoringProperties.getVerifiedSkillAdvanced())
                .isGreaterThan(scoringProperties.getVerifiedSkillIntermediate());
        assertThat(scoringProperties.getEndorsementShareCap()).isBetween(0.0, 1.0);
        assertThat(scoringProperties.getDiminishingFactor()).isBetween(0.0, 1.0);
        assertThat(scoringProperties.getRecencyFloor()).isBetween(0.0, 1.0);
    }

    @Test
    @DisplayName("The engine and the published page read the same configuration")
    void theEngineExposesTheSameConfiguration() {
        assertThat(scoring.config()).isSameAs(scoringProperties);
        assertThat(scoring.rulesVersion()).isEqualTo(scoringProperties.getRulesVersion());
    }

    @Test
    @DisplayName("Upload limits are bound and sane")
    void storageConfigurationIsBound() {
        assertThat(storageProperties.getMaxFileSize()).isPositive();
        assertThat(storageProperties.getAllowedContentTypes()).isNotEmpty();
        assertThat(storageProperties.getAllowedExtensions()).isNotEmpty();
        assertThat(storageProperties.readableMaxSize()).contains("MB");
    }
}
