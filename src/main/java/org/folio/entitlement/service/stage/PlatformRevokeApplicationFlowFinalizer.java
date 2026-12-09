package org.folio.entitlement.service.stage;

import org.folio.entitlement.domain.entity.ApplicationFlowEntity;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.domain.model.ApplicationStageContext;
import org.folio.entitlement.repository.ApplicationFlowRepository;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Commits the revoke of one platform application. Whether the entitlement existed is decided by
 * {@link PlatformApplicationDependencyCleaner}, which records it in the stage context, so this finalizer only deletes
 * when that flag is set. Cancellation restores the entitlement under the same condition.
 */
@Component
public class PlatformRevokeApplicationFlowFinalizer
  extends AbstractFlowFinalizer<ApplicationFlowEntity, ApplicationStageContext> {

  private final PlatformEntitlementRepository entitlementRepository;

  /**
   * Injects beans from spring context.
   *
   * @param applicationFlowRepository - {@link ApplicationFlowRepository} bean
   * @param statusProvider - application flow final status provider
   * @param entitlementRepository - {@link PlatformEntitlementRepository} bean
   */
  public PlatformRevokeApplicationFlowFinalizer(ApplicationFlowRepository applicationFlowRepository,
    @Qualifier("applicationFlowFinalizerStatusProvider")
    FlowFinalizerStatusProvider<ApplicationStageContext> statusProvider,
    PlatformEntitlementRepository entitlementRepository) {
    super(applicationFlowRepository, statusProvider);
    this.entitlementRepository = entitlementRepository;
  }

  @Override
  protected void afterFlowStatusUpdate(ApplicationStageContext context) {
    if (context.isPlatformApplicationRevoking()) {
      entitlementRepository.delete(PlatformEntitlementEntity.of(context.getApplicationId()));
    }
  }

  @Override
  public void cancel(ApplicationStageContext context) {
    if (context.isPlatformApplicationRevoking()) {
      entitlementRepository.save(PlatformEntitlementEntity.of(context.getApplicationId()));
    }
  }
}
