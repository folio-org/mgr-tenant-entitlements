package org.folio.entitlement.service.validator.adp;

import static java.util.Collections.emptyList;
import static org.apache.commons.collections4.CollectionUtils.isNotEmpty;
import static org.assertj.core.api.Assertions.assertThat;
import static org.folio.common.utils.CollectionUtils.mapItems;
import static org.folio.entitlement.domain.dto.EntitlementRequestType.ENTITLE;
import static org.folio.entitlement.domain.model.CommonStageContext.PARAM_APP_DESCRIPTORS;
import static org.folio.entitlement.domain.model.CommonStageContext.PARAM_REQUEST;
import static org.folio.entitlement.support.TestConstants.FLOW_ID;
import static org.folio.entitlement.support.TestConstants.OKAPI_TOKEN;
import static org.folio.entitlement.support.TestConstants.TENANT_ID;
import static org.folio.entitlement.support.TestValues.appDescriptor;
import static org.folio.entitlement.support.TestValues.commonStageContext;
import static org.folio.entitlement.support.TestValues.entitlement;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.folio.common.domain.model.ApplicationDescriptor;
import org.folio.entitlement.domain.dto.Entitlement;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.domain.model.CommonStageContext;
import org.folio.entitlement.domain.model.EntitlementRequest;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.folio.entitlement.service.ApplicationManagerService;
import org.folio.entitlement.service.EntitlementCrudService;
import org.folio.entitlement.support.TestValues;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@UnitTest
@ExtendWith(MockitoExtension.class)
class ApplicationAndEntitledDescriptorProviderTest {

  private static final String APP_FOO_ID = "app-foo-1.0.0";
  private static final String APP_FOO_UPDATE_ID = "app-foo-1.1.0";
  private static final String APP_BAR_ID = "app-bar-1.0.0";
  private static final String APP_BAR_UPDATE_ID = "app-bar-2.0.0";
  private static final String APP_BAZ_ID = "app-baz-1.0.0";
  private static final String APP_BAZ_UPDATE_ID = "app-baz-1.5.0";
  private static final String APP_PLATFORM_ID = "app-platform-1.0.0";

  @Mock private ApplicationManagerService applicationManagerService;
  @Mock private EntitlementCrudService entitlementService;
  @Mock private PlatformEntitlementRepository platformEntitlementRepository;
  @InjectMocks
  private ApplicationAndEntitledDescriptorProvider provider;

  @ParameterizedTest(name = "[{index}] {0}")
  @MethodSource("descriptorsForRequestDataProvider")
  void getDescriptorsForRequest_positive(@SuppressWarnings("unused") String testName,
    List<String> requestAppIds, List<Entitlement> entitlements,
    List<String> descriptorIdsToLoad, List<ApplicationDescriptor> expectedDescriptors) {
    when(entitlementService.findByTenantId(TENANT_ID)).thenReturn(entitlements);
    if (isNotEmpty(descriptorIdsToLoad)) {
      when(applicationManagerService.getApplicationDescriptors(descriptorIdsToLoad, OKAPI_TOKEN))
        .thenReturn(expectedDescriptors);
    }

    var actual = provider.getDescriptors(entitlementRequest(requestAppIds));

    assertThat(actual).containsExactlyInAnyOrderElementsOf(expectedDescriptors);
  }

  @ParameterizedTest(name = "[{index}] {0}")
  @MethodSource("descriptorsForContextDataProvider")
  void getDescriptorsForContext_positive(@SuppressWarnings("unused") String testName,
    List<ApplicationDescriptor> contextDescriptors, List<Entitlement> entitlements,
    List<String> descriptorIdsToLoad, List<ApplicationDescriptor> expectedDescriptors) {
    when(entitlementService.findByTenantId(TENANT_ID)).thenReturn(entitlements);
    if (isNotEmpty(descriptorIdsToLoad)) {
      when(applicationManagerService.getApplicationDescriptors(descriptorIdsToLoad, OKAPI_TOKEN))
        .thenReturn(mapItems(descriptorIdsToLoad, TestValues::appDescriptor));
    }

    var actual = provider.getDescriptors(stageContext(contextDescriptors));

    assertThat(actual).containsExactlyInAnyOrderElementsOf(expectedDescriptors);
  }

