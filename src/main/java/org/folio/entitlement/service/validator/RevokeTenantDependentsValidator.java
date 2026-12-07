package org.folio.entitlement.service.validator;

import static java.lang.String.format;
import static java.util.stream.Collectors.toMap;
import static org.folio.common.utils.CollectionUtils.toStream;

import java.util.List;

import lombok.RequiredArgsConstructor;
import org.folio.common.domain.model.error.Parameter;
import org.folio.common.utils.SemverUtils;
import org.folio.entitlement.domain.model.CommonStageContext;
import org.folio.entitlement.exception.RequestValidationException;
import org.folio.entitlement.repository.ApplicationDependencyRepository;
import org.folio.entitlement.service.stage.DatabaseLoggingStage;
import org.springframework.stereotype.Component;

/**
 * Rejects the revoke request if any tenant application declares a required dependency on an application being revoked.
 * Each violation names the dependent application and its tenant.
 */
@Component
@RequiredArgsConstructor
public class RevokeTenantDependentsValidator extends DatabaseLoggingStage<CommonStageContext> {

  private final ApplicationDependencyRepository dependencyRepository;

  @Override
  public void execute(CommonStageContext context) {
    var versionsByName = toStream(context.getEntitlementRequest().getApplications())
      .collect(toMap(SemverUtils::getName, SemverUtils::getVersion));
    var violations = toStream(dependencyRepository
      .findByParentNameIn(List.copyOf(versionsByName.keySet())))
      .filter(dependency -> !Boolean.TRUE.equals(dependency.getOptional()))
      .filter(dependency -> SemverUtils
        .satisfies(versionsByName.get(dependency.getParentName()), dependency.getParentVersion()))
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
