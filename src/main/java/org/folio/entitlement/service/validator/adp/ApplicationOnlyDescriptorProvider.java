package org.folio.entitlement.service.validator.adp;

import static java.util.Collections.emptyList;
import static org.apache.commons.collections4.CollectionUtils.isEmpty;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.collections4.ListUtils;
import org.folio.common.domain.model.ApplicationDescriptor;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.domain.model.CommonStageContext;
import org.folio.entitlement.domain.model.EntitlementRequest;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.folio.entitlement.service.ApplicationManagerService;
import org.springframework.stereotype.Component;

@Log4j2
@Component
@RequiredArgsConstructor
public class ApplicationOnlyDescriptorProvider implements ApplicationDescriptorProvider {

  private final ApplicationManagerService applicationManagerService;
  private final PlatformEntitlementRepository platformEntitlementRepository;

  @Override
  public List<ApplicationDescriptor> getDescriptors(CommonStageContext context) {
    var requestDescriptors = context.getApplicationDescriptors();
    if (isEmpty(requestDescriptors)) {
      return emptyList();
    }

    var platformDescriptors = context.getAppOnlyProviderLoadedPlatformAppDescriptors();
    if (platformDescriptors == null) {
      platformDescriptors = loadPlatformDescriptors(context);
      context.withAppOnlyProviderLoadedPlatformAppDescriptors(platformDescriptors);
    }

    return ListUtils.union(requestDescriptors, platformDescriptors);
  }

  @Override
  public List<ApplicationDescriptor> getDescriptors(EntitlementRequest request) {
    var requestAppIds = request.getApplications();
    var applicationIds = requestAppIds.isEmpty()
      ? requestAppIds
      : Stream.concat(requestAppIds.stream(), findPlatformEntitledAppIds().stream()).distinct().toList();

    return loadAppDescriptors(applicationIds, request.getTenantId(), request.getOkapiToken());
  }

  private List<ApplicationDescriptor> loadPlatformDescriptors(CommonStageContext context) {
    var platformEntitledAppIds = findPlatformEntitledAppIds();
    if (platformEntitledAppIds.isEmpty()) {
      return emptyList();
    }

    var authToken = context.getEntitlementRequest().getOkapiToken();
    return applicationManagerService.getApplicationDescriptors(platformEntitledAppIds, authToken);
  }

  private List<String> findPlatformEntitledAppIds() {
    return platformEntitlementRepository.findAll().stream()
      .map(PlatformEntitlementEntity::getApplicationId)
      .toList();
  }

  private List<ApplicationDescriptor> loadAppDescriptors(List<String> applicationIds, UUID tenantId, String authToken) {
    if (applicationIds.isEmpty()) {
      log.debug("No application descriptors to load: tenantId = {}", tenantId);
      return emptyList();
    } else {
      log.debug("Loading application descriptors: tenantId = {}, appIds = {}", tenantId, applicationIds);

      return applicationManagerService.getApplicationDescriptors(applicationIds, authToken);
    }
  }
}
