package org.folio.entitlement.service.stage;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.folio.common.utils.CollectionUtils.mapItems;
import static org.folio.entitlement.domain.dto.EntitlementRequestType.ENTITLE;
import static org.folio.entitlement.domain.dto.ExecutionStatus.FAILED;
import static org.folio.entitlement.domain.dto.ExecutionStatus.FINISHED;
import static org.folio.entitlement.domain.dto.ExecutionStatus.IN_PROGRESS;
import static org.folio.entitlement.domain.model.CommonStageContext.PARAM_TENANT_NAME;
import static org.folio.entitlement.support.TestConstants.APPLICATION_ID;
import static org.folio.entitlement.support.TestConstants.FLOW_ID;
import static org.folio.entitlement.support.TestConstants.TENANT_ID;
import static org.folio.entitlement.support.TestConstants.TENANT_NAME;
import static org.folio.entitlement.support.TestValues.appStageContext;
import static org.folio.entitlement.support.TestValues.applicationDependency;
import static org.folio.entitlement.support.TestValues.flowParameters;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.folio.common.domain.model.ApplicationDescriptor;
import org.folio.entitlement.domain.dto.ApplicationFlow;
import org.folio.entitlement.domain.dto.EntitlementType;
import org.folio.entitlement.domain.dto.ExecutionStatus;
import org.folio.entitlement.domain.entity.PlatformEntitlementEntity;
import org.folio.entitlement.domain.model.EntitlementRequest;
import org.folio.entitlement.repository.PlatformEntitlementRepository;
import org.folio.entitlement.service.flow.ApplicationFlowService;
import org.folio.entitlement.support.TestValues;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@UnitTest
@ExtendWith(MockitoExtension.class)
class EntitleRequestDependencyValidatorTest {

  @InjectMocks private EntitleRequestDependencyValidator dependencyValidator;
  @Mock private ApplicationFlowService applicationFlowService;
  @Mock private PlatformEntitlementRepository platformEntitlementRepository;

  @AfterEach
  void tearDown() {
    verifyNoMoreInteractions(applicationFlowService);
  }

  @Test
  void execute_positive() {
    var dependencyIds = List.of("app-foo-1.2.0", "app-bar-2.3.9", "app-baz-4.2.1");
    var dependencyNames = Set.of("app-foo", "app-bar", "app-baz");
    var expectedEntitlements = mapItems(dependencyIds,
      applicationId -> flow(applicationId, EntitlementType.ENTITLE, FINISHED));
    when(applicationFlowService.findLastFlowsByNames(dependencyNames, TENANT_ID)).thenReturn(expectedEntitlements);

    var request = EntitlementRequest.builder().type(ENTITLE).tenantId(TENANT_ID).build();
    var flowParameters = flowParameters(request, applicationDescriptor());
    var stageContext = appStageContext(FLOW_ID, flowParameters, Map.of(PARAM_TENANT_NAME, TENANT_NAME));

    dependencyValidator.execute(stageContext);

    verify(applicationFlowService).findLastFlowsByNames(dependencyNames, TENANT_ID);
  }

  @Test
  void execute_entitle_on_upgrade_positive() {
    var dependencyIds = List.of("app-foo-1.2.0", "app-bar-2.3.9", "app-baz-4.2.1");
    var dependencyNames = Set.of("app-foo", "app-bar", "app-baz");
    var expectedEntitlements = mapItems(dependencyIds,
      applicationId -> flow(applicationId, EntitlementType.UPGRADE, FINISHED));
    when(applicationFlowService.findLastFlowsByNames(dependencyNames, TENANT_ID)).thenReturn(expectedEntitlements);

    var request = EntitlementRequest.builder().type(ENTITLE).tenantId(TENANT_ID).build();
    var flowParameters = flowParameters(request, applicationDescriptor());
    var stageContext = appStageContext(FLOW_ID, flowParameters, Map.of(PARAM_TENANT_NAME, TENANT_NAME));

    dependencyValidator.execute(stageContext);

    verify(applicationFlowService).findLastFlowsByNames(dependencyNames, TENANT_ID);
  }

