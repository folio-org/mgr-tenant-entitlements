package org.folio.entitlement.service.ordering;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

@UnitTest
class OptionalHintsPropertiesTest {

  private static final String PREFIX = "application.entitlement-ordering.optional-hints";
  private static final String MODE_KEY = PREFIX + ".mode";

  @Test
  void defaults_positive_modeIsOff() {
    assertThat(new OptionalHintsProperties().getMode()).isEqualTo(OptionalHintsMode.OFF);
  }

  @ParameterizedTest
  @CsvSource({"OFF,OFF", "shadow,SHADOW", "ON,ON"})
  void bind_positive_modeFromString(String value, String expected) {
    var properties = bind(Map.of(MODE_KEY, value));

    assertThat(properties.getMode()).isEqualTo(OptionalHintsMode.valueOf(expected));
  }

  private static OptionalHintsProperties bind(Map<String, String> values) {
    var source = new MapConfigurationPropertySource(values);
    return new Binder(source).bind(PREFIX, OptionalHintsProperties.class).get();
  }
}
