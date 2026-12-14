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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.folio.entitlement.support.base.BaseIntegrationTest;
import org.folio.test.extensions.WireMockStub;
import org.folio.test.types.IntegrationTest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlMergeMode;

/**
 * Runs the real entitle flow over realistic applications and modules in the ordering hint modes OFF, SHADOW and ON.
 *
 * <p>The request entitles five applications with eleven modules: core, catalog, circulation, finance and reports.
 * Circulation depends on catalog, catalog depends on core, and reports has cross-application optional interfaces.
 * Finance contains a mutual optional pair, so one of its two hints is always dropped. Smaller requests cover a single
 * application with a dropped hint and a single application whose optional providers are not in the request.</p>
 *
 * <p>Tenant calls are read from WireMock; hint decisions are read from the captured log output.</p>
 */
class OptionalDependencyOrderingIT {

  private static final String CORE_APP_ID = "app-ordering-core-1.0.0";
  private static final String CATALOG_APP_ID = "app-ordering-catalog-1.0.0";
  private static final String CIRCULATION_APP_ID = "app-ordering-circulation-1.0.0";
  private static final String FINANCE_APP_ID = "app-ordering-finance-1.0.0";
  private static final String REPORTS_APP_ID = "app-ordering-reports-1.0.0";

  private static final String CONFIG = "mod-ordering-config-1.0.0";
  private static final String CATALOG = "mod-ordering-catalog-1.0.0";
  private static final String LOCATIONS = "mod-ordering-locations-1.0.0";
  private static final String LOANS = "mod-ordering-loans-1.0.0";
  private static final String HOLDS = "mod-ordering-holds-1.0.0";
  private static final String FINES = "mod-ordering-fines-1.0.0";
  private static final String NOTICES = "mod-ordering-notices-1.0.0";
  private static final String LEDGER = "mod-ordering-ledger-1.0.0";
  private static final String INVOICES = "mod-ordering-invoices-1.0.0";
  private static final String DASHBOARDS = "mod-ordering-dashboards-1.0.0";
  private static final String EXPORTS = "mod-ordering-exports-1.0.0";
  private static final List<String> ALL_MODULES = List.of(CONFIG, CATALOG, LOCATIONS, LOANS, HOLDS, FINES,
    NOTICES, LEDGER, INVOICES, DASHBOARDS, EXPORTS);
  private static final List<String> FINANCE_MODULES = List.of(LEDGER, INVOICES);
  private static final List<String> REPORTS_MODULES = List.of(DASHBOARDS, EXPORTS);
  private static final String[] ALL_APP_IDS = {
    CORE_APP_ID, CATALOG_APP_ID, CIRCULATION_APP_ID, FINANCE_APP_ID, REPORTS_APP_ID
  };

  private static final Map<String, String> QUERY_PARAMS = Map.of("tenantParameters", "loadReference=true");
  private static final String FINANCE_DROPPED_LEDGER_INVOICES =
    "mod-ordering-ledger-1.0.0 -> mod-ordering-invoices-1.0.0 ([invoices])";

  private static final String STUB_TENANT = "/wiremock/mgr-tenants/test/get.json";
  private static final String STUB_VALIDATE = "/wiremock/mgr-applications/validate-any-descriptor.json";
  private static final String STUB_INSTALL = "/wiremock/ordering/install-modules.json";
  private static final String STUB_ALL_APPS = "/wiremock/ordering/get-by-ids-all.json";
  private static final String STUB_FINANCE_APP = "/wiremock/ordering/get-by-ids-finance.json";
  private static final String STUB_REPORTS_APP = "/wiremock/ordering/get-by-ids-reports.json";
  private static final String STUB_DISCOVERY_CORE = "/wiremock/ordering/discovery-core.json";
  private static final String STUB_DISCOVERY_CATALOG = "/wiremock/ordering/discovery-catalog.json";
  private static final String STUB_DISCOVERY_CIRCULATION = "/wiremock/ordering/discovery-circulation.json";
  private static final String STUB_DISCOVERY_FINANCE = "/wiremock/ordering/discovery-finance.json";
  private static final String STUB_DISCOVERY_REPORTS = "/wiremock/ordering/discovery-reports.json";

