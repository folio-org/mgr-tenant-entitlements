package org.folio.entitlement.service.flow;

import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;
import static org.folio.common.utils.CollectionUtils.mapItems;
import static org.folio.common.utils.CollectionUtils.reverseList;
import static org.folio.entitlement.domain.dto.EntitlementType.PLATFORM_UPGRADE;
import static org.folio.entitlement.domain.dto.EntitlementType.UPGRADE;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_APPLICATION_DESCRIPTOR;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_APPLICATION_ENTITLEMENT_TYPE;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_APPLICATION_FLOW_ID;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_APPLICATION_ID;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_ENTITLED_APPLICATION_DESCRIPTOR;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_ENTITLED_APPLICATION_ID;
import static org.folio.entitlement.utils.EntitlementServiceUtils.toHashMap;
import static org.folio.entitlement.utils.EntitlementServiceUtils.toUnmodifiableMap;
import static org.folio.entitlement.utils.FlowUtils.combineStages;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.apache.commons.collections4.MapUtils;
import org.folio.common.domain.model.ApplicationDescriptor;
import org.folio.entitlement.domain.dto.EntitlementType;
import org.folio.entitlement.domain.model.ApplicationEntitlement;
import org.folio.entitlement.domain.model.CommonStageContext;
import org.folio.entitlement.domain.model.EntitlementRequest;
import org.folio.entitlement.domain.model.Sequence;
import org.folio.entitlement.service.ApplicationInstallationGraph;
import org.folio.entitlement.service.ordering.ChangedModules;
import org.folio.entitlement.service.ordering.HintedOrdering;
import org.folio.entitlement.service.ordering.OptionalHintsProperties;
import org.folio.entitlement.service.ordering.OptionalHintsSelector;
import org.folio.flow.api.Flow;
import org.folio.flow.api.Stage;
import org.folio.flow.api.StageContext;
import org.springframework.stereotype.Component;

@Component
public class LayerFlowProvider {

  private final Map<EntitlementType, ApplicationFlowFactory> applicationFlowFactories;
  private final OptionalHintsProperties hintsProperties;

  public LayerFlowProvider(List<ApplicationFlowFactory> flowFactories, OptionalHintsProperties hintsProperties) {
    this.applicationFlowFactories = toUnmodifiableMap(flowFactories, ApplicationFlowFactory::getEntitlementType);
    this.hintsProperties = hintsProperties;
  }

  public List<Stage<? extends StageContext>> prepareLayeredFlowsReversed(CommonStageContext stageContext,
    List<ApplicationEntitlement> appEntitlements) {
    return prepareLayeredFlows(stageContext, appEntitlements, true);
  }

  public List<Stage<? extends StageContext>> prepareLayeredFlows(CommonStageContext stageContext,
    List<ApplicationEntitlement> appEntitlements) {
    return prepareLayeredFlows(stageContext, appEntitlements, false);
  }

  /**
   * Prepares layered flows for application entitlements by creating application flows from each layer
   * and combining them into a single flow per layer.
   *
   * @param stageContext       - stage context to take data from
   * @param appEntitlements    - list of application entitlements
   * @param reversedLayerOrder - flag to indicate if the layer order should be reversed
   * @return list of prepared stages for each layer
   */
  private List<Stage<? extends StageContext>> prepareLayeredFlows(CommonStageContext stageContext,
    List<ApplicationEntitlement> appEntitlements, boolean reversedLayerOrder) {
    var layers = getApplicationLayers(stageContext, appEntitlements, reversedLayerOrder);

    var lfb = new LayeredFlowsBuilder(stageContext, appEntitlements, applicationFlowFactories);
    return lfb.build(layers);
  }

  /**
   * Organizes application entitlements into layers based on their dependencies and, when enabled, on the optional
   * interfaces of changed modules.
   *
   * @param stageContext - stage context with the previously entitled application descriptors
   * @param entitlements - application entitlements of one request
   * @param reversed     - flag to indicate if the layer order should be reversed
   * @return list of sets, where each set contains application ids in a layer
   */
  List<Set<String>> getApplicationLayers(CommonStageContext stageContext, List<ApplicationEntitlement> entitlements,
    boolean reversed) {
    var descriptors = mapItems(entitlements, ApplicationEntitlement::descriptor);
    var scope = "applications " + mapItems(descriptors, ApplicationDescriptor::getId);

    var layers = OptionalHintsSelector.select(hintsProperties.getMode(), scope, "layer",
      () -> new ApplicationInstallationGraph(descriptors).getInstallationSequence(),
      () -> {
        var entitledByName = toHashMap(stageContext.getEntitledApplicationDescriptors(),
          ApplicationDescriptor::getName, identity());
        var changedModuleIds = ChangedModules.byApplication(entitlements, entitledByName);
        var graph = new ApplicationInstallationGraph(descriptors, changedModuleIds);
        return new HintedOrdering<>(graph.getInstallationSequence(), graph.getHintReport());
      });
    return reversed ? reverseList(layers) : layers;
  }

