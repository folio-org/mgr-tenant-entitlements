package org.folio.entitlement.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.folio.entitlement.support.TestConstants.TENANT_ID;
import static org.folio.entitlement.support.TestValues.entitlement;
import static org.folio.entitlement.support.TestValues.entitlementRequest;
import static org.folio.entitlement.support.TestValues.extendedEntitlements;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.SqlMergeMode.MergeMode.MERGE;

import com.github.tomakehurst.wiremock.client.WireMock;
import java.util.List;
import java.util.Map;
import org.folio.entitlement.support.base.BaseIntegrationTest;
import org.folio.test.extensions.WireMockStub;
import org.folio.test.types.IntegrationTest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlMergeMode;

/**
 * Runs the real entitle flow for a provider module and a consumer module that uses the provider's interface only as an
 * optional one, in the ordering hint modes OFF, SHADOW and ON.
 */
class OptionalDependencyOrderingIT {

  private static final String CONSUMER_APP_ID = "ordering-consumer-1.0.0";
  private static final String PROVIDER_APP_ID = "ordering-provider-1.0.0";
  private static final String SINGLE_APP_ID = "ordering-single-1.0.0";
  private static final String CONSUMER_PATH = "/ordering-consumer/_/tenant";
  private static final String PROVIDER_PATH = "/ordering-provider/_/tenant";
  private static final Map<String, String> QUERY_PARAMS = Map.of("tenantParameters", "loadReference=true");

  /**
   * WireMock lists the most recent request first, so a smaller index means a later call. In mode ON the provider's
   * layer or level completes before the consumer's stage starts, so the consumer's call is the more recent one.
   */
  private static void assertProviderTenantCallBeforeConsumer(WireMock wireMockClient) {
    var paths = tenantCallPaths(wireMockClient);

    assertThat(paths).contains(CONSUMER_PATH, PROVIDER_PATH);
    assertThat(paths.indexOf(CONSUMER_PATH)).isLessThan(paths.indexOf(PROVIDER_PATH));
  }

  private static List<String> tenantCallPaths(WireMock wireMockClient) {
    return wireMockClient.getServeEvents().stream()
      .map(event -> event.getRequest().getUrl())
      .filter(url -> url.endsWith("/_/tenant"))
      .toList();
  }

  @Nested
  @IntegrationTest
  @SqlMergeMode(MERGE)
  @Sql(scripts = "classpath:/sql/truncate-tables.sql", executionPhase = AFTER_TEST_METHOD)
  @TestPropertySource(properties = {
    "application.keycloak.enabled=false",
    "application.apigw.enabled=false",
    "application.entitlement-ordering.optional-hints.mode=ON"
  })
  class ModeOn extends BaseIntegrationTest {

    @Test
    @WireMockStub(scripts = {
      "/wiremock/mgr-tenants/test/get.json",
      "/wiremock/ordering/get-by-ids-both.json",
      "/wiremock/ordering/get-discovery-consumer-app.json",
      "/wiremock/ordering/get-discovery-provider-app.json",
      "/wiremock/mgr-applications/validate-any-descriptor.json",
      "/wiremock/ordering-consumer/install.json",
      "/wiremock/ordering-provider/install.json"
    })
    void entitle_positive_crossApplicationHint_providerFirst() throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, CONSUMER_APP_ID, PROVIDER_APP_ID),
        QUERY_PARAMS, extendedEntitlements(entitlement(CONSUMER_APP_ID), entitlement(PROVIDER_APP_ID)));

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertProviderTenantCallBeforeConsumer(getWireMockClient());
    }

    @Test
    @WireMockStub(scripts = {
      "/wiremock/mgr-tenants/test/get.json",
      "/wiremock/ordering/get-by-ids-single.json",
      "/wiremock/ordering/get-discovery-single-app.json",
      "/wiremock/mgr-applications/validate-any-descriptor.json",
      "/wiremock/ordering-consumer/install.json",
      "/wiremock/ordering-provider/install.json"
    })
    void entitle_positive_sameApplicationHint_providerFirst() throws Exception {
      var result = entitleApplications(entitlementRequest(SINGLE_APP_ID), QUERY_PARAMS,
        extendedEntitlements(entitlement(SINGLE_APP_ID)));

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertProviderTenantCallBeforeConsumer(getWireMockClient());
    }
  }

  @Nested
  @IntegrationTest
  @SqlMergeMode(MERGE)
  @Sql(scripts = "classpath:/sql/truncate-tables.sql", executionPhase = AFTER_TEST_METHOD)
  @TestPropertySource(properties = {
    "application.keycloak.enabled=false",
    "application.apigw.enabled=false",
    "application.entitlement-ordering.optional-hints.mode=OFF"
  })
  class ModeOff extends BaseIntegrationTest {

    @Test
    @WireMockStub(scripts = {
      "/wiremock/mgr-tenants/test/get.json",
      "/wiremock/ordering/get-by-ids-both.json",
      "/wiremock/ordering/get-discovery-consumer-app.json",
      "/wiremock/ordering/get-discovery-provider-app.json",
      "/wiremock/mgr-applications/validate-any-descriptor.json",
      "/wiremock/ordering-consumer/install.json",
      "/wiremock/ordering-provider/install.json"
    })
    void entitle_positive_hintsIgnored() throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, CONSUMER_APP_ID, PROVIDER_APP_ID),
        QUERY_PARAMS, extendedEntitlements(entitlement(CONSUMER_APP_ID), entitlement(PROVIDER_APP_ID)));

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertThat(tenantCallPaths(getWireMockClient())).contains(CONSUMER_PATH, PROVIDER_PATH);
    }
  }

  @Nested
  @IntegrationTest
  @SqlMergeMode(MERGE)
  @Sql(scripts = "classpath:/sql/truncate-tables.sql", executionPhase = AFTER_TEST_METHOD)
  @TestPropertySource(properties = {
    "application.keycloak.enabled=false",
    "application.apigw.enabled=false",
    "application.entitlement-ordering.optional-hints.mode=SHADOW"
  })
  class ModeShadow extends BaseIntegrationTest {

    @Test
    @WireMockStub(scripts = {
      "/wiremock/mgr-tenants/test/get.json",
      "/wiremock/ordering/get-by-ids-both.json",
      "/wiremock/ordering/get-discovery-consumer-app.json",
      "/wiremock/ordering/get-discovery-provider-app.json",
      "/wiremock/mgr-applications/validate-any-descriptor.json",
      "/wiremock/ordering-consumer/install.json",
      "/wiremock/ordering-provider/install.json"
    })
    void entitle_positive_executesStandardOrdering() throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, CONSUMER_APP_ID, PROVIDER_APP_ID),
        QUERY_PARAMS, extendedEntitlements(entitlement(CONSUMER_APP_ID), entitlement(PROVIDER_APP_ID)));

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertThat(tenantCallPaths(getWireMockClient())).contains(CONSUMER_PATH, PROVIDER_PATH);
    }
  }
}
