package org.folio.entitlement.service.ordering;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the optional-interface ordering hints.
 */
@Data
@Validated
@Component
@ConfigurationProperties(prefix = "application.entitlement-ordering.optional-hints")
public class OptionalHintsProperties {

  /**
   * Mode of the hints: {@code OFF} (default), {@code SHADOW} (compute and log the difference, execute the old
   * ordering) or {@code ON} (execute the ordering with hints).
   */
  @NotNull
  private OptionalHintsMode mode = OptionalHintsMode.OFF;
}
