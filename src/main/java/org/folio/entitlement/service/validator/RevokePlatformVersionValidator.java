package org.folio.entitlement.service.validator;

import static java.util.stream.Collectors.toMap;
import static org.folio.common.utils.CollectionUtils.toStream;

import lombok.RequiredArgsConstructor;
import org.folio.common.domain.model.error.Parameter;
import org.folio.common.utils.SemverUtils;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.domain.model.CommonStageContext;
import org.folio.entitlement.exception.RequestValidationException;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.folio.entitlement.service.stage.DatabaseLoggingStage;
import org.springframework.stereotype.Component;

/**
 * Rejects the revoke request if any requested application has a different version currently entitled than the one
 * being revoked. An application with no entitled version is treated as already revoked and passes through.
 */
@Component
@RequiredArgsConstructor
public class RevokePlatformVersionValidator extends DatabaseLoggingStage<CommonStageContext> {

  private final PlatformEntitlementRepository repository;

  @Override
  public void execute(CommonStageContext context) {
    var applicationIds = context.getEntitlementRequest().getApplications();
    var requestNames = toStream(applicationIds).map(SemverUtils::getName).toList();
    var entitledIdByName = toStream(repository.findAllById(requestNames))
      .collect(toMap(PlatformEntitlementEntity::getApplicationName, PlatformEntitlementEntity::getApplicationId));

    var violations = toStream(applicationIds)
      .filter(applicationId -> {
        var entitledId = entitledIdByName.get(SemverUtils.getName(applicationId));
        return entitledId != null && !entitledId.equals(applicationId);
      })
      .map(applicationId -> new Parameter().key(applicationId)
        .value("Another version of the application is entitled: "
          + entitledIdByName.get(SemverUtils.getName(applicationId))))
      .toList();

    if (!violations.isEmpty()) {
      throw new RequestValidationException("Invalid applications provided for platform revoke", violations);
    }
  }
}
