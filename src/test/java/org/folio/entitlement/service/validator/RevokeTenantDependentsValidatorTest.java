package org.folio.entitlement.service.validator;

import static java.lang.String.format;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.folio.common.utils.SemverUtils.getName;
import static org.folio.common.utils.SemverUtils.getVersion;
import static org.folio.entitlement.domain.dto.EntitlementRequestType.PLATFORM_REVOKE;
import static org.folio.entitlement.service.flow.PlatformTestValues.platformContext;
import static org.folio.entitlement.service.flow.PlatformTestValues.platformRequest;
import static org.folio.entitlement.support.TestConstants.OKAPI_TOKEN;
import static org.folio.entitlement.support.TestConstants.TENANT_ID;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

import java.util.List;
import org.folio.entitlement.domain.entity.ApplicationDependencyEntity;
import org.folio.entitlement.exception.RequestValidationException;
import org.folio.entitlement.repository.ApplicationDependencyRepository;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@UnitTest
@ExtendWith(MockitoExtension.class)
class RevokeTenantDependentsValidatorTest {

  private static final String PARENT_V1 = "platform-parent-1.0.0";
  private static final String TENANT_APP_V1 = "tenant-app-1.0.0";
  private static final String TENANT_APP2_V1 = "tenant-app2-1.0.0";

  @InjectMocks private RevokeTenantDependentsValidator validator;
  @Mock private ApplicationDependencyRepository applicationDependencyRepository;

  @Test
  void execute_positive_noDependentsFound() {
    when(applicationDependencyRepository.findByParentNameInAndOptionalIsFalse(anyCollection())).thenReturn(List.of());
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, PARENT_V1));

    assertThatCode(() -> validator.execute(context)).doesNotThrowAnyException();
  }

  @Test
  void execute_negative_tenantAppDependsOnRevokedPlatformApp() {
    when(applicationDependencyRepository.findByParentNameInAndOptionalIsFalse(anyCollection()))
      .thenReturn(List.of(dependency(TENANT_APP_V1, PARENT_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, PARENT_V1));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .hasMessage("Platform application revoke is incompatible with tenant dependent applications")
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .singleElement()
        .satisfies(p -> {
          assertThat(p.getKey()).isEqualTo(format("%s:%s", TENANT_ID, TENANT_APP_V1));
          assertThat(p.getValue()).isEqualTo(
            format("Requires %s %s, which the revoke does not satisfy", getName(PARENT_V1), getVersion(PARENT_V1)));
        }));
  }

  @Test
  void execute_negative_multipleViolationsAllReported() {
    when(applicationDependencyRepository.findByParentNameInAndOptionalIsFalse(anyCollection()))
      .thenReturn(List.of(dependency(TENANT_APP_V1, PARENT_V1), dependency(TENANT_APP2_V1, PARENT_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, PARENT_V1));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .hasMessage("Platform application revoke is incompatible with tenant dependent applications")
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .hasSize(2)
        .extracting("key")
        .containsExactlyInAnyOrder(
          format("%s:%s", TENANT_ID, TENANT_APP_V1),
          format("%s:%s", TENANT_ID, TENANT_APP2_V1)));
  }

  private static ApplicationDependencyEntity dependency(String applicationId, String parentId) {
    var entity = new ApplicationDependencyEntity();
    entity.setTenantId(TENANT_ID);
    entity.setApplicationId(applicationId);
    entity.setApplicationName(getName(applicationId));
    entity.setApplicationVersion(getVersion(applicationId));
    entity.setParentName(getName(parentId));
    entity.setParentVersion(getVersion(parentId));
    entity.setOptional(false);
    return entity;
  }
}
