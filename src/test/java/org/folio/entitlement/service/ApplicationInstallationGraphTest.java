package org.folio.entitlement.service;

import static java.util.Collections.emptyList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.folio.common.utils.CollectionUtils.mapItems;
import static org.folio.entitlement.support.TestValues.appDescriptor;
import static org.folio.entitlement.support.TestValues.dependency;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.folio.common.domain.model.ApplicationDescriptor;
import org.folio.common.domain.model.InterfaceDescriptor;
import org.folio.common.domain.model.InterfaceReference;
import org.folio.common.domain.model.ModuleDescriptor;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@UnitTest
class ApplicationInstallationGraphTest {

  private static final String CONSUMER_APP = "app-consumer-1.0.0";
  private static final String PROVIDER_APP = "app-provider-1.0.0";
  private static final String CONSUMER_MODULE = "mod-consumer-1.0.0";
  private static final String PROVIDER_MODULE = "mod-provider-1.0.0";

  @MethodSource("getInstallationSequenceDataProvider")
  @ParameterizedTest(name = "[{index}] {0}")
  void getInstallationSequence_positive(@SuppressWarnings("unused") String testName,
    List<ApplicationDescriptor> descriptors, List<Set<String>> expected) {
    var graph = new ApplicationInstallationGraph(descriptors);
    var result = graph.getInstallationSequence();

    assertThat(result).isEqualTo(expected);
  }

  @Test
  void getInstallationSequence_negative_circDependencies() {
    List<ApplicationDescriptor> descriptors = List.of(
      appDescriptor("app-foo-1.0.0", dependency("app-baz-1.0.0")),
      appDescriptor("app-bar-1.0.0", dependency("app-foo-1.0.0")),
      appDescriptor("app-baz-1.0.0", dependency("app-bar-1.0.0")));

    var graph = new ApplicationInstallationGraph(descriptors);
    assertThatThrownBy(graph::getInstallationSequence)
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining("No more independent applications can be found");
  }

