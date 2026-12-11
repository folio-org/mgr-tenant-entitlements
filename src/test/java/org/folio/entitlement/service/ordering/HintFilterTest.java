package org.folio.entitlement.service.ordering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;

@UnitTest
class HintFilterTest {

  @Test
  void filter_independentHints_allAccepted() {
    var candidates = List.of(edge("c1", "p1", "x"), edge("c2", "p2", "y"));

    var result = HintFilter.filter(Map.of(), candidates);

    assertThat(result.accepted()).extracting(HintEdge::consumerId, HintEdge::providerId)
      .containsExactly(tuple("c1", "p1"), tuple("c2", "p2"));
    assertThat(result.dropped()).isEmpty();
    assertThat(result.redundant()).isZero();
  }

  @Test
  void filter_emptyCandidates_emptyResult() {
    var result = HintFilter.filter(Map.of("a", Set.of("b")), List.of());

    assertThat(result.accepted()).isEmpty();
    assertThat(result.dropped()).isEmpty();
    assertThat(result.redundant()).isZero();
  }

  @Test
  void filter_directConflict_dropped() {
    var dependsOn = Map.of("p", Set.of("c"));

    var result = HintFilter.filter(dependsOn, List.of(edge("c", "p", "x")));

    assertThat(result.accepted()).isEmpty();
    assertThat(result.dropped()).extracting(DroppedHint::edge).containsExactly(edge("c", "p", "x"));
  }

  @Test
  void filter_indirectConflict_dropped() {
    var dependsOn = Map.of("p", Set.of("x"), "x", Set.of("c"));

    var result = HintFilter.filter(dependsOn, List.of(edge("c", "p", "x")));

    assertThat(result.accepted()).isEmpty();
    assertThat(result.dropped()).extracting(DroppedHint::edge).containsExactly(edge("c", "p", "x"));
  }

  @Test
  void filter_mutualHints_keepsFirstInStableOrder() {
    var candidates = List.of(edge("a", "b", "x"), edge("b", "a", "y"));

    var result = HintFilter.filter(Map.of(), candidates);

    assertThat(result.accepted()).containsExactly(edge("a", "b", "x"));
    assertThat(result.dropped()).extracting(DroppedHint::edge).containsExactly(edge("b", "a", "y"));
  }

  @Test
  void filter_threeWayCycle_dropsExactlyOne() {
    var candidates = List.of(edge("a", "b", "x"), edge("b", "c", "y"), edge("c", "a", "z"));

    var result = HintFilter.filter(Map.of(), candidates);

    assertThat(result.accepted()).extracting(HintEdge::consumerId, HintEdge::providerId)
      .containsExactly(tuple("a", "b"), tuple("b", "c"));
    assertThat(result.dropped()).extracting(DroppedHint::edge).containsExactly(edge("c", "a", "z"));
  }

  @Test
  void filter_hardEdgeAlreadyOrdersPair_redundantNotAccepted() {
    var dependsOn = Map.of("c", Set.of("p"));

    var result = HintFilter.filter(dependsOn, List.of(edge("c", "p", "x")));

    assertThat(result.accepted()).isEmpty();
    assertThat(result.dropped()).isEmpty();
    assertThat(result.redundant()).isEqualTo(1);
  }

  @Test
  void filter_transitiveHardChainAlreadyOrdersPair_redundantNotAccepted() {
    var dependsOn = Map.of("c", Set.of("m"), "m", Set.of("p"));

    var result = HintFilter.filter(dependsOn, List.of(edge("c", "p", "x")));

    assertThat(result.accepted()).isEmpty();
    assertThat(result.dropped()).isEmpty();
    assertThat(result.redundant()).isEqualTo(1);
  }

  @Test
  void filter_membersOfHardCycle_dropped() {
    var dependsOn = Map.of("a", Set.of("b"), "b", Set.of("a"));

    var result = HintFilter.filter(dependsOn, List.of(edge("a", "b", "x")));

    assertThat(result.accepted()).isEmpty();
    assertThat(result.dropped()).extracting(DroppedHint::edge).containsExactly(edge("a", "b", "x"));
  }

  @Test
  void filter_selfEdge_ignored() {
    var result = HintFilter.filter(Map.of(), List.of(edge("a", "a", "x")));

    assertThat(result.accepted()).isEmpty();
    assertThat(result.dropped()).isEmpty();
    assertThat(result.redundant()).isZero();
  }

  @Test
  void filter_candidateOrderShuffled_sameResult() {
    var candidates = new ArrayList<>(List.of(edge("a", "b", "x"), edge("b", "c", "y"), edge("c", "a", "z")));
    var expected = HintFilter.filter(Map.of(), candidates);

    Collections.reverse(candidates);
    var shuffled = HintFilter.filter(Map.of(), candidates);

    assertThat(shuffled).isEqualTo(expected);
  }

  @Test
  void filter_interfaceIdsMergedForSamePair_singleEdge() {
    var candidates = List.of(edge("c", "p", "x"), edge("c", "p", "y"));

    var result = HintFilter.filter(Map.of(), candidates);

    assertThat(result.accepted()).hasSize(1);
    assertThat(result.accepted().get(0).interfaceIds()).containsExactly("x", "y");
  }

  @Test
  void filter_inputGraphNotModified_acceptedEdgesOnlyInWorkingCopy() {
    var dependsOn = new HashMap<String, Set<String>>();
    dependsOn.put("a", new HashSet<>(Set.of("b")));
    var before = new HashMap<String, Set<String>>();
    dependsOn.forEach((node, deps) -> before.put(node, new HashSet<>(deps)));

    HintFilter.filter(dependsOn, List.of(edge("b", "c", "x")));

    assertThat(dependsOn).isEqualTo(before);
  }

  @Test
  void result_withSkipped_keepsOtherCounters() {
    var result = new HintFilter.Result(List.of(), List.of(), 2, 0).withSkipped(3);

    assertThat(result.redundant()).isEqualTo(2);
    assertThat(result.skipped()).isEqualTo(3);
  }

  @Test
  void filter_providerAbsentFromDependencyMap_accepted() {
    var dependsOn = Map.of("x", Set.of("y"));

    var result = HintFilter.filter(dependsOn, List.of(edge("c", "p", "i")));

    assertThat(result.accepted()).containsExactly(edge("c", "p", "i"));
    assertThat(result.dropped()).isEmpty();
  }

  private static HintEdge edge(String consumerId, String providerId, String... interfaceIds) {
    return new HintEdge(consumerId, providerId, new TreeSet<>(List.of(interfaceIds)));
  }
}
