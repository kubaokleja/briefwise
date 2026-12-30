package com.briefwise.risk.infrastructure.config;

import com.briefwise.risk.domain.model.AlertThresholds;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RiskAlertProperties.class)
class RiskConfig {

    @Bean
    AlertThresholds alertThresholds(RiskAlertProperties properties) {
        return new AlertThresholds(properties.volSpikeRatio(), properties.volWindowDays(), properties.varLimits());
    }
}
