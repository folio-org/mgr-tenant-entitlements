package org.folio.entitlement.service.stage;

import lombok.RequiredArgsConstructor;
import org.folio.common.utils.SemverUtils;
import org.folio.entitlement.domain.model.ApplicationStageContext;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.folio.entitlement.service.PlatformApplicationDependencyService;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlatformApplicationDependencyCleaner extends DatabaseLoggingStage<ApplicationStageContext> {

  private final PlatformApplicationDependencyService dependencyService;
  private final PlatformEntitlementRepository entitlementRepository;

  @Override
  public void execute(ApplicationStageContext context) {
    var applicationId = context.getApplicationId();
    if (entitlementRepository.existsById(SemverUtils.getName(applicationId))) {
      context.withPlatformApplicationRevoking();
      dependencyService.deleteDependencies(applicationId, context.getApplicationDescriptor().getDependencies());
    }
  }

  @Override
  public void cancel(ApplicationStageContext context) {
    if (context.isPlatformApplicationRevoking()) {
      dependencyService.saveDependencies(context.getApplicationId(),
        context.getApplicationDescriptor().getDependencies());
    }
  }
}
