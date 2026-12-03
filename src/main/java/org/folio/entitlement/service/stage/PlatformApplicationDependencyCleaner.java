package org.folio.entitlement.service.stage;

import lombok.RequiredArgsConstructor;
import org.folio.entitlement.domain.model.ApplicationStageContext;
import org.folio.entitlement.service.PlatformApplicationDependencyService;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlatformApplicationDependencyCleaner extends DatabaseLoggingStage<ApplicationStageContext> {

  private final PlatformApplicationDependencyService dependencyService;

  @Override
  public void execute(ApplicationStageContext context) {
    if (context.isPlatformApplicationRevoked()) {
      dependencyService.deleteDependencies(context.getApplicationId(),
        context.getApplicationDescriptor().getDependencies());
    }
  }

  @Override
  public void cancel(ApplicationStageContext context) {
    if (context.isPlatformApplicationRevoked()) {
      dependencyService.saveDependencies(context.getApplicationId(),
        context.getApplicationDescriptor().getDependencies());
    }
  }
}
