package org.folio.entitlement.service.ordering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.folio.entitlement.service.ordering.OptionalHintsMode.OFF;
import static org.folio.entitlement.service.ordering.OptionalHintsMode.ON;
import static org.folio.entitlement.service.ordering.OptionalHintsMode.SHADOW;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;

@UnitTest
class OptionalHintsSelectorTest {

  private static final String SCOPE = "test-scope";
  private static final String UNIT = "level";
  private static final List<Set<String>> BASELINE = List.of(Set.of("a", "b"));
  private static final List<Set<String>> HINTED = List.of(Set.of("a"), Set.of("b"));

  @Test
  void select_off_callsOnlyBaseline() {
    var baselineCalls = new AtomicInteger();
    var hintedCalls = new AtomicInteger();

    var result = OptionalHintsSelector.select(OFF, SCOPE, UNIT,
      () -> countAndGet(baselineCalls, BASELINE),
      () -> countAndGet(hintedCalls, hinted(HINTED)));

    assertThat(result).isEqualTo(BASELINE);
    assertThat(baselineCalls).hasValue(1);
    assertThat(hintedCalls).hasValue(0);
  }

  @Test
  void select_shadow_returnsBaselineAndComputesHinted() {
    var hintedCalls = new AtomicInteger();

    var result = OptionalHintsSelector.select(SHADOW, SCOPE, UNIT,
      () -> BASELINE,
      () -> countAndGet(hintedCalls, hinted(HINTED)));

    assertThat(result).isEqualTo(BASELINE);
    assertThat(hintedCalls).hasValue(1);
  }

  @Test
  void select_shadowHintedThrows_returnsBaseline() {
    var result = OptionalHintsSelector.select(SHADOW, SCOPE, UNIT,
      () -> BASELINE,
      () -> {
        throw new IllegalStateException("shadow failure");
      });

    assertThat(result).isEqualTo(BASELINE);
  }

  @Test
  void select_shadowBaselineThrows_propagates() {
    assertThatThrownBy(() -> OptionalHintsSelector.select(SHADOW, SCOPE, UNIT,
      () -> {
        throw new IllegalArgumentException("baseline failure");
      },
      () -> hinted(HINTED)))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage("baseline failure");
  }

  @Test
  void select_on_returnsHintedAndComputesBaselineForMoveLog() {
    var baselineCalls = new AtomicInteger();

    var result = OptionalHintsSelector.select(ON, SCOPE, UNIT,
      () -> countAndGet(baselineCalls, BASELINE),
      () -> hinted(HINTED));

    assertThat(result).isEqualTo(HINTED);
    assertThat(baselineCalls).hasValue(1);
  }

  @Test
  void select_onBaselineThrows_returnsHinted() {
    var result = OptionalHintsSelector.select(ON, SCOPE, UNIT,
      () -> {
        throw new IllegalStateException("baseline failure");
      },
      () -> hinted(HINTED));

    assertThat(result).isEqualTo(HINTED);
  }

  @Test
  void select_onHintedThrows_propagates() {
    assertThatThrownBy(() -> OptionalHintsSelector.select(ON, SCOPE, UNIT,
      () -> BASELINE,
      () -> {
        throw new IllegalStateException("hinted failure");
      }))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("hinted failure");
  }

  private static HintedOrdering<Set<String>> hinted(List<Set<String>> sequence) {
    return new HintedOrdering<>(sequence, HintFilter.Result.empty());
  }

  private static <T> T countAndGet(AtomicInteger counter, T value) {
    counter.incrementAndGet();
    return value;
  }
}
