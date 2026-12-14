package org.folio.entitlement.service.ordering;

import static java.util.stream.Collectors.joining;

import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import lombok.extern.log4j.Log4j2;

/**
 * Chooses which ordering is executed for the given {@link OptionalHintsMode}.
 *
 * <ul>
 *   <li>{@code OFF}: only the baseline ordering is computed;</li>
 *   <li>{@code SHADOW}: both orderings are computed, the baseline is executed, the difference is logged. A failure
 *   of the hinted computation is logged and ignored;</li>
 *   <li>{@code ON}: the hinted ordering is computed and executed. When INFO is enabled, the baseline is also computed,
 *   only to log the positions that changed. A failure of the baseline in this log step is logged and ignored; a
 *   failure of the hinted computation propagates.</li>
 * </ul>
 */
@Log4j2
public final class OptionalHintsSelector {

  private static final int MAX_LOGGED_EDGES = 50;

  private OptionalHintsSelector() {}

  /**
   * Returns the ordering to execute.
   *
   * @param mode     - hint mode
   * @param scope    - label of the graph build used in log messages
   * @param unit     - name of one position of the ordering in log messages, {@code level} or {@code layer}
   * @param baseline - computes the ordering without hints
   * @param hinted   - computes the ordering with hints and the filter report
   * @param <C>      - type of one level or layer
   * @return ordering to execute
   */
  public static <C extends Collection<String>> List<C> select(OptionalHintsMode mode, String scope, String unit,
    Supplier<List<C>> baseline, Supplier<HintedOrdering<C>> hinted) {
    return switch (mode) {
      case OFF -> baseline.get();
      case SHADOW -> shadow(scope, unit, baseline.get(), hinted);
      case ON -> on(scope, unit, baseline, hinted);
    };
  }

  private static <C extends Collection<String>> List<C> shadow(String scope, String unit, List<C> baseline,
    Supplier<HintedOrdering<C>> hinted) {
    try {
      var ordering = hinted.get();
      logDropped(scope, OptionalHintsMode.SHADOW, ordering.report());
      logMoved("shadow", scope, unit, baseline, ordering.sequence());
    } catch (RuntimeException e) {
      log.warn("[optional-hints][shadow] scope={} shadow computation failed, ignored", scope, e);
    }
    return baseline;
  }

  private static <C extends Collection<String>> List<C> on(String scope, String unit, Supplier<List<C>> baseline,
    Supplier<HintedOrdering<C>> hinted) {
    var ordering = hinted.get();
    logDropped(scope, OptionalHintsMode.ON, ordering.report());
    if (log.isInfoEnabled()) {
      try {
        logMoved("on", scope, unit, baseline.get(), ordering.sequence());
      } catch (RuntimeException e) {
        log.warn("[optional-hints][on] scope={} move log skipped, baseline computation failed", scope, e);
      }
    }
    return ordering.sequence();
  }

  private static <C extends Collection<String>> void logMoved(String kind, String scope, String unit,
    List<C> baseline, List<C> hinted) {
    var diff = OrderingDiff.of(baseline, hinted);
    if (diff.isEmpty()) {
      log.debug("[optional-hints][{}] scope={} ordering is unchanged", kind, scope);
    } else {
      log.info("[optional-hints][{}] scope={} {}", kind, scope, diff.summary(MAX_LOGGED_EDGES, unit));
    }
  }

  private static void logDropped(String scope, OptionalHintsMode mode, HintFilter.Result report) {
    for (var accepted : report.accepted()) {
      log.debug("[optional-hints] scope={} mode={} accepted {} -> {} ({})", scope, mode,
        accepted.consumerId(), accepted.providerId(), accepted.interfaceIds());
    }
    for (var dropped : report.dropped()) {
      log.debug("[optional-hints] scope={} mode={} dropped {} -> {} ({}): {}", scope, mode,
        dropped.edge().consumerId(), dropped.edge().providerId(), dropped.edge().interfaceIds(), dropped.reason());
    }
    if (report.dropped().isEmpty()) {
      return;
    }

    var listed = report.dropped().stream()
      .limit(MAX_LOGGED_EDGES)
      .map(dropped -> dropped.edge().consumerId() + " -> " + dropped.edge().providerId()
        + " (" + dropped.edge().interfaceIds() + ")")
      .collect(joining(", "));
    var hidden = Math.max(0, report.dropped().size() - MAX_LOGGED_EDGES);
    log.warn("[optional-hints] scope={} mode={} dropped {} hint edge(s) that would create a cycle: {}{}",
      scope, mode, report.dropped().size(), listed, hidden > 0 ? " (+" + hidden + " more)" : "");
  }
}