  @Test
  void getDescriptorsForContext_positive_platformEntitledApplicationIsLoaded() {
    var requestDescriptor = appDescriptor(APP_FOO_UPDATE_ID);
    var platformDescriptor = appDescriptor(APP_PLATFORM_ID);

    when(entitlementService.findByTenantId(TENANT_ID)).thenReturn(List.of(entitlement(APP_FOO_ID)));
    when(platformEntitlementRepository.findAll()).thenReturn(List.of(PlatformEntitlementEntity.of(APP_PLATFORM_ID)));
    when(applicationManagerService.getApplicationDescriptors(List.of(APP_PLATFORM_ID), OKAPI_TOKEN))
      .thenReturn(List.of(platformDescriptor));

    var actual = provider.getDescriptors(stageContext(List.of(requestDescriptor)));

    assertThat(actual).containsExactlyInAnyOrder(requestDescriptor, platformDescriptor);
  }

  @Test
  void getDescriptorsForRequest_positive_platformEntitledPreviousVersionOfRequestedAppIsExcluded() {
    var requestedAppIds = List.of(APP_FOO_UPDATE_ID);

    when(entitlementService.findByTenantId(TENANT_ID)).thenReturn(emptyList());
    when(platformEntitlementRepository.findAll()).thenReturn(List.of(PlatformEntitlementEntity.of(APP_FOO_ID)));
    when(applicationManagerService.getApplicationDescriptors(requestedAppIds, OKAPI_TOKEN))
      .thenReturn(List.of(appDescriptor(APP_FOO_UPDATE_ID)));

    var actual = provider.getDescriptors(entitlementRequest(requestedAppIds));

    assertThat(actual).containsExactly(appDescriptor(APP_FOO_UPDATE_ID));
    verify(applicationManagerService).getApplicationDescriptors(requestedAppIds, OKAPI_TOKEN);
  }

  @Test
  void getDescriptorsForContext_positive_entitledDescriptorsAreLoadedOnceAndCachedInContext() {
    var requestDescriptor = appDescriptor(APP_BAR_ID);
    var entitledDescriptor = appDescriptor(APP_FOO_ID);
    var context = stageContext(List.of(requestDescriptor));

    when(entitlementService.findByTenantId(TENANT_ID)).thenReturn(List.of(entitlement(APP_FOO_ID)));
    when(applicationManagerService.getApplicationDescriptors(List.of(APP_FOO_ID), OKAPI_TOKEN))
      .thenReturn(List.of(entitledDescriptor));

    var first = provider.getDescriptors(context);
    var second = provider.getDescriptors(context);

    assertThat(first).containsExactlyInAnyOrder(requestDescriptor, entitledDescriptor);
    assertThat(second).containsExactlyInAnyOrder(requestDescriptor, entitledDescriptor);
    assertThat(context.getAppAndEntitledProviderLoadedAppDescriptors()).containsExactly(entitledDescriptor);
    verify(entitlementService, times(1)).findByTenantId(TENANT_ID);
    verify(platformEntitlementRepository, times(1)).findAll();
    verify(applicationManagerService, times(1)).getApplicationDescriptors(List.of(APP_FOO_ID), OKAPI_TOKEN);
  }

  @Test
  void getDescriptorsForContext_positive_emptyEntitledResultIsCached() {
    var requestDescriptor = appDescriptor(APP_FOO_UPDATE_ID);
    var context = stageContext(List.of(requestDescriptor));

    when(entitlementService.findByTenantId(TENANT_ID)).thenReturn(List.of(entitlement(APP_FOO_ID)));

    provider.getDescriptors(context);
    var second = provider.getDescriptors(context);

    assertThat(second).containsExactly(requestDescriptor);
    assertThat(context.getAppAndEntitledProviderLoadedAppDescriptors()).isEmpty();
    verify(entitlementService, times(1)).findByTenantId(TENANT_ID);
    verify(platformEntitlementRepository, times(1)).findAll();
    verifyNoInteractions(applicationManagerService);
  }

