package org.folio.entitlement.service.flow;

import static java.util.Collections.emptyMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.folio.entitlement.domain.model.CommonStageContext.PARAM_ENTITLED_APP_DESCRIPTORS;
import static org.folio.entitlement.service.ordering.OptionalHintsMode.OFF;
import static org.folio.entitlement.service.ordering.OptionalHintsMode.ON;
import static org.folio.entitlement.service.ordering.OptionalHintsMode.SHADOW;
import static org.folio.entitlement.support.TestValues.appDescriptor;
import static org.folio.entitlement.support.TestValues.commonStageContext;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.folio.common.domain.model.ApplicationDescriptor;
import org.folio.common.domain.model.InterfaceDescriptor;
import org.folio.common.domain.model.InterfaceReference;
import org.folio.common.domain.model.ModuleDescriptor;
import org.folio.entitlement.domain.model.ApplicationEntitlement;
import org.folio.entitlement.service.ordering.OptionalHintsMode;
import org.folio.entitlement.service.ordering.OptionalHintsProperties;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;

@UnitTest
class LayerFlowProviderTest {

  private static final String CONSUMER_APP_ID = "app-consumer-1.0.0";
  private static final String PROVIDER_APP_ID = "app-provider-1.0.0";

  @Test
  void getApplicationLayers_off_ignoresHints() {
    var layers = layers(OFF, entitlements(consumerEntitle(), providerEntitle()), List.of(), false);

    assertThat(layers).isEqualTo(List.of(Set.of(CONSUMER_APP_ID, PROVIDER_APP_ID)));
  }

  @Test
  void getApplicationLayers_on_providerLayerBeforeConsumer() {
    var layers = layers(ON, entitlements(consumerEntitle(), providerEntitle()), List.of(), false);

    assertThat(layers).isEqualTo(List.of(Set.of(PROVIDER_APP_ID), Set.of(CONSUMER_APP_ID)));
  }

  @Test
  void getApplicationLayers_onReversed_consumerLayerBeforeProvider() {
    var layers = layers(ON, entitlements(consumerRevoke(), providerRevoke()), List.of(), true);

    assertThat(layers).isEqualTo(List.of(Set.of(CONSUMER_APP_ID), Set.of(PROVIDER_APP_ID)));
  }

  @Test
  void getApplicationLayers_onProviderNotInRequest_noEdge() {
    var layers = layers(ON, entitlements(consumerEntitle()), List.of(), false);

    assertThat(layers).isEqualTo(List.of(Set.of(CONSUMER_APP_ID)));
  }

  @Test
  void getApplicationLayers_onProviderUnchangedOnUpgrade_noEdge() {
    var entitled = List.of(
      appDescriptor("app-consumer-0.9.0").moduleDescriptors(List.of(consumerModule("mod-consumer-0.9.0"))),
      appDescriptor("app-provider-1.0.0").moduleDescriptors(List.of(providerModule())));
    var entitlements = entitlements(
      ApplicationEntitlement.upgrade(consumerApp(CONSUMER_APP_ID, "mod-consumer-1.0.0")),
      ApplicationEntitlement.upgrade(providerApp()));

    var layers = layers(ON, entitlements, entitled, false);

    assertThat(layers).isEqualTo(List.of(Set.of(CONSUMER_APP_ID, PROVIDER_APP_ID)));
  }

  @Test
  void getApplicationLayers_onConsumerUnchangedOnUpgrade_noEdge() {
    var entitled = List.of(
      appDescriptor("app-consumer-1.0.0").moduleDescriptors(List.of(consumerModule("mod-consumer-1.0.0"))));
    var entitlements = entitlements(
      ApplicationEntitlement.upgrade(consumerApp(CONSUMER_APP_ID, "mod-consumer-1.0.0")),
      ApplicationEntitlement.entitle(providerApp()));

    var layers = layers(ON, entitlements, entitled, false);

    assertThat(layers).isEqualTo(List.of(Set.of(CONSUMER_APP_ID, PROVIDER_APP_ID)));
  }

  @Test
  void getApplicationLayers_shadow_returnsOffLayers() {
    var layers = layers(SHADOW, entitlements(consumerEntitle(), providerEntitle()), List.of(), false);

    assertThat(layers).isEqualTo(List.of(Set.of(CONSUMER_APP_ID, PROVIDER_APP_ID)));
  }

  @Test
  void getApplicationLayers_onDesiredStateSetsComputedSeparately_noCrossSetEdge() {
    var revokeLayers = layers(ON, List.of(consumerRevoke()), List.of(), true);
    var entitleLayers = layers(ON, List.of(providerEntitle()), List.of(), false);

    assertThat(revokeLayers).isEqualTo(List.of(Set.of(CONSUMER_APP_ID)));
    assertThat(entitleLayers).isEqualTo(List.of(Set.of(PROVIDER_APP_ID)));
  }

  private static List<Set<String>> layers(OptionalHintsMode mode, List<ApplicationEntitlement> entitlements,
    List<ApplicationDescriptor> entitled, boolean reversed) {
    var properties = new OptionalHintsProperties();
    properties.setMode(mode);
    var provider = new LayerFlowProvider(List.of(), properties);
    var stageContext = commonStageContext("flow-id", emptyMap(), Map.of(PARAM_ENTITLED_APP_DESCRIPTORS, entitled));
    return provider.getApplicationLayers(stageContext, entitlements, reversed);
  }

  private static List<ApplicationEntitlement> entitlements(ApplicationEntitlement... entitlements) {
    return List.of(entitlements);
  }

  private static ApplicationEntitlement consumerEntitle() {
    return ApplicationEntitlement.entitle(consumerApp(CONSUMER_APP_ID, "mod-consumer-1.0.0"));
  }

  private static ApplicationEntitlement providerEntitle() {
    return ApplicationEntitlement.entitle(providerApp());
  }

  private static ApplicationEntitlement consumerRevoke() {
    return ApplicationEntitlement.revoke(consumerApp(CONSUMER_APP_ID, "mod-consumer-1.0.0"));
  }

  private static ApplicationEntitlement providerRevoke() {
    return ApplicationEntitlement.revoke(providerApp());
  }

  private static ApplicationDescriptor consumerApp(String id, String moduleId) {
    return appDescriptor(id).moduleDescriptors(List.of(consumerModule(moduleId)));
  }

  private static ApplicationDescriptor providerApp() {
    return appDescriptor(PROVIDER_APP_ID).moduleDescriptors(List.of(providerModule()));
  }

  private static ModuleDescriptor consumerModule(String id) {
    return new ModuleDescriptor()
      .id(id)
      .optional(List.of(InterfaceReference.of("locations", "3.0")));
  }

  private static ModuleDescriptor providerModule() {
    return new ModuleDescriptor()
      .id("mod-provider-1.0.0")
      .provides(List.of(new InterfaceDescriptor("locations", "3.0")));
  }
}
