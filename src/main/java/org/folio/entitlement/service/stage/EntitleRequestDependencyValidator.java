package org.folio.entitlement.service.stage;

import static java.util.Collections.emptySet;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;
import static org.apache.commons.collections4.CollectionUtils.isNotEmpty;
import static org.folio.common.utils.SemverUtils.applicationSatisfies;
import static org.folio.entitlement.domain.dto.EntitlementType.ENTITLE;
import static org.folio.entitlement.domain.dto.EntitlementType.UPGRADE;
import static org.folio.entitlement.domain.dto.ExecutionStatus.FINISHED;
import static org.folio.entitlement.domain.dto.ExecutionStatus.IN_PROGRESS;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.folio.common.domain.model.Dependency;
import org.folio.common.utils.SemverUtils;
import org.folio.entitlement.domain.dto.ApplicationFlow;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.domain.model.ApplicationStageContext;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.folio.entitlement.service.flow.ApplicationFlowService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class EntitleRequestDependencyValidator extends DatabaseLoggingStage<ApplicationStageContext> {

  private final ApplicationFlowService applicationFlowService;
  private final PlatformEntitlementRepository platformEntitlementRepository;

  @Override
  @Transactional
  public void execute(ApplicationStageContext context) {
    var applicationDescriptor = context.getApplicationDescriptor();
    var tenantId = context.getEntitlementRequest().getTenantId();

    var notInstallingApplications = findNotEntitledOrNotInProgressAppDependencies(
      applicationDescriptor.getDependencies(), tenantId);

    if (isNotEmpty(notInstallingApplications)) {
      throw new IllegalStateException(
        "The following application dependencies must be installed first or be in progress: "
          + notInstallingApplications.stream().map(Dependency::nameVersion).sorted().collect(joining(", ")));
    }
  }

  private Set<Dependency> findNotEntitledOrNotInProgressAppDependencies(List<Dependency> dependencies, UUID tenantId) {
    if (CollectionUtils.isEmpty(dependencies)) {
      return emptySet();
    }

    var dependencyByName = dependencies.stream().collect(toMap(Dependency::getName, identity()));

    var lastFlows = applicationFlowService.findLastFlowsByNames(dependencyByName.keySet(), tenantId);

    var entitledOrInProgressApplicationIds = lastFlows.stream()
      .filter(satisfiesDependencyVersion(dependencyByName)
        .and(EntitleRequestDependencyValidator::isFinishedOrInProgressEntitlement))
      .map(ApplicationFlow::getApplicationId);

    var notEntitled = removeEntitledOrInProgress(dependencyByName, entitledOrInProgressApplicationIds);

    return removePlatformEntitled(notEntitled);
  }

  /**
   * Dependencies on platform applications are satisfied by the deployment-wide platform entitlement.
   */
  private Set<Dependency> removePlatformEntitled(Set<Dependency> dependencies) {
    if (dependencies.isEmpty()) {
      return dependencies;
    }

    var names = dependencies.stream().map(Dependency::getName).toList();
    var platformEntitledAppIdsByName = platformEntitlementRepository.findAllById(names).stream()
      .collect(toMap(PlatformEntitlementEntity::getApplicationName, PlatformEntitlementEntity::getApplicationId));

    return dependencies.stream()
      .filter(dep -> !isPlatformEntitled(dep, platformEntitledAppIdsByName.get(dep.getName())))
      .collect(toSet());
  }

  private static boolean isPlatformEntitled(Dependency dependency, String entitledAppId) {
    return entitledAppId != null && applicationSatisfies(entitledAppId, dependency.getVersion());
  }

  private static Predicate<ApplicationFlow> satisfiesDependencyVersion(Map<String, Dependency> dependencyByName) {
    return flow -> {
      var flowAppId = flow.getApplicationId();
      var dependencyVersionOrRange = dependencyByName.get(SemverUtils.getName(flowAppId)).getVersion();
      return applicationSatisfies(flowAppId, dependencyVersionOrRange);
    };
  }

  private static boolean isFinishedOrInProgressEntitlement(ApplicationFlow flow) {
    return (flow.getStatus() == FINISHED || flow.getStatus() == IN_PROGRESS)
      && (flow.getType() == ENTITLE || flow.getType() == UPGRADE);
  }

  private static Set<Dependency> removeEntitledOrInProgress(Map<String, Dependency> dependencyByName,
    Stream<String> applicationIds) {
    var deps = new HashMap<>(dependencyByName);

    applicationIds.forEach(removeDependencyByAppId(deps));

    return Set.copyOf(deps.values());
  }

  private static Consumer<String> removeDependencyByAppId(HashMap<String, Dependency> deps) {
    return appId -> {
      var name = SemverUtils.getName(appId);

      var dep = deps.get(name);
      if (dep != null && applicationSatisfies(appId, dep.getVersion())) {
        deps.remove(name);
      }
    };
  }
}
