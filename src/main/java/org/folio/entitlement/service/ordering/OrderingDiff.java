package org.folio.entitlement.service.ordering;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Difference between the baseline ordering and the hinted ordering, used by the SHADOW mode.
 *
 * @param baselineDepth - number of levels (modules) or layers (applications) of the baseline ordering
 * @param hintedDepth   - number of levels or layers of the hinted ordering
 * @param changes       - ids whose level differs, sorted by id; an id missing in one ordering has level -1
 */
public record OrderingDiff(int baselineDepth, int hintedDepth, List<Change> changes) {

  /**
   * Compares two orderings.
   *
   * @param baseline - baseline ordering
   * @param hinted   - hinted ordering
   * @return difference between the orderings
   */
  public static OrderingDiff of(List<? extends Collection<String>> baseline,
    List<? extends Collection<String>> hinted) {
    var baselineLevels = levelsById(baseline);
    var hintedLevels = levelsById(hinted);
    var ids = new TreeSet<String>(baselineLevels.keySet());
    ids.addAll(hintedLevels.keySet());

    var changes = new ArrayList<Change>();
    for (var id : ids) {
      int baselineLevel = baselineLevels.getOrDefault(id, -1);
      int hintedLevel = hintedLevels.getOrDefault(id, -1);
      if (baselineLevel != hintedLevel) {
        changes.add(new Change(id, baselineLevel, hintedLevel));
      }
    }
    return new OrderingDiff(baseline.size(), hinted.size(), List.copyOf(changes));
  }

  /**
   * Returns {@code true} if both orderings have the same depth and the same level for every id.
   *
   * @return {@code true} if there is no difference
   */
  public boolean isEmpty() {
    return baselineDepth == hintedDepth && changes.isEmpty();
  }

  /**
   * Returns a one-line summary with at most {@code limit} moved ids. Level 0 runs first.
   *
   * @param limit - maximum number of moved ids to list
   * @param unit  - name of one position in the ordering, {@code level} for modules or {@code layer} for applications
   * @return summary such as
   *   {@code baseline 6 levels, hinted 6 levels; 6 moved: a from level 0 to level 5 (+5 more)}
   */
  public String summary(int limit, String unit) {
    var listed = changes.stream()
      .limit(limit)
      .map(change -> change.id() + " from " + describe(unit, change.baselineLevel())
        + " to " + describe(unit, change.hintedLevel()))
      .collect(Collectors.joining(", "));
    var hidden = Math.max(0, changes.size() - limit);
    var result = "baseline " + count(baselineDepth, unit) + ", hinted " + count(hintedDepth, unit) + "; "
      + changes.size() + " moved";
    if (!listed.isEmpty()) {
      result += ": " + listed;
    }
    return hidden > 0 ? result + " (+" + hidden + " more)" : result;
  }

  private static String describe(String unit, int level) {
    return level < 0 ? "absent" : unit + " " + level;
  }

  private static String count(int depth, String unit) {
    return depth + " " + (depth == 1 ? unit : unit + "s");
  }

  private static Map<String, Integer> levelsById(List<? extends Collection<String>> sequence) {
    var levels = new HashMap<String, Integer>();
    for (var level = 0; level < sequence.size(); level++) {
      for (var id : sequence.get(level)) {
        levels.put(id, level);
      }
    }
    return levels;
  }

  /**
   * Level of one id in both orderings.
   *
   * @param id            - module or application id
   * @param baselineLevel - level in the baseline ordering, -1 when absent
   * @param hintedLevel   - level in the hinted ordering, -1 when absent
   */
  public record Change(String id, int baselineLevel, int hintedLevel) {}
}