  @Test
  void getInstallationSequence_crossApplicationProvider_providerLayerFirst() {
    var descriptors = List.of(consumerApp(), providerApp());

    var graph = new ApplicationInstallationGraph(descriptors, allChanged());

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(Set.of(PROVIDER_APP), Set.of(CONSUMER_APP)));
    assertThat(graph.getHintReport().accepted()).hasSize(1);
  }

  @Test
  void getInstallationSequence_providerApplicationMissing_noEdge() {
    var changed = Map.of(CONSUMER_APP, Set.of(CONSUMER_MODULE));

    var graph = new ApplicationInstallationGraph(List.of(consumerApp()), changed);

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(Set.of(CONSUMER_APP)));
  }

  @Test
  void getInstallationSequence_providerModuleUnchanged_noEdge() {
    var changed = Map.of(CONSUMER_APP, Set.of(CONSUMER_MODULE));

    var graph = new ApplicationInstallationGraph(List.of(consumerApp(), providerApp()), changed);

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(Set.of(CONSUMER_APP, PROVIDER_APP)));
  }

  @Test
  void getInstallationSequence_consumerModuleUnchanged_noEdge() {
    var changed = Map.of(PROVIDER_APP, Set.of(PROVIDER_MODULE));

    var graph = new ApplicationInstallationGraph(List.of(consumerApp(), providerApp()), changed);

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(Set.of(CONSUMER_APP, PROVIDER_APP)));
  }

  @Test
  void getInstallationSequence_redundantWithDeclaredDependency_countedNotAccepted() {
    var consumer = appDescriptor(CONSUMER_APP, dependency(PROVIDER_APP))
      .moduleDescriptors(List.of(module(CONSUMER_MODULE, List.of(), List.of("p-if"))));
    var graph = new ApplicationInstallationGraph(List.of(consumer, providerApp()), allChanged());

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(Set.of(PROVIDER_APP), Set.of(CONSUMER_APP)));
    assertThat(graph.getHintReport().accepted()).isEmpty();
    assertThat(graph.getHintReport().redundant()).isEqualTo(1);
  }

  @Test
  void getInstallationSequence_conflictWithDeclaredDependency_hintDroppedAndReported() {
    var provider = appDescriptor(PROVIDER_APP, dependency(CONSUMER_APP))
      .moduleDescriptors(List.of(module(PROVIDER_MODULE, List.of("p-if"), List.of())));
    var graph = new ApplicationInstallationGraph(List.of(consumerApp(), provider), allChanged());

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(Set.of(CONSUMER_APP), Set.of(PROVIDER_APP)));
    assertThat(graph.getHintReport().dropped()).extracting(d -> d.edge().providerId())
      .containsExactly(PROVIDER_APP);
  }

  @Test
  void getInstallationSequence_mutualCrossApplicationHints_oneDroppedInStableOrder() {
    var consumer = appDescriptor(CONSUMER_APP)
      .moduleDescriptors(List.of(module(CONSUMER_MODULE, List.of("c-if"), List.of("p-if"))));
    var provider = appDescriptor(PROVIDER_APP)
      .moduleDescriptors(List.of(module(PROVIDER_MODULE, List.of("p-if"), List.of("c-if"))));
    var graph = new ApplicationInstallationGraph(List.of(consumer, provider), allChanged());

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(Set.of(PROVIDER_APP), Set.of(CONSUMER_APP)));
    assertThat(graph.getHintReport().dropped()).hasSize(1);
  }

  @Test
  void getInstallationSequence_sameApplicationInterface_ignoredByApplicationGraph() {
    var app = appDescriptor(CONSUMER_APP).moduleDescriptors(List.of(
      module(CONSUMER_MODULE, List.of("p-if"), List.of()),
      module("mod-other-1.0.0", List.of(), List.of("p-if"))));
    var graph = new ApplicationInstallationGraph(List.of(app), Map.of(CONSUMER_APP,
      Set.of(CONSUMER_MODULE, "mod-other-1.0.0")));

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(Set.of(CONSUMER_APP)));
    assertThat(graph.getHintReport().accepted()).isEmpty();
  }

  @Test
  void getInstallationSequence_hardApplicationCycle_stillThrowsWithHints() {
    var descriptors = List.of(
      appDescriptor("app-a-1.0.0", dependency("app-b-1.0.0")),
      appDescriptor("app-b-1.0.0", dependency("app-a-1.0.0")));
    var changed = Map.of("app-a-1.0.0", Set.<String>of(), "app-b-1.0.0", Set.<String>of());

    var graph = new ApplicationInstallationGraph(descriptors, changed);

    assertThatThrownBy(graph::getInstallationSequence)
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining("No more independent applications can be found");
  }

  @Test
  void getInstallationSequence_unevaluableOptionalReference_skippedAndOtherHintsApply() {
    var consumerModule = module(CONSUMER_MODULE, List.of(), List.of())
      .optional(Arrays.asList(null, InterfaceReference.of("p-if", "1.0")));
    var consumer = appDescriptor(CONSUMER_APP).moduleDescriptors(List.of(consumerModule));
    var graph = new ApplicationInstallationGraph(List.of(consumer, providerApp()), allChanged());

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(Set.of(PROVIDER_APP), Set.of(CONSUMER_APP)));
    assertThat(graph.getHintReport().skipped()).isEqualTo(1);
  }

  @Test
  void getInstallationSequence_nullChangedMap_sameAsBaseline() {
    var graph = new ApplicationInstallationGraph(List.of(consumerApp(), providerApp()), null);

    assertThat(graph.getInstallationSequence()).isEqualTo(List.of(Set.of(CONSUMER_APP, PROVIDER_APP)));
    assertThat(graph.getHintReport().accepted()).isEmpty();
  }

  @Test
  void getInstallationSequence_multipleProviderApplications_consumerAfterAllProviders() {
    var providerA = appDescriptor("app-p1-1.0.0")
      .moduleDescriptors(List.of(module("mod-p1-1.0.0", List.of("p-if"), List.of())));
    var providerB = appDescriptor("app-p2-1.0.0")
      .moduleDescriptors(List.of(module("mod-p2-1.0.0", List.of("p-if"), List.of())));
    var changed = Map.of(
      CONSUMER_APP, Set.of(CONSUMER_MODULE),
      "app-p1-1.0.0", Set.of("mod-p1-1.0.0"),
      "app-p2-1.0.0", Set.of("mod-p2-1.0.0"));

    var graph = new ApplicationInstallationGraph(List.of(consumerApp(), providerA, providerB), changed);

    assertThat(graph.getInstallationSequence())
      .isEqualTo(List.of(Set.of("app-p1-1.0.0", "app-p2-1.0.0"), Set.of(CONSUMER_APP)));
  }

  @Test
  void getInstallationSequence_indirectConflictWithDeclaredDependency_hintDropped() {
    var provider = appDescriptor(PROVIDER_APP, dependency("app-x-1.0.0"))
      .moduleDescriptors(List.of(module(PROVIDER_MODULE, List.of("p-if"), List.of())));
    var intermediate = appDescriptor("app-x-1.0.0", dependency(CONSUMER_APP));
    var graph = new ApplicationInstallationGraph(List.of(consumerApp(), provider, intermediate), allChanged());

    assertThat(graph.getInstallationSequence())
      .isEqualTo(List.of(Set.of(CONSUMER_APP), Set.of("app-x-1.0.0"), Set.of(PROVIDER_APP)));
    assertThat(graph.getHintReport().dropped()).hasSize(1);
  }

  private static Map<String, Set<String>> allChanged() {
    return Map.of(CONSUMER_APP, Set.of(CONSUMER_MODULE), PROVIDER_APP, Set.of(PROVIDER_MODULE));
  }

  private static ApplicationDescriptor consumerApp() {
    return appDescriptor(CONSUMER_APP)
      .moduleDescriptors(List.of(module(CONSUMER_MODULE, List.of(), List.of("p-if"))));
  }

  private static ApplicationDescriptor providerApp() {
    return appDescriptor(PROVIDER_APP)
      .moduleDescriptors(List.of(module(PROVIDER_MODULE, List.of("p-if"), List.of())));
  }

  private static ModuleDescriptor module(String id, List<String> provides, List<String> optional) {
    return new ModuleDescriptor()
      .id(id)
      .provides(mapItems(provides, name -> new InterfaceDescriptor(name, "1.0")))
      .optional(mapItems(optional, name -> InterfaceReference.of(name, "1.0")));
  }

  private static Stream<Arguments> getInstallationSequenceDataProvider() {
    return Stream.of(
      arguments("No applications", emptyList(), emptyList()),

      arguments("Single application (no deps)", List.of(
        appDescriptor("app-foo-1.0.0")), List.of(Set.of("app-foo-1.0.0"))),

      arguments("Single application (with dep)",
        List.of(appDescriptor("app-foo-1.0.0", dependency("app-bar-1.0.0"))),
        List.of(Set.of("app-foo-1.0.0"))),

      arguments("Multiple applications (not connected)",
        List.of(appDescriptor("app-foo-1.0.0", dependency("app-x-1.0.0")),
          appDescriptor("app-bar-1.0.0", dependency("app-y-1.0.0")),
          appDescriptor("app-baz-1.0.0", dependency("app-z-1.0.0"))),
        List.of(Set.of("app-foo-1.0.0", "app-bar-1.0.0", "app-baz-1.0.0"))),

      arguments("Multiple applications (app-foo <- app-bar, app-baz)",
        List.of(appDescriptor("app-foo-1.0.0", dependency("app-x-1.0.0")),
          appDescriptor("app-bar-1.0.0", dependency("app-foo-1.0.0")),
          appDescriptor("app-baz-1.0.0", dependency("app-z-1.0.0"))),
        List.of(Set.of("app-foo-1.0.0", "app-baz-1.0.0"),
          Set.of("app-bar-1.0.0"))),

      arguments("Multiple applications ({app-foo, app-bar} <- app-baz)",
        List.of(appDescriptor("app-foo-1.0.0", dependency("app-x-1.0.0")),
          appDescriptor("app-bar-1.0.0", dependency("app-y-1.0.0")),
          appDescriptor("app-baz-1.0.0", dependency("app-foo-1.0.0"), dependency("app-bar-1.0.0"))),
        List.of(Set.of("app-foo-1.0.0", "app-bar-1.0.0"),
          Set.of("app-baz-1.0.0"))),

      arguments("Multiple applications (app-foo <- app-bar <- app-baz)",
        List.of(appDescriptor("app-foo-1.0.0", dependency("app-x-1.0.0")),
          appDescriptor("app-bar-1.0.0", dependency("app-foo-1.0.0")),
          appDescriptor("app-baz-1.0.0", dependency("app-bar-1.0.0"))),
        List.of(Set.of("app-foo-1.0.0"),
          Set.of("app-bar-1.0.0"),
          Set.of("app-baz-1.0.0"))),

      arguments("Multiple applications (app-foo <- app-bar, app-baz <- app-qux)",
        List.of(appDescriptor("app-foo-1.0.0", dependency("app-x-1.0.0")),
          appDescriptor("app-bar-1.0.0", dependency("app-foo-1.0.0")),
          appDescriptor("app-baz-1.0.0", dependency("app-y-1.0.0")),
          appDescriptor("app-qux-1.0.0", dependency("app-baz-1.0.0"))),
        List.of(Set.of("app-foo-1.0.0", "app-baz-1.0.0"),
          Set.of("app-bar-1.0.0", "app-qux-1.0.0"))),

      arguments("Multiple applications (app-foo <- app-bar, {app-foo, app-baz} <- app-qux <- app-corge)",
        List.of(appDescriptor("app-foo-1.0.0", dependency("app-x-1.0.0")),
          appDescriptor("app-bar-1.0.0", dependency("app-foo-1.0.0")),
          appDescriptor("app-baz-1.0.0", dependency("app-y-1.0.0")),
          appDescriptor("app-qux-1.0.0", dependency("app-foo-1.0.0"), dependency("app-baz-1.0.0")),
          appDescriptor("app-corge-1.0.0", dependency("app-qux-1.0.0"))),
        List.of(Set.of("app-foo-1.0.0", "app-baz-1.0.0"),
          Set.of("app-bar-1.0.0", "app-qux-1.0.0"),
          Set.of("app-corge-1.0.0")))
    );
  }
}