  @Test
  void execute_positive_zeroDependencies() {
    var request = EntitlementRequest.builder().type(ENTITLE).tenantId(TENANT_ID).build();
    var flowParameters = flowParameters(request, TestValues.appDescriptor());
    var stageContext = appStageContext(FLOW_ID, flowParameters, Map.of(PARAM_TENANT_NAME, TENANT_NAME));

    dependencyValidator.execute(stageContext);

    verifyNoInteractions(applicationFlowService);
  }

  @Test
  void execute_positive_platformEntitledDependencies() {
    var dependencyNames = Set.of("app-foo", "app-bar", "app-platform");
    var flows = List.of(flow("app-foo-1.2.0", EntitlementType.ENTITLE, FINISHED),
      flow("app-bar-2.3.9", EntitlementType.ENTITLE, FINISHED));
    when(applicationFlowService.findLastFlowsByNames(dependencyNames, TENANT_ID)).thenReturn(flows);
    when(platformEntitlementRepository.findAllById(List.of("app-platform")))
      .thenReturn(List.of(PlatformEntitlementEntity.of("app-platform-4.2.1")));

    var request = EntitlementRequest.builder().type(ENTITLE).tenantId(TENANT_ID).build();
    var stageContext = appStageContext(FLOW_ID, flowParameters(request, applicationDescriptorWithPlatformDependency()),
      Map.of(PARAM_TENANT_NAME, TENANT_NAME));

    assertThatCode(() -> dependencyValidator.execute(stageContext)).doesNotThrowAnyException();
  }

  @Test
  void execute_negative_platformEntitledVersionNotSatisfying() {
    var dependencyNames = Set.of("app-foo", "app-bar", "app-platform");
    var flows = List.of(flow("app-foo-1.2.0", EntitlementType.ENTITLE, FINISHED),
      flow("app-bar-2.3.9", EntitlementType.ENTITLE, FINISHED));
    when(applicationFlowService.findLastFlowsByNames(dependencyNames, TENANT_ID)).thenReturn(flows);
    when(platformEntitlementRepository.findAllById(List.of("app-platform")))
      .thenReturn(List.of(PlatformEntitlementEntity.of("app-platform-3.0.0")));

    var request = EntitlementRequest.builder().type(ENTITLE).tenantId(TENANT_ID).build();
    var stageContext = appStageContext(FLOW_ID, flowParameters(request, applicationDescriptorWithPlatformDependency()),
      Map.of(PARAM_TENANT_NAME, TENANT_NAME));

    assertThatThrownBy(() -> dependencyValidator.execute(stageContext))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("The following application dependencies must be installed first or be in progress: "
        + "app-platform 4.2.1");
  }

  @Test
  void execute_negative_unsatisfiedDependencies() {
    var dependencyNames = Set.of("app-foo", "app-bar", "app-baz");
    var expectedEntitlements = List.of(flow("app-foo-1.2.0", EntitlementType.ENTITLE, FAILED),
      flow("app-foo-1.2.0", EntitlementType.REVOKE, FINISHED));
    when(applicationFlowService.findLastFlowsByNames(dependencyNames, TENANT_ID)).thenReturn(expectedEntitlements);
    when(platformEntitlementRepository.findAllById(anyList())).thenReturn(List.of());

    var request = EntitlementRequest.builder().type(ENTITLE).tenantId(TENANT_ID).build();
    var flowParameters = flowParameters(request, applicationDescriptor());
    var stageContext = appStageContext(FLOW_ID, flowParameters, Map.of(PARAM_TENANT_NAME, TENANT_NAME));

    assertThatThrownBy(() -> dependencyValidator.execute(stageContext))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("The following application dependencies must be installed first or be in progress: "
        + "app-bar 2.3.9, app-baz 4.2.1, app-foo 1.2.0");

    verify(platformEntitlementRepository).findAllById(anyList());
  }