  /**
   * Returns the tenant call paths in the order the calls were made. WireMock lists the most recent request first.
   */
  private static List<String> tenantCallPaths(WireMock wireMockClient) {
    var paths = new ArrayList<String>();
    wireMockClient.getServeEvents().stream()
      .map(event -> event.getRequest().getUrl())
      .filter(url -> url.endsWith("/_/tenant"))
      .forEach(paths::add);
    Collections.reverse(paths);
    return paths;
  }

  private static String tenantPath(String moduleId) {
    return "/" + moduleId.replace("-1.0.0", "") + "/_/tenant";
  }

  private static void assertInstalledInOrder(WireMock wireMockClient, String... moduleIds) {
    var expected = Stream.of(moduleIds).map(OptionalDependencyOrderingIT::tenantPath).toList();
    assertThat(tenantCallPaths(wireMockClient)).containsSubsequence(expected);
  }

  private static void assertEachModuleInstalledOnce(WireMock wireMockClient, List<String> moduleIds) {
    var expected = moduleIds.stream().map(OptionalDependencyOrderingIT::tenantPath).toList();
    assertThat(tenantCallPaths(wireMockClient)).containsExactlyInAnyOrderElementsOf(expected);
  }

  private static List<String> hintLines(CapturedOutput output) {
    return output.getOut().lines().filter(line -> line.contains("[optional-hints]")).toList();
  }

  @Nested
  @IntegrationTest
  @ExtendWith(OutputCaptureExtension.class)
  @SqlMergeMode(MERGE)
  @Sql(scripts = "classpath:/sql/truncate-tables.sql", executionPhase = AFTER_TEST_METHOD)
  @TestPropertySource(properties = {
    "application.keycloak.enabled=false",
    "application.apigw.enabled=false",
    "application.entitlement-ordering.optional-hints.mode=ON"
  })
  class ModeOn extends BaseIntegrationTest {

