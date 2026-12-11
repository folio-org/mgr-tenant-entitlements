package org.folio.entitlement.integration.folio;

import static java.util.Collections.emptyList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.folio.common.utils.CollectionUtils.mapItems;
import static org.folio.entitlement.domain.dto.EntitlementType.ENTITLE;
import static org.folio.entitlement.domain.dto.EntitlementType.REVOKE;
import static org.folio.entitlement.support.TestConstants.APPLICATION_ID;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.folio.common.domain.model.ApplicationDescriptor;
import org.folio.common.domain.model.InterfaceDescriptor;
import org.folio.common.domain.model.InterfaceReference;
import org.folio.common.domain.model.ModuleDescriptor;
import org.folio.entitlement.domain.dto.EntitlementType;
import org.folio.entitlement.service.ModuleInstallationGraph;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@UnitTest
class ModuleInstallationGraphTest {

  @MethodSource("applicationDescriptorDataProvider")
  @ParameterizedTest(name = "[{index}] {0}")
  @DisplayName("getInstallationSequence_parameterized_applicationDescriptor")
  void getInstallationSequence_parameterized_applicationDescriptor(@SuppressWarnings("unused") String testName,
    ApplicationDescriptor descriptor, List<List<String>> expected) {
    var moduleInstallationGraph = new ModuleInstallationGraph(descriptor, ENTITLE);
    var result = moduleInstallationGraph.getInstallationSequence();
    assertThat(result).isEqualTo(expected);
  }

  @MethodSource("moduleDescriptorDataProvider")
  @ParameterizedTest(name = "[{index}] {0}")
  @DisplayName("getInstallationSequence_parameterized_modules")
  void getInstallationSequence_parameterized_modules(@SuppressWarnings("unused") String testName,
    EntitlementType entitlementType, List<ModuleDescriptor> descriptor, List<List<String>> expected) {
    var moduleInstallationGraph = new ModuleInstallationGraph(descriptor, entitlementType);
    var result = moduleInstallationGraph.getInstallationSequence();
    assertThat(result).isEqualTo(expected);
  }

  @Test
  void getInstallationSequence_revokeRequest() {
    var applicationDescriptor = appDescriptor(
      module("m1", List.of("m1-int")), module("m2", List.of("m2-int"), List.of("m1-int")));
    var moduleInstallationGraph = new ModuleInstallationGraph(applicationDescriptor, REVOKE);
    var result = moduleInstallationGraph.getInstallationSequence();
    assertThat(result).isEqualTo(List.of(List.of("m2"), List.of("m1")));
  }

  @Test
  void getInstallationSequence_sameApplicationProvider_providerOrderedFirst() {
    var modules = List.of(
      hintModule("m-consumer", List.of(), List.of(), List.of("x")),
      hintModule("m-provider", List.of("x"), List.of(), List.of()));

    var sequence = hintedSequence(modules, ENTITLE, Set.of("m-consumer", "m-provider"));

    assertThat(sequence).isEqualTo(List.of(List.of("m-provider"), List.of("m-consumer")));
  }

  @Test
  void getInstallationSequence_providerUnchanged_noEdge() {
    var modules = List.of(
      hintModule("m-consumer", List.of(), List.of(), List.of("x")),
      hintModule("m-provider", List.of("x"), List.of(), List.of()));

    var sequence = hintedSequence(modules, ENTITLE, Set.of("m-consumer"));

    assertThat(sequence).isEqualTo(List.of(List.of("m-consumer", "m-provider")));
  }

  @Test
  void getInstallationSequence_consumerUnchanged_noEdge() {
    var modules = List.of(
      hintModule("m-consumer", List.of(), List.of(), List.of("x")),
      hintModule("m-provider", List.of("x"), List.of(), List.of()));

    var sequence = hintedSequence(modules, ENTITLE, Set.of("m-provider"));

    assertThat(sequence).isEqualTo(List.of(List.of("m-consumer", "m-provider")));
  }

