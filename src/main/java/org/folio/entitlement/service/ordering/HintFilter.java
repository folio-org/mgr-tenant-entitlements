package org.folio.entitlement.service.ordering;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Keeps the hint edges that can be added to a dependency graph without creating a cycle.
 *
 * <p>Candidates are processed in a stable order (consumer id, then provider id). A candidate is dropped when its
 * provider already depends on its consumer, directly or transitively. This covers cycles through hard edges and
 * cycles closed by hint edges accepted earlier. A candidate whose consumer already depends on its provider changes
 * nothing and is only counted as redundant.</p>
 */
public final class HintFilter {

  private static final String CONFLICT_REASON = "provider already depends on consumer";

  private HintFilter() {}

  /**
   * Filters candidate hint edges against a dependency graph.
   *
   * @param dependsOn  - node to the nodes it depends on (hard edges), not modified
   * @param candidates - candidate edges in any order, duplicates allowed
   * @return accepted, dropped and redundant edges
   */
  public static Result filter(Map<String, Set<String>> dependsOn, Collection<HintEdge> candidates) {
    var working = copyOf(dependsOn);
    var accepted = new ArrayList<HintEdge>();
    var dropped = new ArrayList<DroppedHint>();
    var redundant = 0;
    for (var edge : mergeByPair(candidates)) {
      if (edge.consumerId().equals(edge.providerId())) {
        continue;
      }
      if (reaches(working, edge.providerId(), edge.consumerId())) {
        dropped.add(new DroppedHint(edge, CONFLICT_REASON));
      } else if (reaches(working, edge.consumerId(), edge.providerId())) {
        redundant++;
      } else {
        working.computeIfAbsent(edge.consumerId(), k -> new HashSet<>()).add(edge.providerId());
        accepted.add(edge);
      }
    }
    return new Result(List.copyOf(accepted), List.copyOf(dropped), redundant, 0);
  }

  private static Map<String, Set<String>> copyOf(Map<String, Set<String>> dependsOn) {
    var copy = new HashMap<String, Set<String>>();
    dependsOn.forEach((node, dependencies) -> copy.put(node, new HashSet<>(dependencies)));
    return copy;
  }

  private static List<HintEdge> mergeByPair(Collection<HintEdge> candidates) {
    var byConsumer = new TreeMap<String, TreeMap<String, SortedSet<String>>>();
    for (var candidate : candidates) {
      byConsumer.computeIfAbsent(candidate.consumerId(), k -> new TreeMap<>())
        .computeIfAbsent(candidate.providerId(), k -> new TreeSet<>())
        .addAll(candidate.interfaceIds());
    }

    var result = new ArrayList<HintEdge>();
    byConsumer.forEach((consumerId, byProvider) -> byProvider.forEach((providerId, interfaceIds) ->
      result.add(new HintEdge(consumerId, providerId, interfaceIds))));
    return result;
  }

  /**
   * Checks whether {@code to} is reachable from {@code from} along dependency edges. Cycle-safe.
   */
  private static boolean reaches(Map<String, Set<String>> graph, String from, String to) {
    var visited = new HashSet<String>();
    var queue = new ArrayDeque<String>();
    queue.add(from);
    while (!queue.isEmpty()) {
      for (var next : graph.getOrDefault(queue.poll(), Set.of())) {
        if (next.equals(to)) {
          return true;
        }
        if (visited.add(next)) {
          queue.add(next);
        }
      }
    }
    return false;
  }

  /**
   * Result of one filter run.
   *
   * @param accepted  - edges that were added to the ordering
   * @param dropped   - edges that would close a cycle
   * @param redundant - number of edges already implied by the graph
   * @param skipped   - number of optional references the caller could not evaluate (set by the caller)
   */
  public record Result(List<HintEdge> accepted, List<DroppedHint> dropped, int redundant, int skipped) {

    public static Result empty() {
      return new Result(List.of(), List.of(), 0, 0);
    }

    public Result withSkipped(int skippedReferences) {
      return new Result(accepted, dropped, redundant, skippedReferences);
    }
  }
}
