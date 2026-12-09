package org.folio.entitlement.service.stage;

import static java.util.Collections.emptyList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.folio.entitlement.domain.dto.EntitlementRequestType.STATE;
import static org.folio.entitlement.service.flow.PlatformTestValues.platformContext;
import static org.folio.entitlement.service.flow.PlatformTestValues.platformRequest;
import static org.folio.entitlement.support.TestConstants.OKAPI_TOKEN;
import static org.folio.entitlement.support.TestValues.appDescriptor;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.folio.entitlement.service.ApplicationManagerService;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@UnitTest
@ExtendWith(MockitoExtension.class)
class PlatformAllEntitledDescriptorLoaderTest {

  private static final String APP_V1 = "app-platform-1.0.0";
  private static final String OTHER_V1 = "other-platform-1.0.0";

  @InjectMocks private PlatformAllEntitledDescriptorLoader loader;
  @Mock private PlatformEntitlementRepository repository;
  @Mock private ApplicationManagerService applicationManagerService;

  @Test
  void execute_positive_allPlatformEntitledDescriptorsAreLoaded() {
    when(repository.findAll())
      .thenReturn(List.of(PlatformEntitlementEntity.of(APP_V1), PlatformEntitlementEntity.of(OTHER_V1)));
    when(applicationManagerService.getApplicationDescriptors(List.of(APP_V1, OTHER_V1), OKAPI_TOKEN))
      .thenReturn(List.of(appDescriptor(APP_V1), appDescriptor(OTHER_V1)));
    var context = platformContext(platformRequest(STATE, OKAPI_TOKEN, "foo-1.0.0"));

    loader.execute(context);

    assertThat(context.getPlatformEntitledApplicationDescriptors())
      .containsExactlyInAnyOrder(appDescriptor(APP_V1), appDescriptor(OTHER_V1));
  }

  @Test
  void execute_positive_noPlatformEntitlements() {
    when(repository.findAll()).thenReturn(emptyList());
    var context = platformContext(platformRequest(STATE, OKAPI_TOKEN, "foo-1.0.0"));

    loader.execute(context);

    assertThat(context.getPlatformEntitledApplicationDescriptors()).isEmpty();
    verifyNoInteractions(applicationManagerService);
  }
}
