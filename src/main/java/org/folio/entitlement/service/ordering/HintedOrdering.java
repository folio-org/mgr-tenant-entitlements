package org.folio.entitlement.service.ordering;

import java.util.Collection;
import java.util.List;

/**
 * Installation sequence computed with hint edges, together with the report of the hint filter.
 *
 * @param sequence - levels (modules) or layers (applications) in installation order
 * @param report   - accepted, dropped and redundant hint edges of the computation
 * @param <C>      - type of one level or layer
 */
public record HintedOrdering<C extends Collection<String>>(List<C> sequence, HintFilter.Result report) {}
