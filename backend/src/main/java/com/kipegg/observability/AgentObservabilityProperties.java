package com.kipegg.observability;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "kipegg.observability.agent")
public record AgentObservabilityProperties(
    boolean enabled,
    String provider,
    String endpoint,
    String serviceName,
    boolean captureInputs,
    boolean captureOutputs) {
}

