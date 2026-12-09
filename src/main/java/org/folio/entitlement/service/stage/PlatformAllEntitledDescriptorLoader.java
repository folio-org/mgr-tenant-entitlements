package org.folio.entitlement.service.stage;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.folio.common.domain.model.ApplicationDescriptor;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.domain.model.CommonStageContext;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.folio.entitlement.service.ApplicationManagerService;
import org.springframework.stereotype.Component;

/**
 * Loads the descriptors of all platform entitled applications and puts them to the stage context.
 */
@Component
@RequiredArgsConstructor
public class PlatformAllEntitledDescriptorLoader extends DatabaseLoggingStage<CommonStageContext> {

  private final PlatformEntitlementRepository repository;
  private final ApplicationManagerService applicationManagerService;

  @Override
  public void execute(CommonStageContext context) {
    var entitledApplicationIds = repository.findAll().stream()
      .map(PlatformEntitlementEntity::getApplicationId)
      .toList();
    var descriptors = entitledApplicationIds.isEmpty()
      ? List.<ApplicationDescriptor>of()
      : applicationManagerService.getApplicationDescriptors(
        entitledApplicationIds, context.getEntitlementRequest().getOkapiToken());
    context.withPlatformEntitledApplicationDescriptors(descriptors);
  }
}
