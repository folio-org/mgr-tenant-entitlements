package org.folio.entitlement.service.flow;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.folio.entitlement.domain.dto.EntitlementType;
import org.folio.entitlement.service.stage.ApplicationFlowInitializer;
import org.folio.entitlement.service.stage.PlatformApplicationDependencyCleaner;
import org.folio.entitlement.service.stage.PlatformRevokeApplicationFlowFinalizer;
import org.folio.flow.api.Flow;
import org.folio.flow.model.FlowExecutionStrategy;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlatformRevokeApplicationFlowFactory implements ApplicationFlowFactory {

  private final ApplicationFlowInitializer flowInitializer;
  private final PlatformApplicationDependencyCleaner dependencyCleaner;
  private final PlatformRevokeApplicationFlowFinalizer finishedFlowFinalizer;
  private final ApplicationFlowFinalizerCallbacks finalizerCallbacks;

  @Override
  public Flow createFlow(Object flowId, FlowExecutionStrategy strategy, Map<?, ?> additionalFlowParameters) {
    var builder = Flow.builder()
      .id(flowId)
      .stage(flowInitializer)
      .stage(dependencyCleaner)
      .stage(finishedFlowFinalizer);

    return finalizerCallbacks.apply(builder)
      .executionStrategy(strategy)
      .flowParameters(additionalFlowParameters)
      .build();
  }

  @Override
  public EntitlementType getEntitlementType() {
    return EntitlementType.PLATFORM_REVOKE;
  }
}