  private static final class LayeredFlowsBuilder {

    private final Map<EntitlementType, ApplicationFlowFactory> applicationFlowFactories;

    private final EntitlementRequest request;
    private final Map<String, UUID> applicationFlowMap;
    private final Sequence seqLayerFlowId;
    private final Map<String, ApplicationEntitlement> applicationEntitlementMap;
    private final Map<String, ApplicationDescriptor> entitledApplicationDescriptors;

    LayeredFlowsBuilder(CommonStageContext stageContext, List<ApplicationEntitlement> appEntitlements,
      Map<EntitlementType, ApplicationFlowFactory> applicationFlowFactories) {
      this.request = stageContext.getEntitlementRequest();
      this.seqLayerFlowId = Sequence.withPrefix(stageContext.flowId() + "/ApplicationsInstaller/Level");

      this.applicationFlowMap = MapUtils.emptyIfNull(stageContext.getQueuedApplicationFlows());
      this.applicationEntitlementMap = toHashMap(appEntitlements, ApplicationEntitlement::applicationId, identity());

      var entitledDescriptors = stageContext.getEntitledApplicationDescriptors();
      this.entitledApplicationDescriptors = toHashMap(entitledDescriptors, ApplicationDescriptor::getName, identity());

      this.applicationFlowFactories = applicationFlowFactories;
    }

    List<Stage<? extends StageContext>> build(List<Set<String>> layers) {
      return mapItems(layers, this::prepareLayerStage);
    }

    @SuppressWarnings("java:S1452")
    private Stage<? extends StageContext> prepareLayerStage(Set<String> layerApplicationIds) {
      var layerFlowId = seqLayerFlowId.nextValue();
      var applicationFlows = mapItems(layerApplicationIds, appId -> getPrepareApplicationFlow(appId, layerFlowId));
      return combineApplicationLayerFlows(layerFlowId, applicationFlows);
    }

    private Flow getPrepareApplicationFlow(String applicationId, String layerFlowId) {
      var applicationEntitlement = applicationEntitlementMap.get(applicationId);
      var applicationFlowId = applicationFlowMap.get(applicationId);
      var flowId = layerFlowId + "/" + applicationFlowId;

      var applicationFlowFactory = applicationFlowFactories.get(applicationEntitlement.type());
      var additionalFlowParameters = prepareFlowParameters(applicationFlowId, applicationEntitlement);

      return applicationFlowFactory.createFlow(flowId, request.getExecutionStrategy(), additionalFlowParameters);
    }

    private Map<?, ?> prepareFlowParameters(UUID applicationFlowId, ApplicationEntitlement applicationEntitlement) {
      var descriptor = applicationEntitlement.descriptor();
      var applicationName = descriptor.getName();

      if (isUpgrade(applicationEntitlement.type())) {
        var entitledApplicationDescriptor = requireNonNull(entitledApplicationDescriptors.get(applicationName));
        return Map.of(
          PARAM_APPLICATION_ENTITLEMENT_TYPE, applicationEntitlement.type(),
          PARAM_APPLICATION_ID, descriptor.getId(),
          PARAM_APPLICATION_DESCRIPTOR, descriptor,
          PARAM_ENTITLED_APPLICATION_DESCRIPTOR, entitledApplicationDescriptor,
          PARAM_ENTITLED_APPLICATION_ID, entitledApplicationDescriptor.getId(),
          PARAM_APPLICATION_FLOW_ID, applicationFlowId);
      }

      return Map.of(
        PARAM_APPLICATION_ENTITLEMENT_TYPE, applicationEntitlement.type(),
        PARAM_APPLICATION_ID, descriptor.getId(),
        PARAM_APPLICATION_DESCRIPTOR, descriptor,
        PARAM_APPLICATION_FLOW_ID, applicationFlowId);
    }

    private static boolean isUpgrade(EntitlementType type) {
      return type == UPGRADE || type == PLATFORM_UPGRADE;
    }

    @SuppressWarnings("java:S1452")
    private static Stage<? extends StageContext> combineApplicationLayerFlows(String flowId, List<Flow> flows) {
      return combineStages(flowId, flows);
    }
  }
}
