package org.folio.entitlement.service.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.folio.entitlement.domain.dto.EntitlementRequestType.PLATFORM_REVOKE;
import static org.folio.entitlement.service.flow.PlatformTestValues.platformContext;
import static org.folio.entitlement.service.flow.PlatformTestValues.platformRequest;
import static org.folio.entitlement.support.TestConstants.OKAPI_TOKEN;
import static org.mockito.Mockito.when;

import java.util.List;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.exception.RequestValidationException;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@UnitTest
@ExtendWith(MockitoExtension.class)
class PlatformEntitlementExistToRevokeValidatorTest {

  private static final String APP_V1 = "app-platform-1.0.0";
  private static final String APP_V2 = "app-platform-2.0.0";
  private static final String OTHER_V1 = "other-platform-1.0.0";

  @InjectMocks private PlatformEntitlementExistToRevokeValidator validator;
  @Mock private PlatformEntitlementRepository repository;

  @Test
  void execute_positive_allApplicationsAreEntitled() {
    when(repository.findAllById(List.of("app-platform"))).thenReturn(List.of(PlatformEntitlementEntity.of(APP_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1));

    assertThatCode(() -> validator.execute(context)).doesNotThrowAnyException();
  }

  @Test
  void execute_positive_allMultipleApplicationsAreEntitled() {
    when(repository.findAllById(List.of("app-platform", "other-platform")))
      .thenReturn(List.of(PlatformEntitlementEntity.of(APP_V1), PlatformEntitlementEntity.of(OTHER_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1, OTHER_V1));

    assertThatCode(() -> validator.execute(context)).doesNotThrowAnyException();
  }

  @Test
  void execute_negative_nothingIsEntitled() {
    when(repository.findAllById(List.of("app-platform"))).thenReturn(List.of());
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .hasMessage("Applications are not already entitled")
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .singleElement()
        .satisfies(p -> {
          assertThat(p.getKey()).isEqualTo(APP_V1);
          assertThat(p.getValue()).isEqualTo("Application is not entitled: " + APP_V1);
        }));
  }

  @Test
  void execute_negative_differentVersionIsEntitled() {
    // Repository returns the same application name but a different (newer) version.
    // The validator compares full applicationId, so the requested version is not in the entitled set.
    when(repository.findAllById(List.of("app-platform"))).thenReturn(List.of(PlatformEntitlementEntity.of(APP_V2)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .hasMessage("Applications are not already entitled")
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .singleElement()
        .satisfies(p -> assertThat(p.getKey()).isEqualTo(APP_V1)));
  }

  @Test
  void execute_negative_oneNotEntitledApplicationRejectsWholeRequest() {
    when(repository.findAllById(List.of("app-platform", "other-platform")))
      .thenReturn(List.of(PlatformEntitlementEntity.of(APP_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1, OTHER_V1));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .hasMessage("Applications are not already entitled")
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .singleElement()
        .satisfies(p -> {
          assertThat(p.getKey()).isEqualTo(OTHER_V1);
          assertThat(p.getValue()).isEqualTo("Application is not entitled: " + OTHER_V1);
        }));
  }

  @Test
  void execute_negative_multipleNotEntitledApplicationsAreAllReported() {
    when(repository.findAllById(List.of("app-platform", "other-platform"))).thenReturn(List.of());
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1, OTHER_V1));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .hasMessage("Applications are not already entitled")
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .hasSize(2)
        .extracting("key")
        .containsExactlyInAnyOrder(APP_V1, OTHER_V1));
  }
}