  @Test
  void execute_positive_inProgressEntitle() {
    var dependencyIds = List.of("app-foo-1.2.0", "app-bar-2.3.9", "app-baz-4.2.1");
    var dependencyNames = Set.of("app-foo", "app-bar", "app-baz");
    var expectedFlows = mapItems(dependencyIds,
      applicationId -> flow(applicationId, EntitlementType.ENTITLE, IN_PROGRESS));
    when(applicationFlowService.findLastFlowsByNames(dependencyNames, TENANT_ID)).thenReturn(expectedFlows);

    var request = EntitlementRequest.builder().type(ENTITLE).tenantId(TENANT_ID).build();
    var stageContext = appStageContext(FLOW_ID, flowParameters(request, applicationDescriptor()),
      Map.of(PARAM_TENANT_NAME, TENANT_NAME));

    dependencyValidator.execute(stageContext);

    verify(applicationFlowService).findLastFlowsByNames(dependencyNames, TENANT_ID);
  }

  @Test
  void execute_positive_inProgressUpgrade() {
    var dependencyIds = List.of("app-foo-1.2.0", "app-bar-2.3.9", "app-baz-4.2.1");
    var dependencyNames = Set.of("app-foo", "app-bar", "app-baz");
    var expectedFlows = mapItems(dependencyIds,
      applicationId -> flow(applicationId, EntitlementType.UPGRADE, IN_PROGRESS));
    when(applicationFlowService.findLastFlowsByNames(dependencyNames, TENANT_ID)).thenReturn(expectedFlows);

    var request = EntitlementRequest.builder().type(ENTITLE).tenantId(TENANT_ID).build();
    var stageContext = appStageContext(FLOW_ID, flowParameters(request, applicationDescriptor()),
      Map.of(PARAM_TENANT_NAME, TENANT_NAME));

    dependencyValidator.execute(stageContext);

    verify(applicationFlowService).findLastFlowsByNames(dependencyNames, TENANT_ID);
  }

  @Test
  void execute_negative_inProgressRevokeIsNotAccepted() {
    var dependencyNames = Set.of("app-foo", "app-bar", "app-baz");
    var expectedFlows = List.of(
      flow("app-foo-1.2.0", EntitlementType.REVOKE, IN_PROGRESS),
      flow("app-bar-2.3.9", EntitlementType.REVOKE, IN_PROGRESS),
      flow("app-baz-4.2.1", EntitlementType.REVOKE, IN_PROGRESS));
    when(applicationFlowService.findLastFlowsByNames(dependencyNames, TENANT_ID)).thenReturn(expectedFlows);

    var request = EntitlementRequest.builder().type(ENTITLE).tenantId(TENANT_ID).build();
    var stageContext = appStageContext(FLOW_ID, flowParameters(request, applicationDescriptor()),
      Map.of(PARAM_TENANT_NAME, TENANT_NAME));

    assertThatThrownBy(() -> dependencyValidator.execute(stageContext))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("The following application dependencies must be installed first or be in progress: "
        + "app-bar 2.3.9, app-baz 4.2.1, app-foo 1.2.0");

    verify(applicationFlowService).findLastFlowsByNames(dependencyNames, TENANT_ID);
  }

  private static ApplicationDescriptor applicationDescriptor() {
    return new ApplicationDescriptor()
      .id(APPLICATION_ID)
      .dependencies(List.of(
        applicationDependency("app-foo", "1.2.0"),
        applicationDependency("app-bar", "2.3.9"),
        applicationDependency("app-baz", "4.2.1")));
  }

  private static ApplicationDescriptor applicationDescriptorWithPlatformDependency() {
    return new ApplicationDescriptor()
      .id(APPLICATION_ID)
      .dependencies(List.of(
        applicationDependency("app-foo", "1.2.0"),
        applicationDependency("app-bar", "2.3.9"),
        applicationDependency("app-platform", "4.2.1")));
  }

  private static ApplicationFlow flow(String appId, EntitlementType type, ExecutionStatus status) {
    return new ApplicationFlow().applicationId(appId).tenantId(TENANT_ID).type(type).status(status);
  }
}
