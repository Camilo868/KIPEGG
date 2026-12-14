package com.kipegg.observability;

public interface AgentObservabilityPort {

  void record(AgentTraceEvent event);
}

