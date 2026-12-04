package org.folio.entitlement.service.flow;

import static org.folio.entitlement.domain.model.CommonStageContext.PARAM_REQUEST;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.folio.entitlement.domain.model.EntitlementRequest;
import org.folio.entitlement.service.stage.ApplicationDescriptorLoader;
import org.folio.entitlement.service.stage.FinishedFlowFinalizer;
import org.folio.entitlement.service.stage.FlowInitializer;
import org.folio.entitlement.service.validator.PlatformDistinctApplicationsValidator;
import org.folio.entitlement.service.validator.PlatformEntitlementExistToRevokeValidator;
import org.folio.entitlement.service.validator.RevokePlatformDependentsValidator;
import org.folio.entitlement.service.validator.RevokeTenantDependentsValidator;
import org.folio.flow.api.DynamicStage;
import org.folio.flow.api.Flow;
import org.folio.flow.model.FlowExecutionStrategy;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlatformRevokeFlowFactory implements FlowFactory {

  private final FlowInitializer flowInitializer;
  private final PlatformDistinctApplicationsValidator distinctApplicationsValidator;
  private final RevokePlatformDependentsValidator platformDependentsValidator;
  private final RevokeTenantDependentsValidator tenantDependentsValidator;
  private final PlatformEntitlementExistToRevokeValidator platformEntitlementExistToRevokeValidator;
  private final ApplicationDescriptorLoader applicationDescriptorLoader;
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
      .stage(platformEntitlementExistToRevokeValidator)
      .stage(platformDependentsValidator)
      .stage(tenantDependentsValidator)
      .stage(applicationDescriptorLoader)
      .stage(applicationFlowQueuingStage)
      .stage(DynamicStage.of(applicationsFlowProvider.getName(), applicationsFlowProvider::createFlow))
      .stage(finishedFlowFinalizer);

    return finalizerCallbacks.apply(builder)
      .flowParameter(PARAM_REQUEST, request)
      .executionStrategy(FlowExecutionStrategy.CANCEL_ON_ERROR)
      .build();
  }
}
