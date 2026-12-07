package org.folio.entitlement.service.validator;

import static java.util.stream.Collectors.toMap;
import static org.folio.common.utils.CollectionUtils.toStream;

import java.util.List;

import lombok.RequiredArgsConstructor;
import org.folio.common.domain.model.error.Parameter;
import org.folio.common.utils.SemverUtils;
import org.folio.entitlement.domain.model.CommonStageContext;
import org.folio.entitlement.exception.RequestValidationException;
import org.folio.entitlement.repository.PlatformApplicationDependencyRepository;
import org.folio.entitlement.service.stage.DatabaseLoggingStage;
import org.springframework.stereotype.Component;

/**
 * Rejects the revoke request if any entitled platform application declares a required dependency on an application
 * being revoked. A dependent that is co-revoked in the same request is not considered a violation.
 */
@Component
@RequiredArgsConstructor
public class RevokePlatformDependentsValidator extends DatabaseLoggingStage<CommonStageContext> {

  private final PlatformApplicationDependencyRepository dependencyRepository;

  @Override
  public void execute(CommonStageContext context) {
    var versionsByName = toStream(context.getEntitlementRequest().getApplications())
      .collect(toMap(SemverUtils::getName, SemverUtils::getVersion));
    var violations = toStream(dependencyRepository
      .findByParentNameIn(List.copyOf(versionsByName.keySet())))
      .filter(dependency -> !Boolean.TRUE.equals(dependency.getOptional()))
      .filter(dependency -> !versionsByName.containsKey(dependency.getApplicationName()))
      .filter(dependency -> SemverUtils
        .satisfies(versionsByName.get(dependency.getParentName()), dependency.getParentVersion()))
      .map(dependency -> new Parameter().key(dependency.getApplicationId())
        .value("Requires " + dependency.getParentName() + " " + dependency.getParentVersion()
          + ", which the revoke does not satisfy"))
      .toList();

    if (!violations.isEmpty()) {
      throw new RequestValidationException("Platform applications have dependents ", violations);
    }
  }
}
