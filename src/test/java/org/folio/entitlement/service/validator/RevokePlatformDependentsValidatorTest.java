package org.folio.entitlement.service.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.folio.common.utils.SemverUtils.getName;
import static org.folio.common.utils.SemverUtils.getVersion;
import static org.folio.entitlement.domain.dto.EntitlementRequestType.PLATFORM_REVOKE;
import static org.folio.entitlement.service.flow.PlatformTestValues.platformContext;
import static org.folio.entitlement.service.flow.PlatformTestValues.platformRequest;
import static org.folio.entitlement.support.TestConstants.OKAPI_TOKEN;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

import java.util.List;
import org.folio.entitlement.domain.entity.PlatformApplicationDependencyEntity;
import org.folio.entitlement.exception.RequestValidationException;
import org.folio.entitlement.repository.PlatformApplicationDependencyRepository;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@UnitTest
@ExtendWith(MockitoExtension.class)
class RevokePlatformDependentsValidatorTest {

  private static final String PARENT_V1 = "platform-parent-1.0.0";
  private static final String DEP_V1 = "platform-dep-1.0.0";
  private static final String DEP_V2 = "platform-dep-2.0.0";

  @InjectMocks private RevokePlatformDependentsValidator validator;
  @Mock private PlatformApplicationDependencyRepository dependencyRepository;

  @Test
  void execute_positive_noDependentsFound() {
    when(dependencyRepository.findByParentNameInAndOptionalIsFalse(anyCollection())).thenReturn(List.of());
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, PARENT_V1));

    assertThatCode(() -> validator.execute(context)).doesNotThrowAnyException();
  }

  @Test
  void execute_positive_dependentIsRevokedBySameRequest() {
    // Both parent and its dependent are in the same revoke request with matching versions
    when(dependencyRepository.findByParentNameInAndOptionalIsFalse(anyCollection()))
      .thenReturn(List.of(dependency(DEP_V1, PARENT_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, PARENT_V1, DEP_V1));

    assertThatCode(() -> validator.execute(context)).doesNotThrowAnyException();
  }

  @Test
  void execute_negative_dependentNotRevoked() {
    // The dependent is not in the revoke request and depends on the exact version being revoked
    when(dependencyRepository.findByParentNameInAndOptionalIsFalse(anyCollection()))
      .thenReturn(List.of(dependency(DEP_V1, PARENT_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, PARENT_V1));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .hasMessage("Platform applications have dependents ")
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .singleElement()
        .satisfies(p -> {
          assertThat(p.getKey()).isEqualTo(getName(PARENT_V1));
          assertThat(p.getValue()).isEqualTo("Application has entitle platform dependent: " + DEP_V1);
        }));
  }

  @Test
  void execute_negative_entitledVersionDiffersFromRevokedDependent() {
    // Revoking DEP_V2 and PARENT_V1, but the entitled version DEP_V1 still depends on PARENT_V1
    when(dependencyRepository.findByParentNameInAndOptionalIsFalse(anyCollection()))
      .thenReturn(List.of(dependency(DEP_V1, PARENT_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, PARENT_V1, DEP_V2));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .hasMessage("Platform applications have dependents ")
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .singleElement()
        .satisfies(p -> assertThat(p.getKey()).isEqualTo(getName(PARENT_V1))));
  }

  @Test
  void execute_negative_multipleViolationsAllReported() {
    var dep2 = "platform-dep2-1.0.0";
    when(dependencyRepository.findByParentNameInAndOptionalIsFalse(anyCollection()))
      .thenReturn(List.of(dependency(DEP_V1, PARENT_V1), dependency(dep2, PARENT_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, PARENT_V1));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .hasSize(2)
        .extracting("value")
        .containsExactlyInAnyOrder(
          "Application has entitle platform dependent: " + DEP_V1,
          "Application has entitle platform dependent: " + dep2));
  }

  private static PlatformApplicationDependencyEntity dependency(String applicationId, String parentId) {
    return dependency(applicationId, getName(parentId), getVersion(parentId));
  }

  private static PlatformApplicationDependencyEntity dependency(String applicationId, String parentName,
    String parentVersion) {
    var entity = new PlatformApplicationDependencyEntity();
    entity.setApplicationId(applicationId);
    entity.setApplicationName(getName(applicationId));
    entity.setApplicationVersion(getVersion(applicationId));
    entity.setParentName(parentName);
    entity.setParentVersion(parentVersion);
    entity.setOptional(false);
    return entity;
  }
}
