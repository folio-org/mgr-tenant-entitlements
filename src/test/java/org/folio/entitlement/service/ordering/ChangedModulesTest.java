package org.folio.entitlement.service.ordering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.folio.common.utils.CollectionUtils.mapItems;
import static org.folio.entitlement.domain.dto.EntitlementType.ENTITLE;
import static org.folio.entitlement.domain.dto.EntitlementType.PLATFORM_ENTITLE;
import static org.folio.entitlement.domain.dto.EntitlementType.PLATFORM_UPGRADE;
import static org.folio.entitlement.domain.dto.EntitlementType.REVOKE;
import static org.folio.entitlement.domain.dto.EntitlementType.UPGRADE;
import static org.folio.entitlement.support.TestValues.appDescriptor;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.folio.common.domain.model.ApplicationDescriptor;
import org.folio.common.domain.model.ModuleDescriptor;
import org.folio.entitlement.domain.model.ApplicationEntitlement;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;

@UnitTest
class ChangedModulesTest {

  @Test
  void of_entitle_allModules() {
    var target = app("app-foo-1.0.0", List.of("mod-a-1.0.0", "mod-b-1.0.0"), List.of());

    var changed = ChangedModules.of(target, null, ENTITLE);

    assertThat(changed).containsExactlyInAnyOrder("mod-a-1.0.0", "mod-b-1.0.0");
  }

  @Test
  void of_upgrade_onlyNewOrChangedIds() {
    var target = app("app-foo-2.0.0", List.of("mod-a-2.0.0", "mod-c-1.0.0"), List.of());
    var entitled = app("app-foo-1.0.0", List.of("mod-a-1.0.0", "mod-b-1.0.0"), List.of());

    var changed = ChangedModules.of(target, entitled, UPGRADE);

    assertThat(changed).containsExactlyInAnyOrder("mod-a-2.0.0", "mod-c-1.0.0");
  }

  @Test
  void of_upgradeWithUnchangedModule_unchangedModuleExcluded() {
    var target = app("app-foo-1.0.0", List.of("mod-a-1.0.0", "mod-c-1.0.0"), List.of());
    var entitled = app("app-foo-1.0.0", List.of("mod-a-1.0.0"), List.of());

    var changed = ChangedModules.of(target, entitled, UPGRADE);

    assertThat(changed).containsExactly("mod-c-1.0.0");
  }

  @Test
  void of_upgradeWithoutEntitled_allModules() {
    var target = app("app-foo-1.0.0", List.of("mod-a-1.0.0"), List.of());

    var changed = ChangedModules.of(target, null, UPGRADE);

    assertThat(changed).containsExactly("mod-a-1.0.0");
  }

  @Test
  void of_revoke_allModules() {
    var target = app("app-foo-1.0.0", List.of("mod-a-1.0.0", "mod-b-1.0.0"), List.of());

    var changed = ChangedModules.of(target, null, REVOKE);

    assertThat(changed).containsExactlyInAnyOrder("mod-a-1.0.0", "mod-b-1.0.0");
  }

  @Test
  void of_platformUpgrade_likeUpgrade() {
    var target = app("app-foo-1.0.0", List.of("mod-a-1.0.0"), List.of());
    var entitled = app("app-foo-1.0.0", List.of("mod-a-1.0.0"), List.of());

    var changed = ChangedModules.of(target, entitled, PLATFORM_UPGRADE);

    assertThat(changed).isEmpty();
  }

  @Test
  void of_includesUiModules() {
    var target = app("app-foo-1.0.0", List.of("mod-a-1.0.0"), List.of("folio_b-1.0.0"));

    var changed = ChangedModules.of(target, null, ENTITLE);

    assertThat(changed).containsExactlyInAnyOrder("mod-a-1.0.0", "folio_b-1.0.0");
  }

  @Test
  void byApplication_mixedTypes_perApplication() {
    var entitlements = List.of(
      ApplicationEntitlement.entitle(app("app-new-1.0.0", List.of("mod-n-1.0.0"), List.of())),
      ApplicationEntitlement.upgrade(app("app-up-2.0.0", List.of("mod-u-2.0.0"), List.of())),
      ApplicationEntitlement.revoke(app("app-rv-1.0.0", List.of("mod-r-1.0.0"), List.of())));
    var entitledByName = Map.of("app-up",
      app("app-up-1.0.0", List.of("mod-u-1.0.0"), List.of()));

    var changed = ChangedModules.byApplication(entitlements, entitledByName);

    assertThat(changed).isEqualTo(Map.of(
      "app-new-1.0.0", Set.of("mod-n-1.0.0"),
      "app-up-2.0.0", Set.of("mod-u-2.0.0"),
      "app-rv-1.0.0", Set.of("mod-r-1.0.0")));
  }

  @Test
  void of_platformEntitle_allModules() {
    var target = app("app-foo-1.0.0", List.of("mod-a-1.0.0", "mod-b-1.0.0"), List.of());

    var changed = ChangedModules.of(target, null, PLATFORM_ENTITLE);

    assertThat(changed).containsExactlyInAnyOrder("mod-a-1.0.0", "mod-b-1.0.0");
  }

  @Test
  void byApplication_upgradeWithoutEntitledDescriptor_allModulesChanged() {
    var entitlements = List.of(ApplicationEntitlement.upgrade(app("app-foo-1.0.0", List.of("mod-a-1.0.0"), List.of())));

    var changed = ChangedModules.byApplication(entitlements, Map.of());

    assertThat(changed).isEqualTo(Map.of("app-foo-1.0.0", Set.of("mod-a-1.0.0")));
  }

  private static ApplicationDescriptor app(String id, List<String> modules, List<String> uiModules) {
    return appDescriptor(id)
      .moduleDescriptors(mapItems(modules, ChangedModulesTest::moduleDescriptor))
      .uiModuleDescriptors(mapItems(uiModules, ChangedModulesTest::moduleDescriptor));
  }

  private static ModuleDescriptor moduleDescriptor(String id) {
    return new ModuleDescriptor().id(id);
  }
}
