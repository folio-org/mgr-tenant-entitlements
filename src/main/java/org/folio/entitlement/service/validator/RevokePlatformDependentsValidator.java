package org.folio.entitlement.service.validator;

import static java.util.stream.Collectors.toMap;
import static org.folio.common.utils.CollectionUtils.toStream;

import lombok.RequiredArgsConstructor;
import org.folio.common.domain.model.error.Parameter;
import org.folio.common.utils.SemverUtils;
import org.folio.entitlement.domain.model.CommonStageContext;
import org.folio.entitlement.exception.RequestValidationException;
import org.folio.entitlement.repository.PlatformApplicationDependencyRepository;
import org.folio.entitlement.service.stage.DatabaseLoggingStage;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.utils.StringUtils;

@Component
@RequiredArgsConstructor
public class RevokePlatformDependentsValidator extends DatabaseLoggingStage<CommonStageContext> {

  private final PlatformApplicationDependencyRepository platformApplicationDependencyRepository;

  @Override
  public void execute(CommonStageContext context) {
    var versionsByName = toStream(context.getEntitlementRequest().getApplications())
      .collect(toMap(SemverUtils::getName, SemverUtils::getVersion));
    var violations = toStream(platformApplicationDependencyRepository
      .findByParentNameInAndOptionalIsFalse(versionsByName.keySet()))
      .filter(dependency -> !StringUtils
        .equals(versionsByName.get(dependency.getApplicationName()), dependency.getApplicationVersion()))
      .filter(dependency -> StringUtils
        .equals(versionsByName.get(dependency.getParentName()), dependency.getParentVersion()))
      .map(dependency -> new Parameter().key(dependency.getApplicationId())
        .value("Requires " + dependency.getParentName() + " " + dependency.getParentVersion()
          + ", which the revoke does not satisfy"))
      .toList();

    if (!violations.isEmpty()) {
      throw new RequestValidationException("Platform applications have dependents ", violations);
    }
  }
}
