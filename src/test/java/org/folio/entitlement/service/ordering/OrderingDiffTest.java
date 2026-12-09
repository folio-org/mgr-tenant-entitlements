package org.folio.entitlement.service.ordering;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.folio.entitlement.service.ordering.OrderingDiff.Change;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;

@UnitTest
class OrderingDiffTest {

  @Test
  void of_identicalSequences_empty() {
    var sequence = List.of(Set.of("a"), Set.of("b", "c"));

    var diff = OrderingDiff.of(sequence, sequence);

    assertThat(diff.isEmpty()).isTrue();
    assertThat(diff.changes()).isEmpty();
  }

  @Test
  void of_movedModule_reportsLevels() {
    var baseline = List.of(Set.of("a"), Set.of("b"));
    var hinted = List.of(Set.of("b"), Set.of("a"));

    var diff = OrderingDiff.of(baseline, hinted);

    assertThat(diff.isEmpty()).isFalse();
    assertThat(diff.baselineDepth()).isEqualTo(2);
    assertThat(diff.hintedDepth()).isEqualTo(2);
    assertThat(diff.changes()).containsExactly(new Change("a", 0, 1), new Change("b", 1, 0));
  }

  @Test
  void of_deeperHintedSequence_reportsDepth() {
    var baseline = List.of(Set.of("a"));
    var hinted = List.of(Set.of("a"), Set.of("b"));

    var diff = OrderingDiff.of(baseline, hinted);

    assertThat(diff.baselineDepth()).isEqualTo(1);
    assertThat(diff.hintedDepth()).isEqualTo(2);
    assertThat(diff.changes()).containsExactly(new Change("b", -1, 1));
  }

  @Test
  void summary_overLimit_truncatesWithCount() {
    var baseline = List.of(Set.of("a"), Set.of("b"), Set.of("c"), Set.of("d"), Set.of("e"), Set.of("f"));
    var hinted = List.of(Set.of("f"), Set.of("e"), Set.of("d"), Set.of("c"), Set.of("b"), Set.of("a"));

    var summary = OrderingDiff.of(baseline, hinted).summary(2);

    assertThat(summary).isEqualTo("levels 6->6, changed 6: a 0->5, b 1->4 (+4 more)");
  }
}
