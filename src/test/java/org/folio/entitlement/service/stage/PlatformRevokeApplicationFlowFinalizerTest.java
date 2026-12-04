package org.folio.entitlement.service.stage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.folio.entitlement.domain.entity.type.EntityExecutionStatus.FINISHED;
import static org.folio.entitlement.domain.entity.type.EntityExecutionStatus.NON_TERMINAL_STATUSES;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_APPLICATION_FLOW_ID;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_APPLICATION_ID;
import static org.folio.entitlement.domain.model.ApplicationStageContext.PARAM_PLATFORM_APPLICATION_REVOKED;
import static org.folio.entitlement.support.TestConstants.APPLICATION_FLOW_ID;
import static org.folio.entitlement.support.TestConstants.FLOW_STAGE_ID;
import static org.folio.entitlement.support.TestValues.appStageContext;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import org.folio.entitlement.domain.dto.ExecutionStatus;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.domain.model.ApplicationStageContext;
import org.folio.entitlement.repository.ApplicationFlowRepository;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@UnitTest
@ExtendWith(MockitoExtension.class)
class PlatformRevokeApplicationFlowFinalizerTest {

  private static final String APP_ID = "platform-app-1.0.0";
  private static final String APP_NAME = "platform-app";

  @InjectMocks private PlatformRevokeApplicationFlowFinalizer flowFinalizer;

  @Mock private FlowFinalizerStatusProvider<ApplicationStageContext> statusProvider;
  @Mock private ApplicationFlowRepository applicationFlowRepository;
  @Mock private PlatformEntitlementRepository platformEntitlementRepository;

  @Test
  void execute_positive_entitledApplicationIsRevokedAndRemembered() {
    stubFinishedStatus(1);
    when(platformEntitlementRepository.existsById(APP_NAME)).thenReturn(true);
    var context = stageContext(new HashMap<>());

    flowFinalizer.execute(context);

    verify(platformEntitlementRepository).delete(PlatformEntitlementEntity.of(APP_ID));
    assertThat(context.isPlatformApplicationRevoked()).isTrue();
  }

  @Test
  void execute_positive_notEntitledApplicationIsNotRevoked() {
    stubFinishedStatus(1);
    when(platformEntitlementRepository.existsById(APP_NAME)).thenReturn(false);
    var context = stageContext(new HashMap<>());

    flowFinalizer.execute(context);

    verify(platformEntitlementRepository, never()).delete(any());
    assertThat(context.isPlatformApplicationRevoked()).isFalse();
  }

  @Test
  void execute_positive_flowAlreadyTerminal_entitlementNotDeleted() {
    stubFinishedStatus(0);

    flowFinalizer.execute(stageContext(new HashMap<>()));

    verifyNoInteractions(platformEntitlementRepository);
  }

  @Test
  void cancel_positive_revokedApplicationIsRestored() {
    flowFinalizer.cancel(stageContext(new HashMap<>(Map.of(PARAM_PLATFORM_APPLICATION_REVOKED, true))));

    verify(platformEntitlementRepository).save(PlatformEntitlementEntity.of(APP_ID));
  }

  @Test
  void cancel_positive_notRevokedApplicationIsNotRestored() {
    flowFinalizer.cancel(stageContext(new HashMap<>()));

    verifyNoInteractions(platformEntitlementRepository);
  }

  private void stubFinishedStatus(int updatedRows) {
    when(statusProvider.getFinalStatus(any())).thenReturn(ExecutionStatus.FINISHED);
    when(applicationFlowRepository.updateStatusIfCurrentIn(
      eq(APPLICATION_FLOW_ID), eq(FINISHED), eq(NON_TERMINAL_STATUSES), any(ZonedDateTime.class)))
      .thenReturn(updatedRows);
  }

  private static ApplicationStageContext stageContext(Map<?, ?> contextData) {
    var flowParameters = Map.of(
      PARAM_APPLICATION_ID, APP_ID,
      PARAM_APPLICATION_FLOW_ID, APPLICATION_FLOW_ID);

    return appStageContext(FLOW_STAGE_ID, flowParameters, contextData);
  }
}
