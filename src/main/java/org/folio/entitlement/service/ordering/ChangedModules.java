package org.folio.entitlement.service.ordering;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.commons.collections4.ListUtils;
import org.folio.common.domain.model.ApplicationDescriptor;
import org.folio.common.domain.model.ModuleDescriptor;
import org.folio.entitlement.domain.dto.EntitlementType;
import org.folio.entitlement.domain.model.ApplicationEntitlement;

/**
 * Determines which modules an operation changes. Ordering hints apply only between changed modules.
 *
 * <p>A module is changed when the operation installs it, i.e. its id differs from the installed descriptor of the same
 * application. For ENTITLE, PLATFORM_ENTITLE and REVOKE there is no installed descriptor to compare with, so every
 * module of the application counts as changed. This is the same rule {@code EntitlementServiceUtils.isModuleUpdated}
 * applies.</p>
 */
public final class ChangedModules {

  private ChangedModules() {}

  /**
   * Returns ids of the backend and UI modules of {@code target} that the operation changes.
   *
   * @param target   - application descriptor of the request
   * @param entitled - previously entitled descriptor of the same application, {@code null} when there is none
   * @param type     - entitlement type of the operation
   * @return mutable set of changed module ids
   */
  public static Set<String> of(ApplicationDescriptor target, ApplicationDescriptor entitled, EntitlementType type) {
    var ids = moduleIds(target);
    if (isUpgrade(type) && entitled != null) {
      ids.removeAll(moduleIds(entitled));
    }
    return ids;
  }

  /**
   * Returns changed module ids per application id for the application graph.
   *
   * @param entitlements   - application entitlements of the request
   * @param entitledByName - previously entitled descriptors by application name
   * @return application id to changed module ids
   */
  public static Map<String, Set<String>> byApplication(List<ApplicationEntitlement> entitlements,
    Map<String, ApplicationDescriptor> entitledByName) {
    var result = new HashMap<String, Set<String>>();
    for (var entitlement : entitlements) {
      var descriptor = entitlement.descriptor();
      var entitled = entitledByName.get(descriptor.getName());
      result.put(descriptor.getId(), of(descriptor, entitled, entitlement.type()));
    }
    return result;
  }

  /**
   * Returns backend module descriptors followed by UI module descriptors of the application.
   *
   * @param descriptor - application descriptor, nullable
   * @return new mutable list of module descriptors
   */
  public static List<ModuleDescriptor> moduleDescriptors(ApplicationDescriptor descriptor) {
    if (descriptor == null) {
      return new ArrayList<>();
    }

    var result = new ArrayList<ModuleDescriptor>(ListUtils.emptyIfNull(descriptor.getModuleDescriptors()));
    result.addAll(ListUtils.emptyIfNull(descriptor.getUiModuleDescriptors()));
    return result;
  }

  private static Set<String> moduleIds(ApplicationDescriptor descriptor) {
    var ids = new HashSet<String>();
    for (var module : moduleDescriptors(descriptor)) {
      ids.add(module.getId());
    }
    return ids;
  }

  private static boolean isUpgrade(EntitlementType type) {
    return type == EntitlementType.UPGRADE || type == EntitlementType.PLATFORM_UPGRADE;
  }
}