  private static Stream<Arguments> descriptorsForRequestDataProvider() {
    return Stream.of(
      arguments("no applications are requested and no entitlements",
        emptyList(),
        emptyList(),
        emptyList(),
        emptyList()
      ),
      arguments("nothing is entitled",
        List.of(APP_FOO_ID, APP_BAR_ID, APP_BAZ_ID),
        emptyList(),
        List.of(APP_FOO_ID, APP_BAR_ID, APP_BAZ_ID),
        List.of(
          appDescriptor(APP_FOO_ID),
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID)
        )
      ),
      arguments("one application is entitled",
        List.of(APP_BAR_ID, APP_BAZ_ID),
        List.of(entitlement(APP_FOO_ID)),
        List.of(APP_BAR_ID, APP_BAZ_ID, APP_FOO_ID),
        List.of(
          appDescriptor(APP_FOO_ID),
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID)
        )
      ),
      arguments("multiple applications are entitled",
        List.of(APP_BAZ_ID),
        List.of(entitlement(APP_FOO_ID), entitlement(APP_BAR_ID)),
        List.of(APP_BAZ_ID, APP_FOO_ID, APP_BAR_ID),
        List.of(
          appDescriptor(APP_FOO_ID),
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID)
        )
      ),
      arguments("previous version of an application is entitled",
        List.of(APP_FOO_UPDATE_ID, APP_BAR_ID, APP_BAZ_ID),
        List.of(entitlement(APP_FOO_ID)),
        List.of(APP_FOO_UPDATE_ID, APP_BAR_ID, APP_BAZ_ID),
        List.of(
          appDescriptor(APP_FOO_UPDATE_ID),
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID)
        )
      ),
      arguments("all applications are entitled and updates are requested",
        List.of(APP_FOO_UPDATE_ID, APP_BAR_UPDATE_ID, APP_BAZ_UPDATE_ID),
        List.of(entitlement(APP_FOO_ID), entitlement(APP_BAR_ID), entitlement(APP_BAZ_ID)),
        List.of(APP_FOO_UPDATE_ID, APP_BAR_UPDATE_ID, APP_BAZ_UPDATE_ID),
        List.of(
          appDescriptor(APP_FOO_UPDATE_ID),
          appDescriptor(APP_BAR_UPDATE_ID),
          appDescriptor(APP_BAZ_UPDATE_ID)
        )
      )
    );
  }

  private static Stream<Arguments> descriptorsForContextDataProvider() {
    return Stream.of(
      arguments("no applications are requested and no entitlements",
        emptyList(),
        emptyList(),
        emptyList(),
        emptyList()
      ),
      arguments("nothing is entitled",
        List.of(
          appDescriptor(APP_FOO_ID),
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID)),
        emptyList(),
        emptyList(),
        List.of(
          appDescriptor(APP_FOO_ID),
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID)
        )
      ),
      arguments("one application is entitled",
        List.of(
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID)),
        List.of(entitlement(APP_FOO_ID)),
        List.of(APP_FOO_ID),
        List.of(
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID),
          appDescriptor(APP_FOO_ID)
        )
      ),
      arguments("multiple applications are entitled",
        List.of(appDescriptor(APP_BAZ_ID)),
        List.of(entitlement(APP_FOO_ID), entitlement(APP_BAR_ID)),
        List.of(APP_FOO_ID, APP_BAR_ID),
        List.of(
          appDescriptor(APP_FOO_ID),
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID)
        )
      ),
      arguments("previous version of an application is entitled",
        List.of(
          appDescriptor(APP_FOO_UPDATE_ID),
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID)),
        List.of(entitlement(APP_FOO_ID)),
        emptyList(),
        List.of(
          appDescriptor(APP_FOO_UPDATE_ID),
          appDescriptor(APP_BAR_ID),
          appDescriptor(APP_BAZ_ID)
        )
      ),
      arguments("all applications are entitled and updates are requested",
        List.of(
          appDescriptor(APP_FOO_UPDATE_ID),
          appDescriptor(APP_BAR_UPDATE_ID),
          appDescriptor(APP_BAZ_UPDATE_ID)),
        List.of(entitlement(APP_FOO_ID), entitlement(APP_BAR_ID), entitlement(APP_BAZ_ID)),
        emptyList(),
        List.of(
          appDescriptor(APP_FOO_UPDATE_ID),
          appDescriptor(APP_BAR_UPDATE_ID),
          appDescriptor(APP_BAZ_UPDATE_ID)
        )
      )
    );
  }

  private static CommonStageContext stageContext(List<ApplicationDescriptor> contextDescriptors) {
    var flowParams = Map.of(PARAM_REQUEST, entitlementRequest(
      mapItems(contextDescriptors, ApplicationDescriptor::getId)));
    var contextParams = Map.of(PARAM_APP_DESCRIPTORS, contextDescriptors);
    return commonStageContext(FLOW_ID, flowParams, contextParams);
  }

  private static EntitlementRequest entitlementRequest(List<String> applicationIds) {
    return EntitlementRequest.builder()
      .type(ENTITLE)
      .tenantId(TENANT_ID)
      .applications(applicationIds)
      .okapiToken(OKAPI_TOKEN)
      .build();
  }
}
