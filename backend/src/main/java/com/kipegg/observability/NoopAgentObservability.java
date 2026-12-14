package com.kipegg.observability;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    name = "kipegg.observability.agent.enabled",
    havingValue = "false",
    matchIfMissing = true)
public class NoopAgentObservability implements AgentObservabilityPort {

  @Override
  public void record(AgentTraceEvent event) {
    // Deliberately empty: local development must not emit provider telemetry by default.
  }
}

