package org.folio.entitlement.service.flow;

import static org.folio.entitlement.domain.model.CommonStageContext.PARAM_REQUEST;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.folio.entitlement.domain.model.EntitlementRequest;
import org.folio.entitlement.service.stage.FinishedFlowFinalizer;
import org.folio.entitlement.service.stage.FlowInitializer;
import org.folio.entitlement.service.stage.PlatformEntitledDescriptorLoader;
import org.folio.entitlement.service.validator.PlatformApplicationsValidator;
import org.folio.entitlement.service.validator.PlatformDistinctApplicationsValidator;
import org.folio.entitlement.service.validator.PlatformEntitlementExistToUpgradeValidator;
import org.folio.entitlement.service.validator.UpgradePlatformDependentsValidator;
import org.folio.entitlement.service.validator.UpgradePlatformTenantDependentsValidator;
import org.folio.flow.api.DynamicStage;
import org.folio.flow.api.Flow;
import org.folio.flow.model.FlowExecutionStrategy;
import org.springframework.stereotype.Component;

/**
 * Builds the flow that replaces the entitled version of platform applications with a higher one.
 */
@Component
@RequiredArgsConstructor
public class PlatformUpgradeFlowFactory implements FlowFactory {

  private final FlowInitializer flowInitializer;
  private final PlatformDistinctApplicationsValidator distinctApplicationsValidator;
  private final PlatformApplicationsValidator applicationsValidator;
  private final PlatformEntitlementExistToUpgradeValidator entitlementExistToUpgradeValidator;
  private final UpgradePlatformDependentsValidator platformDependentsValidator;
  private final UpgradePlatformTenantDependentsValidator tenantDependentsValidator;
  private final PlatformEntitledDescriptorLoader entitledDescriptorLoader;
  private final ApplicationFlowQueuingStage applicationFlowQueuingStage;
  private final BaseApplicationsFlowProvider applicationsFlowProvider;

  private final FinishedFlowFinalizer finishedFlowFinalizer;
  private final FlowFinalizerCallbacks finalizerCallbacks;

  @Override
  public Flow createFlow(EntitlementRequest request) {
    var builder = Flow.builder()
      .id(UUID.randomUUID())
      .stage(flowInitializer)
      .stage(distinctApplicationsValidator)
      .stage(entitlementExistToUpgradeValidator)
      .stage(platformDependentsValidator)
      .stage(tenantDependentsValidator)
      .stage(applicationsValidator)
      .stage(entitledDescriptorLoader)
      .stage(applicationFlowQueuingStage)
      .stage(DynamicStage.of(applicationsFlowProvider.getName(), applicationsFlowProvider::createFlow))
      .stage(finishedFlowFinalizer);

    return finalizerCallbacks.apply(builder)
      .flowParameter(PARAM_REQUEST, request)
      .executionStrategy(FlowExecutionStrategy.CANCEL_ON_ERROR)
      .build();
  }
}
