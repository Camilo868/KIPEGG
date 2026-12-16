package com.kipegg.population;

/** Supported population movement types matching {@code population_event.event_type}. */
public enum PopulationEventType {
  ADDITION,
  MORTALITY,
  TRANSFER_IN,
  TRANSFER_OUT;

  /** Returns the signed change to {@code lot.current_birds} for the given positive quantity. */
  public int deltaFor(int quantity) {
    return switch (this) {
      case ADDITION, TRANSFER_IN -> quantity;
      case MORTALITY, TRANSFER_OUT -> -quantity;
    };
  }
}
