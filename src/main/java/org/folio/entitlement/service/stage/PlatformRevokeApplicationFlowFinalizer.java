package org.folio.entitlement.service.stage;

import org.folio.entitlement.domain.entity.ApplicationFlowEntity;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.domain.model.ApplicationStageContext;
import org.folio.entitlement.repository.AbstractFlowRepository;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Component
public class PlatformRevokeApplicationFlowFinalizer
  extends AbstractFlowFinalizer<ApplicationFlowEntity, ApplicationStageContext> {

  private final PlatformEntitlementRepository entitlementRepository;

  public PlatformRevokeApplicationFlowFinalizer(AbstractFlowRepository<ApplicationFlowEntity> abstractFlowRepository,
    @Qualifier("applicationFlowFinalizerStatusProvider")
    FlowFinalizerStatusProvider<ApplicationStageContext> statusProvider,
    PlatformEntitlementRepository entitlementRepository) {
    super(abstractFlowRepository, statusProvider);
    this.entitlementRepository = entitlementRepository;
  }

  @Override
  protected void afterFlowStatusUpdate(ApplicationStageContext context) {
    var applicationId = context.getApplicationId();
    var platformEntitlementEntity = PlatformEntitlementEntity.of(applicationId);
    if (entitlementRepository.existsById(platformEntitlementEntity.getApplicationName())) {
      entitlementRepository.delete(platformEntitlementEntity);
      context.withPlatformApplicationRevoked();
    }
  }

  @Override
  public void cancel(ApplicationStageContext context) {
    if (context.isPlatformApplicationRevoked()) {
      entitlementRepository.save(PlatformEntitlementEntity.of(context.getApplicationId()));
    }
  }
}
