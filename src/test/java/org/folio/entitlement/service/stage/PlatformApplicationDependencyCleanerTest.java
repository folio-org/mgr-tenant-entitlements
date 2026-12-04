package org.folio.entitlement.service.stage;

import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_APPLICATION_DESCRIPTOR;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_APPLICATION_ID;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_PLATFORM_APPLICATION_REVOKED;
import static org.folio.entitlement.support.TestConstants.APPLICATION_ID;
import static org.folio.entitlement.support.TestConstants.FLOW_STAGE_ID;
import static org.folio.entitlement.support.TestValues.appDescriptor;
import static org.folio.entitlement.support.TestValues.appStageContext;
import static org.folio.entitlement.support.TestValues.dependency;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Map;
import org.folio.common.domain.model.Dependency;
import org.folio.entitlement.domain.model.ApplicationStageContext;
import org.folio.entitlement.service.PlatformApplicationDependencyService;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@UnitTest
@ExtendWith(MockitoExtension.class)
class PlatformApplicationDependencyCleanerTest {

  private static final Dependency DEPENDENCY = dependency("dep-1.0.0");

  @InjectMocks private PlatformApplicationDependencyCleaner dependencyCleaner;
  @Mock private PlatformApplicationDependencyService dependencyService;

  @Test
  void execute_positive_platformAppRevoked() {
    dependencyCleaner.execute(stageContext(Map.of(PARAM_PLATFORM_APPLICATION_REVOKED, true)));

    verify(dependencyService).deleteDependencies(APPLICATION_ID, List.of(DEPENDENCY));
  }

  @Test
  void execute_positive_platformAppNotRevoked() {
    dependencyCleaner.execute(stageContext(Map.of()));

    verifyNoInteractions(dependencyService);
  }

  @Test
  void cancel_positive_platformAppRevoked() {
    dependencyCleaner.cancel(stageContext(Map.of(PARAM_PLATFORM_APPLICATION_REVOKED, true)));

    verify(dependencyService).saveDependencies(APPLICATION_ID, List.of(DEPENDENCY));
  }

  @Test
  void cancel_positive_platformAppNotRevoked() {
    dependencyCleaner.cancel(stageContext(Map.of()));

    verifyNoInteractions(dependencyService);
  }

  private static ApplicationStageContext stageContext(Map<?, ?> contextData) {
    var flowParameters = Map.of(
      PARAM_APPLICATION_ID, APPLICATION_ID,
      PARAM_APPLICATION_DESCRIPTOR, appDescriptor(APPLICATION_ID, DEPENDENCY));

    return appStageContext(FLOW_STAGE_ID, flowParameters, contextData);
  }
}
