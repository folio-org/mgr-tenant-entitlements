package org.folio.entitlement.service.validator;

import static java.lang.String.format;
import static java.util.stream.Collectors.toMap;
import static org.folio.common.utils.CollectionUtils.toStream;

import lombok.RequiredArgsConstructor;
import org.folio.common.domain.model.error.Parameter;
import org.folio.common.utils.SemverUtils;
import org.folio.entitlement.domain.model.CommonStageContext;
import org.folio.entitlement.exception.RequestValidationException;
import org.folio.entitlement.repository.ApplicationDependencyRepository;
import org.folio.entitlement.service.stage.DatabaseLoggingStage;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.utils.StringUtils;

@Component
@RequiredArgsConstructor
public class RevokeTenantDependentsValidator extends DatabaseLoggingStage<CommonStageContext> {

  private final ApplicationDependencyRepository applicationDependencyRepository;

  @Override
  public void execute(CommonStageContext context) {
    var applicationIds = context.getEntitlementRequest().getApplications();
    var versionsByName = toStream(applicationIds)
      .collect(toMap(SemverUtils::getName, SemverUtils::getVersion));
    var violations = toStream(applicationDependencyRepository
      .findByParentNameInAndOptionalIsFalse(versionsByName.keySet()))
      .filter(dependency -> StringUtils
        .equals(versionsByName.get(dependency.getParentName()), dependency.getParentVersion()))
      .map(dependency -> new Parameter()
        .key(format("%s:%s", dependency.getTenantId(), dependency.getApplicationId()))
        .value(format("Requires %s %s, which the revoke does not satisfy", dependency.getParentName(),
          dependency.getParentVersion())))
      .toList();

    if (!violations.isEmpty()) {
      throw new RequestValidationException("Platform application revoke is incompatible with "
        + "tenant dependent applications", violations);
    }
  }
}
