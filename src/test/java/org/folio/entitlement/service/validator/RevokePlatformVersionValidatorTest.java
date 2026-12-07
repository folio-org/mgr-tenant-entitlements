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
class RevokePlatformVersionValidatorTest {

  private static final String APP_V1 = "app-platform-1.0.0";
  private static final String APP_V2 = "app-platform-2.0.0";
  private static final String OTHER_V1 = "other-platform-1.0.0";
  private static final String OTHER_V2 = "other-platform-2.0.0";

  @InjectMocks private RevokePlatformVersionValidator validator;
  @Mock private PlatformEntitlementRepository repository;

  @Test
  void execute_positive_requestedVersionIsEntitled() {
    when(repository.findAllById(List.of("app-platform"))).thenReturn(List.of(PlatformEntitlementEntity.of(APP_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1));

    assertThatCode(() -> validator.execute(context)).doesNotThrowAnyException();
  }

  @Test
  void execute_positive_multipleApplicationsAllEntitled() {
    when(repository.findAllById(List.of("app-platform", "other-platform")))
      .thenReturn(List.of(PlatformEntitlementEntity.of(APP_V1), PlatformEntitlementEntity.of(OTHER_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1, OTHER_V1));

    assertThatCode(() -> validator.execute(context)).doesNotThrowAnyException();
  }

  @Test
  void execute_positive_applicationAlreadyRevoked_retryIsIdempotent() {
    when(repository.findAllById(List.of("app-platform"))).thenReturn(List.of());
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1));

    assertThatCode(() -> validator.execute(context)).doesNotThrowAnyException();
  }

  @Test
  void execute_positive_oneAlreadyRevokedAndOneEntitled_retryIsIdempotent() {
    when(repository.findAllById(List.of("app-platform", "other-platform")))
      .thenReturn(List.of(PlatformEntitlementEntity.of(OTHER_V1)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1, OTHER_V1));

    assertThatCode(() -> validator.execute(context)).doesNotThrowAnyException();
  }

  @Test
  void execute_negative_differentVersionIsEntitled() {
    when(repository.findAllById(List.of("app-platform"))).thenReturn(List.of(PlatformEntitlementEntity.of(APP_V2)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .hasMessage("Invalid applications provided for platform revoke")
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .singleElement()
        .satisfies(p -> {
          assertThat(p.getKey()).isEqualTo(APP_V1);
          assertThat(p.getValue()).isEqualTo("Another version of the application is entitled: " + APP_V2);
        }));
  }

  @Test
  void execute_negative_oneOfMultipleApplicationsHasDifferentVersionEntitled() {
    when(repository.findAllById(List.of("app-platform", "other-platform")))
      .thenReturn(List.of(PlatformEntitlementEntity.of(APP_V1), PlatformEntitlementEntity.of(OTHER_V2)));
    var context = platformContext(platformRequest(PLATFORM_REVOKE, OKAPI_TOKEN, APP_V1, OTHER_V1));

    assertThatThrownBy(() -> validator.execute(context))
      .isInstanceOf(RequestValidationException.class)
      .hasMessage("Invalid applications provided for platform revoke")
      .satisfies(ex -> assertThat(((RequestValidationException) ex).getErrorParameters())
        .singleElement()
        .satisfies(p -> {
          assertThat(p.getKey()).isEqualTo(OTHER_V1);
          assertThat(p.getValue()).isEqualTo("Another version of the application is entitled: " + OTHER_V2);
        }));
  }
}
