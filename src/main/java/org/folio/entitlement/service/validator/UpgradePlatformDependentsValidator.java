package org.folio.entitlement.service.validator;

import static java.lang.String.format;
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

/**
 * Checks that every upgraded platform application version still satisfies the dependency range of every dependent
 * platform application. Any violation rejects the whole upgrade before anything is written.
 *
 * <p>Optional dependencies are skipped at the query level: only rows where {@code optional} is {@code false} or
 * {@code null} are fetched. A {@code null} value is treated as required. Only required dependencies block an
 * upgrade.</p>
 *
 * <p>A dependent that is upgraded by the same request is skipped: its stored dependencies describe the version that is
 * being replaced, and the new version is checked by the per-application dependency validation.</p>
 */
@Component
@RequiredArgsConstructor
public class UpgradePlatformDependentsValidator extends DatabaseLoggingStage<CommonStageContext> {

  private final PlatformApplicationDependencyRepository dependencyRepository;

  @Override
  public void execute(CommonStageContext context) {
    var applications = context.getEntitlementRequest().getApplications();
    var versionsByName = toStream(applications).collect(toMap(SemverUtils::getName, SemverUtils::getVersion));
    var violations = toStream(dependencyRepository
      .findRequiredByParentNameIn(versionsByName.keySet()))
      .filter(dependency -> !versionsByName.containsKey(dependency.getApplicationName()))
      .filter(dependency -> !SemverUtils.satisfies(versionsByName.get(dependency.getParentName()),
        dependency.getParentVersion()))
      .map(dependency -> new Parameter()
        .key(dependency.getApplicationId())
        .value(format("Requires %s %s, which the upgrade to %s does not satisfy", dependency.getParentName(),
          dependency.getParentVersion(), versionsByName.get(dependency.getParentName()))))
      .toList();

    if (!violations.isEmpty()) {
      throw new RequestValidationException("Platform application upgrade is incompatible with dependent applications",
        violations);
    }
  }
}