  @Test
  void getInstallationSequence_incompatibleProviderVersion_noEdge() {
    var provider = new ModuleDescriptor().id("m-provider").provides(List.of(new InterfaceDescriptor("x", "2.0")));
    var modules = List.of(hintModule("m-consumer", List.of(), List.of(), List.of("x")), provider);

    var sequence = hintedSequence(modules, ENTITLE, Set.of("m-consumer", "m-provider"));

    assertThat(sequence).isEqualTo(List.of(List.of("m-consumer", "m-provider")));
  }

  @Test
  void getInstallationSequence_absentProvider_noEdge() {
    var modules = List.of(hintModule("m-consumer", List.of(), List.of(), List.of("unknown")));

    var sequence = hintedSequence(modules, ENTITLE, Set.of("m-consumer"));

    assertThat(sequence).isEqualTo(List.of(List.of("m-consumer")));
  }

  @Test
  void getInstallationSequence_conflictWithDirectRequires_hintDroppedAndReported() {
    var modules = List.of(
      hintModule("m-consumer", List.of("y"), List.of(), List.of("x")),
      hintModule("m-provider", List.of("x"), List.of("y"), List.of()));
    var graph = new ModuleInstallationGraph(modules, ENTITLE, Set.of("m-consumer", "m-provider"));

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(List.of("m-consumer"), List.of("m-provider")));
    assertThat(graph.getHintReport().dropped()).extracting(d -> d.edge().providerId()).containsExactly("m-provider");
  }

  @Test
  void getInstallationSequence_conflictWithIndirectRequires_hintDropped() {
    var modules = List.of(
      hintModule("m-consumer", List.of("y"), List.of(), List.of("x")),
      hintModule("m-middle", List.of("z"), List.of("y"), List.of()),
      hintModule("m-provider", List.of("x"), List.of("z"), List.of()));

    var sequence = hintedSequence(modules, ENTITLE, Set.of("m-consumer", "m-provider", "m-middle"));

    assertThat(sequence).isEqualTo(List.of(List.of("m-consumer"), List.of("m-middle"), List.of("m-provider")));
  }

  @Test
  void getInstallationSequence_mutualHints_oneDroppedInStableOrder() {
    var modules = List.of(
      hintModule("m1", List.of("a"), List.of(), List.of("b")),
      hintModule("m2", List.of("b"), List.of(), List.of("a")));

    var graph = new ModuleInstallationGraph(modules, ENTITLE, Set.of("m1", "m2"));

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(List.of("m2"), List.of("m1")));
    assertThat(graph.getHintReport().dropped()).hasSize(1);
  }

  @Test
  void getInstallationSequence_threeWayCycle_exactlyOneDropped() {
    var modules = List.of(
      hintModule("ma", List.of("a"), List.of(), List.of("b")),
      hintModule("mb", List.of("b"), List.of(), List.of("c")),
      hintModule("mc", List.of("c"), List.of(), List.of("a")));

    var sequence = hintedSequence(modules, ENTITLE, Set.of("ma", "mb", "mc"));

    assertThat(sequence).isEqualTo(List.of(List.of("mc"), List.of("mb"), List.of("ma")));
  }

  @Test
  void getInstallationSequence_chain_providerChainOrdered() {
    var modules = List.of(
      hintModule("m-consumer", List.of(), List.of(), List.of("p1")),
      hintModule("m-middle", List.of("p1"), List.of(), List.of("p2")),
      hintModule("m-last", List.of("p2"), List.of(), List.of()));

    var sequence = hintedSequence(modules, ENTITLE, Set.of("m-consumer", "m-middle", "m-last"));

    assertThat(sequence).isEqualTo(List.of(List.of("m-last"), List.of("m-middle"), List.of("m-consumer")));
  }

  @Test
  void getInstallationSequence_revoke_hintedOrderReversed() {
    var modules = List.of(
      hintModule("m-consumer", List.of(), List.of(), List.of("x")),
      hintModule("m-provider", List.of("x"), List.of(), List.of()));

    var sequence = hintedSequence(modules, REVOKE, Set.of("m-consumer", "m-provider"));

    assertThat(sequence).isEqualTo(List.of(List.of("m-consumer"), List.of("m-provider")));
  }

  @Test
  void getInstallationSequence_preexistingHardCycle_orderUnchanged() {
    var modules = List.of(
      hintModule("m1", List.of("m1-int"), List.of("m2-int"), List.of()),
      hintModule("m2", List.of("m2-int"), List.of("m1-int"), List.of()));

    var withHints = hintedSequence(modules, ENTITLE, Set.of("m1", "m2"));
    var withoutHints = new ModuleInstallationGraph(modules, ENTITLE).getInstallationSequence();

    assertThat(withHints).isEqualTo(withoutHints).isEqualTo(List.of(List.of("m1", "m2")));
  }

  @Test
  void getInstallationSequence_uiModuleOptional_orderedAfterBackendProvider() {
    var modules = List.of(
      hintModule("folio_consumer", List.of(), List.of(), List.of("x")),
      hintModule("m-provider", List.of("x"), List.of(), List.of()));

    var sequence = hintedSequence(modules, ENTITLE, Set.of("folio_consumer", "m-provider"));

    assertThat(sequence).isEqualTo(List.of(List.of("m-provider"), List.of("folio_consumer")));
  }

  @Test
  void getInstallationSequence_nullChangedSet_sameAsBaseline() {
    var modules = List.of(
      hintModule("m-consumer", List.of(), List.of(), List.of("x")),
      hintModule("m-provider", List.of("x"), List.of(), List.of()));

    var graph = new ModuleInstallationGraph(modules, ENTITLE, null);

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(List.of("m-consumer", "m-provider")));
    assertThat(graph.getHintReport().accepted()).isEmpty();
  }

  @Test
  void getInstallationSequence_unevaluableOptionalReference_skippedAndOtherHintsApply() {
    var consumer = hintModule("m-consumer", List.of(), List.of(), List.of())
      .optional(Arrays.asList(null, InterfaceReference.of("x", "1.0")));
    var modules = List.of(consumer, hintModule("m-provider", List.of("x"), List.of(), List.of()));
    var graph = new ModuleInstallationGraph(modules, ENTITLE, Set.of("m-consumer", "m-provider"));

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(List.of("m-provider"), List.of("m-consumer")));
    assertThat(graph.getHintReport().skipped()).isEqualTo(1);
  }

  @Test
  void getInstallationSequence_multipleProviders_consumerAfterAllProviders() {
    var modules = List.of(
      hintModule("m-consumer", List.of(), List.of(), List.of("x")),
      hintModule("m-provider-a", List.of("x"), List.of(), List.of()),
      hintModule("m-provider-b", List.of("x"), List.of(), List.of()));

    var sequence = hintedSequence(modules, ENTITLE, Set.of("m-consumer", "m-provider-a", "m-provider-b"));

    assertThat(sequence).isEqualTo(List.of(List.of("m-provider-a", "m-provider-b"), List.of("m-consumer")));
  }

  @Test
  void getInstallationSequence_hardCycleMemberHintedToOutsideProvider_cycleWaitsForProvider() {
    var modules = List.of(
      hintModule("m1", List.of("a"), List.of("b"), List.of("x")),
      hintModule("m2", List.of("b"), List.of("a"), List.of()),
      hintModule("m3", List.of("x"), List.of(), List.of()));

    var sequence = hintedSequence(modules, ENTITLE, Set.of("m1", "m2", "m3"));

    assertThat(sequence).isEqualTo(List.of(List.of("m3"), List.of("m1", "m2")));
  }

  private static List<List<String>> hintedSequence(List<ModuleDescriptor> modules, EntitlementType type,
    Set<String> changedModuleIds) {
    return new ModuleInstallationGraph(modules, type, changedModuleIds).getInstallationSequence();
  }

  private static Stream<Arguments> applicationDescriptorDataProvider() {
    return Stream.of(
      arguments("empty modules", new ApplicationDescriptor(), emptyList()),

      arguments("Independent modules (count=1)",
        appDescriptor(module("m1", List.of("m1-i1", "m1-i2"))),
        List.of(List.of("m1"))),

      arguments("Independent modules (count=3)",
        appDescriptor(
          module("m1", List.of("m1-int1", "m1-int2")),
          module("m2", List.of("m2-int")),
          module("m3", List.of("m3-int", "m3-int2", "m3-int3"))),
        List.of(List.of("m1", "m2", "m3"))),

      arguments("Dependent modules (m1 <- m2)",
        appDescriptor(
          module("m1", List.of("m1-int")),
          module("m2", List.of("m2-int"), List.of("m1-int"))),
        List.of(List.of("m1"), List.of("m2"))),

      arguments("Dependent modules (m1 <- ui-m1)",
        new ApplicationDescriptor()
          .moduleDescriptors(List.of(module("m1", List.of("m1-int"))))
          .uiModuleDescriptors(List.of(module("ui-m1", emptyList(), List.of("m1-int")))),
        List.of(List.of("m1"), List.of("ui-m1"))),

      arguments("Dependent modules (m2 <- m1 <- m3)",
        appDescriptor(
          module("m1", List.of("m1-int"), List.of("m2-int")),
          module("m2", List.of("m2-int")),
          module("m3", List.of("m3-int"), List.of("m1-int"))),
        List.of(List.of("m2"), List.of("m1"), List.of("m3")))
    );
  }

  private static Stream<Arguments> moduleDescriptorDataProvider() {
    return Stream.of(
      arguments("null modules", ENTITLE, null, emptyList()),
      arguments("empty modules", ENTITLE, emptyList(), emptyList()),
      arguments("Dependent modules[null provides]", ENTITLE, List.of(module("m1", null)), List.of(List.of("m1"))),

      arguments("Independent modules (count=1)", ENTITLE,
        List.of(module("m1", List.of("m1-i1", "m1-i2"))),
        List.of(List.of("m1"))),

      arguments("Independent modules (count=3)", ENTITLE,
        List.of(
          module("m1", List.of("m1-int1", "m1-int2")),
          module("m2", List.of("m2-int")),
          module("m3", List.of("m3-int", "m3-int2", "m3-int3"))),
        List.of(List.of("m1", "m2", "m3"))),

      arguments("Independent modules [unknown interface]", ENTITLE,
        List.of(
          module("m1", List.of("m1-int")),
          module("m2", List.of("m2-int"), List.of("unknown"))),
        List.of(List.of("m1", "m2"))),

      arguments("Dependent modules (m1 <- m2)", ENTITLE,
        List.of(
          module("m1", List.of("m1-int")),
          module("m2", List.of("m2-int"), List.of("m1-int"))),
        List.of(List.of("m1"), List.of("m2"))),

      arguments("Dependent modules (m2 <- m1 <- m3)", ENTITLE,
        List.of(
          module("m1", List.of("m1-int"), List.of("m2-int")),
          module("m2", List.of("m2-int")),
          module("m3", List.of("m3-int"), List.of("m1-int"))),
        List.of(List.of("m2"), List.of("m1"), List.of("m3"))),

      arguments("Dependent modules (m2 <- (m1, m3) <- m4)", ENTITLE,
        List.of(
          module("m1", List.of("m1-i1"), List.of("m2-int")),
          module("m2", List.of("m2-int")),
          module("m3", List.of("m3-int"), List.of("m2-int")),
          module("m4", List.of("m4-int"), List.of("m3-int"))),
        List.of(List.of("m2"), List.of("m1", "m3"), List.of("m4"))),

      arguments("Dependent modules (m2 <- (m1, m3) <- m4)", REVOKE,
        List.of(
          module("m1", List.of("m1-i1"), List.of("m2-int")),
          module("m2", List.of("m2-int")),
          module("m3", List.of("m3-int"), List.of("m2-int")),
          module("m4", List.of("m4-int"), List.of("m3-int"))),
        List.of(List.of("m4"), List.of("m1", "m3"), List.of("m2"))),

      arguments("Dependent modules (m2 <- (m1, m3) <- m4(depends on m3 and m2))", ENTITLE,
        List.of(
          module("m1", List.of("m1-i1"), List.of("m2-int")),
          module("m2", List.of("m2-int")),
          module("m3", List.of("m3-int"), List.of("m2-int")),
          module("m4", List.of("m4-int"), List.of("m2-int", "m3-int"))),
        List.of(List.of("m2"), List.of("m1", "m3"), List.of("m4"))),

      arguments("Dependent modules (m1 <- m4, m2 <- m3)", ENTITLE,
        List.of(
          module("m1", List.of("m1-int")),
          module("m2", List.of("m2-int")),
          module("m3", List.of("m3-int"), List.of("m2-int")),
          module("m4", List.of("m4-int"), List.of("m1-int"))),
        List.of(List.of("m1", "m2"), List.of("m3", "m4"))),

      arguments("Dependent modules ((m1, m2) <- m3)", ENTITLE,
        List.of(
          module("m1", List.of("m1-int")),
          module("m2", List.of("m2-int")),
          module("m3", List.of("m3-int"), List.of("m1-int", "m2-int"))),
        List.of(List.of("m1", "m2"), List.of("m3"))),

      arguments("Dependent modules[self-reference] (m1 <- m2 <- m2)", ENTITLE,
        List.of(
          module("m1", List.of("m1-int")),
          module("m2", List.of("m2-int"), List.of("m2-int"))),
        List.of(List.of("m1", "m2"))),

      arguments("Circular dependency [m1 <-> m2]", ENTITLE,
        List.of(
          module("m1", List.of("m1-int"), List.of("m2-int")),
          module("m2", List.of("m2-int"), List.of("m1-int"))),
        List.of(List.of("m1", "m2"))),

      arguments("Circular dependency [3 modules]", ENTITLE,
        List.of(
          module("m1", List.of("m1-int"), List.of("m2-int")),
          module("m2", List.of("m2-int"), List.of("m3-int")),
          module("m3", List.of("m3-int"), List.of("m1-int"))),
        List.of(List.of("m1", "m2", "m3"))),

      arguments("Circular dependency [m1 <- m2 <-> m3]", ENTITLE,
        List.of(
          module("m1", List.of("m1-int")),
          module("m2", List.of("m2-int"), List.of("m1-int", "m3-int")),
          module("m3", List.of("m3-int"), List.of("m2-int"))),
        List.of(List.of("m1"), List.of("m2", "m3"))),

      arguments("Circular dependency [m1 <- m2 <-> m3 <- m4]", ENTITLE,
        List.of(
          module("m1", List.of("m1-api")),
          module("m2", List.of("m2-api"), List.of("m1-api", "m3-api")),
          module("m3", List.of("m3-api"), List.of("m2-api")),
          module("m4", List.of("m4-api"), List.of("m3-api"))),
        List.of(List.of("m1"), List.of("m2", "m3"), List.of("m4"))),

      arguments("Circular dependency [m1 <- (m2, m3), m4 <- m5]", ENTITLE,
        List.of(
          module("m1", List.of("m1-api")),
          module("m2", List.of("m2-api"), List.of("m1-api", "m3-api")),
          module("m3", List.of("m3-api"), List.of("m2-api")),
          module("m4", List.of("m4-api"), List.of("m1-api")),
          module("m5", List.of("m5-api"), List.of("m3-api"))),
        List.of(List.of("m1"), List.of("m2", "m3", "m4"), List.of("m5"))),

      arguments("Two circular dependencies [m1 <- (m2 <-> m3, m4 <-> m5) <- m6]", ENTITLE,
        List.of(
          module("m1", List.of("m1-api")),
          module("m2", List.of("m2-api"), List.of("m1-api", "m3-api")),
          module("m3", List.of("m3-api"), List.of("m2-api")),
          module("m4", List.of("m4-api"), List.of("m1-api", "m5-api")),
          module("m5", List.of("m5-api"), List.of("m4-api")),
          module("m6", List.of("m6-api"), List.of("m5-api"))),
        List.of(List.of("m1"), List.of("m2", "m3", "m4", "m5"), List.of("m6"))),

      arguments("Two circular dependencies [m1 <- m2 <-> m3 <- m4 <-> m5 <- m6]", ENTITLE,
        List.of(
          module("m1", List.of("m1-api")),
          module("m2", List.of("m2-api"), List.of("m1-api", "m3-api")),
          module("m3", List.of("m3-api"), List.of("m2-api")),
          module("m4", List.of("m4-api"), List.of("m3-api", "m5-api")),
          module("m5", List.of("m5-api"), List.of("m4-api")),
          module("m6", List.of("m6-api"), List.of("m5-api"))),
        List.of(List.of("m1"), List.of("m2", "m3"), List.of("m4", "m5"), List.of("m6"))),

      arguments("Two circular dependencies [m1 <- (m2, m3, m4) <-> (m2, m5, m6) <- m7]", ENTITLE,
        List.of(
          module("m1", List.of("m1-api")),
          module("m2", List.of("m2-api"), List.of("m1-api", "m3-api", "m5-api")),
          module("m3", List.of("m3-api"), List.of("m4-api")),
          module("m4", List.of("m4-api"), List.of("m2-api")),
          module("m5", List.of("m5-api"), List.of("m6-api")),
          module("m6", List.of("m6-api"), List.of("m2-api")),
          module("m7", List.of("m7-api"), List.of("m2-api"))),
        List.of(List.of("m1"), List.of("m2", "m3", "m4", "m5", "m6"), List.of("m7"))),

      arguments("Two circular dependencies [m1 <- (m2, m3, m4) <- (m2, m5) -> (m5, m6, m7) <- m8]", ENTITLE,
        List.of(
          module("m1", List.of("m1-api")),
          module("m2", List.of("m2-api"), List.of("m1-api", "m3-api", "m5-api")),
          module("m3", List.of("m3-api"), List.of("m4-api", "m6-api")),
          module("m4", List.of("m4-api"), List.of("m2-api")),
          module("m5", List.of("m5-api"), List.of("m6-api", "m2-api")),
          module("m6", List.of("m6-api"), List.of("m7-api")),
          module("m7", List.of("m7-api"), List.of("m5-api")),
          module("m8", List.of("m8-api"), List.of("m5-api"))),
        List.of(List.of("m1"), List.of("m2", "m3", "m4", "m5", "m6", "m7"), List.of("m8")))
    );
  }

  private static ApplicationDescriptor appDescriptor(ModuleDescriptor... moduleDescriptors) {
    return new ApplicationDescriptor().id(APPLICATION_ID).moduleDescriptors(List.of(moduleDescriptors));
  }

  private static ModuleDescriptor module(String id, List<String> provides) {
    return module(id, provides, emptyList());
  }

  private static ModuleDescriptor module(String id, List<String> provides, List<String> requires) {
    return new ModuleDescriptor()
      .id(id)
      .provides(mapItems(provides, name -> new InterfaceDescriptor(name, "1.0")))
      .requires(mapItems(requires, name -> InterfaceReference.of(name, "1.0")));
  }

  private static ModuleDescriptor hintModule(String id, List<String> provides, List<String> requires,
    List<String> optional) {
    return new ModuleDescriptor()
      .id(id)
      .provides(mapItems(provides, name -> new InterfaceDescriptor(name, "1.0")))
      .requires(mapItems(requires, name -> InterfaceReference.of(name, "1.0")))
      .optional(mapItems(optional, name -> InterfaceReference.of(name, "1.0")));
  }
}
