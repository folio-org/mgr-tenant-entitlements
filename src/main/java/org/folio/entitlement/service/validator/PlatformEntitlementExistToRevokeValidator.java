package org.folio.entitlement.service.validator;

import static java.util.stream.Collectors.toSet;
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

@Component
@RequiredArgsConstructor
public class PlatformEntitlementExistToRevokeValidator extends DatabaseLoggingStage<CommonStageContext> {

  private final PlatformEntitlementRepository repository;

  @Override
  public void execute(CommonStageContext context) {
    var applicationIds = context.getEntitlementRequest().getApplications();
    var requestNames = toStream(applicationIds).map(SemverUtils::getName).toList();
    var entitled = toStream(repository.findAllById(requestNames))
      .map(PlatformEntitlementEntity::getApplicationId)
      .collect(toSet());

    var violations = toStream(applicationIds)
      .filter(applicationId -> !entitled.contains(applicationId))
      .map(applicationId -> new Parameter().key(applicationId)
        .value("Application is not entitled: " + applicationId))
      .toList();

    if (!violations.isEmpty()) {
      throw new RequestValidationException("Applications are not already entitled", violations);
    }
  }
}