    /**
     * Entitles the five-application request in mode ON.
     *
     * <p>Inputs: the test tenant and five applications (core, catalog, circulation, finance, reports) with eleven
     * modules. The WireMock stubs provide application lookup, discovery and tenant endpoints for all of them.</p>
     *
     * <p>Asserts: HTTP 201; each of the eleven tenant calls is made exactly once; the hinted orders hold: config,
     * catalog, loans, holds, fines, notices (hard edges and the fines hint); config before locations; loans before
     * dashboards and ledger before exports (cross-application hints); ledger before invoices (same-application hint).
     * The captured log contains the WARN for the dropped ledger-to-invoices hint, the INFO lines that list the moved
     * applications and modules (the same diff as in SHADOW), and no SHADOW lines.</p>
     */
    @Test
    @WireMockStub(scripts = {STUB_TENANT, STUB_ALL_APPS, STUB_DISCOVERY_CORE, STUB_DISCOVERY_CATALOG,
      STUB_DISCOVERY_CIRCULATION, STUB_DISCOVERY_FINANCE, STUB_DISCOVERY_REPORTS, STUB_VALIDATE, STUB_INSTALL})
    void entitle_positive_fiveApplicationsHintsOrderInstallation(CapturedOutput output) throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, ALL_APP_IDS), QUERY_PARAMS,
        extendedEntitlements(entitlement(CORE_APP_ID), entitlement(CATALOG_APP_ID),
          entitlement(CIRCULATION_APP_ID), entitlement(FINANCE_APP_ID), entitlement(REPORTS_APP_ID)));
      var wireMock = getWireMockClient();

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertEachModuleInstalledOnce(wireMock, ALL_MODULES);
      assertInstalledInOrder(wireMock, CONFIG, CATALOG, LOANS, HOLDS, FINES, NOTICES);
      assertInstalledInOrder(wireMock, CONFIG, LOCATIONS);
      assertInstalledInOrder(wireMock, LOANS, DASHBOARDS);
      assertInstalledInOrder(wireMock, LEDGER, EXPORTS);
      assertInstalledInOrder(wireMock, LEDGER, INVOICES);
      assertThat(output.getOut())
        .contains("[optional-hints] scope=app-ordering-finance-1.0.0 entitle MODULE mode=ON "
          + "dropped 1 hint edge(s) that would create a cycle: " + FINANCE_DROPPED_LEDGER_INVOICES)
        .contains("[optional-hints][on] scope=applications ")
        .contains("baseline 3 layers, hinted 4 layers; 1 moved: app-ordering-reports-1.0.0 from layer 0 to layer 3")
        .contains("[optional-hints][on] scope=app-ordering-circulation-1.0.0 entitle MODULE "
          + "baseline 2 levels, hinted 4 levels; 2 moved: ")
        .contains("mod-ordering-fines-1.0.0 from level 0 to level 2")
        .contains("mod-ordering-notices-1.0.0 from level 1 to level 3")
        .contains("[optional-hints][on] scope=app-ordering-finance-1.0.0 entitle MODULE "
          + "baseline 1 level, hinted 2 levels; 1 moved: mod-ordering-invoices-1.0.0 from level 0 to level 1");
      assertThat(hintLines(output)).noneMatch(line -> line.contains("[shadow]"));
    }

    /**
     * Entitles only the finance application, whose ledger and invoices modules declare each other as optional.
     *
     * <p>Inputs: the test tenant and the finance application with two modules, ledger and invoices.</p>
     *
     * <p>Asserts: HTTP 201; both modules are called exactly once; ledger is called before invoices, because the
     * invoices-to-ledger hint is accepted and the ledger-to-invoices hint is dropped. Two hint lines are logged: the
     * WARN that names the dropped edge, and the INFO line that reports invoices moving from level 0 to level 1.</p>
     */
    @Test
    @WireMockStub(scripts = {STUB_TENANT, STUB_FINANCE_APP, STUB_DISCOVERY_FINANCE, STUB_VALIDATE, STUB_INSTALL})
    void entitle_positive_mutualOptionalPairInOneApplication(CapturedOutput output) throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, FINANCE_APP_ID), QUERY_PARAMS,
        extendedEntitlements(entitlement(FINANCE_APP_ID)));
      var wireMock = getWireMockClient();

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertEachModuleInstalledOnce(wireMock, FINANCE_MODULES);
      assertInstalledInOrder(wireMock, LEDGER, INVOICES);
      assertThat(hintLines(output)).hasSize(2)
        .anyMatch(line -> line.endsWith("[optional-hints] scope=app-ordering-finance-1.0.0 entitle MODULE mode=ON "
          + "dropped 1 hint edge(s) that would create a cycle: " + FINANCE_DROPPED_LEDGER_INVOICES))
        .anyMatch(line -> line.endsWith("[optional-hints][on] scope=app-ordering-finance-1.0.0 entitle MODULE "
          + "baseline 1 level, hinted 2 levels; 1 moved: mod-ordering-invoices-1.0.0 from level 0 to level 1"));
    }

    /**
     * Entitles the reports application alone, in mode ON.
     *
     * <p>Inputs: the test tenant and the reports application with dashboards and exports. Dashboards optionally uses
     * loans and locations, and exports optionally uses ledger; none of those providers is in the request.</p>
     *
     * <p>Asserts: HTTP 201; dashboards and exports are each called exactly once; no optional-hint line is logged, so
     * providers outside the request add neither an ordering edge nor a warning.</p>
     */
    @Test
    @WireMockStub(scripts = {STUB_TENANT, STUB_REPORTS_APP, STUB_DISCOVERY_REPORTS, STUB_VALIDATE, STUB_INSTALL})
    void entitle_positive_providersOutsideRequestAddNoHint(CapturedOutput output) throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, REPORTS_APP_ID), QUERY_PARAMS,
        extendedEntitlements(entitlement(REPORTS_APP_ID)));

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertEachModuleInstalledOnce(getWireMockClient(), REPORTS_MODULES);
      assertThat(hintLines(output)).isEmpty();
    }
  }

  @Nested
  @IntegrationTest
  @ExtendWith(OutputCaptureExtension.class)
  @SqlMergeMode(MERGE)
  @Sql(scripts = "classpath:/sql/truncate-tables.sql", executionPhase = AFTER_TEST_METHOD)
  @TestPropertySource(properties = {
    "application.keycloak.enabled=false",
    "application.apigw.enabled=false",
    "application.entitlement-ordering.optional-hints.mode=OFF"
  })
  class ModeOff extends BaseIntegrationTest {

    /**
     * Entitles the five-application request in mode OFF.
     *
     * <p>Inputs: the same five applications and fixtures as the ON test of the same request.</p>
     *
     * <p>Asserts: HTTP 201; each of the eleven tenant calls is made exactly once; only the hard orders are kept:
     * config, catalog, loans, holds, and config before locations and loans before notices. No optional-hint line is
     * logged, because OFF builds no hints.</p>
     */
    @Test
    @WireMockStub(scripts = {STUB_TENANT, STUB_ALL_APPS, STUB_DISCOVERY_CORE, STUB_DISCOVERY_CATALOG,
      STUB_DISCOVERY_CIRCULATION, STUB_DISCOVERY_FINANCE, STUB_DISCOVERY_REPORTS, STUB_VALIDATE, STUB_INSTALL})
    void entitle_positive_fiveApplicationsHardOrderOnly(CapturedOutput output) throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, ALL_APP_IDS), QUERY_PARAMS,
        extendedEntitlements(entitlement(CORE_APP_ID), entitlement(CATALOG_APP_ID),
          entitlement(CIRCULATION_APP_ID), entitlement(FINANCE_APP_ID), entitlement(REPORTS_APP_ID)));
      var wireMock = getWireMockClient();

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertEachModuleInstalledOnce(wireMock, ALL_MODULES);
      assertInstalledInOrder(wireMock, CONFIG, CATALOG, LOANS, HOLDS);
      assertInstalledInOrder(wireMock, CONFIG, LOCATIONS);
      assertInstalledInOrder(wireMock, LOANS, NOTICES);
      assertThat(hintLines(output)).isEmpty();
    }

    /**
     * Entitles the finance application alone, in mode OFF.
     *
     * <p>Inputs: the test tenant and the finance application with its mutual optional pair.</p>
     *
     * <p>Asserts: HTTP 201; ledger and invoices are each called exactly once; no optional-hint line is logged, so the
     * mutual pair is ignored.</p>
     */
    @Test
    @WireMockStub(scripts = {STUB_TENANT, STUB_FINANCE_APP, STUB_DISCOVERY_FINANCE, STUB_VALIDATE, STUB_INSTALL})
    void entitle_positive_mutualOptionalPairIgnored(CapturedOutput output) throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, FINANCE_APP_ID), QUERY_PARAMS,
        extendedEntitlements(entitlement(FINANCE_APP_ID)));

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertEachModuleInstalledOnce(getWireMockClient(), FINANCE_MODULES);
      assertThat(hintLines(output)).isEmpty();
    }
  }

  @Nested
  @IntegrationTest
  @ExtendWith(OutputCaptureExtension.class)
  @SqlMergeMode(MERGE)
  @Sql(scripts = "classpath:/sql/truncate-tables.sql", executionPhase = AFTER_TEST_METHOD)
  @TestPropertySource(properties = {
    "application.keycloak.enabled=false",
    "application.apigw.enabled=false",
    "application.entitlement-ordering.optional-hints.mode=SHADOW"
  })
  class ModeShadow extends BaseIntegrationTest {

    /**
     * Entitles the five-application request in mode SHADOW.
     *
     * <p>Inputs: the same five applications and fixtures as the ON test of the same request.</p>
     *
     * <p>Asserts: HTTP 201; each of the eleven tenant calls is made exactly once; the executed order is the baseline,
     * so the hard orders hold: config, catalog, loans, holds, and loans before notices. The log contains the INFO
     * diffs: application layers {@code baseline 3 layers, hinted 4 layers; 1 moved: app-ordering-reports-1.0.0 from
     * layer 0 to layer 3}; circulation modules {@code baseline 2 levels, hinted 4 levels} with fines moving from level
     * 0 to level 2 and notices from level 1 to level 3; finance modules {@code baseline 1 level, hinted 2 levels} with
     * invoices moving from level 0 to level 1. It also contains the SHADOW WARN for the dropped ledger-to-invoices
     * hint, and no line for mode ON.</p>
     */
    @Test
    @WireMockStub(scripts = {STUB_TENANT, STUB_ALL_APPS, STUB_DISCOVERY_CORE, STUB_DISCOVERY_CATALOG,
      STUB_DISCOVERY_CIRCULATION, STUB_DISCOVERY_FINANCE, STUB_DISCOVERY_REPORTS, STUB_VALIDATE, STUB_INSTALL})
    void entitle_positive_fiveApplicationsDifferenceLoggedHardOrderKept(CapturedOutput output) throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, ALL_APP_IDS), QUERY_PARAMS,
        extendedEntitlements(entitlement(CORE_APP_ID), entitlement(CATALOG_APP_ID),
          entitlement(CIRCULATION_APP_ID), entitlement(FINANCE_APP_ID), entitlement(REPORTS_APP_ID)));
      var wireMock = getWireMockClient();

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertEachModuleInstalledOnce(wireMock, ALL_MODULES);
      assertInstalledInOrder(wireMock, CONFIG, CATALOG, LOANS, HOLDS);
      assertInstalledInOrder(wireMock, LOANS, NOTICES);
      assertThat(output.getOut())
        .contains("[optional-hints][shadow] scope=applications ")
        .contains("baseline 3 layers, hinted 4 layers; 1 moved: app-ordering-reports-1.0.0 from layer 0 to layer 3")
        .contains("[optional-hints][shadow] scope=app-ordering-circulation-1.0.0 entitle MODULE "
          + "baseline 2 levels, hinted 4 levels; 2 moved: ")
        .contains("mod-ordering-fines-1.0.0 from level 0 to level 2")
        .contains("mod-ordering-notices-1.0.0 from level 1 to level 3")
        .contains("[optional-hints][shadow] scope=app-ordering-finance-1.0.0 entitle MODULE "
          + "baseline 1 level, hinted 2 levels; 1 moved: mod-ordering-invoices-1.0.0 from level 0 to level 1")
        .contains("[optional-hints] scope=app-ordering-finance-1.0.0 entitle MODULE mode=SHADOW dropped 1 hint edge(s) "
          + "that would create a cycle: " + FINANCE_DROPPED_LEDGER_INVOICES);
      assertThat(hintLines(output)).noneMatch(line -> line.contains("mode=ON"));
    }

    /**
     * Entitles the finance application alone, in mode SHADOW.
     *
     * <p>Inputs: the test tenant and the finance application with its mutual optional pair.</p>
     *
     * <p>Asserts: HTTP 201; ledger and invoices are each called exactly once, in baseline order (no order is
     * asserted between them). The log contains the INFO diff {@code baseline 1 level, hinted 2 levels; 1 moved:
     * mod-ordering-invoices-1.0.0 from level 0 to level 1} and the SHADOW WARN for the dropped ledger-to-invoices
     * hint.</p>
     */
    @Test
    @WireMockStub(scripts = {STUB_TENANT, STUB_FINANCE_APP, STUB_DISCOVERY_FINANCE, STUB_VALIDATE, STUB_INSTALL})
    void entitle_positive_mutualOptionalPairDifferenceLogged(CapturedOutput output) throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, FINANCE_APP_ID), QUERY_PARAMS,
        extendedEntitlements(entitlement(FINANCE_APP_ID)));

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertEachModuleInstalledOnce(getWireMockClient(), FINANCE_MODULES);
      assertThat(output.getOut())
        .contains("[optional-hints][shadow] scope=app-ordering-finance-1.0.0 entitle MODULE "
          + "baseline 1 level, hinted 2 levels; 1 moved: mod-ordering-invoices-1.0.0 from level 0 to level 1")
        .contains("mode=SHADOW dropped 1 hint edge(s)");
    }

    /**
     * Entitles the reports application alone, in mode SHADOW.
     *
     * <p>Inputs: the test tenant and the reports application, whose optional providers are not in the request.</p>
     *
     * <p>Asserts: HTTP 201; dashboards and exports are each called exactly once; no optional-hint line is logged. The
     * shadow order equals the baseline, so there is no INFO diff and no WARN.</p>
     */
    @Test
    @WireMockStub(scripts = {STUB_TENANT, STUB_REPORTS_APP, STUB_DISCOVERY_REPORTS, STUB_VALIDATE, STUB_INSTALL})
    void entitle_positive_providersOutsideRequestNoDifferenceLogged(CapturedOutput output) throws Exception {
      var result = entitleApplications(entitlementRequest(TENANT_ID, REPORTS_APP_ID), QUERY_PARAMS,
        extendedEntitlements(entitlement(REPORTS_APP_ID)));

      assertThat(result.getResponse().getStatus()).isEqualTo(CREATED.value());
      assertEachModuleInstalledOnce(getWireMockClient(), REPORTS_MODULES);
      assertThat(hintLines(output)).isEmpty();
    }
  }
}
